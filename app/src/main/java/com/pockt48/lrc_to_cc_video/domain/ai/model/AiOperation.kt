package com.pockt48.lrc_to_cc_video.domain.ai.model

internal enum class AiOperationKind {
    UploadGrant,
    CreateJob,
    RetryJob,
    CancelJob,
    ReanalyzeHighlights,
}

internal enum class AiOperationState {
    Pending,
    Succeeded,
}

/**
 * 幂等操作记录：网络请求前落库，保存操作类型与请求快照。
 * 超时、断网、进程重启后由同一账号以同一键和同一请求恢复。
 */
internal data class AiOperationRecord(
    val operationId: String,
    val kind: AiOperationKind,
    val idempotencyKey: String,
    val requestSnapshot: String,
    val state: AiOperationState,
    val jobId: String?,
    val updatedAtMs: Long,
    /** 远端结果不确定（网络失败/idempotency_conflict 等），持久化后跨进程仍禁止自动丢弃原键。 */
    val uncertain: Boolean = false,
    /** 已写入日志并即将/已经发送远端请求；进程在响应前终止时据此恢复为 uncertain。 */
    val dispatched: Boolean = false,
)
