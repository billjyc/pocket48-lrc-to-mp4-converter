package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.ExportStage

/**
 * 导出运行期结构化诊断快照。仅包含任务标识、阶段、进度、输出大小与异常类型，
 * 不包含素材内容、弹幕文本、路径或账号等用户敏感信息。
 */
internal data class ExportDiagnostics(
    val taskId: String,
    val stage: ExportStage,
    val progressPercent: Int,
    val elapsedMs: Long,
    val sinceLastProgressMs: Long,
    val sinceLastOutputMs: Long,
    val sinceLastHeartbeatMs: Long,
    val outputBytes: Long,
    val outputByteDelta: Long,
    val estimatedProcessedFrames: Long,
    val estimatedAudioProgressMs: Long,
    val lastErrorType: String?,
    val stalled: Boolean,
) {
    fun logLine(): String = buildString {
        append("task=").append(taskId)
        append(" stage=").append(stage)
        append(" progress=").append(progressPercent)
        append(" elapsedMs=").append(elapsedMs)
        append(" sinceProgressMs=").append(sinceLastProgressMs)
        append(" sinceOutputMs=").append(sinceLastOutputMs)
        append(" sinceHeartbeatMs=").append(sinceLastHeartbeatMs)
        append(" outputBytes=").append(outputBytes)
        append(" outputByteDelta=").append(outputByteDelta)
        append(" framesEstimate=").append(estimatedProcessedFrames)
        append(" audioProgressMsEstimate=").append(estimatedAudioProgressMs)
        append(" lastErrorType=").append(lastErrorType ?: "none")
        append(" stalled=").append(stalled)
    }
}

/**
 * 导出卡死检测器（#129 任务三 6.2）：
 * - 只有同时满足「长时间无有效进度」且「输出文件字节数未增长」才判定卡死；
 * - 进度推进、阶段推进或文件持续增长都会刷新活跃时间，避免误杀正常慢速长视频；
 * - 默认阈值 180 秒，不依赖短固定超时；纯 Kotlin、时钟可注入，便于 JVM 确定性测试。
 */
internal class ExportStallDetector(
    private val taskId: String,
    durationUs: Long,
    frameRateFps: Int,
    private val stallThresholdMs: Long = DEFAULT_STALL_THRESHOLD_MS,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    init {
        require(stallThresholdMs > 0L) { "stallThresholdMs must be positive" }
    }

    private val expectedDurationUs: Long = durationUs.coerceAtLeast(0L)
    private val expectedFrames: Long =
        if (expectedDurationUs > 0L && frameRateFps > 0) {
            (expectedDurationUs * frameRateFps + 999_999L) / 1_000_000L
        } else 0L
    private val startedAtMs = clock()
    private var stage: ExportStage = ExportStage.Preparing
    private var progressPercent: Int = 0
    private var lastProgressAtMs: Long = startedAtMs
    private var lastOutputAtMs: Long = startedAtMs
    private var lastHeartbeatAtMs: Long = startedAtMs
    private var lastOutputBytes: Long = 0L
    private var lastErrorType: String? = null

    @Synchronized
    fun onStage(stage: ExportStage) {
        if (this.stage != stage) {
            this.stage = stage
            lastProgressAtMs = clock()
        }
    }

    @Synchronized
    fun onProgress(progress: Int) {
        val clamped = progress.coerceIn(0, 100)
        if (clamped > progressPercent) {
            progressPercent = clamped
            lastProgressAtMs = clock()
        }
    }

    @Synchronized
    fun onError(error: Throwable?) {
        lastErrorType = error?.javaClass?.simpleName
        lastProgressAtMs = clock()
    }

    /**
     * 阶段内部仍有可观测工作推进（如 Finalizing 的全量解码校验逐个 sample/媒体时间前进）。
     * 仅刷新活跃时间，不改变对外进度百分比，避免慢速设备长视频校验超过 180 秒被误判卡死。
     */
    @Synchronized
    fun onActivity() {
        lastProgressAtMs = clock()
    }

    @Synchronized
    fun heartbeat(outputBytes: Long): ExportDiagnostics {
        val now = clock()
        val safeBytes = outputBytes.coerceAtLeast(0L)
        val delta = if (safeBytes >= lastOutputBytes) safeBytes - lastOutputBytes else 0L
        if (safeBytes > lastOutputBytes) {
            lastOutputAtMs = now
        }
        lastOutputBytes = safeBytes
        val elapsed = (now - startedAtMs).coerceAtLeast(0L)
        val sinceProgress = (now - lastProgressAtMs).coerceAtLeast(0L)
        val sinceOutput = (now - lastOutputAtMs).coerceAtLeast(0L)
        val sinceHeartbeat = (now - lastHeartbeatAtMs).coerceAtLeast(0L)
        lastHeartbeatAtMs = now
        val stalledByInactivity = elapsed >= stallThresholdMs &&
            sinceProgress >= stallThresholdMs &&
            sinceOutput >= stallThresholdMs
        // 进程/线程被系统冻结后恢复时，编码器可能先回调一次进度再触发心跳；
        // 心跳自身长时间未执行（超过同一阈值）同样说明导出曾被冻结，必须安全收敛而非假装无异常。
        val stalledByFreezeGap = elapsed >= stallThresholdMs && sinceHeartbeat >= stallThresholdMs
        val stalled = stalledByInactivity || stalledByFreezeGap
        return diagnostics(
            progress = progressPercent,
            elapsedMs = elapsed,
            sinceProgressMs = sinceProgress,
            sinceOutputMs = sinceOutput,
            sinceHeartbeatMs = sinceHeartbeat,
            outputBytes = safeBytes,
            outputByteDelta = delta,
            stalled = stalled,
        )
    }

    @Synchronized
    fun snapshot(): ExportDiagnostics {
        val now = clock()
        return diagnostics(
            progress = progressPercent,
            elapsedMs = (now - startedAtMs).coerceAtLeast(0L),
            sinceProgressMs = (now - lastProgressAtMs).coerceAtLeast(0L),
            sinceOutputMs = (now - lastOutputAtMs).coerceAtLeast(0L),
            sinceHeartbeatMs = (now - lastHeartbeatAtMs).coerceAtLeast(0L),
            outputBytes = lastOutputBytes,
            outputByteDelta = 0L,
            stalled = false,
        )
    }

    private fun diagnostics(
        progress: Int,
        elapsedMs: Long,
        sinceProgressMs: Long,
        sinceOutputMs: Long,
        sinceHeartbeatMs: Long,
        outputBytes: Long,
        outputByteDelta: Long,
        stalled: Boolean,
    ): ExportDiagnostics = ExportDiagnostics(
        taskId = taskId,
        stage = stage,
        progressPercent = progress,
        elapsedMs = elapsedMs,
        sinceLastProgressMs = sinceProgressMs,
        sinceLastOutputMs = sinceOutputMs,
        sinceLastHeartbeatMs = sinceHeartbeatMs,
        outputBytes = outputBytes,
        outputByteDelta = outputByteDelta,
        estimatedProcessedFrames = expectedFrames * progress / 100L,
        estimatedAudioProgressMs = (expectedDurationUs / 1_000L) * progress / 100L,
        lastErrorType = lastErrorType,
        stalled = stalled,
    )

    companion object {
        const val DEFAULT_STALL_THRESHOLD_MS = 180_000L
    }
}

internal class ExportStalledException(
    val diagnostics: ExportDiagnostics,
) : kotlinx.coroutines.CancellationException(
    "导出长时间无进度（阶段 ${diagnostics.stage}，进度 ${diagnostics.progressPercent}%，" +
        "已 ${diagnostics.sinceLastProgressMs / 1_000} 秒无新进展），已安全停止，请重试。",
)

/** 运行期阈值：仅用于自动化测试注入短阈值，生产默认保持 180 秒/10 秒心跳。 */
internal object ExportStallConfig {
    const val DEFAULT_HEARTBEAT_INTERVAL_MS = 10_000L

    @Volatile
    var stallThresholdMs: Long = ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS

    @Volatile
    var heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS

    fun reset() {
        stallThresholdMs = ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS
        heartbeatIntervalMs = DEFAULT_HEARTBEAT_INTERVAL_MS
    }
}
