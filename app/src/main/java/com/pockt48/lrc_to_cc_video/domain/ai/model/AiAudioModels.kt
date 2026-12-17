package com.pockt48.lrc_to_cc_video.domain.ai.model

internal enum class AiAudioExtractionErrorCode(val wireCode: String) {
    SourceUnavailable("source_unavailable"),
    NoAudioTrack("no_audio_track"),
    UnsupportedAudioCodec("unsupported_audio_codec"),
    UnsupportedAudioProfile("unsupported_audio_profile"),
    CorruptSource("corrupt_source"),
    InvalidTimeline("invalid_audio_timeline"),
    EmptyAudio("empty_audio"),
    InsufficientStorage("insufficient_storage"),
    SourceChanged("source_changed"),
    IoFailure("local_io"),
}

internal class AiAudioExtractionException(
    val code: AiAudioExtractionErrorCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal data class AiAudioExtractionProgress(
    val processedBytes: Long,
    val totalBytes: Long?,
)

/**
 * 完整 AAC 音轨无重编码封装结果。时间统一为原片绝对毫秒：
 * - [durationMs] 为输出音频轨道时长；
 * - [audioOffsetMs] 为首个有效音频 sample 相对原片可播放起点的偏移。
 */
internal data class AiExtractedAudio(
    val outputPath: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val durationMs: Long,
    val audioOffsetMs: Long,
    val outputBytes: Long,
    val sampleCount: Long,
    val format: String = "m4a",
    val mime: String = "audio/mp4",
    val codec: String = "aac",
)

/** 微秒 → 毫秒，四舍五入远离零，避免负数偏移被截断成错误方向。 */
internal fun microsecondsToMilliseconds(us: Long): Long =
    if (us >= 0) (us + 500) / 1000 else -((-us + 500) / 1000)
