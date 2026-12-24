package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiReviewUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipAiImportTest {
    private val server = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    private val scopeA = AiAccountScope.of(server, "demo")
    private val scopeB = AiAccountScope.of(server, "other")

    private val video = VideoAsset(
        id = "asset-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/test/video.mp4"),
        metadata = VideoMetadata(
            displayName = "video.mp4",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private val highlight = AiHighlight(
        id = "h1",
        startMs = 12_000L,
        endMs = 30_000L,
        title = "直播高光标题",
        category = "interaction",
        score = 88,
        reason = "主播互动",
        evidenceSegmentIds = emptyList(),
        evidenceDanmakuIds = emptyList(),
        evidenceExcerpt = "云端摘要不可写入普通草稿",
        needsReview = true,
    )

    private val result = AiAnalysisResult(
        schemaVersion = 1,
        jobId = "job-1",
        resultVersion = 2L,
        sourceId = "local",
        sourceFingerprint = "fp-1",
        durationMs = 901_000L,
        timeBase = "source_video_ms",
        summary = AiSummary(overview = "总结", chapters = emptyList()),
        highlights = listOf(highlight),
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        provenance = AiProvenance("asr", "llm", "v1"),
    )

    private val status = AiJobStatus(
        schemaVersion = 1,
        jobId = "job-1",
        status = AiJobState.Completed,
        revision = 2L,
        resultVersion = 2L,
        progress = null,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        error = null,
    )

    private fun editor(
        video: VideoAsset? = this.video,
        clips: List<ProjectClip> = emptyList(),
        style: VideoStyle = VideoStyle(durationMs = 60_000, size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM),
        projectId: String? = "project-1",
    ) = EditorUiState(
        ready = true,
        projectId = projectId,
        video = video,
        style = style,
        clips = clips,
    )

    private fun ai(
        jobResult: AiAnalysisResult? = result,
        reviews: Map<String, AiHighlightReview> = emptyMap(),
        projectId: String? = "project-1",
        session: AiSessionState = AiSessionState.Active(scopeA, 1_900_000_000_000L),
        jobId: String? = "job-1",
        boundVideo: VideoAsset? = video,
        projectScope: AiAccountScope? = (session as? AiSessionState.Active)?.scope ?: scopeA,
    ): AiWorkspaceUiState {
        val capabilities = AiCapabilities(
            schemaVersion = 1,
            uploadEnabled = true,
            analysisEnabled = true,
            highlightsEnabled = true,
            profiles = emptyList(),
            features = listOf("inline_danmaku", "highlights"),
            maxJsonBytes = 262_144L,
            maxInlineItems = 2_000,
        )
        return AiWorkspaceUiState(
            projectId = projectId,
            projectScope = projectScope,
            session = session,
            capabilities = AiCapabilitiesState(capabilities),
            source = AiSourceUi(asset = boundVideo),
            job = AiJobUi(
                jobId = jobId,
                status = status,
                snapshot = AiJobSnapshot(
                    jobId = "job-1",
                    status = status,
                    source = null,
                    result = jobResult,
                    resultVersion = jobResult?.resultVersion ?: 0L,
                    resultSyncPending = false,
                    updatedAtMs = 1L,
                ),
                result = jobResult,
                resultVersion = jobResult?.resultVersion ?: 0L,
            ),
            review = AiReviewUi(reviews = reviews),
        )
    }

    @Test
    fun boundHighlightConvertsToManualRangeAndOpaqueReference() {
        val resolved = editor().resolveAiHighlightClip(ai(), "h1")
        assertTrue(resolved is AiClipImportResolution.Ready)
        val ready = resolved as AiClipImportResolution.Ready
        assertEquals("片段 1", ready.defaultTitle)
        val import = ready.import
        assertEquals(12_000_000L, import.effectiveRange.startUs)
        assertEquals(30_000_000L, import.effectiveRange.endUs)
        assertEquals(12_000_000L, import.originalRange.startUs)
        assertEquals(30_000_000L, import.originalRange.endUs)
        assertEquals(2L, import.sourceResultVersion)
        assertEquals("asset-1", import.assetId)
        assertEquals("fp-1", import.fingerprint)
        assertTrue(import.recommendationRef.startsWith("ai:"))
        assertTrue(!import.recommendationRef.contains("h1"))
        assertTrue(!import.recommendationRef.contains("job-1"))
        assertTrue(!import.recommendationRef.contains("demo"))

        val clip = com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules.aiClip("clip-1", ready.defaultTitle, import)
        assertEquals(ClipOrigin.AiHighlight, clip.origin)
        assertEquals("片段 1", clip.title)
        assertTrue(!clip.title.contains("直播高光标题"))
        assertEquals(12_000_000L, clip.range.startUs)
        assertEquals(12_000_000L, clip.originalRange?.startUs)
    }

    @Test
    fun reviewedEffectiveRangeIsImportedWhileOriginalRecommendationStaysIntact() {
        val review = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(12_000L, 30_000L),
            edited = AiTimeRange(12_500L, 28_000L),
            status = AiReviewStatus.Adopted,
            sourceResultVersion = 2L,
        )
        val ready = editor().resolveAiHighlightClip(ai(reviews = mapOf("h1" to review)), "h1") as AiClipImportResolution.Ready
        assertEquals(12_500_000L, ready.import.effectiveRange.startUs)
        assertEquals(28_000_000L, ready.import.effectiveRange.endUs)
        assertEquals(12_000_000L, ready.import.originalRange.startUs)
        assertEquals(30_000_000L, ready.import.originalRange.endUs)
    }

    @Test
    fun duplicateRecommendationIsDetectedWithoutDependingOnListIndex() {
        val ready = editor().resolveAiHighlightClip(ai(), "h1") as AiClipImportResolution.Ready
        val clip = com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules.aiClip("clip-1", "片段 1", ready.import)
        val duplicate = editor(clips = listOf(clip)).resolveAiHighlightClip(ai(), "h1")
        assertTrue(duplicate is AiClipImportResolution.Duplicate)
        assertEquals("clip-1", (duplicate as AiClipImportResolution.Duplicate).existingClipId)
        assertEquals("片段 1", duplicate.existingClipTitle)

        val otherAccount = editor(clips = listOf(clip)).resolveAiHighlightClip(
            ai(session = AiSessionState.Active(scopeB, 1L)),
            "h1",
        )
        assertTrue("不同账号的推荐去重键按账号作用域隔离", otherAccount is AiClipImportResolution.Ready)
        assertTrue(
            (otherAccount as AiClipImportResolution.Ready).import.recommendationRef != clip.recommendationRef,
        )
    }

    @Test
    fun rejectedOrInvalidRangesCannotBeAdded() {
        val rejected = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(12_000L, 30_000L),
            status = AiReviewStatus.Rejected,
        )
        assertTrue(editor().resolveAiHighlightClip(ai(reviews = mapOf("h1" to rejected)), "h1") is AiClipImportResolution.Invalid)

        val longVideo = video.copy(metadata = video.metadata.copy(durationUs = 20_000_000L))
        val shortEditor = editor(video = longVideo, style = VideoStyle(durationMs = 20_000))
        assertTrue(
            "高光超过当前素材范围不得加入",
            shortEditor.resolveAiHighlightClip(ai(boundVideo = longVideo), "h1") is AiClipImportResolution.Invalid,
        )

        val invalidResult = result.copy(highlights = listOf(highlight.copy(startMs = 20_000L, endMs = 10_000L)))
        assertTrue(editor().resolveAiHighlightClip(ai(jobResult = invalidResult), "h1") is AiClipImportResolution.Invalid)
        assertTrue(editor().resolveAiHighlightClip(ai(), "missing") is AiClipImportResolution.Invalid)
        assertTrue(editor().resolveAiHighlightClip(ai(jobResult = null), "h1") is AiClipImportResolution.Invalid)
        assertTrue(editor().resolveAiHighlightClip(null, "h1") is AiClipImportResolution.Invalid)
    }

    @Test
    fun wrongProjectAccountAssetOrJobBindingIsRejected() {
        val otherProject = editor(projectId = "project-2")
        assertTrue(otherProject.resolveAiHighlightClip(ai(), "h1") is AiClipImportResolution.Invalid)

        val otherAccount = editor().resolveAiHighlightClip(
            ai(session = AiSessionState.Active(scopeB, 1L), projectScope = scopeA),
            "h1",
        )
        assertTrue(otherAccount is AiClipImportResolution.Invalid)

        val otherAsset = video.copy(id = "asset-2", fingerprint = "fp-2")
        assertTrue(
            editor(video = otherAsset).resolveAiHighlightClip(ai(), "h1") is AiClipImportResolution.Invalid,
        )
        assertTrue(
            "原片不可用不得加入",
            editor(video = video.copy(access = VideoAssetAccess.Unavailable)).resolveAiHighlightClip(ai(), "h1") is AiClipImportResolution.Invalid,
        )
        assertTrue(
            "结果 jobId 与当前任务不一致不得加入",
            editor().resolveAiHighlightClip(
                ai(jobResult = result.copy(jobId = "job-other"), jobId = "job-1"),
                "h1",
            ) is AiClipImportResolution.Invalid,
        )
        val signedOut = ai(session = AiSessionState.LoggedOut)
        assertTrue(editor().resolveAiHighlightClip(signedOut, "h1") is AiClipImportResolution.Invalid)
        assertTrue(
            "AI 结果自身记录的原片指纹与当前素材不一致时不得加入",
            editor().resolveAiHighlightClip(
                ai(jobResult = result.copy(sourceFingerprint = "fp-old")),
                "h1",
            ) is AiClipImportResolution.Invalid,
        )
    }

    @Test
    fun pendingOrStaleReviewCannotAuthorizeImport() {
        val current = ai()
        val stale = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(12_000L, 30_000L),
            edited = AiTimeRange(12_500L, 28_000L),
            status = AiReviewStatus.Adopted,
            sourceResultVersion = 1L,
        )
        val merging = current.copy(review = current.review.copy(loading = true))
        val newer = current.copy(job = current.job.copy(resultVersion = 3L))
        for (input in listOf(merging, newer, ai(reviews = mapOf("h1" to stale)))) {
            assertTrue(editor().resolveAiHighlightClip(input, "h1") is AiClipImportResolution.Invalid)
        }
    }

    @Test
    fun mixedClipsAfterReorderKeepSourceSelectionAndExactDuration() {
        val ready = editor().resolveAiHighlightClip(ai(), "h1") as AiClipImportResolution.Ready
        val manual = ProjectClipRules.manualClip(
            "manual", "片段 1", ExportRange(200_123L, 1_700_789L), video.id, video.fingerprint,
        )
        val adopted = ProjectClipRules.aiClip("ai", "片段 2", ready.import)
        val original = listOf(manual, adopted)
        val moved = ProjectClipRules.moveClip(original, "ai", "manual", false)
        val contract = editor(clips = moved).clipExportContract()
        assertEquals(listOf("ai", "manual"), contract.orderedSelected.map { it.clip.id })
        assertEquals(19_500_666L, contract.totalSelectedDurationUs)
        assertEquals(ready.import.recommendationRef, contract.orderedClips.first().recommendationRef)
        assertEquals(listOf(ClipOrigin.AiHighlight, ClipOrigin.Manual), moved.map { it.origin })
        assertEquals(2, contract.selectedCount)
    }
}
