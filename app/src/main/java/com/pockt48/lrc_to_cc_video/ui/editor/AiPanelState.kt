package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.ui.ai.AiCloudRecoveryPhase
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.hasActiveAiWork
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity

/** 当前编辑项目对应的直播 ID：回放元数据优先，其次链接与回放素材 sourceId。 */
internal fun EditorUiState.aiProjectLiveId(): String? =
    replayInfo?.liveId?.takeIf(AiLiveLookupRules::isValidLiveId)
        ?: (currentSource as? CommentSource.Link)?.let { SharedLink.liveIdInUrl(it.address) }
        ?: video?.sourceId?.let(AiLiveLookupRules::liveIdFromSourceId)

/**
 * AI 面板的单一展示状态；由 Editor 项目状态与已有 [AiWorkspaceUiState] 派生，不另建任务状态。
 */
internal enum class AiPanelStage {
    Disabled,
    Expired,
    SignedOut,
    Unlinked,
    Unavailable,
    OtherActiveTask,
    SourceMissing,
    SourceUnavailable,
    SourceUnsupported,
    SourceLoading,
    CloudChecking,
    CloudFailed,
    SourceConfirm,
    Consent,
    Uploading,
    Running,
    UploadRecovery,
    Failed,
    Cancelled,
    SyncPending,
    Result,
    Partial,
    Offline,
    FailedResult,
    NoRecommendation,
    Ready,
}

/**
 * 解析当前项目 AI 面板应展示的阶段。
 *
 * - 先保证账号/服务门禁与跨项目/账号/素材隔离：其他项目或账号的任务不会在此展示；
 * - 已绑定结果优先于能力门禁，保证历史/离线结果仍可查看与定位；
 * - 打开面板本身不产生任何副作用，仅做状态映射。
 */
internal fun resolveAiPanelStage(editor: EditorUiState, ai: AiWorkspaceUiState?): AiPanelStage {
    if (ai == null || !ai.serviceEnabled) return AiPanelStage.Disabled
    when (ai.session) {
        is AiSessionState.Expired -> return AiPanelStage.Expired
        is AiSessionState.Active -> Unit
        AiSessionState.LoggedOut -> return AiPanelStage.SignedOut
    }
    val activeScope = ai.activeScope
    val liveId = editor.aiProjectLiveId()
    val cloudMatches = liveId != null && ai.cloud.liveId == liveId &&
        (ai.cloud.projectId ?: ai.projectId) == editor.projectId &&
        (ai.cloud.scope ?: ai.projectScope) == activeScope
    val scope = resolveAiPanelTaskScope(editor, ai)
    if (cloudMatches && ai.cloud.checking) return AiPanelStage.CloudChecking
    if (cloudMatches && ai.cloud.phase == AiCloudRecoveryPhase.Failed &&
        (scope != AiPanelTaskScope.CurrentProject || ai.job.result == null && ai.job.status == null)
    ) return AiPanelStage.CloudFailed
    if (ai.screen == AiScreen.Source && ai.source.asset == null &&
        ai.projectId != null && ai.projectId == editor.projectId &&
        ai.projectScope != null && ai.projectScope == activeScope &&
        (ai.source.loading != null || ai.source.error != null || ai.source.canRetryLink)
    ) {
        return AiPanelStage.SourceLoading
    }
    if (scope == AiPanelTaskScope.CurrentProject) {
        val job = ai.job
        val status = job.status
        val result = job.result
        if (result != null) {
            if (ai.resultIdentity() == null) return AiPanelStage.SyncPending
            if (job.offline) return AiPanelStage.Offline
            if (status?.status == AiJobState.Failed) return AiPanelStage.FailedResult
            if (status?.status == AiJobState.PartialFailed ||
                result.modules.highlights == AiModuleState.Failed
            ) {
                return AiPanelStage.Partial
            }
            return if (readableHighlightCount(ai) == 0) AiPanelStage.NoRecommendation else AiPanelStage.Result
        }
        when (val upload = job.uploadTask) {
            is AiUploadTaskState.Failed,
            is AiUploadTaskState.Interrupted,
            is AiUploadTaskState.Cancelled,
            -> return AiPanelStage.UploadRecovery
            else -> Unit
        }
        if (job.jobId == null && (job.uploadTaskId != null || job.uploadTask != null)) {
            return AiPanelStage.Uploading
        }
        if (job.jobId != null) {
            return when (status?.status) {
                null -> AiPanelStage.Running
                AiJobState.Completed -> AiPanelStage.SyncPending
                AiJobState.Failed, AiJobState.PartialFailed -> AiPanelStage.Failed
                AiJobState.Cancelled -> AiPanelStage.Cancelled
                else -> AiPanelStage.Running
            }
        }
        if (ai.screen == AiScreen.Consent || ai.screen == AiScreen.Source) {
            val asset = ai.source.asset ?: return AiPanelStage.Ready
            return when {
                !asset.available -> AiPanelStage.SourceUnavailable
                !asset.metadata.hasAudio -> AiPanelStage.SourceUnsupported
                ai.screen == AiScreen.Consent -> AiPanelStage.Consent
                else -> AiPanelStage.SourceConfirm
            }
        }
    }
    if (scope != AiPanelTaskScope.CurrentProject && ai.hasActiveAiWork()) {
        // 不展示其他项目的任务内容，也不允许在面板内直接发起新分析覆盖其跟踪。
        return AiPanelStage.OtherActiveTask
    }
    if (scope == AiPanelTaskScope.Unbound) {
        return AiPanelStage.Unlinked
    }
    if (!ai.gate.canAnalyze) return AiPanelStage.Unavailable
    val video = editor.video
    return when {
        video == null -> AiPanelStage.SourceMissing
        !video.available -> AiPanelStage.SourceUnavailable
        !video.metadata.hasAudio -> AiPanelStage.SourceUnsupported
        else -> AiPanelStage.Ready
    }
}

/** 面板内的素材就绪状态；与 [resolveAiPanelStage] 共用判定，供文案与操作选择。 */
internal fun aiPanelSourceUnavailable(editor: EditorUiState): Boolean =
    editor.video?.let { !it.available } == true

/**
 * UE-06 加入片段列表所需的只读候选接口：只输出当前项目/账号/素材绑定一致且区间有效的高光，
 * 不创建 ProjectClip 或 EditList，避免与片段管理能力重复实现。
 */
internal data class AiPanelHighlightCandidate(
    val jobId: String,
    val resultVersion: Long,
    val highlightId: String,
    val title: String,
    val reason: String,
    val category: String,
    val score: Int,
    val startMs: Long,
    val endMs: Long,
    val originalStartMs: Long,
    val originalEndMs: Long,
    val assetId: String,
    val assetFingerprint: String,
    val reviewStatus: AiReviewStatus,
    val edited: Boolean,
)

internal fun resolveAiPanelHighlightCandidates(
    editor: EditorUiState,
    ai: AiWorkspaceUiState,
): List<AiPanelHighlightCandidate> {
    if (resolveAiPanelTaskScope(editor, ai) != AiPanelTaskScope.CurrentProject) return emptyList()
    val result = ai.job.result ?: return emptyList()
    val asset = ai.source.asset ?: return emptyList()
    if (!asset.available) return emptyList()
    if (editor.video?.available != true || ai.resultIdentity() == null) return emptyList()
    if (ai.review.loading || ai.review.saving || ai.review.loadError != null) return emptyList()
    val jobId = ai.job.jobId ?: result.jobId
    return result.highlights.mapNotNull { highlight ->
        val review = ai.review.reviews[highlight.id]
        if (review?.status == AiReviewStatus.Rejected) return@mapNotNull null
        val effective = AiHighlightReviewRules.effectiveRange(
            highlight,
            review,
            result.durationMs,
        ) ?: return@mapNotNull null
        if (!AiHighlightRules.isValidRange(effective.startMs, effective.endMs, result.durationMs)) {
            return@mapNotNull null
        }
        AiPanelHighlightCandidate(
            jobId = jobId,
            resultVersion = result.resultVersion,
            highlightId = highlight.id,
            title = highlight.title,
            reason = highlight.reason,
            category = highlight.category,
            score = highlight.score,
            startMs = effective.startMs,
            endMs = effective.endMs,
            originalStartMs = highlight.startMs,
            originalEndMs = highlight.endMs,
            assetId = asset.id,
            assetFingerprint = asset.fingerprint,
            reviewStatus = review?.status ?: AiReviewStatus.Pending,
            edited = review?.modified == true,
        )
    }
}

internal data class AiPanelLocateHighlights(
    val highlights: List<AiHighlight>,
    val hasInvalidRange: Boolean,
)

/**
 * 编辑器 AI 面板的定位/加入列表：显示并定位审核调整后的有效范围，原推荐范围仍保留在结果对象中用于审计。
 */
internal fun resolveAiPanelLocateHighlights(
    result: AiAnalysisResult,
    reviews: Map<String, AiHighlightReview>,
): AiPanelLocateHighlights {
    var hasInvalidRange = false
    val highlights = result.highlights.mapNotNull { highlight ->
        val effective = AiHighlightReviewRules.effectiveRange(
            highlight,
            reviews[highlight.id],
            result.durationMs,
        )
        if (effective == null || !AiHighlightRules.isValidRange(effective.startMs, effective.endMs, result.durationMs)) {
            hasInvalidRange = true
            return@mapNotNull null
        }
        highlight.copy(startMs = effective.startMs, endMs = effective.endMs)
    }
    return AiPanelLocateHighlights(highlights = highlights, hasInvalidRange = hasInvalidRange)
}



internal fun readableHighlightCount(ai: AiWorkspaceUiState): Int {
    val result = ai.job.result ?: return 0
    return result.highlights.count { AiHighlightRules.isPlayable(it, result.durationMs) }
}
