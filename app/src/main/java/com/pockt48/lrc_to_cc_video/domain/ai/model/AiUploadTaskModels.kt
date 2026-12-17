package com.pockt48.lrc_to_cc_video.domain.ai.model

internal enum class AiAudioUploadStage(val wireValue: String) {
    Extracting("extracting"),
    Hashing("hashing"),
    Declaring("declaring"),
    Uploading("uploading"),
    Verifying("verifying"),
    CreatingJob("creating_job"),
    ;

    companion object {
        fun fromWire(value: String): AiAudioUploadStage? = entries.firstOrNull { it.wireValue == value }
    }
}

internal data class AiAudioUploadRequest(
    val assetId: String,
    val danmaku: AiDanmaku = AiDanmaku.None,
    val options: AiCreateOptions = AiCreateOptions(language = "zh", highlights = true),
)

internal enum class AiUploadTaskPhase(val wireValue: String) {
    Extracting("extracting"),
    Extracted("extracted"),
    Declaring("declaring"),
    Uploading("uploading"),
    Verified("verified"),
    CreatingJob("creating_job"),
    Interrupted("interrupted"),
    Completed("completed"),
    Failed("failed"),
    Cancelled("cancelled"),
    ;

    companion object {
        fun fromWire(value: String): AiUploadTaskPhase? = entries.firstOrNull { it.wireValue == value }
    }
}

internal data class AiUploadTaskAudio(
    val declare: AiAudioDeclare,
    val audioOffsetMs: Long,
)

/** 持久化任务身份：恢复所需的最小信息，不包含 OSS 签名 URL、Headers 或访问令牌。 */
internal data class AiUploadTaskRecord(
    val taskId: String,
    val assetId: String,
    val sourceId: String,
    val sourceFingerprint: String,
    val sourceDurationMs: Long,
    val sourceUri: String?,
    val request: AiAudioUploadRequest,
    val phase: AiUploadTaskPhase,
    val audio: AiUploadTaskAudio? = null,
    val uploadId: String? = null,
    val declareAttempt: Int = 1,
    val uploadAttempted: Boolean = false,
    val verified: Boolean = false,
    val bindUntilMs: Long? = null,
    val jobId: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val errorRetryable: Boolean = false,
    val errorRequestId: String? = null,
    val updatedAtMs: Long = 0L,
)

internal data class AiUploadTaskError(
    val code: String,
    val message: String,
    val retryable: Boolean,
    val requestId: String? = null,
)

internal sealed interface AiUploadTaskState {
    val taskId: String

    data class Working(
        override val taskId: String,
        val stage: AiAudioUploadStage,
        val processedBytes: Long = 0L,
        val totalBytes: Long? = null,
        val cancelling: Boolean = false,
    ) : AiUploadTaskState

    data class Completed(
        override val taskId: String,
        val jobId: String,
    ) : AiUploadTaskState

    data class Failed(
        override val taskId: String,
        val error: AiUploadTaskError,
        val retryable: Boolean,
        val stage: AiAudioUploadStage?,
    ) : AiUploadTaskState

    data class Cancelled(override val taskId: String) : AiUploadTaskState

    data class Interrupted(
        override val taskId: String,
        val stage: AiAudioUploadStage,
        val recoverable: Boolean,
    ) : AiUploadTaskState
}

internal sealed interface AiUploadTaskStart {
    data class Started(
        val taskId: String,
        val state: AiUploadTaskState,
    ) : AiUploadTaskStart

    data class Rejected(val error: AiUploadTaskError) : AiUploadTaskStart
}
