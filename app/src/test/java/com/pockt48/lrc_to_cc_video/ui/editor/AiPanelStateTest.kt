package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.ui.ai.AiCloudRecoveryPhase
import com.pockt48.lrc_to_cc_video.ui.ai.AiCloudRecoveryUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiConsentUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiReviewUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceLoad
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPanelStateTest {

    @Test
    fun relinkedPreviewKeepsOnlyMatchingCloudResultReadableWithoutEnablingImport() {
        val live = "1341159893559480320"
        val project = editor(asset = null).copy(
            currentSource = com.pockt48.lrc_to_cc_video.domain.repository.CommentSource.Link(
                "https://h5.48.cn/2019appshare/memberLiveShare/?id=$live",
            ),
        )
        val bound = ai(asset = null, job = resultJob()).copy(
            cloud = AiCloudRecoveryUi(liveId = live, phase = AiCloudRecoveryPhase.Restored, jobId = "job-1"),
        )
        assertEquals(AiPanelStage.Result, resolveAiPanelStage(project, bound))
        val preview = video(id = "relinked-id", fingerprint = result.sourceFingerprint)
        val linked = bound.copy(source = bound.source.copy(asset = preview))
        assertEquals(AiPanelStage.Result, resolveAiPanelStage(project, linked))
        assertTrue(resolveAiPanelHighlightCandidates(project, linked).isEmpty())
        assertTrue(project.resolveAiHighlightClip(linked, highlight.id) is AiClipImportResolution.Invalid)
        val inaccessible = project.copy(
            video = video(id = "old-id", fingerprint = preview.fingerprint, available = false),
        )
        assertEquals(AiPanelStage.Result, resolveAiPanelStage(inaccessible, linked))
        assertTrue(resolveAiPanelHighlightCandidates(inaccessible, linked).isEmpty())
        assertTrue(inaccessible.resolveAiHighlightClip(linked, highlight.id) is AiClipImportResolution.Invalid)
        assertEquals(
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(project.copy(video = video(id = "old-id", available = false)), linked),
        )
        assertEquals(
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(project.copy(video = video(id = "old-id", fingerprint = preview.fingerprint)), linked),
        )
        listOf(
            linked.cloud.copy(scope = scopeB),
            linked.cloud.copy(projectId = "project-b"),
            linked.cloud.copy(liveId = "1341159893559480321"),
            linked.cloud.copy(jobId = "job-2"),
        ).forEach { other ->
            assertEquals(AiPanelTaskScope.Other, resolveAiPanelTaskScope(project, linked.copy(cloud = other)))
            assertEquals(AiPanelTaskScope.Other, resolveAiPanelTaskScope(inaccessible, linked.copy(cloud = other)))
        }
        assertEquals(AiPanelTaskScope.Other, resolveAiPanelTaskScope(project.copy(video = video()), linked))
    }

    private val server = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    private val scopeA = AiAccountScope.of(server, "demo")
    private val scopeB = AiAccountScope.of(server, "other")

    private val capabilities = AiCapabilities(
        schemaVersion = 1,
        uploadEnabled = true,
        analysisEnabled = true,
        highlightsEnabled = true,
        profiles = emptyList(),
        features = listOf("inline_danmaku", "highlights", "highlight_reanalysis", "highlight_review_budget"),
        maxJsonBytes = 262_144L,
        maxInlineItems = 2_000,
    )

    private fun video(
        id: String = "video-a",
        fingerprint: String = "fp-$id",
        hasAudio: Boolean = true,
        available: Boolean = true,
    ) = VideoAsset(
        id = id,
        fingerprint = fingerprint,
        access = if (available) VideoAssetAccess.File("/data/test/$id.mp4") else VideoAssetAccess.Unavailable,
        metadata = VideoMetadata(
            displayName = "$id.mp4",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = if (hasAudio) VideoMetadata.MIME_AUDIO_AAC else null,
            hasAudio = hasAudio,
            sizeBytes = 1_024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private fun editor(
        projectId: String? = "project-a",
        asset: VideoAsset? = video(),
    ) = EditorUiState(
        ready = true,
        projectId = projectId,
        video = asset,
        style = com.pockt48.lrc_to_cc_video.domain.model.VideoStyle(durationMs = 30_000),
    )

    private val highlight = AiHighlight(
        id = "h1",
        startMs = 11_000L,
        endMs = 41_000L,
        title = "回应观众",
        category = "interaction",
        score = 82,
        reason = "主播回应观众",
        evidenceSegmentIds = emptyList(),
        evidenceDanmakuIds = emptyList(),
        evidenceExcerpt = null,
        needsReview = true,
    )

    private val status = AiJobStatus(
        schemaVersion = 1,
        jobId = "job-1",
        status = AiJobState.Completed,
        revision = 10L,
        resultVersion = 2L,
        progress = null,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        error = null,
    )

    private val result = AiAnalysisResult(
        schemaVersion = 1,
        jobId = "job-1",
        resultVersion = 2L,
        sourceId = "local",
        sourceFingerprint = "fp-video-a",
        durationMs = 901_000L,
        timeBase = "source_video_ms",
        summary = AiSummary(
            overview = "主播与观众互动。",
            chapters = listOf(AiSummaryChapter(0L, 15_000L, "开场", "回应留言")),
        ),
        highlights = listOf(highlight),
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        provenance = AiProvenance("asr", "llm", "v1"),
    )

    private fun ai(
        projectId: String? = "project-a",
        projectScope: AiAccountScope? = scopeA,
        session: AiSessionState = AiSessionState.Active(scopeA, 1_900_000_000_000L),
        asset: VideoAsset? = video(),
        job: AiJobUi = AiJobUi(),
        screen: AiScreen? = null,
        serviceEnabled: Boolean = true,
        gateEnabled: Boolean = true,
        source: AiSourceUi = AiSourceUi(asset = asset),
    ) = AiWorkspaceUiState(
        screen = screen,
        projectId = projectId,
        projectScope = projectScope,
        session = session,
        capabilities = if (gateEnabled) AiCapabilitiesState(capabilities) else AiCapabilitiesState(),
        serviceEnabled = serviceEnabled,
        source = source,
        job = job,
        consent = AiConsentUi(),
    )

    private fun resultJob(
        jobStatus: AiJobStatus = status,
        jobResult: AiAnalysisResult? = result,
        offline: Boolean = false,
        syncError: String? = null,
    ) = AiJobUi(
        jobId = "job-1",
        uploadTaskId = "task-1",
        uploadTask = AiUploadTaskState.Completed("task-1", "job-1"),
        status = jobStatus,
        snapshot = AiJobSnapshot(
            jobId = "job-1",
            status = jobStatus,
            source = null,
            result = jobResult,
            resultVersion = jobResult?.resultVersion ?: 0L,
            resultSyncPending = false,
            updatedAtMs = 1L,
        ),
        result = jobResult,
        resultVersion = jobResult?.resultVersion ?: 0L,
        offline = offline,
        syncError = syncError,
    )

    @Test
    fun serviceAndSessionStagesPrecedeEverythingElse() {
        val target = video()
        val editor = editor(asset = target)
        assertEquals(AiPanelStage.Disabled, resolveAiPanelStage(editor, null))
        assertEquals(
            AiPanelStage.Disabled,
            resolveAiPanelStage(editor, ai(asset = target, serviceEnabled = false)),
        )
        assertEquals(
            AiPanelStage.Expired,
            resolveAiPanelStage(
                editor,
                ai(asset = target, session = AiSessionState.Expired(scopeA, 1_000L)),
            ),
        )
        assertEquals(
            AiPanelStage.SignedOut,
            resolveAiPanelStage(
                editor,
                ai(asset = target, session = AiSessionState.LoggedOut, gateEnabled = false),
            ),
        )
    }

    @Test
    fun sourceStatesCoverMissingUnavailableUnsupported() {
        val editorNoVideo = editor(asset = null)
        assertEquals(
            AiPanelStage.SourceMissing,
            resolveAiPanelStage(editorNoVideo, ai(asset = null, source = AiSourceUi())),
        )
        val unavailable = video(id = "video-x", available = false)
        assertEquals(
            AiPanelStage.SourceUnavailable,
            resolveAiPanelStage(editor(asset = unavailable), ai(asset = unavailable)),
        )
        val silent = video(id = "video-s", hasAudio = false)
        assertEquals(
            AiPanelStage.SourceUnsupported,
            resolveAiPanelStage(editor(asset = silent), ai(asset = silent)),
        )
    }

    @Test
    fun loadingAndAuthorizationStagesAreDerivedOnlyForCurrentProject() {
        val target = video()
        val editor = editor(asset = target)
        val loading = ai(
            asset = target,
            screen = AiScreen.Source,
            source = AiSourceUi(asset = null, loading = AiSourceLoad.ResolvingLink),
        )
        assertEquals(AiPanelStage.SourceLoading, resolveAiPanelStage(editor, loading))
        assertEquals(
            "其他项目的下载状态不得显示在当前项目",
            AiPanelStage.Ready,
            resolveAiPanelStage(editor, loading.copy(projectId = "project-b")),
        )
        assertEquals(
            AiPanelStage.SourceConfirm,
            resolveAiPanelStage(editor, ai(asset = target, screen = AiScreen.Source)),
        )
        assertEquals(
            AiPanelStage.Consent,
            resolveAiPanelStage(editor, ai(asset = target, screen = AiScreen.Consent)),
        )
        val noAudio = video(id = "silent", hasAudio = false)
        assertEquals(
            AiPanelStage.SourceUnsupported,
            resolveAiPanelStage(editor(asset = noAudio), ai(asset = noAudio, screen = AiScreen.Consent)),
        )
    }

    @Test
    fun uploadRunningRecoveryAndTerminalStages() {
        val target = video()
        val editor = editor(asset = target)
        val workingUpload = AiUploadTaskState.Working(
            taskId = "task-1",
            stage = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading,
        )
        assertEquals(
            AiPanelStage.Uploading,
            resolveAiPanelStage(
                editor,
                ai(asset = target, screen = AiScreen.Transfer, job = AiJobUi(uploadTaskId = "task-1", uploadTask = workingUpload)),
            ),
        )
        assertEquals(
            AiPanelStage.UploadRecovery,
            resolveAiPanelStage(
                editor,
                ai(
                    asset = target,
                    screen = AiScreen.Transfer,
                    job = AiJobUi(
                        uploadTaskId = "task-1",
                        uploadTask = AiUploadTaskState.Failed(
                            "task-1",
                            AiUploadTaskError("network", "网络异常", true),
                            retryable = true,
                            stage = null,
                        ),
                    ),
                ),
            ),
        )
        val runningStatus = status.copy(status = AiJobState.Highlighting, modules = AiModules(
            AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Running,
        ))
        assertEquals(
            AiPanelStage.Running,
            resolveAiPanelStage(
                editor,
                ai(asset = target, screen = null, job = AiJobUi(jobId = "job-1", status = runningStatus)),
            ),
        )
        assertEquals(
            AiPanelStage.Failed,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = AiJobUi(jobId = "job-1", status = status.copy(status = AiJobState.Failed))),
            ),
        )
        assertEquals(
            "分析已完成但结果尚未同步时必须提供可恢复的同步状态",
            AiPanelStage.SyncPending,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = AiJobUi(jobId = "job-1", status = status, result = null)),
            ),
        )
        assertEquals(
            "失败但保留旧结果时仍展示结果，同时标明失败状态",
            AiPanelStage.FailedResult,
            resolveAiPanelStage(
                editor,
                ai(
                    asset = target,
                    job = resultJob(
                        jobStatus = status.copy(
                            status = AiJobState.Failed,
                            error = com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo(
                                "failed", "失败", retryable = true, requestId = "r",
                            ),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(
            "其他项目存在活跃任务时面板不展示其内容且阻止直接覆盖",
            AiPanelStage.OtherActiveTask,
            resolveAiPanelStage(
                editor(asset = video(id = "video-b")),
                ai(asset = target, screen = null, job = AiJobUi(jobId = "job-1", status = runningStatus)),
            ),
        )
        assertEquals(
            AiPanelStage.Cancelled,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = AiJobUi(jobId = "job-1", status = status.copy(status = AiJobState.Cancelled))),
            ),
        )
    }

    @Test
    fun cloudRecoveryStagesDoNotMisreportHistoryWhenNoLocalAssetExists() {
        val liveId = "1341159893559480320"
        val replay = com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource(
            liveId = liveId,
            playlistUrl = "https://example.invalid/playlist.m3u8",
            title = "直播回放",
            streamerName = "主播",
            startedAtMs = 1L,
        )
        val noMaterial = editor(asset = null).copy(replayInfo = replay)
        assertEquals(liveId, noMaterial.aiProjectLiveId())
        val checking = ai(asset = null).copy(
            cloud = AiCloudRecoveryUi(liveId = liveId, phase = AiCloudRecoveryPhase.Checking),
        )
        assertEquals(AiPanelStage.CloudChecking, resolveAiPanelStage(noMaterial, checking))
        val failed = checking.copy(
            cloud = AiCloudRecoveryUi(liveId = liveId, phase = AiCloudRecoveryPhase.Failed, retryable = true),
        )
        assertEquals(AiPanelStage.CloudFailed, resolveAiPanelStage(noMaterial, failed))
        val notFound = checking.copy(
            cloud = AiCloudRecoveryUi(liveId = liveId, phase = AiCloudRecoveryPhase.NotFound),
        )
        assertEquals(
            "没有历史结果时回到正常开始分析入口，不显示虚假恢复状态",
            AiPanelStage.SourceMissing,
            resolveAiPanelStage(noMaterial, notFound),
        )

        val replayAsset = video().copy(sourceId = "replay:$liveId")
        val withMaterial = editor(asset = replayAsset)
        assertEquals(liveId, withMaterial.aiProjectLiveId())
        assertEquals(
            AiPanelStage.Ready,
            resolveAiPanelStage(withMaterial, ai(asset = replayAsset).copy(cloud = notFound.cloud)),
        )
    }

    @Test
    fun resultStagesCoverCompletedPartialOfflineAndNoRecommendation() {
        val target = video()
        val editor = editor(asset = target)
        assertEquals(
            AiPanelStage.Result,
            resolveAiPanelStage(editor, ai(asset = target, job = resultJob())),
        )
        val partialStatus = status.copy(
            status = AiJobState.PartialFailed,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Failed),
        )
        assertEquals(
            AiPanelStage.Partial,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = resultJob(jobStatus = partialStatus, jobResult = result.copy(highlights = emptyList()))),
            ),
        )
        assertEquals(
            AiPanelStage.Offline,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = resultJob(offline = true, syncError = "离线")),
            ),
        )
        assertEquals(
            AiPanelStage.NoRecommendation,
            resolveAiPanelStage(
                editor,
                ai(asset = target, job = resultJob(jobResult = result.copy(highlights = emptyList()))),
            ),
        )
        val invalidHighlight = result.copy(highlights = listOf(highlight.copy(startMs = 900_000L, endMs = 999_000L)))
        assertEquals(
            AiPanelStage.NoRecommendation,
            resolveAiPanelStage(editor, ai(asset = target, job = resultJob(jobResult = invalidHighlight))),
        )
    }

    @Test
    fun historicalResultStaysVisibleWhenCapabilitiesCannotAnalyze() {
        val target = video()
        assertEquals(
            AiPanelStage.Result,
            resolveAiPanelStage(
                editor(asset = target),
                ai(asset = target, job = resultJob(), gateEnabled = false),
            ),
        )
        assertEquals(
            AiPanelStage.Unavailable,
            resolveAiPanelStage(editor(asset = target), ai(asset = target, gateEnabled = false)),
        )
    }

    @Test
    fun otherProjectAccountOrUnboundTaskNeverBindsToCurrentPanel() {
        val target = video()
        val bound = ai(asset = target, job = resultJob())
        assertEquals(
            AiPanelStage.Result,
            resolveAiPanelStage(editor(asset = target), bound),
        )
        assertEquals(
            AiPanelStage.Ready,
            resolveAiPanelStage(editor(asset = target), bound.copy(projectId = "project-b")),
        )
        assertEquals(
            AiPanelStage.Ready,
            resolveAiPanelStage(
                editor(asset = target),
                bound.copy(session = AiSessionState.Active(scopeB, 1L)),
            ),
        )
        assertEquals(
            AiPanelStage.Unlinked,
            resolveAiPanelStage(editor(asset = target), bound.copy(projectId = null, projectScope = null)),
        )
        assertEquals(
            AiPanelStage.Unlinked,
            resolveAiPanelStage(editor(asset = target), bound.copy(projectScope = null)),
        )
    }

    @Test
    fun clipCandidatesExposeEffectiveRangeOnlyForBoundProjectAndMaterial() {
        val target = video()
        val editor = editor(asset = target)
        val job = resultJob()
        val bound = ai(asset = target, job = job)
        val candidates = resolveAiPanelHighlightCandidates(editor, bound)
        assertEquals(1, candidates.size)
        val first = candidates.single()
        assertEquals("job-1", first.jobId)
        assertEquals(2L, first.resultVersion)
        assertEquals("h1", first.highlightId)
        assertEquals(11_000L, first.startMs)
        assertEquals(41_000L, first.endMs)
        assertEquals("video-a", first.assetId)
        assertEquals("fp-video-a", first.assetFingerprint)
        val saving = bound.copy(review = AiReviewUi(saving = true))
        assertTrue(resolveAiPanelHighlightCandidates(editor, saving).isEmpty())
        val unreadable = bound.copy(review = AiReviewUi(loadError = "审核读取失败"))
        assertTrue(resolveAiPanelHighlightCandidates(editor, unreadable).isEmpty())

        val edited = bound.copy(
            review = AiReviewUi(
                reviews = mapOf(
                    "h1" to AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(12_500L, 40_000L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 1L,
                    ),
                ),
            ),
        )
        val editedCandidate = resolveAiPanelHighlightCandidates(editor, edited).single()
        assertEquals(12_500L, editedCandidate.startMs)
        assertEquals(40_000L, editedCandidate.endMs)
        assertEquals(11_000L, editedCandidate.originalStartMs)
        assertEquals(41_000L, editedCandidate.originalEndMs)
        assertEquals(AiReviewStatus.Adopted, editedCandidate.reviewStatus)
        assertTrue(editedCandidate.edited)

        val rejected = bound.copy(
            review = AiReviewUi(
                reviews = mapOf(
                    "h1" to AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = null,
                        status = AiReviewStatus.Rejected,
                        sourceResultVersion = 2L,
                        updatedAtMs = 1L,
                    ),
                ),
            ),
        )
        assertTrue(
            "用户已忽略的高光不得作为 UE-06 候选返回",
            resolveAiPanelHighlightCandidates(editor, rejected).isEmpty(),
        )
        assertTrue(
            "编辑器原片失效时不得输出候选",
            resolveAiPanelHighlightCandidates(editor(asset = video(available = false)), bound).isEmpty(),
        )
        assertTrue(
            "AI 绑定素材失效时不得输出候选",
            resolveAiPanelHighlightCandidates(
                editor,
                bound.copy(source = AiSourceUi(asset = video(available = false))),
            ).isEmpty(),
        )

        assertTrue(resolveAiPanelHighlightCandidates(editor, bound.copy(projectId = "project-b")).isEmpty())
        assertTrue(
            resolveAiPanelHighlightCandidates(
                editor,
                bound.copy(session = AiSessionState.Active(scopeB, 1L)),
            ).isEmpty(),
        )
        assertTrue(
            resolveAiPanelHighlightCandidates(
                editor(asset = video(id = "video-b")),
                bound,
            ).isEmpty(),
        )
    }

    @Test
    fun sourceUnavailableFlagIsDerivedFromEditorVideo() {
        val available = video()
        assertTrue(!aiPanelSourceUnavailable(editor(asset = available)))
        assertTrue(aiPanelSourceUnavailable(editor(asset = video(available = false))))
    }

    @Test
    fun locateHighlightsUseReviewedEffectiveRangeAndFlagInvalidEdits() {
        val result = requireNotNull(resultJob().result)
        val adopted = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(11_000L, 41_000L),
            edited = AiTimeRange(12_500L, 40_000L),
            status = AiReviewStatus.Adopted,
            sourceResultVersion = 2L,
            updatedAtMs = 1L,
        )
        val located = resolveAiPanelLocateHighlights(result, mapOf("h1" to adopted))
        assertFalse(located.hasInvalidRange)
        val highlight = located.highlights.single()
        assertEquals(12_500L, highlight.startMs)
        assertEquals(40_000L, highlight.endMs)

        val outOfBounds = adopted.copy(edited = AiTimeRange(50_000L, 9_999_999L))
        val fallback = resolveAiPanelLocateHighlights(result, mapOf("h1" to outOfBounds))
        assertFalse(fallback.hasInvalidRange)
        assertEquals(11_000L, fallback.highlights.single().startMs)
        assertEquals(41_000L, fallback.highlights.single().endMs)
    }

    @Test
    fun completedWithoutLocalVideoIsReadableAndZeroHighlightsAreNotInvented() {
        val live = "1341159893559480320"
        val project = editor(asset = null).copy(
            currentSource = com.pockt48.lrc_to_cc_video.domain.repository.CommentSource.Link(
                "https://h5.48.cn/2019appshare/memberLiveShare/?id=$live",
            ),
        )
        val bound = ai(asset = null, job = resultJob()).copy(
            cloud = AiCloudRecoveryUi(liveId = live, phase = AiCloudRecoveryPhase.Restored, jobId = "job-1"),
        )
        assertEquals(AiPanelStage.Result, resolveAiPanelStage(project, bound))
        assertEquals(1, readableHighlightCount(bound))
        assertTrue(resolveAiPanelHighlightCandidates(project, bound).isEmpty())
        val empty = bound.copy(job = resultJob(jobResult = result.copy(highlights = emptyList())))
        assertEquals(AiPanelStage.NoRecommendation, resolveAiPanelStage(project, empty))
        assertEquals(0, readableHighlightCount(empty))
        val stale = bound.copy(job = bound.job.copy(resultVersion = 3L))
        assertFalse(resolveAiPanelStage(project, stale) == AiPanelStage.Result)
    }
}
