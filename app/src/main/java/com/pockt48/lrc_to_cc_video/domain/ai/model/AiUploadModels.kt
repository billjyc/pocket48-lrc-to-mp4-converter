package com.pockt48.lrc_to_cc_video.domain.ai.model

internal data class AiAudioDeclare(
    val format: String,
    val mime: String,
    val codec: String,
    val sampleRateHz: Int,
    val channels: Int,
    val sizeBytes: Long,
    val durationMs: Long,
    val audioSha256: String,
    val contentMd5: String,
)

internal data class AiUploadGrant(
    val uploadId: String,
    val objectKey: String,
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val sizeBytes: Long,
    val expiresAtMs: Long,
)

internal data class AiVerifiedUpload(
    val uploadId: String,
    val status: String,
    val sizeBytes: Long,
    val checksumScope: String,
    val bindUntilMs: Long?,
)
