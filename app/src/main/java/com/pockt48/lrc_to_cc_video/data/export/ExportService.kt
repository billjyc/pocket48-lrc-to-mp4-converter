package com.pockt48.lrc_to_cc_video.data.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
internal class ExportService : Service() {
    @Inject lateinit var coordinator: ExportCoordinator
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: NotificationManager
    private var active: Running? = null
    private var pendingCancellation: String? = null
    private var timedOutId: String? = null
    private val wakeLock by lazy { ExportWakeLock(this) }
    private var wakeRenewal: Job? = null

    private data class Running(val id: String, val job: Job)

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.export_notification_channel, getString(R.string.app_name)),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    override fun onBind(intent: Intent?) = null

    @OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.data?.lastPathSegment
        if (id == null || !coordinator.hasWork(id)) {
            if (active == null) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (intent.action == CANCEL) {
            if (active == null) pendingCancellation = id else cancel(id)
            return START_NOT_STICKY
        }
        if (active != null) return START_NOT_STICKY

        try {
            val type = when {
                Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                else -> 0
            }
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification(id, 0), type)
            else startForeground(NOTIFICATION_ID, notification(id, 0))
        } catch (error: Exception) {
            Log.e(TAG, "Could not enter foreground for $id", error)
            scope.launch {
                withContext(NonCancellable) {
                    stopSelfResult(startId)
                    coordinator.complete(id, ExportState.Failed(id, "无法启动后台生成：${error.localizedMessage.orEmpty()}"))
                }
            }
            return START_NOT_STICKY
        }

        // 真正开始编码前才持有 PARTIAL_WAKE_LOCK，长导出通过定期续期避免熄屏/后台 CPU 休眠。
        wakeLock.acquire(id, ExportWakeLock.DEFAULT_TIMEOUT_MS)
        wakeRenewal?.cancel()
        wakeRenewal = scope.launch {
            while (isActive) {
                delay(ExportWakeLock.RENEW_INTERVAL_MS)
                wakeLock.renew(id, ExportWakeLock.DEFAULT_TIMEOUT_MS)
            }
        }
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
            var result: ExportState = ExportState.Cancelled(id)
            try {
                result = coordinator.encodeAndPublish(id, currentCoroutineContext().job) { progress ->
                    if (progress % 5 == 0) updateNotification(id, progress)
                }
            } catch (cancelled: CancellationException) {
                val stalled = coordinator.consumeStalled(id)
                if (stalled != null) {
                    Log.e(TAG, "Export $id stopped after stall: ${stalled.diagnostics.logLine()}", stalled)
                    result = ExportState.Failed(
                        id,
                        stalled.message ?: "导出长时间无进度，已安全停止，请重试。",
                        ExportFailureKind.Timeout,
                    )
                } else {
                    throw cancelled
                }
            } catch (error: OutOfMemoryError) {
                Log.e(TAG, "Export $id exhausted memory", error)
                result = ExportState.Failed(id, "渲染内存不足，请降低分辨率后重试", ExportFailureKind.Internal)
            } catch (error: Exception) {
                Log.e(TAG, "Export $id failed", error)
                result = ExportState.Failed(id, error.localizedMessage ?: "生成视频失败", exportFailureKindOf(error))
            } finally {
                wakeRenewal?.cancel()
                wakeRenewal = null
                wakeLock.release(id)
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (active?.id == id) active = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    val terminal = if (timedOutId == id && result is ExportState.Cancelled) {
                        ExportState.Failed(id, "后台生成超时，请缩短视频后重试", ExportFailureKind.Timeout)
                    } else {
                        result
                    }
                    coordinator.complete(id, terminal)
                }
            }
        }
        active = Running(id, job)
        if (pendingCancellation == id) {
            pendingCancellation = null
            cancel(id)
        }
        return START_NOT_STICKY
    }

    private fun cancel(id: String) {
        val running = active?.takeIf { it.id == id } ?: return
        coordinator.markCancelling(id)
        running.job.cancel()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        active?.let {
            timedOutId = it.id
            cancel(it.id)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        wakeRenewal?.cancel()
        wakeRenewal = null
        wakeLock.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun updateNotification(id: String, progress: Int) {
        try {
            notifications.notify(NOTIFICATION_ID, notification(id, progress))
        } catch (error: SecurityException) {
            Log.w(TAG, "Cannot update export notification", error)
        }
    }

    private fun notification(id: String, progress: Int): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val cancel = PendingIntent.getService(
            this, 1, cancelIntent(this, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_muke_notification)
            .setContentTitle(getString(R.string.export_notification_title, getString(R.string.app_name)))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, false)
            .addAction(Notification.Action.Builder(null, "取消", cancel).build())
            .build()
    }

    companion object {
        private const val TAG = "ExportService"
        private const val CHANNEL = "media_export"
        private const val NOTIFICATION_ID = 2048
        private const val CANCEL = "cancel_export"

        fun intent(context: Context, id: String): Intent =
            Intent(context, ExportService::class.java).setData(Uri.Builder().scheme("comments-export").appendPath(id).build())

        fun cancelIntent(context: Context, id: String): Intent = intent(context, id).setAction(CANCEL)
    }
}
