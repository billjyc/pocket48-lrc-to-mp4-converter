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
    /** AI-04：回放素材对应的直播 ID，用于创建任务时写入云端历史索引。 */
    val liveId: String? = null,
)

internal enum class AiUploadTaskPhase(val wireValue: String) {
    Extracting("extracting"),
    Extracted("extracted"),
    Declaring("declaring"),
    Uploading("uploading"),
    Verified("verified"),
    CreatingJob("creating_job"),
    NeedsVerification("needs_verification"),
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
    /** 已实际发出创建请求（或已持久化准备发送），用于未知结果恢复与禁止绕过。 */
    val createAttempted: Boolean = false,
    /** 冻结的原始 Create 请求 JSON，恢复时优先原样使用并复用同一幂等操作。 */
    val createRequestSnapshot: String? = null,
    /** 创建请求结果未知，需要同键核验，不得自动生成新任务或新键。 */
    val createOutcomeUnknown: Boolean = false,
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
        /** 创建结果未知导致的待核验失败；不得按普通失败重试。 */
        val needsVerification: Boolean = false,
    ) : AiUploadTaskState

    data class Cancelled(override val taskId: String) : AiUploadTaskState

    data class Interrupted(
        override val taskId: String,
        val stage: AiAudioUploadStage,
        val recoverable: Boolean,
        /** 创建分析任务的结果未知，必须复用原幂等键核验原请求，不得当作普通上传中断自动恢复。 */
        val needsVerification: Boolean = false,
    ) : AiUploadTaskState
}

internal sealed interface AiUploadTaskStart {
    data class Started(
        val taskId: String,
        val state: AiUploadTaskState,
    ) : AiUploadTaskStart

    data class Rejected(val error: AiUploadTaskError) : AiUploadTaskStart
}
