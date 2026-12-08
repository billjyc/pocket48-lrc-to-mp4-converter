package com.pockt48.lrc_to_cc_video.data.export

import java.util.concurrent.atomic.AtomicLong

/** Tracks encoder output without retaining frames or encoded buffers. */
internal class EncoderProgress(
    private val totalFrames: Long,
    private val clockNs: () -> Long = System::nanoTime,
) {
    private val lastSampleNs = AtomicLong(clockNs())
    private val samples = AtomicLong()
    @Volatile private var failure: Throwable? = null

    val writtenFrames: Long get() = samples.get()

    fun sampleWritten(): Int {
        lastSampleNs.set(clockNs())
        val written = samples.incrementAndGet()
        check(written <= totalFrames) { "编码器输出了多余的视频样本" }
        return (written * 99 / totalFrames).toInt()
    }

    fun failed(error: Throwable) {
        failure = error
    }

    fun checkHealthy() {
        failure?.let { throw it }
        check(clockNs() - lastSampleNs.get() < STALL_TIMEOUT_NS) { "编码器长时间未输出视频帧" }
    }

    fun hasInputCapacity(nextFrame: Long): Boolean = nextFrame - writtenFrames < MAX_IN_FLIGHT

    private companion object {
        const val STALL_TIMEOUT_NS = 15_000_000_000L
        const val MAX_IN_FLIGHT = 32
    }
}
