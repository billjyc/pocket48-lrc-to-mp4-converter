package com.pockt48.lrc_to_cc_video.domain.ai.model

/**
 * 重新推荐未确认结果的持久保护记录。
 *
 * 在发出 [AiReanalysisRequest] 前落库；仅当服务端明确完成且取得新结果版本，
 * 或用户完成核验并明确确认后清除。退出页面、重新进入与进程重建均继续生效，
 * 防止结果未知（[AiErrorCodes.HighlightOutcomeUnknown] / [AiErrorCodes.RemoteMayBill] 等）
 * 时重复提交可能产生费用的新的推荐请求。
 */
internal data class AiReanalysisGuard(
    val jobId: String,
    val operationId: String,
    val request: AiReanalysisRequest,
    val reasonCode: String,
    val uncertain: Boolean = true,
)
