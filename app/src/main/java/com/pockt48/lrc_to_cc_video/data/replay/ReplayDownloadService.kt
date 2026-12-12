package com.pockt48.lrc_to_cc_video.data.replay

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
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 回放下载前台服务。
 *
 * 与 [com.pockt48.lrc_to_cc_video.data.export.ExportService] 一致：
 * `START_NOT_STICKY`（任务状态由 journal 恢复，不依赖系统重投）、进入前台失败立刻落失败态、
 * 通知提供取消、`onTimeout` 视为超时失败而不是静默取消。
 */
@AndroidEntryPoint
internal class ReplayDownloadService : Service() {
    @Inject lateinit var coordinator: ReplayDownloadCoordinator
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: NotificationManager
    private var active: Running? = null
    private var pendingCancellation: String? = null
    private var timedOutId: String? = null

    private data class Running(val id: String, val job: Job)

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.replay_download_notification_channel, getString(R.string.app_name)),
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
                Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                else -> 0
            }
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification(id, null), type)
            else startForeground(NOTIFICATION_ID, notification(id, null))
        } catch (error: Exception) {
            Log.e(TAG, "Could not enter foreground for $id", error)
            scope.launch {
                withContext(NonCancellable) {
                    stopSelfResult(startId)
                    coordinator.complete(
                        id,
                        ReplayDownloadState.Failed(id, "无法启动后台下载：${error.localizedMessage.orEmpty()}"),
                    )
                }
            }
            return START_NOT_STICKY
        }

        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
            var result: ReplayDownloadState = ReplayDownloadState.Cancelled(id)
            var lastNotifiedAt = 0L
            try {
                result = coordinator.execute(id) { progress ->
                    val now = System.currentTimeMillis()
                    if (now - lastNotifiedAt >= NOTIFICATION_INTERVAL_MS) {
                        lastNotifiedAt = now
                        updateNotification(id, progress)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OutOfMemoryError) {
                Log.e(TAG, "Replay download $id exhausted memory", error)
                result = ReplayDownloadState.Failed(id, "内存不足，请关闭其他应用后重试")
            } catch (error: Exception) {
                Log.e(TAG, "Replay download $id failed", error)
                result = ReplayDownloadState.Failed(id, error.localizedMessage ?: "下载失败")
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (active?.id == id) active = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    val terminal = if (timedOutId == id && result is ReplayDownloadState.Cancelled) {
                        ReplayDownloadState.Failed(id, "后台下载超时，请重试")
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
        scope.cancel()
        super.onDestroy()
    }

    private fun updateNotification(id: String, progress: ReplayDownloadProgress) {
        try {
            notifications.notify(NOTIFICATION_ID, notification(id, progress))
        } catch (error: SecurityException) {
            Log.w(TAG, "Cannot update the replay download notification", error)
        }
    }

    private fun notification(id: String, progress: ReplayDownloadProgress?): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val cancel = PendingIntent.getService(
            this, 1, cancelIntent(this, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val fraction = progress?.fraction
        val percent = ((fraction ?: 0f) * 100).toInt().coerceIn(0, 100)
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_muke_notification)
            .setContentTitle(getString(R.string.replay_download_notification_title, getString(R.string.app_name)))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // 总量未知时用不确定进度条，不显示伪造的百分比。
            .setProgress(100, percent, fraction == null)
            .addAction(Notification.Action.Builder(null, "取消", cancel).build())
        progress?.let { builder.setContentText(stageLabel(it)) }
        return builder.build()
    }

    private fun stageLabel(progress: ReplayDownloadProgress) = when (progress.stage) {
        ReplayDownloadStage.Preparing -> "正在准备"
        ReplayDownloadStage.Downloading -> "正在下载 ${progress.completedSegments}/${progress.segmentCount}"
        ReplayDownloadStage.Assembling -> "正在拼接分片"
        ReplayDownloadStage.Remuxing -> "正在封装 MP4"
        ReplayDownloadStage.Verifying -> "正在校验视频"
        ReplayDownloadStage.Publishing -> "正在保存素材"
    }

    companion object {
        private const val TAG = "ReplayDownloadService"
        private const val CHANNEL = "replay_download"
        private const val NOTIFICATION_ID = 2049
        private const val CANCEL = "cancel_replay_download"
        private const val NOTIFICATION_INTERVAL_MS = 500L

        fun intent(context: Context, id: String): Intent =
            Intent(context, ReplayDownloadService::class.java)
                .setData(Uri.Builder().scheme("replay-download").appendPath(id).build())

        fun cancelIntent(context: Context, id: String): Intent = intent(context, id).setAction(CANCEL)
    }
}
