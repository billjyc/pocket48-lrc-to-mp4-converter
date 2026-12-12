package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer

/**
 * remux 专项验收的共享测试支撑：样本定位、容器摘要、进程级 CPU/内存/热状态采样。
 *
 * 所有指标都在测试进程内读取 `/proc/self/…`，FFmpeg 与 MediaExtractor 都运行在该进程，
 * 因此 CPU ticks 与 VmHWM 覆盖真实工作线程，不是估算值。
 */
internal object RemuxTestSupport {

    val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** 样本可来自 cacheDir 相对路径，或 `/data/local/tmp/…` 绝对路径（adb push）。 */
    fun sampleFile(default: String = "smoke/joined.ts"): File {
        val name = InstrumentationRegistry.getArguments()
            .getString("sample")
            ?.takeIf { it.isNotBlank() }
            ?: default
        return if (name.startsWith("/")) File(name) else File(context.cacheDir, name)
    }

    /** 输出目录固定放在 cacheDir 下的独立目录，避免与业务数据混用。 */
    fun outputFile(name: String): File =
        File(context.cacheDir, "remux-acceptance/$name").also { it.parentFile?.mkdirs() }

    data class TrackSummary(
        val mime: String,
        val width: Int,
        val height: Int,
        val sampleCount: Int,
        val durationUs: Long,
    ) {
        val summary: String
            get() = "$mime ${width}x${height} samples=$sampleCount dur=${durationUs / 1000}ms"
    }

    /** 扫描一条轨道（prefix 取 "video/" 或 "audio/"）的 sample 数与时长。 */
    fun readTrack(file: File, prefix: String): TrackSummary? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith(prefix)) continue
                extractor.selectTrack(index)
                val buffer = ByteBuffer.allocateDirect(1 shl 20)
                var samples = 0
                while (true) {
                    buffer.clear()
                    if (extractor.readSampleData(buffer, 0) < 0) break
                    samples++
                    extractor.advance()
                }
                return TrackSummary(
                    mime = mime,
                    width = format.getInteger(MediaFormat.KEY_WIDTH, 0),
                    height = format.getInteger(MediaFormat.KEY_HEIGHT, 0),
                    sampleCount = samples,
                    durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L),
                )
            }
            return null
        } finally {
            extractor.release()
        }
    }

    /** 进程级快照：峰值 RSS、累计 CPU ticks、热状态。 */
    data class ProcessSnapshot(
        val peakRssKb: Long,
        val cpuTicks: Long,
        val thermalStatus: Int,
    )

    fun snapshot(): ProcessSnapshot = ProcessSnapshot(
        peakRssKb = readVmHwmKb(),
        cpuTicks = readCpuTicks(),
        thermalStatus = readThermalStatus(),
    )

    /** 单次运行的实测指标。median 由调用方基于多次运行计算。 */
    data class RunMetrics(
        val elapsedMs: Long,
        val cpuPercent: Double,
        val peakRssDeltaMb: Double,
        val thermalStatusAfter: Int,
        val outputBytes: Long,
        val progressCallbacks: Int,
        val monotonic: Boolean,
        val sawVerifying: Boolean,
    )

    fun measure(
        before: ProcessSnapshot,
        elapsedMs: Long,
        outputBytes: Long,
        progressFractions: List<Float>,
        sawVerifying: Boolean,
    ): RunMetrics {
        val after = snapshot()
        val wallSeconds = (elapsedMs / 1000.0).coerceAtLeast(0.001)
        val cpuSeconds = (after.cpuTicks - before.cpuTicks) / clockTicksPerSecond()
        return RunMetrics(
            elapsedMs = elapsedMs,
            cpuPercent = (cpuSeconds / wallSeconds * 100.0).coerceAtLeast(0.0),
            peakRssDeltaMb = (after.peakRssKb - before.peakRssKb).coerceAtLeast(0L) / 1024.0,
            thermalStatusAfter = after.thermalStatus,
            outputBytes = outputBytes,
            progressCallbacks = progressFractions.size,
            monotonic = progressFractions.zipWithNext().all { (a, b) -> b >= a },
            sawVerifying = sawVerifying,
        )
    }

    fun medianOf(values: List<Long>): Long {
        require(values.isNotEmpty())
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun readVmHwmKb(): Long {
        val status = File("/proc/self/status")
        if (!status.isFile) return 0L
        return status.useLines { lines ->
            lines.firstOrNull { it.startsWith("VmHWM:") }
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.getOrNull(1)
                ?.toLongOrNull()
                ?: 0L
        }
    }

    /** utime + stime（单位：USER_HZ，Linux/Android 上为 100）。 */
    private fun readCpuTicks(): Long {
        val stat = File("/proc/self/stat")
        if (!stat.isFile) return 0L
        val content = stat.readText()
        val closing = content.lastIndexOf(')')
        if (closing < 0) return 0L
        val fields = content.substring(closing + 2).split(' ')
        val utime = fields.getOrNull(11)?.toLongOrNull() ?: 0L
        val stime = fields.getOrNull(12)?.toLongOrNull() ?: 0L
        return utime + stime
    }

    private fun clockTicksPerSecond(): Double = 100.0

    @Suppress("DEPRECATION")
    private fun readThermalStatus(): Int {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return -1
        return power.currentThermalStatus
    }

    fun thermalLabel(status: Int): String = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "UNKNOWN($status)"
    }
}
