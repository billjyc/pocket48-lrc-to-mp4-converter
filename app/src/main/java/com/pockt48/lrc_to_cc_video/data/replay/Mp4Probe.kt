package com.pockt48.lrc_to_cc_video.data.replay

import android.media.MediaExtractor
import android.media.MediaFormat
import com.pockt48.lrc_to_cc_video.domain.model.RemuxException
import com.pockt48.lrc_to_cc_video.domain.model.RemuxTrack
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * 用系统 [MediaExtractor] 检查 remux 输入与输出，不依赖 FFmpeg。
 *
 * 输入侧只读容器级信息（轨道 MIME、时长），不做全量 sample 扫描，避免给 remux 增加
 * 一整遍额外 IO；输出侧做一次完整扫描，作为「未通过校验不得发布」的独立证据。
 * 输出侧与 FFmpeg 自己上报的帧数交叉比对，两套实现互相印证，而不是自己证明自己。
 */
internal class Mp4Probe @Inject constructor() {

    /** 输入或输出容器的轨道摘要。 */
    data class Description(
        val videoMime: String,
        val audioMime: String?,
        val durationUs: Long,
        val trackCount: Int,
    )

    /** 只读容器级信息，不扫描 sample。 */
    fun describe(file: File): Description {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var videoMime: String? = null
            var audioMime: String? = null
            var durationUs = 0L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val trackDuration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else {
                    0L
                }
                when {
                    mime.startsWith("video/") && videoMime == null -> {
                        videoMime = mime
                        durationUs = maxOf(durationUs, trackDuration)
                    }

                    mime.startsWith("audio/") && audioMime == null -> audioMime = mime
                }
            }
            Description(
                videoMime = videoMime ?: throw RemuxException("remux 源缺少视频轨：${file.name}"),
                audioMime = audioMime,
                durationUs = durationUs,
                trackCount = extractor.trackCount,
            )
        } catch (error: RemuxException) {
            throw error
        } catch (error: Exception) {
            throw RemuxException("无法读取 remux 源容器：${file.name}", error)
        } finally {
            extractor.release()
        }
    }

    /**
     * 扫描输出文件全部 sample，校验轨道、帧数与时间戳。
     *
     * @param expectedVideoSamples FFmpeg 自报的视频帧数；≤0 表示无自报数据，跳过该项比对。
     * @param expectedDurationUs FFmpeg 自报的输出媒体时长；≤0 表示跳过时长比对。
     */
    suspend fun verify(
        output: File,
        source: Description,
        expectedVideoSamples: Int,
        expectedDurationUs: Long,
    ): List<RemuxTrack> = withContext(Dispatchers.IO) {
        if (!output.isFile || output.length() <= 0L) {
            throw RemuxException("remux 输出不存在或为空：${output.name}")
        }
        val extractor = MediaExtractor()
        try {
            val opened = runCatching { extractor.setDataSource(output.absolutePath) }
                .getOrElse { throw RemuxException("remux 输出无法被 MediaExtractor 打开", it) }
            val tracks = mutableListOf<RemuxTrack>()
            val videoTrackIndexes = mutableListOf<Int>()
            val audioTrackIndexes = mutableListOf<Int>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") -> videoTrackIndexes.add(index)
                    mime.startsWith("audio/") -> audioTrackIndexes.add(index)
                }
            }
            if (videoTrackIndexes.size != 1) {
                throw RemuxException("remux 输出视频轨数量异常：${videoTrackIndexes.size}")
            }
            val expectedAudioTracks = if (source.audioMime != null) 1 else 0
            if (audioTrackIndexes.size != expectedAudioTracks) {
                throw RemuxException(
                    "remux 输出音频轨数量异常：期望 $expectedAudioTracks，实际 ${audioTrackIndexes.size}",
                )
            }
            for (index in videoTrackIndexes + audioTrackIndexes) {
                coroutineContext.ensureActive()
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val counted = countSamples(extractor, index, mime)
                tracks.add(counted)
            }
            val video = tracks.first { it.mime.startsWith("video/") }
            if (video.mime != source.videoMime) {
                throw RemuxException("remux 输出视频编码变化：${source.videoMime} → ${video.mime}")
            }
            if (source.audioMime != null) {
                val audio = tracks.first { it.mime.startsWith("audio/") }
                if (audio.mime != source.audioMime) {
                    throw RemuxException("remux 输出音频编码变化：${source.audioMime} → ${audio.mime}")
                }
            }
            if (video.sampleCount <= 0) {
                throw RemuxException("remux 输出视频 sample 为空")
            }
            if (expectedVideoSamples > 0) {
                val tolerance = maxOf(2, expectedVideoSamples / 1000)
                val delta = abs(video.sampleCount - expectedVideoSamples)
                if (delta > tolerance) {
                    throw RemuxException(
                        "remux 输出视频帧数与引擎自报不一致：${video.sampleCount} vs $expectedVideoSamples",
                    )
                }
            }
            if (expectedDurationUs > 0L) {
                val deltaUs = abs(video.durationUs - expectedDurationUs)
                if (deltaUs > DURATION_TOLERANCE_US) {
                    throw RemuxException(
                        "remux 输出时长异常：${video.durationUs / 1000}ms vs ${expectedDurationUs / 1000}ms",
                    )
                }
            }
            tracks
        } finally {
            extractor.release()
        }
    }

    private suspend fun countSamples(extractor: MediaExtractor, index: Int, mime: String): RemuxTrack {
        extractor.selectTrack(index)
        val buffer = ByteBuffer.allocateDirect(SAMPLE_BUFFER_BYTES)
        var count = 0
        var firstPtsUs = -1L
        var lastPtsUs = -1L
        try {
            while (true) {
                coroutineContext.ensureActive()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val ptsUs = extractor.getSampleTime()
                if (ptsUs >= 0) {
                    if (firstPtsUs < 0) firstPtsUs = ptsUs
                    lastPtsUs = ptsUs
                    if (size > 0) count++
                }
                extractor.advance()
            }
            if (count > 0 && firstPtsUs > START_TOLERANCE_US) {
                throw RemuxException("remux 输出未从零开始：$mime 首帧 ${firstPtsUs / 1000}ms")
            }
            return RemuxTrack(
                mime = mime,
                sampleCount = count,
                durationUs = if (lastPtsUs > 0) lastPtsUs - firstPtsUs.coerceAtLeast(0) else 0L,
            )
        } finally {
            extractor.unselectTrack(index)
        }
    }

    private companion object {
        const val SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024

        /** 输出时长与引擎自报时长的最大偏差。源时间轴内容空洞会让两者略有差异。 */
        const val DURATION_TOLERANCE_US = 3_000_000L

        /** 输出首帧允许的最大起点偏移；超过视为没有归零。 */
        const val START_TOLERANCE_US = 200_000L
    }
}
