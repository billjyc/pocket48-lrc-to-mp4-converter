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
    @Inject lateinit var foreground: ExportForegroundSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: NotificationManager
    private var active: Running? = null
    private var pendingCancellation: String? = null
    private var timedOutId: String? = null
    private val wakeLock by lazy { ExportWakeLock(this) }
    @Volatile private var wakeRenewal: Job? = null

    private data class Running(val id: String, val job: Job, val runId: String?)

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
        // 系统中断（切后台/锁屏）时由会话撤销运行资格并停止当前编码；用户取消由 cancel 路径标记，两者分开记录。
        scope.launch {
            foreground.stopReason.collect { stop ->
                if (stop != null && stop.second != ExportStopReason.UserCancelled) {
                    active?.takeIf { it.runId == stop.first }?.let { running ->
                        Log.i(TAG, "Export ${running.id} interrupted by ${stop.second}")
                        running.job.cancel(ExportForegroundInterruptedException())
                    }
                }
            }
        }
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

        val runId = coordinator.foregroundRunId(id)
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
            var result: ExportState = ExportState.Cancelled(id)
            try {
                if (runId != null && !foreground.awaitEncodingStart(runId)) {
                    // 尚未开始编码就失去前台/界面未就绪：标记系统中断，不创建未完成输出。
                    result = ExportState.Interrupted(id)
                } else {
                    wakeLock.acquire(id, ExportWakeLock.DEFAULT_TIMEOUT_MS)
                    wakeRenewal?.cancel()
                    wakeRenewal = scope.launch {
                        while (isActive) {
                            delay(ExportWakeLock.RENEW_INTERVAL_MS)
                            wakeLock.renew(id, ExportWakeLock.DEFAULT_TIMEOUT_MS)
                        }
                    }
                    result = coordinator.encodeAndPublish(id, currentCoroutineContext().job) { progress ->
                        if (progress % 5 == 0) updateNotification(id, progress)
                    }
                }
            } catch (cancelled: CancellationException) {
                val stalled = coordinator.consumeStalled(id)
                val reason = runId?.let { foreground.stopReasonFor(it) }
                if (stalled != null) {
                    Log.e(TAG, "Export $id stopped after stall: ${stalled.diagnostics.logLine()}", stalled)
                }
                val classified = classifyExportCancellation(
                    taskId = id,
                    stopReason = reason,
                    stalled = stalled,
                    foregroundInterrupted = cancelled is ExportForegroundInterruptedException,
                ) ?: throw cancelled
                if (reason != null && reason != ExportStopReason.UserCancelled) {
                    Log.i(TAG, "Export $id interrupted: $reason")
                }
                result = classified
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
                    val terminal = resolveExportServiceTerminal(id, result, timedOutId)
                    coordinator.complete(id, terminal)
                }
            }
        }
        active = Running(id, job, runId)
        // 补发在 active 赋值前已发生的撤销事件，避免竞态漏停。
        val alreadyStopped = runId?.let { foreground.stopReasonFor(it) }
        if (alreadyStopped != null && alreadyStopped != ExportStopReason.UserCancelled) {
            job.cancel(ExportForegroundInterruptedException())
        }
        if (pendingCancellation == id) {
            pendingCancellation = null
            cancel(id)
        }
        return START_NOT_STICKY
    }

    private fun cancel(id: String) {
        val running = active?.takeIf { it.id == id } ?: return
        // 若已因切后台/锁屏撤销，不覆盖系统中断原因；否则记为用户主动取消。
        running.runId?.let { foreground.markUserCancelled(it) }
        coordinator.markCancelling(id)
        running.job.cancel()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        active?.let {
            // 前台服务系统超时属于系统中断，不得在后续 cancel 中改写为用户主动取消。
            it.runId?.let { runId -> foreground.markProcessInterrupted(runId) }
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

/**
 * 取消/系统中断/冻结超时的终态归类（纯函数，便于 JVM 回归）：
 * - 用户主动取消记为 Cancelled；
 * - 已记录的系统撤销（切后台/锁屏/进程中断/FGS 超时）记为 Interrupted，
 *   即使解冻瞬间卡死检测同时触发也保持系统中断语义，不再被改写成超时或用户取消；
 * - 仅真正发生冻结且达到超时条件（无系统撤销）时归类为可重试 Timeout；
 * - 无停止原因的前台中断异常同样记为 Interrupted；其余取消返回 null 由上层继续传播。
 */
internal fun classifyExportCancellation(
    taskId: String,
    stopReason: ExportStopReason?,
    stalled: ExportStalledException?,
    foregroundInterrupted: Boolean,
): ExportState? = when {
    stopReason == ExportStopReason.UserCancelled -> ExportState.Cancelled(taskId)
    stopReason != null -> ExportState.Interrupted(taskId)
    stalled != null -> ExportState.Failed(
        taskId,
        stalled.message ?: "导出长时间无进度，已安全停止，请重试。",
        ExportFailureKind.Timeout,
    )
    foregroundInterrupted -> ExportState.Interrupted(taskId)
    else -> null
}

/** 前台服务系统超时（FGS onTimeout）即使被标记为系统中断，也必须归类为可重试 Timeout。 */
internal fun resolveExportServiceTerminal(
    taskId: String,
    result: ExportState,
    timedOutId: String?,
): ExportState =
    if (timedOutId == taskId && (result is ExportState.Cancelled || result is ExportState.Interrupted)) {
        ExportState.Failed(taskId, "后台生成超时，请缩短视频后重试", ExportFailureKind.Timeout)
    } else {
        result
    }
