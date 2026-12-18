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
) {
    /**
     * 唯一的解除判定，供同步应用与核验两条路径共用。必须同时满足：
     * 同一 job；任务已终态；服务端当前版本高于本保护记录的基线；本地已取得与该服务端版本一致的
     * 完整结果（不是旧结果加新状态）；且完整结果没有待补拉（[resultSyncPending] 为 false）。
     * 清除持久记录时另按 [operationId] 条件删除。
     */
    fun isResolvedBy(status: AiJobStatus, result: AiAnalysisResult?, resultSyncPending: Boolean): Boolean =
        uncertain &&
            result != null &&
            status.jobId == jobId &&
            result.jobId == jobId &&
            status.status.isTerminal &&
            !resultSyncPending &&
            result.resultVersion > request.baseResultVersion &&
            result.resultVersion == status.resultVersion
}
