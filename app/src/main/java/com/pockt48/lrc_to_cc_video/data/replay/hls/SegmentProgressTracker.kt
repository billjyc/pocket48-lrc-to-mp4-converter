package com.pockt48.lrc_to_cc_video.data.replay.hls

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * 分片下载的字节计数与总量估算。
 *
 * HLS 的 media playlist 不含 `BANDWIDTH`（实测口袋48为单码率、无带宽字段），因此总量在首片
 * 完成前未知；未知时 [Snapshot.totalBytes] 为 null，UI 显示不确定进度，**不伪造百分比**。
 * 分片开始返回后按「已下载字节 ÷ 已下载分片时长 × 总时长」估算总量，并明确标注为估算值。
 *
 * 全部方法无锁（原子量），可被多个下载协程并发调用；[snapshot] 允许读到瞬时不一致的中间值，
 * 只用于展示进度，不参与正确性判断。
 */
internal class SegmentProgressTracker(private val totalDurationMs: Long) {
    private val downloadedBytes = AtomicLong(0L)
    private val downloadedDurationMs = AtomicLong(0L)
    private val completedSegments = AtomicInteger(0)

    val totalDuration: Long = totalDurationMs.coerceAtLeast(1L)

    fun addBytes(count: Long) {
        if (count > 0L) downloadedBytes.addAndGet(count)
    }

    fun segmentCompleted(durationMs: Long) {
        downloadedDurationMs.addAndGet(durationMs.coerceAtLeast(0L))
        completedSegments.incrementAndGet()
    }

    /** 断点续传时用已存在的分片回填计数，进度不会从 0 重新开始。 */
    fun seed(bytes: Long, durationMs: Long, segments: Int) {
        downloadedBytes.set(bytes.coerceAtLeast(0L))
        downloadedDurationMs.set(durationMs.coerceAtLeast(0L))
        completedSegments.set(segments.coerceAtLeast(0))
    }

    fun snapshot(): Snapshot {
        val bytes = downloadedBytes.get()
        val doneMs = downloadedDurationMs.get()
        val estimate = if (doneMs > 0L && bytes > 0L) {
            // round 而非截断：双精度比例回乘后常见的 61999999.999 会被截成明显偏小的值。
            Math.round(bytes.toDouble() / doneMs * totalDuration).coerceAtLeast(bytes)
        } else {
            null
        }
        return Snapshot(bytes, estimate, completedSegments.get())
    }

    data class Snapshot(
        val downloadedBytes: Long,
        /** 估算的总字节数；未知为 null。 */
        val totalBytes: Long?,
        val completedSegments: Int,
    )
}
