package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.LocateKind
import com.pockt48.lrc_to_cc_video.domain.model.LocateResolution
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectLocator
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState

/**
 * AI 高光/章节定位：只有任务归属（项目、账号、素材绑定）与当前项目校验一致时才允许定位，
 * 防止旧项目、旧账号或旧素材的分析结果污染当前播放器。
 */
internal fun EditorUiState.resolveAiLocate(
    ai: AiWorkspaceUiState,
    startMs: Long,
    endMs: Long,
    title: String,
    kind: LocateKind,
): LocateResolution {
    if (resolveAiPanelTaskScope(this, ai) != AiPanelTaskScope.CurrentProject) {
        return LocateResolution.Invalid("AI 结果不属于当前项目或原片，无法定位")
    }
    val result = ai.job.result ?: return LocateResolution.Invalid("当前没有可用的分析结果")
    val jobId = ai.job.jobId
    if (jobId != null && result.jobId != jobId) {
        return LocateResolution.Invalid("分析结果与当前任务不一致，无法定位")
    }
    val boundAsset = ai.source.asset
    return ProjectLocator.aiRange(
        projectId = projectId,
        video = video,
        startMs = startMs,
        endMs = endMs,
        sourceDurationMs = result.durationMs,
        title = title,
        kind = kind,
        expectedAssetId = boundAsset?.id,
        expectedFingerprint = boundAsset?.fingerprint,
        frameRateFps = effectiveFrameRateFps,
    )
}

/** 手动片段的区间与素材引用校验；素材失效或区间越界时返回可读错误，不修改草稿与播放位置。 */
internal fun EditorUiState.resolveClipLocate(clip: ProjectClip): LocateResolution =
    ProjectLocator.clipRange(
        projectId = projectId,
        video = video,
        accessibleDurationUs = playbackDurationUs,
        clip = clip,
        frameRateFps = effectiveFrameRateFps,
    )

internal fun EditorPlayback.applyLocate(resolution: LocateResolution, play: Boolean = true) {
    when (resolution) {
        is LocateResolution.Valid -> previewLocate(resolution.target, resolution.clip, play)
        is LocateResolution.Invalid -> reportLocateError(resolution.reason)
    }
}
