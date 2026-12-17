package com.pockt48.lrc_to_cc_video.data.ai.audio

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiExtractedAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.microsecondsToMilliseconds
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

internal const val AI_AAC_MIME = "audio/mp4a-latm"

internal data class AiAudioTrackFormat(
    val mime: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val durationUs: Long? = null,
    val bitRate: Int? = null,
    val aacProfile: Int? = null,
    val csd0: ByteArray? = null,
    val csd1: ByteArray? = null,
)

internal data class AiAudioSampleChunk(
    val timeUs: Long,
    val data: ByteArray,
    val isCodecConfig: Boolean = false,
)

/** 抽取音轨与 sample 的系统能力抽象，便于在 JVM 上确定性验证时间轴与清理逻辑。 */
internal interface AiAudioTrackSession : Closeable {
    /** 选中的音轨；源文件无音轨时为 null。 */
    val audioFormat: AiAudioTrackFormat?

    /** 原片可播放起点（视频轨首个 sample PTS；无视频轨为 0）。 */
    val sourceStartUs: Long

    /** 读取下一个音频 sample；EOF 返回 null。 */
    fun readNextSample(): AiAudioSampleChunk?
}

internal interface AiAudioTrackSink : Closeable {
    fun addAudioTrack(format: AiAudioTrackFormat): Int

    fun start()

    fun writeSample(trackIndex: Int, timeUs: Long, data: ByteArray)

    fun finish()

    override fun close()
}

/**
 * AAC 无损封装核心：不重编码、不删除静音或空洞，只把所有有效 sample 的 PTS 归一到首个
 * 有效 sample 为 0，并计算首个有效 sample 相对原片可播放起点的偏移。
 */
internal class AacAudioTrackExtractorCore(
    private val openSession: (VideoAsset) -> AiAudioTrackSession,
    private val openSink: (File) -> AiAudioTrackSink,
    private val availableSpaceBytes: (File) -> Long,
    private val storageMarginBytes: Long = DEFAULT_STORAGE_MARGIN_BYTES,
) {
    suspend fun extract(
        asset: VideoAsset,
        targetFile: File,
        onProgress: (AiAudioExtractionProgress) -> Unit = {},
    ): AiExtractedAudio {
        val parent = targetFile.absoluteFile.parentFile
            ?: throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "音频输出目录无效")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "无法创建音频临时目录")
        }
        var session: AiAudioTrackSession? = null
        var sink: AiAudioTrackSink? = null
        var completed = false
        try {
            session = try {
                openSession(asset)
            } catch (error: AiAudioExtractionException) {
                throw error
            } catch (error: IOException) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.CorruptSource,
                    "无法读取原片音轨，文件可能已损坏",
                    error,
                )
            }
            val format = session.audioFormat
                ?: throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.NoAudioTrack,
                    "该视频没有音轨，无法进行 AI 分析；普通创作仍可继续",
                )
            if (format.mime != AI_AAC_MIME) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.UnsupportedAudioCodec,
                    "当前仅支持 AAC 音轨无损提取，检测到 ${format.mime.ifBlank { "未知编码" }}",
                )
            }
            if (format.sampleRateHz <= 0 || format.channelCount <= 0) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.UnsupportedAudioProfile,
                    "音轨采样率或声道数无效",
                )
            }
            val estimatedBytes = estimateOutputBytes(format, asset)
            val available = try {
                availableSpaceBytes(parent)
            } catch (error: IOException) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "无法读取可用存储空间", error)
            }
            if (estimatedBytes > 0 && available < estimatedBytes + storageMarginBytes) {
                throw AiAudioExtractionException(
                    AiAudioExtractionErrorCode.InsufficientStorage,
                    "存储空间不足，无法提取音频",
                )
            }
            if (targetFile.exists() && !targetFile.delete()) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "无法清理旧的音频临时文件")
            }
            sink = try {
                openSink(targetFile)
            } catch (error: IOException) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "无法创建 M4A 输出文件", error)
            }
            val trackIndex = sink.addAudioTrack(format)
            sink.start()

            var firstValidPtsUs: Long? = null
            var previousNormalizedUs: Long? = null
            var lastNormalizedUs = 0L
            var sampleCount = 0L
            var writtenBytes = 0L

            while (true) {
                coroutineContext.ensureActive()
                val chunk = try {
                    session.readNextSample()
                } catch (error: AiAudioExtractionException) {
                    throw error
                } catch (error: IOException) {
                    throw AiAudioExtractionException(
                        AiAudioExtractionErrorCode.CorruptSource,
                        "读取音频轨失败，文件可能已损坏",
                        error,
                    )
                } ?: break
                if (chunk.isCodecConfig || chunk.data.isEmpty()) continue
                val basePtsUs = firstValidPtsUs ?: chunk.timeUs
                if (firstValidPtsUs == null) firstValidPtsUs = chunk.timeUs
                val normalizedUs = chunk.timeUs - basePtsUs
                if (normalizedUs < 0 || (previousNormalizedUs != null && normalizedUs < previousNormalizedUs)) {
                    throw AiAudioExtractionException(
                        AiAudioExtractionErrorCode.InvalidTimeline,
                        "音频时间戳回退或无效，无法无损封装",
                    )
                }
                try {
                    sink.writeSample(trackIndex, normalizedUs, chunk.data)
                } catch (error: IOException) {
                    throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "写入音频 sample 失败", error)
                }
                previousNormalizedUs = normalizedUs
                lastNormalizedUs = normalizedUs
                sampleCount++
                writtenBytes += chunk.data.size
                onProgress(
                    AiAudioExtractionProgress(
                        processedBytes = writtenBytes,
                        totalBytes = estimatedBytes.takeIf { it > 0 },
                    ),
                )
            }
            val firstPts = firstValidPtsUs
            if (sampleCount <= 0 || firstPts == null) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.EmptyAudio, "音轨没有可用的音频数据")
            }
            try {
                sink.finish()
            } catch (error: IOException) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "封装 M4A 文件失败", error)
            }
            val outputBytes = targetFile.length()
            if (!targetFile.isFile || outputBytes <= 0) {
                throw AiAudioExtractionException(AiAudioExtractionErrorCode.IoFailure, "M4A 输出文件为空")
            }
            val durationUs = format.durationUs?.takeIf { it > 0 } ?: estimateDurationUs(format, lastNormalizedUs)
            val durationMs = maxOf(1L, microsecondsToMilliseconds(durationUs))
            val offsetMs = microsecondsToMilliseconds(firstPts - session.sourceStartUs)
            completed = true
            return AiExtractedAudio(
                outputPath = targetFile.absolutePath,
                sampleRateHz = format.sampleRateHz,
                channelCount = format.channelCount,
                durationMs = durationMs,
                audioOffsetMs = offsetMs,
                outputBytes = outputBytes,
                sampleCount = sampleCount,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: AiAudioExtractionException) {
            throw error
        } catch (error: IOException) {
            throw AiAudioExtractionException(
                AiAudioExtractionErrorCode.IoFailure,
                error.message ?: "音频处理失败",
                error,
            )
        } finally {
            runCatching { sink?.close() }
            runCatching { session?.close() }
            if (!completed) {
                runCatching { targetFile.delete() }
            }
        }
    }

    private fun estimateOutputBytes(format: AiAudioTrackFormat, asset: VideoAsset): Long {
        val durationUs = format.durationUs?.takeIf { it > 0 } ?: asset.metadata.durationUs.takeIf { it > 0 }
        val bitRate = format.bitRate?.takeIf { it > 0 }
        if (durationUs != null && bitRate != null) {
            val bytes = ((durationUs.toDouble() / 1_000_000.0) * (bitRate.toDouble() / 8.0)).toLong() + 1
            return maxOf(0L, bytes)
        }
        return asset.metadata.sizeBytes.coerceAtLeast(0)
    }

    private fun estimateDurationUs(format: AiAudioTrackFormat, lastNormalizedUs: Long): Long {
        val sampleRate = format.sampleRateHz.coerceAtLeast(1)
        val frameUs = (AAC_FRAME_SAMPLES * 1_000_000L) / sampleRate
        return lastNormalizedUs + frameUs
    }

    private companion object {
        const val AAC_FRAME_SAMPLES = 1024L
        const val DEFAULT_STORAGE_MARGIN_BYTES = 8L * 1024 * 1024
    }
}
