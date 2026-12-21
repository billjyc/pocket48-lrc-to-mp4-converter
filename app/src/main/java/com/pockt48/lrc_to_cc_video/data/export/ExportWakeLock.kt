package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * 导出期间专用的 PARTIAL_WAKE_LOCK 控制器（#129）。
 *
 * - 仅在真实导出编码期间持有，不亮屏、不常驻；
 * - 使用带超时的非引用计数锁，长任务由 [renew] 定期续期，超时后系统可自动释放；
 * - 同一时刻只持有一个任务锁，重复获取/续期/释放幂等，异常时降级为无锁运行并记录日志。
 */
internal class ExportWakeLock(
    context: Context,
    private val tagPrefix: String = TAG_PREFIX,
) {
    private val powerManager =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var lock: PowerManager.WakeLock? = null
    private var ownerTaskId: String? = null

    @Synchronized
    fun acquire(taskId: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        require(timeoutMs > 0L) { "WakeLock timeout must be positive" }
        val current = lock
        if (current != null && ownerTaskId == taskId) {
            return renewLocked(current, taskId, timeoutMs)
        }
        releaseLocked()
        return try {
            val created = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$tagPrefix:$taskId")
            created.setReferenceCounted(false)
            created.acquire(timeoutMs)
            lock = created
            ownerTaskId = taskId
            Log.i(TAG, "wakeLockAcquired task=$taskId timeoutMs=$timeoutMs")
            true
        } catch (cancelled: RuntimeException) {
            Log.w(TAG, "wakeLockAcquireFailed task=$taskId", cancelled)
            false
        }
    }

    @Synchronized
    fun renew(taskId: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        val current = lock ?: return false
        if (ownerTaskId != taskId) return false
        return renewLocked(current, taskId, timeoutMs)
    }

    private fun renewLocked(current: PowerManager.WakeLock, taskId: String, timeoutMs: Long): Boolean =
        try {
            // setReferenceCounted(false) 下再次 acquire(timeout) 会刷新超时时间，避免重复引用计数泄漏。
            current.acquire(timeoutMs)
            Log.i(TAG, "wakeLockRenewed task=$taskId held=${current.isHeld} timeoutMs=$timeoutMs")
            true
        } catch (error: RuntimeException) {
            Log.w(TAG, "wakeLockRenewFailed task=$taskId", error)
            false
        }

    @Synchronized
    fun release(taskId: String? = null) {
        if (taskId != null && ownerTaskId != taskId) return
        releaseLocked()
    }

    private fun releaseLocked() {
        val current = lock
        val owner = ownerTaskId
        lock = null
        ownerTaskId = null
        if (current != null) {
            try {
                if (current.isHeld) current.release()
                Log.i(TAG, "wakeLockReleased task=$owner held=${current.isHeld}")
            } catch (error: RuntimeException) {
                Log.w(TAG, "wakeLockReleaseFailed task=$owner", error)
            }
        }
    }

    @get:Synchronized
    val isHeld: Boolean
        get() = lock?.isHeld == true

    @get:Synchronized
    val heldTaskId: String?
        get() = ownerTaskId

    companion object {
        const val TAG_PREFIX = "muke:export"

        /** 单次持锁上限；长任务由 [RENEW_INTERVAL_MS] 续期，异常退出由系统兜底释放。 */
        const val DEFAULT_TIMEOUT_MS = 10 * 60_000L
        const val RENEW_INTERVAL_MS = 3 * 60_000L
        private const val TAG = "ExportWakeLock"
    }
}
