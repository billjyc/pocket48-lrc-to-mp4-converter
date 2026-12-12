package com.pockt48.lrc_to_cc_video.data.replay.ffmpeg

import android.util.Log
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.LogCallback
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.SessionState
import com.arthenica.ffmpegkit.Statistics
import com.arthenica.ffmpegkit.StatisticsCallback
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * FFmpegKit 的唯一适配层。
 *
 * 业务代码不直接调用 `FFmpegKit` 静态 API：命令执行、进度、取消、日志与异常都收敛在这里，
 * 以便未来替换 FFmpeg 依赖时只改这一个文件。
 *
 * 可靠性设计（来自 PoC 实测：`executeAsync` 的完成回调在长任务上曾出现不触发）：
 * - 不依赖完成回调，改为轮询 [FFmpegSession.getState] 判定结束；
 * - 进度取 [FFmpegSession.getLastReceivedStatistics]（FFmpeg 自报的已处理媒体时长），
 *   由轮询线程主动读取，不依赖 StatisticsCallback 的投递时机；
 * - 自带无进展看门狗：长时间没有新的统计就主动取消并报错，避免任务永远挂起；
 * - 取消走 [FFmpegKit.cancel]，并记录 Native 侧真正退出的耗时，供验收报告使用。
 */
@Singleton
internal class FfmpegEngine @Inject constructor() {

    /** 一次 FFmpeg 执行的结果。即使失败也返回，由调用方决定如何映射错误。 */
    data class Outcome(
        val succeeded: Boolean,
        val cancelled: Boolean,
        val returnCodeValue: Int,
        val elapsedMs: Long,
        val reportedMediaDurationUs: Long,
        val reportedVideoFrames: Int,
        val tailLogs: List<String>,
    )

    /** 取消诊断：用于验证 Native 任务是否真的被中断，而不是只取消了协程。 */
    data class CancellationReport(
        val terminated: Boolean,
        val terminationLatencyMs: Long,
        val returnCodeValue: Int,
    )

    suspend fun execute(
        arguments: List<String>,
        onProgress: (processedMediaDurationUs: Long) -> Unit = {},
        onCancelled: (CancellationReport) -> Unit = {},
    ): Outcome = withContext(Dispatchers.IO) {
        val executor = newExecutor()
        var session: FFmpegSession? = null
        val startedAt = System.nanoTime()
        try {
            val tailLogs = ArrayDeque<String>()
            val latestStatistics = AtomicReference<Statistics?>()
            session = FFmpegKit.executeWithArgumentsAsync(
                arguments.toTypedArray(),
                null,
                LogCallback { log -> synchronized(tailLogs) { tailLogs.appendTail(log?.message) } },
                StatisticsCallback { statistics -> latestStatistics.set(statistics) },
                executor,
            )
            val active = session
            var lastReportedUs = 0L
            var lastProgressAt = System.nanoTime()
            while (true) {
                coroutineContext.ensureActive()
                readProgress(latestStatistics.get() ?: active.lastReceivedStatistics, lastReportedUs)
                    ?.let { processedUs ->
                        lastReportedUs = processedUs
                        lastProgressAt = System.nanoTime()
                        onProgress(processedUs)
                    }
                val state = active.state
                if (state == SessionState.COMPLETED || state == SessionState.FAILED) break
                val stalledMs = (System.nanoTime() - lastProgressAt) / 1_000_000
                if (stalledMs > STALL_TIMEOUT_MS) {
                    Log.e(TAG, "FFmpeg 无进展 ${stalledMs}ms，主动取消 session=${active.sessionId}")
                    cancelSession(active)
                    throw FfmpegStalledException(
                        "FFmpeg 长时间无进展（${stalledMs}ms），已取消：${arguments.lastOrNull()}",
                    )
                }
                delay(POLL_INTERVAL_MS)
            }
            val finalStatistics = active.lastReceivedStatistics
            val returnCode = active.returnCode
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            val succeeded = ReturnCode.isSuccess(returnCode)
            if (!succeeded) {
                Log.e(
                    TAG,
                    "FFmpeg 执行失败 returnCode=${returnCode?.value} 耗时 ${elapsedMs}ms，" +
                        "日志尾部：${snapshot(tailLogs).takeLast(LOG_LINES_ON_FAILURE).joinToString(" | ")}",
                )
            }
            Outcome(
                succeeded = succeeded,
                cancelled = ReturnCode.isCancel(returnCode),
                returnCodeValue = returnCode?.value ?: NO_RETURN_CODE,
                elapsedMs = elapsedMs,
                reportedMediaDurationUs = finalStatistics.toMediaDurationUs() ?: 0L,
                reportedVideoFrames = finalStatistics?.videoFrameNumber ?: 0,
                tailLogs = snapshot(tailLogs),
            )
        } catch (cancel: CancellationException) {
            val active = session
            if (active != null) {
                val requestedAt = System.nanoTime()
                cancelSession(active)
                val exited = withContext(kotlinx.coroutines.NonCancellable) {
                    awaitTermination(active, CANCEL_TIMEOUT_MS)
                }
                val latencyMs = (System.nanoTime() - requestedAt) / 1_000_000
                Log.i(
                    TAG,
                    "取消 FFmpeg session=${active.sessionId}：native 退出=$exited 耗时 ${latencyMs}ms " +
                        "returnCode=${active.returnCode?.value}",
                )
                onCancelled(
                    CancellationReport(
                        terminated = exited,
                        terminationLatencyMs = latencyMs,
                        returnCodeValue = active.returnCode?.value ?: NO_RETURN_CODE,
                    ),
                )
            }
            throw cancel
        } finally {
            executor.shutdown()
            if (!executor.awaitTermination(SHUTDOWN_WAIT_MS, TimeUnit.MILLISECONDS)) {
                executor.shutdownNow()
            }
        }
    }

    private fun readProgress(statistics: Statistics?, lastReportedUs: Long): Long? {
        val processedUs = statistics.toMediaDurationUs() ?: return null
        return if (processedUs > lastReportedUs) processedUs else null
    }

    /**
     * FFmpegKit 的 [Statistics.getTime] 单位是**毫秒**（native 侧由 ffmpeg 的微秒计时除以 1000 得到），
     * 这里统一转换成项目内部的微秒。
     */
    private fun Statistics?.toMediaDurationUs(): Long? =
        this?.let { (it.time * 1_000.0).toLong().takeIf { micros -> micros > 0L } }

    private suspend fun cancelSession(session: FFmpegSession) {
        runCatching { FFmpegKit.cancel(session.sessionId) }
            .onFailure { Log.e(TAG, "取消 FFmpeg 失败：${it.message}") }
    }

    private suspend fun awaitTermination(session: FFmpegSession, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val state = session.state
            if (state == SessionState.COMPLETED || state == SessionState.FAILED) return true
            delay(TERMINATION_POLL_MS)
        }
        return false
    }

    private fun newExecutor(): ExecutorService =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, THREAD_NAME).apply { isDaemon = true }
        }

    private fun ArrayDeque<String>.appendTail(line: String?) {
        if (line.isNullOrBlank()) return
        addLast(line)
        while (size > MAX_TAIL_LOGS) removeFirst()
    }

    private fun snapshot(logs: ArrayDeque<String>): List<String> = synchronized(logs) { logs.toList() }

    private companion object {
        const val TAG = "FfmpegEngine"
        const val THREAD_NAME = "ffmpeg-remux"

        /** 统计轮询间隔。FFmpeg 默认每秒刷新一次统计，250ms 足够及时且开销可忽略。 */
        const val POLL_INTERVAL_MS = 250L

        /**
         * 无进展判定：超过该时长没有新的媒体时间推进，视为卡住。
         *
         * 取 5 分钟而不是 2 分钟，是因为 `-movflags +faststart` 在封装结束后还要重写一遍文件，
         * 该阶段 FFmpeg 不再刷新媒体时间统计；GB 级长回放的 faststart 可能持续数十秒。
         */
        const val STALL_TIMEOUT_MS = 300_000L

        /** 发出取消后等待 Native 真正退出的上限。 */
        const val CANCEL_TIMEOUT_MS = 15_000L

        const val TERMINATION_POLL_MS = 50L
        const val SHUTDOWN_WAIT_MS = 1_000L
        const val MAX_TAIL_LOGS = 200
        const val LOG_LINES_ON_FAILURE = 8
        const val NO_RETURN_CODE = -1
    }
}

/** FFmpeg 长时间没有任何进度推进。与「协程被取消」区分开，便于任务状态定位。 */
internal class FfmpegStalledException(message: String) : IllegalStateException(message)
