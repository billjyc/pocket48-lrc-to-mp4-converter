package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState

/**
 * D3-07 统一的 AI 任务恢复判定：任务中心、AI 面板与独立 AI 页面共用同一结论。
 * 不能仅依据 recoverable 判断：创建结果未知必须走同键核验原请求，禁止按普通上传中断恢复。
 */
internal enum class AiRecoveryKind {
    /** 创建分析请求可能已受理，只能核验原请求（复用冻结参数与原幂等键）。 */
    CreateOutcomeUnknown,

    /** 上传已完成但尚未创建分析任务，继续可能产生分析费用，需要显式确认。 */
    PendingCreate,

    /** 普通上传/提取中断，可按原任务恢复。 */
    ResumeUpload,

    /** 明确失败且可重试。 */
    RetryableFailure,

    /** 已取消，可在用户明确发起新分析时重新提交。 */
    CancelledResubmit,

    /** 不可恢复或无需恢复（进行中/已完成/缺少参数）。 */
    NotRecoverable,
}

internal data class AiRecoveryDecision(
    val kind: AiRecoveryKind,
    val canVerifyOriginal: Boolean = false,
    val canResumeUpload: Boolean = false,
    val canResubmit: Boolean = false,
    val requiresExplicitConfirmation: Boolean = false,
    val mayIncurCost: Boolean = false,
) {
    val hasRecoveryAction: Boolean get() = canVerifyOriginal || canResumeUpload || canResubmit
}

internal object AiRecoveryRules {
    private const val CREATE_PENDING_VERIFICATION = "create_pending_verification"

    fun classify(task: AiUploadTaskState?, hasRequest: Boolean): AiRecoveryDecision = when (task) {
        is AiUploadTaskState.Interrupted -> {
            if (task.needsVerification) {
                AiRecoveryDecision(
                    kind = AiRecoveryKind.CreateOutcomeUnknown,
                    canVerifyOriginal = true,
                    requiresExplicitConfirmation = true,
                    mayIncurCost = true,
                )
            } else if (task.stage == AiAudioUploadStage.CreatingJob && task.recoverable) {
                // 上传/核验已完成，但尚未真正创建云端分析任务：继续会触发创建并可能计费。
                AiRecoveryDecision(
                    kind = AiRecoveryKind.PendingCreate,
                    canResumeUpload = true,
                    requiresExplicitConfirmation = true,
                    mayIncurCost = true,
                )
            } else if (task.recoverable) {
                AiRecoveryDecision(kind = AiRecoveryKind.ResumeUpload, canResumeUpload = true)
            } else {
                AiRecoveryDecision(kind = AiRecoveryKind.NotRecoverable)
            }
        }
        is AiUploadTaskState.Failed -> when {
            task.error.code == CREATE_PENDING_VERIFICATION || task.needsVerification -> AiRecoveryDecision(
                kind = AiRecoveryKind.CreateOutcomeUnknown,
                canVerifyOriginal = true,
                requiresExplicitConfirmation = true,
                mayIncurCost = true,
            )
            task.retryable -> AiRecoveryDecision(kind = AiRecoveryKind.RetryableFailure, canResumeUpload = true)
            else -> AiRecoveryDecision(kind = AiRecoveryKind.NotRecoverable)
        }
        is AiUploadTaskState.Cancelled -> if (hasRequest) {
            AiRecoveryDecision(kind = AiRecoveryKind.CancelledResubmit, canResubmit = true)
        } else {
            AiRecoveryDecision(kind = AiRecoveryKind.NotRecoverable)
        }
        else -> AiRecoveryDecision(kind = AiRecoveryKind.NotRecoverable)
    }

    /** 持久记录是否仍处于创建结果未确认状态；供只读来源与协调器统一使用。 */
    fun isCreateOutcomeUnknown(record: AiUploadTaskRecord): Boolean =
        record.jobId == null && (
            record.createOutcomeUnknown ||
                record.phase == com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.NeedsVerification ||
                record.phase == com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.CreatingJob ||
                (record.phase == com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Interrupted &&
                    record.createAttempted)
            )
}
