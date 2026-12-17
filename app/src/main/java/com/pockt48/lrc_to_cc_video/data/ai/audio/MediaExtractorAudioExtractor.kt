package com.pockt48.lrc_to_cc_video.data.ai.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiExtractedAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.microsecondsToMilliseconds
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Android 生产音轨提取：MediaExtractor 选择音轨逐 sample 读取压缩 AAC，MediaMuxer 无重编码封装 M4A。
 * 与现有导出/下载引擎完全隔离；全程只读取源视频，不修改原素材。
 */
internal class MediaExtractorAudioExtractor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Named("ai") private val ioDispatcher: CoroutineDispatcher,
) : AiAudioExtractor {
    private val core = AacAudioTrackExtractorCore(
        openSession = { asset -> AndroidAudioTrackSession(context, asset) },
        openSink = { file -> MediaMuxerAudioTrackSink(file) },
        availableSpaceBytes = { directory -> directory.usableSpace },
    )

    override suspend fun extract(
        asset: VideoAsset,
        targetFile: File,
        onProgress: (AiAudioExtractionProgress) -> Unit,
    ): AiExtractedAudio = withContext(ioDispatcher) {
        if (!asset.available) {
            throw AiAudioExtractionException(
                AiAudioExtractionErrorCode.SourceUnavailable,
                "原片不可用，请重新关联素材",
            )
        }
        val extracted = try {
            core.extract(asset, targetFile, onProgress)
        } catch (error: AiAudioExtractionException) {
            throw error
        }
        try {
            verifyExtractedOutput(targetFile, extracted)
        } catch (error: AiAudioExtractionException) {
            targetFile.delete()
            throw error
        }
    }

    /** 重新读取输出容器，确保只有一条与提取结果一致的 AAC 音轨，并使用实际输出时长。 */
    private fun verifyExtractedOutput(file: File, extracted: AiExtractedAudio): AiExtractedAudio {
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(file.absolutePath)
            } catch (error: Exception) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.IoFailure,
                    "生成的 M4A 文件无法读取",
                    error,
                )
            }
            var audioTracks = 0
            var videoTracks = 0
            var audioFormat: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("audio/") -> {
                        audioTracks++
                        if (audioFormat == null) audioFormat = format
                    }
                    mime.startsWith("video/") -> videoTracks++
                }
            }
            val format = audioFormat
            if (audioTracks != 1 || videoTracks != 0 || format == null) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.IoFailure,
                    "生成的 M4A 轨道异常",
                )
            }
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime != AI_AAC_MIME) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.UnsupportedAudioCodec,
                    "输出音轨编码异常：$mime",
                )
            }
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                -1
            }
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                -1
            }
            if (sampleRate != extracted.sampleRateHz || channels != extracted.channelCount) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.IoFailure,
                    "输出音频规格与提取结果不一致",
                )
            }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrNull()
            } else {
                null
            }
            val durationMs = durationUs?.takeIf { it > 0 }?.let { microsecondsToMilliseconds(it) }
                ?: extracted.durationMs
            return extracted.copy(durationMs = maxOf(1L, durationMs))
        } finally {
            runCatching { extractor.release() }
        }
    }
}

private class AndroidAudioTrackSession(
    private val context: Context,
    asset: VideoAsset,
) : AiAudioTrackSession {
    private var extractor: MediaExtractor? = null
    private var trackIndex: Int = -1
    private val sampleBuffer = ByteBuffer.allocateDirect(SAMPLE_BUFFER_SIZE)
    private var formatValue: AiAudioTrackFormat? = null
    private var sourceStartValue: Long = 0L

    override val audioFormat: AiAudioTrackFormat?
        get() = formatValue

    override val sourceStartUs: Long
        get() = sourceStartValue

    init {
        open(asset)
    }

    private fun open(asset: VideoAsset) {
        var probe: MediaExtractor? = null
        var audio: MediaExtractor? = null
        try {
            val access = asset.access
            if (access is VideoAssetAccess.Unavailable) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.SourceUnavailable,
                    "原片不可用，请重新关联素材",
                )
            }
            probe = MediaExtractor().also { it.setSource(context, access) }
            var videoIndex = -1
            var firstAudioIndex = -1
            var aacIndex = -1
            for (index in 0 until probe.trackCount) {
                val format = probe.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") && videoIndex < 0 -> videoIndex = index
                    mime.startsWith("audio/") -> {
                        if (firstAudioIndex < 0) firstAudioIndex = index
                        if (mime == AI_AAC_MIME && aacIndex < 0) aacIndex = index
                    }
                }
            }
            val selected = if (aacIndex >= 0) aacIndex else firstAudioIndex
            if (selected < 0) {
                formatValue = null
                sourceStartValue = 0L
                return
            }
            formatValue = readFormat(probe.getTrackFormat(selected))
            sourceStartValue = if (videoIndex >= 0) readFirstSampleTimeUs(probe, videoIndex) else 0L
            probe.release()
            probe = null

            audio = MediaExtractor().also { it.setSource(context, access) }
            audio.selectTrack(selected)
            audio.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            trackIndex = selected
            extractor = audio
            audio = null
        } catch (error: AiAudioExtractionException) {
            throw error
        } catch (error: Exception) {
            throw AiAudioExtractionException(
                AiAudioExtractionErrorCode.CorruptSource,
                "无法读取原片音轨，文件可能已损坏",
                error,
            )
        } finally {
            runCatching { probe?.release() }
            runCatching { audio?.release() }
        }
    }

    override fun readNextSample(): AiAudioSampleChunk? {
        val mediaExtractor = extractor ?: return null
        if (trackIndex < 0) return null
        while (true) {
            sampleBuffer.clear()
            val size = try {
                mediaExtractor.readSampleData(sampleBuffer, 0)
            } catch (error: Exception) {
                throw IOException("读取音频 sample 失败", error)
            }
            if (size < 0) return null
            val timeUs = mediaExtractor.sampleTime
            try {
                mediaExtractor.advance()
            } catch (error: Exception) {
                throw IOException("推进音频 sample 失败", error)
            }
            if (size == 0) continue
            val data = ByteArray(size)
            sampleBuffer.position(0)
            sampleBuffer.limit(size)
            sampleBuffer.get(data)
            // MediaExtractor 在 MP4/AAC 中通过 csd-0/csd-1 暴露编解码配置，不返回 codec-config sample。
            return AiAudioSampleChunk(
                timeUs = timeUs,
                data = data,
                isCodecConfig = false,
            )
        }
    }

    override fun close() {
        extractor?.let { runCatching { it.release() } }
        extractor = null
        trackIndex = -1
    }

    private fun readFormat(format: MediaFormat): AiAudioTrackFormat {
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            0
        }
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else {
            0
        }
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrNull()
        } else {
            null
        }
        val bitRate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
            runCatching { format.getInteger(MediaFormat.KEY_BIT_RATE) }.getOrNull()
        } else {
            null
        }
        val aacProfile = if (format.containsKey(MediaFormat.KEY_AAC_PROFILE)) {
            runCatching { format.getInteger(MediaFormat.KEY_AAC_PROFILE) }.getOrNull()
        } else {
            null
        }
        return AiAudioTrackFormat(
            mime = mime,
            sampleRateHz = sampleRate,
            channelCount = channels,
            durationUs = durationUs,
            bitRate = bitRate,
            aacProfile = aacProfile,
            csd0 = format.getByteBuffer("csd-0")?.copyBytes(),
            csd1 = format.getByteBuffer("csd-1")?.copyBytes(),
        )
    }

    private fun readFirstSampleTimeUs(mediaExtractor: MediaExtractor, index: Int): Long {
        return try {
            mediaExtractor.selectTrack(index)
            val probeBuffer = ByteBuffer.allocateDirect(64 * 1024)
            val size = mediaExtractor.readSampleData(probeBuffer, 0)
            if (size < 0) 0L else mediaExtractor.sampleTime.coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        }
    }

    private fun MediaExtractor.setSource(context: Context, access: VideoAssetAccess) {
        when (access) {
            is VideoAssetAccess.Uri -> setDataSource(context, Uri.parse(access.uri), null)
            is VideoAssetAccess.File -> setDataSource(access.path)
            VideoAssetAccess.Unavailable ->
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.SourceUnavailable,
                    "原片不可用，请重新关联素材",
                )
        }
    }

    private fun ByteBuffer.copyBytes(): ByteArray {
        val duplicate = duplicate()
        val bytes = ByteArray(duplicate.remaining())
        duplicate.get(bytes)
        return bytes
    }

    private companion object {
        const val SAMPLE_BUFFER_SIZE = 256 * 1024
    }
}

private class MediaMuxerAudioTrackSink(file: File) : AiAudioTrackSink {
    private val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var trackIndex = -1
    private var started = false
    private var finished = false
    private var released = false

    override fun addAudioTrack(format: AiAudioTrackFormat): Int {
        val mediaFormat = MediaFormat.createAudioFormat(format.mime, format.sampleRateHz, format.channelCount)
        format.bitRate?.takeIf { it > 0 }?.let { mediaFormat.setInteger(MediaFormat.KEY_BIT_RATE, it) }
        format.aacProfile?.let { mediaFormat.setInteger(MediaFormat.KEY_AAC_PROFILE, it) }
        format.csd0?.let { mediaFormat.setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
        format.csd1?.let { mediaFormat.setByteBuffer("csd-1", ByteBuffer.wrap(it)) }
        trackIndex = muxer.addTrack(mediaFormat)
        return trackIndex
    }

    override fun start() {
        muxer.start()
        started = true
    }

    override fun writeSample(trackIndex: Int, timeUs: Long, data: ByteArray) {
        val info = MediaCodec.BufferInfo().apply { set(0, data.size, timeUs, 0) }
        muxer.writeSampleData(trackIndex, ByteBuffer.wrap(data), info)
    }

    override fun finish() {
        if (finished) return
        try {
            if (started) {
                muxer.stop()
                started = false
            }
            finished = true
        } finally {
            release()
        }
    }

    override fun close() {
        release()
    }

    private fun release() {
        if (released) return
        released = true
        runCatching { muxer.release() }
    }
}
