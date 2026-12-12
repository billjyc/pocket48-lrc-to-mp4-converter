package com.pockt48.lrc_to_cc_video.data.replay

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.RemuxTrack
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * 回放下载后的本地无重编码 remux：用系统 [MediaExtractor] 逐 sample 读取压缩比特流，
 * 再经 [MediaMuxer] 封装为标准可 seek 的 MP4。
 *
 * 与 [com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter]（MediaCodec 重编码）职责不同：
 * 本类只搬运编码后的 sample，不解码、不重编码、不触碰视频帧内容。
 *
 * **本实现不参与生产**：Phase 10.2 生产 remux 是
 * [com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer]，且**不自动兜底**到本类。
 * 保留本类只用于三路线对比与回归实验（真机实测 joined.ts 423s 会卡死）。
 *
 * 设计约束：
 * - 全部在 [Dispatchers.IO] 执行，不在主线程调用 MediaExtractor/MediaMuxer。
 * - 使用固定大小的有界 [ByteBuffer] 逐 sample 搬运，不把整文件或全部 sample 载入内存。
 * - 音视频使用**同一个全局起始偏移**（所有轨道 sample 的最小 PTS），不独立归零各轨，
 *   从而保持原始音画同步关系。
 * - 不强制修正非单调 PTS：仅记录证据（B 帧重排或真实回退），保留原始时间轴。
 * - 前向 PTS 跳变（真实回放的内容空洞）原样保留，不压实时间轴。
 * - 协作式取消：每读一个 sample 前检查 [ensureActive]；不把协程超时当作可强制打断 Native 调用。
 */
internal class NativeMp4Remuxer : ReplayRemuxer {

    override val engineName: String = "media-extractor-muxer"

    /**
     * 把 [source]（本地拼接的 MPEG-TS 或普通 MP4）无重编码封装为 [target] 标准 MP4。
     *
     * 输出先写入 `.partial` 临时文件，只有 muxer 正常 stop 且输出校验通过后才原子改名为
     * [target]。任何失败或取消都会删除临时文件，不产生半成品。
     */
    override suspend fun remux(
        source: File,
        target: File,
        onProgress: (RemuxProgress) -> Unit,
    ): RemuxResult = withContext(Dispatchers.IO) {
        if (!source.isFile || source.length() <= 0) {
            throw IOException("remux 源文件不存在或为空：${source.name}")
        }
        val parent = checkNotNull(target.absoluteFile.parentFile) { "remux 输出目录无效" }
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("无法创建 remux 输出目录：${parent.path}")
        }
        val partial = File(parent, "${target.name}.partial")
        val startedAt = System.nanoTime()

        onProgress(RemuxProgress.Probing)
        val probe = probe(source)
        Log.i(
            TAG,
            "remux 探测完成：${probe.tracks.joinToString { "${it.mime}=${it.sampleCount}" }} " +
                "minPts=${probe.minPtsUs}us duration=${probe.durationUs / 1_000}ms",
        )

        try {
            onProgress(RemuxProgress.Remuxing(0L, probe.durationUs))
            mux(source, partial, probe, onProgress)

            onProgress(RemuxProgress.Verifying)
            verify(partial, probe)

            if (target.exists() && !target.delete()) {
                throw IOException("无法覆盖旧的 remux 产物：${target.name}")
            }
            if (!partial.renameTo(target)) {
                throw IOException("无法发布 remux 产物：${target.name}")
            }
            Log.i(
                TAG,
                "remux 完成：${target.name} ${target.length()} 字节，" +
                    "耗时 ${(System.nanoTime() - startedAt) / 1_000_000}ms",
            )
            Log.i(
                TAG,
                "remux 诊断：非单调 sample=${probe.nonMonotonic}，" +
                    "前向空洞=${probe.forwardGapsUs.joinToString { gap -> "${gap / 1000}ms" }}",
            )
            return@withContext RemuxResult(
                output = target,
                durationUs = probe.durationUs,
                outputBytes = target.length(),
                elapsedMs = (System.nanoTime() - startedAt) / 1_000_000,
                tracks = probe.tracks.map { RemuxTrack(it.mime, it.sampleCount, it.lastPtsUs - probe.minPtsUs) },
            )
        } catch (error: Throwable) {
            Log.e(TAG, "remux 失败：${error::class.java.simpleName}: ${error.message}")
            partial.delete()
            throw error
        }
    }

    /** 第一遍：识别轨道、校验编码、统计 sample 数与时间戳边界，确定全局起始偏移。 */
    private suspend fun probe(source: File): ProbeResult {
        val formats = readTrackFormats(source)
        var videoSeen = false
        val tracks = mutableListOf<TrackProbe>()
        var minPtsUs = Long.MAX_VALUE
        var maxLastPtsUs = Long.MIN_VALUE
        var nonMonotonic = 0
        val forwardGapsUs = mutableListOf<Long>()

        for ((index, format) in formats) {
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            val kind = when {
                mime.startsWith("video/") -> "video"
                mime.startsWith("audio/") -> "audio"
                else -> null
            } ?: continue
            if (!isSupported(mime)) {
                throw IOException("暂不支持该编码格式：$mime")
            }
            val track = probeTrack(source, index, mime, format)
            tracks.add(track)
            if (kind == "video") videoSeen = true
            minPtsUs = minOf(minPtsUs, track.minPtsUs)
            maxLastPtsUs = maxOf(maxLastPtsUs, track.lastPtsUs)
            nonMonotonic += track.nonMonotonic
            forwardGapsUs.addAll(track.forwardGapsUs)
        }

        if (!videoSeen) throw IOException("remux 源缺少视频轨")
        if (minPtsUs == Long.MAX_VALUE || maxLastPtsUs == Long.MIN_VALUE) {
            throw IOException("remux 源无法读取任何有效 sample")
        }
        return ProbeResult(tracks, minPtsUs, maxLastPtsUs - minPtsUs, nonMonotonic, forwardGapsUs)
    }

    /** 第二遍：逐 sample 搬运到 muxer，PTS 减去全局偏移，保持音视频相对同步。 */
    private suspend fun mux(
        source: File,
        partial: File,
        probe: ProbeResult,
        onProgress: (RemuxProgress) -> Unit,
    ) {
        val muxer = MediaMuxer(partial.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var lastWrittenSample = "无"
        try {
            val trackMap = probe.tracks.map { track -> muxer.addTrack(track.format) to track }
            muxer.start()

            val totalDurationUs = probe.durationUs
            var processedBytes = 0L
            var lastReportedBytes = 0L
            var lastReportedDurationUs = 0L
            val buffer = ByteBuffer.allocateDirect(BUFFER_BYTES)

            for ((muxIndex, track) in trackMap) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(source.path)
                    extractor.selectTrack(track.sourceIndex)
                    var count = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        val ptsUs = extractor.getSampleTime()
                        if (ptsUs < 0) break
                        if (size > 0) {
                            val sampleFlags = extractor.getSampleFlags()
                            val bufferFlags = if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                            val info = MediaCodec.BufferInfo()
                            buffer.limit(size)
                            info.set(0, size, ptsUs - probe.minPtsUs, bufferFlags)
                            muxer.writeSampleData(muxIndex, buffer, info)
                            count++
                            lastWrittenSample = "${track.mime}#$count pts=${ptsUs - probe.minPtsUs}us"
                            processedBytes += size
                            if (processedBytes - lastReportedBytes >= PROGRESS_INTERVAL_BYTES) {
                                lastReportedBytes = processedBytes
                                val processedDurationUs = (ptsUs - probe.minPtsUs).coerceAtLeast(0)
                                if (processedDurationUs > lastReportedDurationUs) {
                                    lastReportedDurationUs = processedDurationUs
                                    onProgress(
                                        RemuxProgress.Remuxing(
                                            processedDurationUs = processedDurationUs,
                                            totalDurationUs = totalDurationUs,
                                        ),
                                    )
                                }
                            }
                        }
                        extractor.advance()
                    }
                } finally {
                    extractor.release()
                }
            }
            muxer.stop()
        } catch (error: Throwable) {
            Log.e(TAG, "remux mux 阶段失败（最后成功写入：$lastWrittenSample）：${error::class.java.simpleName}")
            throw error
        } finally {
            runCatching { muxer.release() }
        }
    }

    /** 第三遍：重新打开输出，校验轨道 MIME 与 sample 数，确保无增删帧。 */
    private fun verify(target: File, probe: ProbeResult) {
        val outputMimes = readTrackFormats(target)
            .map { it.second.getString(MediaFormat.KEY_MIME).orEmpty() }
            .filter { it.startsWith("video/") || it.startsWith("audio/") }
        val expectedMimes = probe.tracks.map { it.mime }
        if (outputMimes != expectedMimes) {
            throw IOException("remux 输出轨道不一致：期望 $expectedMimes，实际 $outputMimes")
        }
        for ((index, track) in probe.tracks.withIndex()) {
            val count = countSamples(target, index)
            if (count != track.sampleCount) {
                throw IOException("remux 轨道 ${track.mime} 样本数不一致：期望 ${track.sampleCount}，实际 $count")
            }
        }
    }

    private fun readTrackFormats(file: File): List<Pair<Int, MediaFormat>> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            (0 until extractor.trackCount).map { index -> index to extractor.getTrackFormat(index) }
        } finally {
            extractor.release()
        }
    }

    private suspend fun probeTrack(
        source: File,
        sourceIndex: Int,
        mime: String,
        format: MediaFormat,
    ): TrackProbe {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.path)
            extractor.selectTrack(sourceIndex)
            var firstPtsUs = -1L
            var lastPtsUs = -1L
            var minPtsUs = Long.MAX_VALUE
            var sampleCount = 0
            var nonMonotonic = 0
            val forwardGapsUs = mutableListOf<Long>()
            val buffer = ByteBuffer.allocateDirect(BUFFER_BYTES)
            while (true) {
                coroutineContext.ensureActive()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val ptsUs = extractor.getSampleTime()
                if (ptsUs < 0) break
                if (size > 0) {
                    if (firstPtsUs < 0) firstPtsUs = ptsUs
                    if (lastPtsUs >= 0 && ptsUs < lastPtsUs) nonMonotonic++
                    if (lastPtsUs >= 0 && ptsUs - lastPtsUs > GAP_THRESHOLD_US) {
                        forwardGapsUs.add(ptsUs - lastPtsUs)
                    }
                    minPtsUs = minOf(minPtsUs, ptsUs)
                    lastPtsUs = ptsUs
                    sampleCount++
                }
                extractor.advance()
            }
            return TrackProbe(sourceIndex, mime, format, firstPtsUs, lastPtsUs, minPtsUs, sampleCount, nonMonotonic, forwardGapsUs)
        } finally {
            extractor.release()
        }
    }

    private fun countSamples(file: File, trackIndex: Int): Int {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            extractor.selectTrack(trackIndex)
            var count = 0
            val buffer = ByteBuffer.allocateDirect(BUFFER_BYTES)
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                if (size > 0) count++
                extractor.advance()
            }
            return count
        } finally {
            extractor.release()
        }
    }

    private fun isSupported(mime: String): Boolean =
        mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_AUDIO_AAC

    private data class TrackProbe(
        val sourceIndex: Int,
        val mime: String,
        val format: MediaFormat,
        val firstPtsUs: Long,
        val lastPtsUs: Long,
        val minPtsUs: Long,
        val sampleCount: Int,
        val nonMonotonic: Int,
        val forwardGapsUs: List<Long>,
    )

    private data class ProbeResult(
        val tracks: List<TrackProbe>,
        val minPtsUs: Long,
        val durationUs: Long,
        val nonMonotonic: Int,
        val forwardGapsUs: List<Long>,
    )

    private companion object {
        const val TAG = "NativeMp4Remuxer"

        /** 有界 sample 缓冲区。回放为 540×960 H.264，单帧远小于 4 MiB。 */
        const val BUFFER_BYTES = 4 * 1024 * 1024

        /** 前向 PTS 跳变超过 1s 记为内容空洞，仅记录不压实。 */
        const val GAP_THRESHOLD_US = 1_000_000L

        /** 进度回调节流：每搬运约 1 MiB 上报一次。 */
        const val PROGRESS_INTERVAL_BYTES = 1024 * 1024
    }
}
