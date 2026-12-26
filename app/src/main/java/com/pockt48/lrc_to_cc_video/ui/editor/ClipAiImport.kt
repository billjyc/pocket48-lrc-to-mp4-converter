package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.model.AiClipImport
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity

internal sealed interface AiClipImportResolution {
    data class Ready(val import: AiClipImport, val defaultTitle: String) : AiClipImportResolution
    data class Duplicate(val existingClipId: String, val existingClipTitle: String) : AiClipImportResolution
    data class Invalid(val message: String) : AiClipImportResolution
}

/**
 * UE-05 AI 面板接入片段列表的独立纯接口：
 * 校验账号/项目/原片绑定、审核有效区间、半开区间边界与重复推荐，产出可直接交给编辑器保存的 [AiClipImport]。
 * 不读取 AI 任务流程内部状态，不修改 AI 原始推荐、review 记录或草稿。
 */
internal fun EditorUiState.resolveAiHighlightClip(
    ai: AiWorkspaceUiState?,
    highlightId: String,
): AiClipImportResolution {
    if (ai == null) return AiClipImportResolution.Invalid("当前没有可用的 AI 分析结果")
    if (resolveAiPanelTaskScope(this, ai) != AiPanelTaskScope.CurrentProject) {
        return AiClipImportResolution.Invalid("AI 分析结果不属于当前项目或原片，无法加入片段")
    }
    val result = ai.job.result
        ?: return AiClipImportResolution.Invalid("当前没有可用的分析结果")
    if (ai.review.loading || ai.review.saving || ai.review.loadError != null || ai.resultIdentity() == null) {
        return AiClipImportResolution.Invalid("分析结果与当前任务不一致，无法加入片段")
    }
    val highlight = result.highlights.firstOrNull { it.id == highlightId }
        ?: return AiClipImportResolution.Invalid("当前结果中找不到该高光")
    val review = ai.review.reviews[highlightId]
    if (review != null && (review.highlightId != highlightId || review.sourceResultVersion != result.resultVersion ||
            review.original != AiHighlightReviewRules.originalOf(highlight) ||
            review.edited?.let { !AiHighlightReviewRules.isValidRange(it, result.durationMs) } == true)
    ) return AiClipImportResolution.Invalid("审核记录已变化，请重新审核高光")
    if (review?.status == com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus.Rejected) {
        return AiClipImportResolution.Invalid("已忽略的高光不能加入片段")
    }
    val video = video?.takeIf { it.available }
        ?: return AiClipImportResolution.Invalid("原片不可用，无法加入片段")
    val boundAsset = ai.source.asset
    if (boundAsset?.available != true || boundAsset.id != video.id || boundAsset.fingerprint != video.fingerprint) {
        return AiClipImportResolution.Invalid("AI 结果与原片不一致，无法加入片段")
    }
    if (result.sourceFingerprint.isNotBlank() && result.sourceFingerprint != video.fingerprint) {
        return AiClipImportResolution.Invalid("AI 结果对应的原片指纹与当前素材不一致，无法加入片段")
    }
    val effective = AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs)
        ?: return AiClipImportResolution.Invalid("高光有效区间无效或超出分析范围")
    val original = AiHighlightReviewRules.originalOf(highlight)
    if (!AiHighlightReviewRules.isValidRange(original, result.durationMs)) {
        return AiClipImportResolution.Invalid("AI 原始推荐区间无效")
    }
    val effectiveStartUs = msToUs(effective.startMs) ?: return invalidRange()
    val effectiveEndUs = msToUs(effective.endMs) ?: return invalidRange()
    val originalStartUs = msToUs(original.startMs) ?: return invalidRange()
    val originalEndUs = msToUs(original.endMs) ?: return invalidRange()
    val durationUs = ProjectClipRules.rangeDurationUs(video, playbackDurationUs)
    val fps = effectiveFrameRateFps
    val effectiveCheck = ProjectClipRules.validateRange(effectiveStartUs, effectiveEndUs, durationUs, fps)
    if (!effectiveCheck.valid) {
        return AiClipImportResolution.Invalid("高光区间超出当前素材范围或不足 1 帧，无法加入片段")
    }
    val originalCheck = ProjectClipRules.validateRange(originalStartUs, originalEndUs, durationUs, fps)
    if (!originalCheck.valid) {
        return AiClipImportResolution.Invalid("AI 原始推荐区间超出当前素材范围，无法加入片段")
    }
    val scope = ai.activeScope ?: return AiClipImportResolution.Invalid("账号上下文已失效，无法加入片段")
    val recommendationRef = ProjectClipRules.recommendationRef(
        scopeKey = "${scope.server.baseUrl}|${scope.account}",
        jobId = result.jobId,
        resultVersion = result.resultVersion,
        highlightId = highlight.id,
    )
    clips.firstOrNull { it.recommendationRef == recommendationRef }?.let { existing ->
        return AiClipImportResolution.Duplicate(existing.id, existing.title)
    }
    return AiClipImportResolution.Ready(
        import = AiClipImport(
            recommendationRef = recommendationRef,
            effectiveRange = ExportRange(startUs = effectiveCheck.startUs, endUs = effectiveCheck.endUs, keepContext = true),
            originalRange = ExportRange(startUs = originalCheck.startUs, endUs = originalCheck.endUs, keepContext = true),
            sourceResultVersion = result.resultVersion,
            assetId = video.id,
            fingerprint = video.fingerprint,
            projectId = projectId,
        ),
        defaultTitle = ProjectClipRules.nextDefaultTitle(clips),
    )
}

private fun msToUs(ms: Long): Long? {
    if (ms < 0L || ms > Long.MAX_VALUE / 1_000L) return null
    return ms * 1_000L
}

private fun invalidRange(): AiClipImportResolution.Invalid =
    AiClipImportResolution.Invalid("高光区间超出可表示范围，无法加入片段")

/** 当前项目的片段导出契约（供面板反馈与 UE-07/UE-08 直接读取）。 */
internal fun EditorUiState.clipExportContract() = ProjectClipRules.buildContract(
    projectId = projectId,
    video = video,
    clips = clips,
    durationUs = playbackDurationUs,
    frameRateFps = effectiveFrameRateFps,
)

/** 统一导出输入快照：界面预览与 ViewModel 实际提交共用同一份状态投影。 */
internal fun EditorUiState.projectExportInput() = com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput(
    projectId = projectId,
    projectName = sourceName.ifBlank { "幕刻" },
    style = style.copy(speech = speechTrack),
    exportRange = exportRange,
    timeline = timeline,
    video = video,
    clips = clips,
    output = output,
    frameRateFps = effectiveFrameRateFps,
    frameRateAuthorized = frameRateAuthorizedForExport,
    accessibleDurationUs = playbackDurationUs,
)
