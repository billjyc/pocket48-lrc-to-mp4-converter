package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft

/** #107 契约与迁移测试夹具：统一构造片段、编辑列表、上下文和路由目标。 */
internal fun testClip(
    id: String,
    startMs: Long,
    endMs: Long,
    title: String = "片段 $id",
    selected: Boolean = true,
    assetId: String? = "asset-1",
    fingerprint: String? = "fp-1",
    recommendationRef: String? = null,
): ProjectClip = ProjectClip(
    id = id,
    title = title,
    range = ExportRange(startUs = startMs * 1_000, endUs = endMs * 1_000, keepContext = true),
    selected = selected,
    assetId = assetId,
    fingerprint = fingerprint,
    recommendationRef = recommendationRef,
)

internal fun testDraft(
    id: String = "project-1",
    name: String = "海边日落",
    source: CommentSource? = CommentSource.Link("https://h5.48.cn/?id=123456"),
    clips: List<ProjectClip> = listOf(testClip("a", 10, 13), testClip("b", 2, 5)),
    revision: Long = 3L,
    videoSourceId: String? = "asset-1",
    style: VideoStyle = VideoStyle(),
    frameRateFps: Int? = 30,
): ProjectDraft = ProjectDraft(
    id = id,
    imported = ImportedComments(name, LrcDocument(emptyList(), emptyList()), ""),
    style = style,
    source = source,
    baseline = VideoStyle(),
    previewPositionUs = 842_000L,
    exportRange = ExportRange(),
    videoSourceId = videoSourceId,
    frameRateFps = frameRateFps,
    revision = revision,
    clips = clips,
    activeClipId = clips.firstOrNull()?.id,
)

internal fun testContext(draft: ProjectDraft = testDraft()) = draft.toContext(
    assetVersion = 2,
    fingerprint = "fp-1",
)

internal fun testEditList(draft: ProjectDraft = testDraft()) = draft.editList()

internal fun testOpenTarget(
    projectId: String = "project-1",
    panel: Panel? = Panel.Ai,
    jobId: String? = "job-1",
    requestId: String = "req-1",
) = OpenTarget(projectId = projectId, panel = panel, jobId = jobId, requestId = requestId)
