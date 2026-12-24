package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftRecordRules
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.AiClipImport
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OpenTarget
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImportRules
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoRelinkMismatchException
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {

    @Test
    fun reviewProbeFitAfterRatioChange() {
        val base = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM,
            videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Fit,
            videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0f, .75f, 1f, 1.75f))
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1").copy(style = base))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            fun top(s: VideoStyle): Float = videoContentBounds(
                videoRegionBounds(s.videoRegion, s.size.width, s.size.height), 1280, 720, s.videoFitMode,
            ).top
            assertTrue(top(base) < base.size.height)
            model.onEvent(EditorUiEvent.PreviewRatio(VideoAspect.Portrait))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            val changed = checkNotNull(drafts.currentDraft).style
            assertEquals(VideoSize.PORTRAIT_MEDIUM, changed.size)
            assertTrue("top=${top(changed)} height=${changed.size.height}", top(changed) < changed.size.height)
        }
    }

    @Test
    fun mergeGateSlowTemplateDuringVideoVerification() {
        val gate = CompletableDeferred<Unit>()
        val videos = object : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets by AvailableVideos {
            override suspend fun verify(id: String): VideoAsset {
                gate.await()
                return AvailableVideos.verify(id)
            }
        }
        val templates = TrialTemplates(VideoStyle(row = 57))
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1", frameRateFps = 30))
        exercise(drafts = drafts, videos = videos, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("slow"))
            runCurrent()
            assertTrue(checkNotNull(model.uiState.value.trial).loading)
            gate.complete(Unit)
            advanceUntilIdle()
            val preview = model.uiState.value
            assertNotNull(preview.video)
            assertEquals(57, preview.previewStyle.row)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            val error = model.uiState.value.trial?.error
            assertEquals("trial=${preview.trial?.mode} actual=${preview.effectiveExportMode} error=$error",
                57, drafts.currentDraft?.style?.row)
            assertEquals(ExportMode.Composition, preview.trial?.mode)
            assertNull(model.uiState.value.trial)
        }
    }

    @Test
    fun replayAttachedDuringSizeQueryUsesLatestModeAndVideoForPreview() =
        verifyReplayAttachment(waitForSize = true)

    @Test
    fun replayAttachedAfterPreviewRefreshesFitBeforeConfirmation() =
        verifyReplayAttachment(waitForSize = false)

    private fun verifyReplayAttachment(waitForSize: Boolean) {
        val sizeGate = CompletableDeferred<Unit>()
        val query = object : DeclarationCapabilityQuery by FakeDeclarationQuery() {
            override suspend fun supportsCanvasSize(spec: OutputSpec): Boolean {
                sizeGate.await()
                return true
            }
        }
        val original = restoredDraft(source = CommentSource.Link(replayLink), videoSourceId = null)
            .copy(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM))
        val drafts = RecordingDrafts(original)
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val template = VideoStyle(
            size = VideoSize.PORTRAIT_MEDIUM,
            videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Fit,
            videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0f, .75f, 1f, 1.75f),
        )
        exercise(
            drafts = drafts, videos = AvailableVideos, replayDownloads = downloads,
            declarationQuery = query, templates = TrialTemplates(template),
        ) { model, _ ->
            if (!waitForSize) sizeGate.complete(Unit)
            model.onEvent(EditorUiEvent.PreviewTemplate("portrait"))
            runCurrent()
            val initial = checkNotNull(model.uiState.value.trial)
            assertEquals(ExportMode.PureDanmu, initial.mode)
            assertEquals(waitForSize, initial.loading)
            if (!waitForSize) assertEquals(template.videoRegion, initial.style?.videoRegion)

            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-1", "A.mp4", 1_024L)
            runCurrent()
            assertEquals(ExportMode.Composition, model.uiState.value.effectiveExportMode)
            if (waitForSize) sizeGate.complete(Unit)
            advanceUntilIdle()
            val trial = checkNotNull(model.uiState.value.trial)
            val preview = checkNotNull(trial.style)
            assertEquals(ExportMode.Composition, trial.mode)
            assertEquals(VideoSize.PORTRAIT_MEDIUM, preview.size)
            assertEquals(0f, preview.videoRegion.top, .001f)
            assertEquals(original.style, drafts.currentDraft?.style)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals("video-1", drafts.currentDraft?.videoSourceId)
            assertEquals(preview, drafts.currentDraft?.style)
        }
    }

    @Test
    fun fitTrialWaitsForVideoAndRefreshesBeforeConfirmation() {
        val gate = CompletableDeferred<Unit>()
        val videos = object : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets by AvailableVideos {
            override suspend fun verify(id: String): VideoAsset {
                gate.await()
                return AvailableVideos.verify(id)
            }
        }
        val original = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Fit,
            videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0f, .75f, 1f, 1.75f),
        )
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1").copy(style = original))
        exercise(drafts = drafts, videos = videos) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewRatio(VideoAspect.Portrait))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(original, drafts.currentDraft?.style)
            gate.complete(Unit)
            advanceUntilIdle()
            val preview = checkNotNull(model.uiState.value.trial?.style)
            assertEquals(VideoSize.PORTRAIT_MEDIUM, preview.size)
            assertEquals(0f, preview.videoRegion.top, .001f)
            assertEquals(original, drafts.currentDraft?.style)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(preview, drafts.currentDraft?.style)
        }
    }

    private fun aiClipImport() = AiClipImport(
        recommendationRef = ProjectClipRules.recommendationRef("s|demo", "job-1", 2L, "h1"),
        effectiveRange = ExportRange(1_500_000L, 3_500_000L, keepContext = true),
        originalRange = ExportRange(1_000_000L, 4_000_000L, keepContext = true),
        sourceResultVersion = 2L,
        assetId = "video-1",
        fingerprint = "fp-1",
    )

    @Test
    fun `原片更换后连续重试不会把旧高光写入新草稿`() = verifyStaleHighlightRejected("video-2", 1L)

    @Test
    fun `原片被移除且修订号相同时也不能追加旧高光`() = verifyStaleHighlightRejected(null, 0L)

    private fun verifyStaleHighlightRejected(newVideoId: String?, revision: Long) {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1", frameRateFps = 30))
        val videos = object : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets by AvailableVideos {
            override suspend fun verify(id: String) = AvailableVideos.verify(id).copy(
                id = id, fingerprint = if (id == "video-1") "fp-1" else "fp-2",
            )
        }
        exercise(drafts = drafts, videos = videos) { model, _ ->
            val import = aiClipImport()
            assertEquals(import.assetId, model.uiState.value.video?.id)
            drafts.simulateExternalEdit { it.copy(revision = revision, videoSourceId = newVideoId) }
            val external = checkNotNull(drafts.currentDraft)
            repeat(3) { attempt ->
                val requestId = "attempt-$attempt"
                model.onEvent(EditorUiEvent.AddAiClip(import, requestId))
                advanceUntilIdle()
                val state = model.uiState.value
                assertEquals("旧高光不得改变草稿或修订号", external, drafts.currentDraft)
                assertEquals("冲突后应同步当前原片", newVideoId, state.video?.id)
                assertEquals(requestId, state.clipOperationResult?.requestId)
                assertEquals(false, state.clipOperationResult?.success)
            }
            assertEquals("刷新后应在提交前拒绝失效请求", listOf(0L), drafts.commitRevisions)
        }
    }

    @Test
    fun manualClipRejectsReplacedSourceAndCanRetryAgainstTheNewVideo() {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1", frameRateFps = 30))
        exercise(drafts = drafts, videos = ImportableVideos()) { model, _ ->
            val clip = ProjectClip("", "手动", ExportRange(1_000_000L, 2_000_000L))
            drafts.simulateExternalEdit { it.copy(videoSourceId = "video-2", revision = 1L) }
            val external = drafts.currentDraft
            model.onEvent(EditorUiEvent.SaveClip(clip, "stale"))
            advanceUntilIdle()
            assertEquals(external, drafts.currentDraft)
            assertEquals(false, model.uiState.value.clipOperationResult?.success)
            assertEquals("video-2", model.uiState.value.video?.id)
            model.onEvent(EditorUiEvent.SaveClip(clip, "retry"))
            advanceUntilIdle()
            assertEquals(true, model.uiState.value.clipOperationResult?.success)
            val saved = checkNotNull(drafts.currentDraft).clips.single()
            assertEquals("video-2", saved.assetId)
            assertEquals(model.uiState.value.video?.fingerprint, saved.fingerprint)
        }
    }

    @Test
    fun manualClipRejectsSameRevisionRemovalButAllowsAnExplicitDanmuOnlyRetry() {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1", frameRateFps = 30))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            val clip = ProjectClip("", "手动", ExportRange(0L, 500_000L))
            drafts.simulateExternalEdit { it.copy(videoSourceId = null) }
            val external = drafts.currentDraft
            model.onEvent(EditorUiEvent.SaveClip(clip, "removed"))
            advanceUntilIdle()
            assertEquals(external, drafts.currentDraft)
            assertEquals(false, model.uiState.value.clipOperationResult?.success)
            assertNull(model.uiState.value.video)
            model.onEvent(EditorUiEvent.SaveClip(clip, "danmu"))
            advanceUntilIdle()
            assertEquals(true, model.uiState.value.clipOperationResult?.success)
            val saved = checkNotNull(drafts.currentDraft).clips.single()
            assertNull(saved.assetId)
            assertNull(saved.fingerprint)
        }
    }

    @Test
    fun `取消冲突试用后须重新确认最新预览才能覆盖模板`() {
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PickPanel(Panel.Template))
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            val latestStyle = original.style.copy(row = 57)
            drafts.simulateExternalEdit { it.copy(revision = it.revision + 1, style = latestStyle) }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            model.onEvent(EditorUiEvent.CancelTrial)
            assertEquals(original.style, model.uiState.value.previewStyle)

            val save = EditorUiEvent.SaveVisualTemplate("existing", "示例")
            model.onEvent(save)
            advanceUntilIdle()
            assertTrue("刷新后第一次确认不得触碰模板库", templates.saved.isEmpty())
            assertEquals(latestStyle, model.uiState.value.previewStyle)
            assertTrue(model.uiState.value.videoNotice?.contains("重新保存") == true)

            model.onEvent(save)
            advanceUntilIdle()
            val saved = templates.saved.single()
            assertEquals("existing", saved.id)
            assertEquals("示例", saved.name)
            assertEquals(latestStyle, saved.style)
        }
    }

    @Test
    fun `帧率写入失败后重试成功可以确认模板`() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        val templates = TrialTemplates(VideoStyle(row = 45))
        exercise(drafts = drafts, videos = AvailableVideos, templates = templates) { model, _ ->
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            assertTrue(model.uiState.value.settingsError?.contains("帧率") == true)
            assertEquals(30, model.uiState.value.effectiveFrameRateFps)
            drafts.failUpdateFrameRate = false
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            assertNull("重试成功后应清除旧帧率错误", model.uiState.value.settingsError)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)
            assertEquals(60, drafts.frameRates.last().second)
            model.onEvent(EditorUiEvent.PickPanel(Panel.Template))
            model.onEvent(EditorUiEvent.PreviewTemplate("new"))
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.style)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(listOf(1L), drafts.commitRevisions)
            assertNull(model.uiState.value.trial)
            assertEquals(45, drafts.currentDraft?.style?.row)
            assertEquals(60, drafts.currentDraft?.frameRateFps)
            assertEquals(listOf("new"), templates.used)
        }
    }

    @Test
    fun consecutiveFrameRateFailuresRestoreTheLastPersistedValue() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts) { model, _ ->
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            model.onEvent(EditorUiEvent.FrameRateChanged(50))
            assertEquals(50, model.uiState.value.effectiveFrameRateFps)
            advanceUntilIdle()
            assertEquals(30, model.uiState.value.effectiveFrameRateFps)
            assertEquals(drafts.currentDraft?.frameRateFps, model.uiState.value.frameRateFps)
            assertEquals(drafts.currentDraft?.revision, model.uiState.value.revision)
            assertTrue(model.uiState.value.settingsError?.contains("帧率") == true)
        }
    }

    @Test
    fun lastFrameRateFailureRestoresAnEarlierWriteThatWasStillInFlight() {
        val gate = CompletableDeferred<Unit>()
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30)).apply { frameRateGate = gate }
        exercise(drafts = drafts) { model, _ ->
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            runCurrent()
            assertEquals(30, drafts.currentDraft?.frameRateFps)
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(50))
            runCurrent()
            assertEquals(50, model.uiState.value.effectiveFrameRateFps)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(60, drafts.currentDraft?.frameRateFps)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)
            assertEquals(1L, model.uiState.value.revision)
            assertTrue(model.uiState.value.settingsError?.contains("帧率") == true)
        }
    }

    @Test
    fun successfulFrameRateRetryKeepsPendingStyleErrorUntilBothWritesSucceed() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts) { model, _ ->
            drafts.failUpdateStyle = true
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            val errors = model.uiState.value.settingsError.orEmpty()
            assertTrue(errors.contains("帧率") && errors.contains("样式"))
            drafts.failUpdateFrameRate = false
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            assertEquals("无法保存样式设置", model.uiState.value.settingsError)
            drafts.failUpdateStyle = false
            model.onEvent(EditorUiEvent.OffsetChanged("3"))
            advanceUntilIdle()
            assertNull(model.uiState.value.settingsError)
        }
    }

    @Test
    fun savingStyleAfterFrameRateFailureRetainsFrameRateError() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts) { model, _ ->
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            advanceUntilIdle()
            assertTrue(model.uiState.value.settingsError?.contains("帧率") == true)
            assertEquals(2_000, drafts.currentDraft?.style?.offsetMs)
        }
    }

    @Test
    fun `帧率写入成功不得掩盖尚未保存的样式`() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        val templates = TrialTemplates(VideoStyle(row = 45))
        exercise(drafts = drafts, videos = AvailableVideos, templates = templates) { model, _ ->
            drafts.failUpdateStyle = true
            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            assertTrue(model.uiState.value.settingsError?.contains("样式") == true)
            model.onEvent(EditorUiEvent.PreviewTemplate("new"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            assertTrue(drafts.commitRevisions.isEmpty())
            assertTrue(templates.used.isEmpty())
        }
    }

    @Test
    fun deletingTheCurrentProjectClearsTheDraftAndKeepsOtherRecentProjects() = exercise { model, _ ->
        val first = CommentSource.File("content://first")
        val second = CommentSource.File("content://second")
        model.openFileFixture(first.uri)
        advanceUntilIdle()
        model.openFileFixture(second.uri)
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("2"))
        advanceUntilIdle()

        model.onEvent(EditorUiEvent.DeleteCurrentProject)
        advanceUntilIdle()

        val state = model.uiState.value
        assertEquals(null, state.currentSource)
        assertEquals(null, state.document)
        assertTrue(state.timeline.isEmpty())
        assertEquals("0", state.offsetInput)
        assertEquals(listOf(first), state.recentImports.map { it.source })
        assertTrue(state.canImport)
        assertFalse(state.canExport)
    }

    @Test
    fun deletingARecentProjectKeepsTheActiveDraftAndOtherRecentEntries() = exercise { model, _ ->
        val first = CommentSource.File("content://first")
        val second = CommentSource.File("content://second")
        model.openFileFixture(first.uri)
        advanceUntilIdle()
        model.openFileFixture(second.uri)
        advanceUntilIdle()

        model.onEvent(EditorUiEvent.DeleteRecentProject(second))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.DeleteRecentProject(first))
        advanceUntilIdle()

        assertEquals(second, model.uiState.value.currentSource)
        assertEquals(listOf(second), model.uiState.value.recentImports.map { it.source })
        assertEquals(1, model.uiState.value.document?.comments?.size)
    }

    @Test
    fun renamedCurrentAndRecentProjectsKeepTheirNamesWhenReopened() = exercise { model, exports ->
        val first = CommentSource.File("content://first")
        model.openFileFixture(first.uri)
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.RenameProject(" 第一场 "))
        advanceUntilIdle()
        assertEquals("第一场", model.uiState.value.sourceName)

        model.openFileFixture("content://second")
        advanceUntilIdle()
        assertEquals("样例", model.uiState.value.sourceName)
        assertEquals("第一场", model.uiState.value.recentImports.first { it.source == first }.displayName)
        model.onEvent(EditorUiEvent.RenameProject("第一场回放", first))
        advanceUntilIdle()
        assertEquals("样例", model.uiState.value.sourceName)

        model.onEvent(EditorUiEvent.ImportRecent(model.uiState.value.recentImports.first { it.source == first }))
        advanceUntilIdle()
        assertEquals("第一场回放", model.uiState.value.sourceName)
        model.openFileFixture(first.uri)
        advanceUntilIdle()
        assertEquals("第一场回放", model.uiState.value.sourceName)
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertEquals("第一场回放", exports.plans.single().projectName)
    }

    @Test
    fun restoredPermissionResultWithoutOriginalRequestDoesNotSubmit() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
    }

    @Test
    fun permissionCallbackSubmitsTheOriginallyValidatedSnapshotOnlyOnce() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        advanceUntilIdle()
        assertTrue(model.uiState.value.awaitingPermission)
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))
        assertFalse(model.takePermissionRequest(ExportPermission.Notifications))

        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, false))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        assertEquals(listOf(8_000L), exports.plans.map { it.durationMs })
    }

    @Test
    fun newProjectDefaultsTo30FpsAndIgnoresLegacyGlobalFrameRateInExportSnapshot() {
        val prefs = FakePreferences().apply { setLegacyFrameRate(60) }
        exercise(prefs) { model, exports ->
            model.openFileFixture("content://sample")
            prefs.saveExportFolder("回放切片")
            prefs.preferences.value = prefs.preferences.value.copy(
                output = prefs.preferences.value.output.copy(frameRateFps = 25),
            )
            advanceUntilIdle()
            assertEquals(30, model.uiState.value.frameRateFps)
            assertEquals(30, model.uiState.value.effectiveFrameRateFps)
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()
            val plan = exports.plans.single()
            assertEquals(30, plan.frameRateFps)
            assertEquals(240L, plan.frameCount)
            assertEquals("回放切片", plan.outputFolder)

            prefs.setLegacyFrameRate(25)
            prefs.saveExportFolder("其他作品")
            advanceUntilIdle()
            assertEquals(30, plan.frameRateFps)
            assertEquals("回放切片", plan.outputFolder)
        }
    }

    @Test
    fun rejectsPermissionDenialAndExportWithNoVisibleComments() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Storage))
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Storage))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, false))
        assertEquals("Android 9 需要存储权限才能保存到相册", model.uiState.value.exportError)
        model.onEvent(EditorUiEvent.DurationChanged("1"))
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        assertEquals("所选时长内没有留言", model.uiState.value.exportError)
        assertTrue(exports.plans.isEmpty())
    }

    @Test
    fun observesTaskProgressAndCancelsById() = exercise { model, exports ->
        exports.state.value = ExportState.Working("test-id", 42)
        advanceUntilIdle()
        assertEquals(ExportState.Working("test-id", 42), model.uiState.value.export)
        model.onEvent(EditorUiEvent.CancelExport("test-id"))
        advanceUntilIdle()
        assertEquals(ExportState.Cancelled("test-id"), model.uiState.value.export)
    }

    @Test
    fun launcherFailureClearsThePendingRequestAndAllowsRetry() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Storage))
        advanceUntilIdle()
        assertEquals(ExportPermission.Storage, model.uiState.value.permissionToLaunch)
        assertTrue(model.takePermissionRequest(ExportPermission.Storage))

        model.onEvent(EditorUiEvent.PermissionLaunchFailed(ExportPermission.Storage))
        assertTrue(model.uiState.value.canExport)
        assertTrue(exports.plans.isEmpty())
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertEquals(1, exports.plans.size)
    }

    @Test
    fun repeatedGenerateClicksBeforeSubmissionOnlyCreateOneExportTask() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        // 顶栏导出入口连续触发时只提交一次导出任务。
        model.onEvent(EditorUiEvent.Generate(null))
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertEquals(1, exports.plans.size)
        assertFalse(model.uiState.value.canExport)
    }

    @Test
    fun rapidOffsetEditsPublishOnlyTheLatestTimeline() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("+1"))
        model.onEvent(EditorUiEvent.OffsetChanged("-2"))
        assertFalse(model.uiState.value.canExport)
        advanceUntilIdle()

        assertEquals(3_000L, model.uiState.value.timeline.single().timeMs)
        assertTrue(model.uiState.value.canExport)
    }

    @Test
    fun offsetIsAppliedOnceToTheSourceTimelineAndResetRestoresIt() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        val original = model.uiState.value.timeline.single().timeMs
        model.onEvent(EditorUiEvent.OffsetChanged("1"))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("1"))
        advanceUntilIdle()
        assertEquals(original + 1_000L, model.uiState.value.timeline.single().timeMs)
        model.onEvent(EditorUiEvent.OffsetChanged("0"))
        advanceUntilIdle()
        assertEquals(original, model.uiState.value.timeline.single().timeMs)
        assertEquals(0, model.uiState.value.style.offsetMs)
    }
    @Test
    fun invalidOffsetInputKeepsTheLastValidOffsetAndResetRecovers() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        val original = model.uiState.value.timeline.single().timeMs
        model.onEvent(EditorUiEvent.OffsetChanged("2"))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("abc"))
        advanceUntilIdle()
        assertTrue(model.uiState.value.offsetError)
        assertEquals(2_000, model.uiState.value.style.offsetMs)
        assertEquals(original + 2_000L, model.uiState.value.timeline.single().timeMs)
        // 重置按钮发送 "0"：错误清除，时间线回到原始时间。
        model.onEvent(EditorUiEvent.OffsetChanged("0"))
        advanceUntilIdle()
        assertFalse(model.uiState.value.offsetError)
        assertEquals(0, model.uiState.value.style.offsetMs)
        assertEquals(original, model.uiState.value.timeline.single().timeMs)
    }
    @Test
    fun globalDefaultsApplyOnlyOnNewSourceAndBecomeTheProjectResetValue() {
        val prefs = FakePreferences()
        exercise(prefs) { model, _ ->
            model.openFileFixture("content://first")
            advanceUntilIdle()
            val updated = ProjectDefaults(size = VideoSize.SMALL, background = VideoStyle.BLUE)
            prefs.updateDefaults { updated }
            model.openFileFixture("content://first")
            advanceUntilIdle()
            assertEquals(VideoSize.LANDSCAPE_LARGE, model.uiState.value.style.size)
            assertEquals(VideoStyle.BLACK, model.uiState.value.style.background)

            model.openFileFixture("content://next")
            advanceUntilIdle()
            assertEquals(updated.newStyle(), model.uiState.value.style)
            model.onEvent(EditorUiEvent.OffsetChanged("bad"))
            assertFalse(model.uiState.value.formValid)
            model.onEvent(EditorUiEvent.ResetStyle)
            assertTrue(model.uiState.value.formValid)
            assertEquals(updated.newStyle(), model.uiState.value.style)
        }
    }

    @Test
    fun ratioRequiresAnExplicitSupportedChoiceAtTheActualFrameRate() {
        val draft = restoredDraft(frameRateFps = 60, videoSourceId = null).copy(style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE))
        val drafts = RecordingDrafts(draft)
        val query = FakeDeclarationQuery { spec ->
            if (spec == OutputSpec(720, 1280, 60)) CapabilityQueryResult.Supported(listOf(encoderA))
            else CapabilityQueryResult.Unsupported
        }
        exercise(drafts = drafts, declarationQuery = query) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewRatio(VideoAspect.Portrait))
            advanceUntilIdle()
            assertEquals(listOf(VideoSize.PORTRAIT_MEDIUM), model.uiState.value.trial?.options)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(draft.style, drafts.currentDraft?.style)
            assertTrue(drafts.commitRevisions.isEmpty())
            model.onEvent(EditorUiEvent.SelectTrialSize(VideoSize.PORTRAIT_MEDIUM))
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(VideoSize.PORTRAIT_MEDIUM, drafts.currentDraft?.style?.size)
            assertEquals(60, drafts.currentDraft?.frameRateFps)
            assertNull(model.uiState.value.trial)
        }
    }

    @Test
    fun queuedDebounceCannotOverwriteVisualCommitWhileFirstStyleWriteIsBlocked() {
        val original = restoredDraft(videoSourceId = null)
        val gate = CompletableDeferred<Unit>()
        val drafts = RecordingDrafts(original).apply { styleGate = gate }
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK, row = 40))
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.StyleChanged(original.style.copy(row = 50)))
            testScheduler.advanceTimeBy(300)
            model.onEvent(EditorUiEvent.StyleChanged(original.style.copy(row = 60)))
            model.onEvent(EditorUiEvent.PickPanel(Panel.Template))
            model.onEvent(EditorUiEvent.PreviewTemplate("new"))
            runCurrent()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            testScheduler.advanceTimeBy(300)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(40, model.uiState.value.style.row)
            assertEquals(model.uiState.value.style, drafts.currentDraft?.style)
            assertEquals(listOf("new"), templates.used)
        }
    }

    @Test
    fun immediateTemplateConfirmationWaitsForReplayBindingRevision() =
        confirmWhileVideoBindingReturns(externalEdit = false)

    @Test
    fun externalEditWhileReplayBindingReturnsStillConflictsWithTemplateConfirmation() =
        confirmWhileVideoBindingReturns(externalEdit = true)

    private fun confirmWhileVideoBindingReturns(externalEdit: Boolean) {
        val original = restoredDraft(
            source = CommentSource.Link(replayLink), videoSourceId = null, frameRateFps = 30,
        )
        val gate = CompletableDeferred<Unit>()
        val drafts = RecordingDrafts(original).apply { videoBindingReturnGate = gate }
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val templates = TrialTemplates(VideoStyle(row = 57))
        exercise(
            drafts = drafts, videos = AvailableVideos, replayDownloads = downloads, templates = templates,
        ) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            runCurrent()
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-1", "A.mp4", 1_024L)
            runCurrent()
            val preview = model.uiState.value
            assertEquals(ExportMode.Composition, preview.trial?.mode)
            assertEquals(57, preview.previewStyle.row)
            assertEquals(0L, preview.revision)
            assertEquals(1L, drafts.currentDraft?.revision)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            runCurrent()
            assertTrue(drafts.commitRevisions.isEmpty())
            assertTrue(checkNotNull(model.uiState.value.trial).committing)
            if (externalEdit) {
                drafts.simulateExternalEdit { it.copy(revision = it.revision + 1, style = it.style.copy(row = 46)) }
            }
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(1L), drafts.commitRevisions)
            assertEquals("video-1", drafts.currentDraft?.videoSourceId)
            assertEquals(2L, drafts.currentDraft?.revision)
            if (externalEdit) {
                assertNotNull(model.uiState.value.trial?.error)
                assertEquals(original.style.copy(row = 46), drafts.currentDraft?.style)
                assertTrue(templates.used.isEmpty())
            } else {
                assertNull(model.uiState.value.trial)
                assertEquals(preview.previewStyle, drafts.currentDraft?.style)
                assertEquals(2L, model.uiState.value.revision)
                assertEquals(listOf("existing"), templates.used)
            }
        }
    }

    @Test
    fun staleTemplateCommitCannotReplaceAnExternallyEditedProjectOrMarkUsage() {
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            drafts.simulateExternalEdit { it.copy(revision = it.revision + 1, style = it.style.copy(offsetMs = 343)) }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            assertEquals(original.style.copy(offsetMs = 343), drafts.currentDraft?.style)
            assertEquals(1, drafts.commitRevisions.size)
            assertTrue(templates.used.isEmpty())
            model.onEvent(EditorUiEvent.CancelTrial)
            assertEquals(original.style, model.uiState.value.previewStyle)
        }
    }

    @Test
    fun reselectingAfterTemplateConflictUsesTheLatestDraftAndRequiresNewConfirmation() {
        val original = restoredDraft(videoSourceId = null, frameRateFps = 30)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        val range = ExportRange(500_000, 2_500_000, keepContext = false)
        val clip = ProjectClip("outside", "外部片段", range)
        val external = original.copy(
            style = original.style.copy(offsetMs = 343, durationMs = 9_000, videoKeepAudio = false),
            revision = 1L, exportRange = range, frameRateFps = 25, clips = listOf(clip), activeClipId = clip.id,
        )
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            drafts.simulateExternalEdit { external }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            model.onEvent(EditorUiEvent.CancelTrial)
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            assertEquals(external, drafts.currentDraft)
            assertTrue(templates.used.isEmpty())
            val preview = model.uiState.value
            assertEquals(external.style, preview.trial?.base)
            assertEquals(25, preview.trial?.fps)
            assertEquals(343, preview.previewStyle.offsetMs)
            assertEquals(1_343L, preview.timeline.single().timeMs)
            assertEquals("0.343", preview.offsetInput)
            assertEquals("9", preview.durationInput)
            assertEquals(range, preview.exportRange)
            assertEquals(listOf(clip), preview.clips)
            assertEquals(clip.id, preview.activeClipId)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals(listOf(0L, 1L), drafts.commitRevisions)
            assertEquals(listOf("existing"), templates.used)
            val applied = external.copy(style = external.style.copy(background = VideoStyle.BLACK), revision = 2L)
            assertEquals(applied, drafts.currentDraft)
            assertEquals(applied.style, model.uiState.value.style)
            assertEquals(applied.revision, model.uiState.value.revision)
        }
    }

    private fun afterCancelledTemplateConflict(
        verify: suspend TestScope.(EditorViewModel, FakeExports) -> Unit,
    ) {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = null, frameRateFps = 30))
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        exercise(drafts = drafts, templates = templates) { model, exports ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            drafts.simulateExternalEdit { it.copy(revision = it.revision + 1, style = it.style.copy(offsetMs = 343)) }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            model.onEvent(EditorUiEvent.CancelTrial)
            assertEquals(1_000L, model.uiState.value.timeline.single().timeMs)
            verify(model, exports)
        }
    }

    @Test
    fun directExportAfterConflictRequiresConfirmationWithTheRebuiltTimeline() = afterCancelledTemplateConflict { model, exports ->
        val request = EditorUiEvent.StartProjectExport(ExportContent.PureDanmu, ExportScope.Full, Delivery.Separate)
        model.onEvent(request)
        advanceUntilIdle()
        assertTrue("不能用新偏移和旧时间线导出", exports.plans.isEmpty())
        assertFalse(model.uiState.value.exportInProgress)
        assertNotNull(model.uiState.value.projectExportError)
        assertEquals(1_343L, model.uiState.value.timeline.single().timeMs)

        model.onEvent(request)
        assertTrue(model.uiState.value.exportInProgress)
        model.onEvent(request)
        advanceUntilIdle()
        val plan = exports.plans.single()
        assertEquals(343, plan.style.offsetMs)
        assertEquals(1_343L, plan.timeline.single().timeMs)
        assertNull(model.uiState.value.projectExportError)
    }

    @Test
    fun legacyExportAndPermissionRequestsWaitForTheConflictRefresh() = afterCancelledTemplateConflict { model, exports ->
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        assertNotNull(model.uiState.value.exportError)
        assertTrue(model.uiState.value.preparingTimeline)
        model.onEvent(EditorUiEvent.StartProjectExport(
            ExportContent.PureDanmu, ExportScope.Full, Delivery.Separate, ExportPermission.Notifications,
        ))
        advanceUntilIdle()
        assertFalse(model.uiState.value.exportInProgress)
        assertNull(model.uiState.value.permissionToLaunch)
        assertTrue(exports.plans.isEmpty())
        assertNotNull(model.uiState.value.projectExportError)
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertEquals(1_343L, exports.plans.single().timeline.single().timeMs)
        assertNull(model.uiState.value.projectExportError)
        assertNull(model.uiState.value.exportError)
    }

    @Test
    fun retryAfterTemplateConflictDoesNotReopenTheOldBatch() = afterCancelledTemplateConflict { model, exports ->
        model.onEvent(EditorUiEvent.RetryProjectExportItem("old"))
        advanceUntilIdle()
        assertFalse(model.uiState.value.projectExportVisible)
        assertNotNull(model.uiState.value.projectExportError)
        assertTrue(exports.plans.isEmpty())
    }

    @Test
    fun switchingCandidatesAfterConflictChecksTheStoredRevisionAgainBeforeSaving() {
        val original = restoredDraft(videoSourceId = null, revision = 5L)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("first"))
            advanceUntilIdle()
            val restored = original.copy(revision = 2L, style = original.style.copy(offsetMs = 250))
            drafts.simulateExternalEdit { restored }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)

            model.onEvent(EditorUiEvent.PreviewTemplate("second"))
            advanceUntilIdle()
            assertEquals(restored.style, model.uiState.value.trial?.base)
            val newer = restored.copy(revision = 3L, style = restored.style.copy(offsetMs = 500))
            drafts.simulateExternalEdit { newer }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            assertEquals(newer, drafts.currentDraft)
            assertTrue(templates.used.isEmpty())

            model.onEvent(EditorUiEvent.PreviewTemplate("third"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals(listOf(5L, 2L, 3L), drafts.commitRevisions)
            assertEquals(500, drafts.currentDraft?.style?.offsetMs)
            assertEquals(listOf("third"), templates.used)
        }
    }

    @Test
    fun staleStyleEventImmediatelyAfterConflictCannotReplaceExternalEdits() {
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        val external = original.copy(revision = 1L, style = original.style.copy(offsetMs = 343, row = 60))
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            drafts.simulateExternalEdit { external }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.CancelTrial)
            val stale = model.uiState.value.style
            model.onEvent(EditorUiEvent.StyleChanged(stale.copy(videoKeepAudio = !stale.videoKeepAudio)))
            advanceUntilIdle()
            assertEquals(343, drafts.currentDraft?.style?.offsetMs)
            assertEquals(60, drafts.currentDraft?.style?.row)
            assertEquals(drafts.currentDraft?.style, model.uiState.value.style)
            assertNotNull(model.uiState.value.videoNotice)
            val refreshed = model.uiState.value.style
            val edited = refreshed.copy(videoKeepAudio = !refreshed.videoKeepAudio)
            model.onEvent(EditorUiEvent.StyleChanged(edited))
            advanceUntilIdle()
            assertEquals(edited, drafts.currentDraft?.style)
        }
    }

    @Test
    fun editingTextAfterTemplateConflictKeepsExternalStyleAndRange() {
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLACK))
        val external = original.copy(
            revision = 1L, style = original.style.copy(offsetMs = 343, row = 60),
            exportRange = ExportRange(500_000, 2_500_000),
        )
        exercise(drafts = drafts, templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("existing"))
            advanceUntilIdle()
            drafts.simulateExternalEdit { external }
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            model.onEvent(EditorUiEvent.CancelTrial)
            model.onEvent(EditorUiEvent.PickPanel(Panel.Style))
            advanceUntilIdle()
            val text = model.uiState.value.style.text.copy(fontSizePx = 32)
            model.onEvent(EditorUiEvent.TextStyleChanged(text))
            advanceUntilIdle()
            assertEquals(external.style.copy(text = text), drafts.currentDraft?.style)
            assertEquals(external.exportRange, drafts.currentDraft?.exportRange)
            assertEquals(drafts.currentDraft?.revision, model.uiState.value.revision)
            assertTrue(templates.used.isEmpty())
        }
    }

    @Test
    fun preselectionWaitsForANewProjectAndAlbumOnlyProjectProtectsItsVideo() {
        val existing = restoredDraft(source = CommentSource.File("content://existing"), videoSourceId = null)
        val drafts = RecordingDrafts(existing)
        val templates = TrialTemplates(VideoStyle(background = VideoStyle.BLUE))
        exercise(drafts = drafts, videos = ImportableVideos(), templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreselectTemplate("blue"))
            model.onEvent(EditorUiEvent.OpenProject(existing.id))
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals(existing.style, model.uiState.value.style)
            model.onEvent(EditorUiEvent.CreateVideoProject("video-2"))
            advanceUntilIdle()
            val ui = model.uiState.value
            assertEquals(Panel.Template, ui.panel)
            assertEquals("blue", ui.trial?.id)
            assertEquals(VideoStyle.BLUE, ui.previewStyle.background)
            assertEquals(ui.style, drafts.replaced.single().style)
            assertTrue(templates.used.isEmpty())
            model.onEvent(EditorUiEvent.CancelTrial)
            model.onEvent(EditorUiEvent.RemoveVideo)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertTrue(drafts.videoBindings.isEmpty())
        }
    }

    @Test
    fun legacyRatioIsRestoredAsCanvasSubpageAndRangeShortcutIsExplicit() {
        val draft = restoredDraft(videoSourceId = null)
        val handle = SavedStateHandle(mapOf("editor_panel_${draft.id}" to "Ratio"))
        exercise(drafts = RecordingDrafts(draft), savedState = handle) { model, _ ->
            assertEquals(Panel.Canvas, model.uiState.value.panel)
            assertEquals(CanvasTab.Ratio, model.uiState.value.canvasTab)
            model.onEvent(EditorUiEvent.OpenClipRange)
            assertEquals(Panel.Clips, model.uiState.value.panel)
            assertEquals(1L, model.uiState.value.clipRangeRequest)
            model.onEvent(EditorUiEvent.PickPanel(Panel.Clips))
            assertEquals(0L, model.uiState.value.clipRangeRequest)
        }
    }

    @Test
    fun templateTrialIsReadOnlyAndLastSelectionWinsEvenWhenFirstReturnsLate() {
        val drafts = RecordingDrafts()
        val templates = TrialTemplates(VideoStyle(customBackground = CustomBackground(BackgroundImage("draft-slow", 80, 80))))
        exercise(drafts = drafts, templates = templates) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            val original = model.uiState.value.style
            model.onEvent(EditorUiEvent.PreviewTemplate("slow"))
            runCurrent()
            templates.style = VideoStyle(background = VideoStyle.BLUE)
            model.onEvent(EditorUiEvent.PreviewTemplate("new"))
            advanceUntilIdle()
            assertEquals(listOf("draft-slow"), templates.discarded)
            assertEquals(VideoStyle.BLUE, model.uiState.value.previewStyle.background)
            assertEquals(original, model.uiState.value.style)
            assertTrue(drafts.commitRevisions.isEmpty())
            assertTrue(templates.used.isEmpty())
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(exports.plans.isEmpty())
            model.onEvent(EditorUiEvent.PickPanel(Panel.Style))
            assertEquals(original, model.uiState.value.previewStyle)
            assertNull(model.uiState.value.trial)
            model.onEvent(EditorUiEvent.PreviewTemplate("missing"))
            advanceUntilIdle()
            assertNotNull(model.uiState.value.trial?.error)
            assertEquals(original, model.uiState.value.style)
        }
    }

    @Test
    fun confirmedPictureAndReturningToBlueKeepTheProjectTierAndTimeline() {
        val picture = CustomBackground(BackgroundImage("draft-test", 1920, 1080))
        val templates = TrialTemplates(VideoStyle(size = VideoSize.LANDSCAPE_LARGE, offsetMs = -750, customBackground = picture))
        exercise(drafts = RecordingDrafts().apply { persistNew = true }, templates = templates) { model, _ ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(VideoStyle(size = VideoSize.LARGE)))
            model.onEvent(EditorUiEvent.PreviewTemplate("picture"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(listOf("picture"), templates.used)
            assertEquals(picture, model.uiState.value.style.customBackground)
            assertEquals(5_000L, model.uiState.value.timeline.single().timeMs)
            model.onEvent(EditorUiEvent.SolidBackgroundChanged(VideoStyle.BLUE))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, model.uiState.value.style.size)
            assertEquals(VideoStyle.BLUE, model.uiState.value.style.background)
            assertNull(model.uiState.value.style.customBackground)
        }
    }

    @Test
    fun repeatedTemplateTrialsRespectRangeOffsetDurationAndAudioOnImmediateExport() {
        val picture = CustomBackground(BackgroundImage("draft-picture", 1920, 1080))
        val template = VideoStyle(size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000,
            customBackground = picture, videoKeepAudio = true)
        val templates = TrialTemplates(template)
        exercise(drafts = RecordingDrafts().apply { persistNew = true }, templates = templates) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(VideoStyle(size = VideoSize.LARGE, videoKeepAudio = false)))
            model.onEvent(EditorUiEvent.OffsetChanged("-2.5"))
            model.onEvent(EditorUiEvent.DurationChanged("12"))
            val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
            model.onEvent(EditorUiEvent.ExportRangeChanged(range))
            repeat(2) {
                model.onEvent(EditorUiEvent.PreviewTemplate("template"))
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.ConfirmTrial)
                advanceUntilIdle()
                val result = model.uiState.value
                assertEquals(picture, result.style.customBackground)
                assertEquals(VideoSize.LANDSCAPE_MEDIUM, result.style.size)
                assertFalse(result.style.videoKeepAudio)
                assertEquals(-2_500, result.style.offsetMs)
                assertEquals(12_000L, result.durationMs)
                assertEquals(range, result.exportRange)
            }
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            val plan = exports.plans.single()
            assertEquals(range.resolve(model.uiState.value.durationUs), plan.clip)
            assertEquals(1_500_000L, plan.clip.startUs)
            assertEquals(3_400_000L, plan.clip.endUs)
            assertEquals(-2_500, plan.style.offsetMs)
            assertEquals(2_500L, plan.timeline.single().timeMs)
            assertEquals(picture, plan.style.customBackground)
            assertFalse(plan.fullProject)
        }
    }

    @Test
    fun cancellingReplacementKeepsThePreviousProject() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        val project = model.uiState.value.document
        model.openFileFixture("content://blocked")
        testScheduler.runCurrent()
        assertTrue(model.uiState.value.loading)
        model.onEvent(EditorUiEvent.CancelImport)
        advanceUntilIdle()
        assertFalse(model.uiState.value.loading)
        assertEquals(project, model.uiState.value.document)
        assertEquals(CommentSource.File("content://sample"), model.uiState.value.currentSource)
    }

    @Test
    fun retainsTheRangeOnSameSourceAndSubmitsFrozenRangeWhenPermissionReturnsUnchanged() =
        exercise { model, exports ->
            val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ExportRangeChanged(range))
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            assertEquals(range, model.uiState.value.exportRange)
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()
            assertEquals(range.resolve(model.uiState.value.durationUs), exports.plans.single().clip)
        }

    @Test
    fun changingRangeWhileAwaitingPermissionAbortsStaleSnapshot() = exercise { model, exports ->
        val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.ExportRangeChanged(range))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

        model.onEvent(EditorUiEvent.ExportRangeChanged(ExportRange()))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()

        assertTrue("权限等待期间区间变化不得提交旧快照", exports.plans.isEmpty())
        assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
    }

    @Test
    fun projectFrameRateOverridesGlobalPreferenceInRestoredProjectExport() {
        val prefs = FakePreferences().apply { setLegacyFrameRate(24) }
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 60))
        exercise(prefs = prefs, drafts = drafts, videos = AvailableVideos) { model, exports ->
            advanceUntilIdle()
            assertEquals(60, model.uiState.value.frameRateFps)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)
            assertEquals(60, model.uiState.value.outputSpec.fps)
            assertTrue("合法项目帧率不得被改写", drafts.frameRates.isEmpty())

            // 运行期修改其他全局默认/历史全局字段不得影响当前项目帧率。
            prefs.preferences.value = prefs.preferences.value.copy(
                output = prefs.preferences.value.output.copy(frameRateFps = 25),
            )
            prefs.updateDefaults { it }
            advanceUntilIdle()
            assertEquals(60, model.uiState.value.frameRateFps)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)

            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            val plan = exports.plans.single()
            assertEquals(60, plan.frameRateFps)
            assertEquals(60, model.uiState.value.capability.spec?.fps)
        }
    }

    @Test
    fun legacyDraftWithoutFrameRateMigratesToLegacyGlobalPreferenceAndPersistsOnce() {
        val prefs = FakePreferences().apply { setLegacyFrameRate(25) }
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = null))
        exercise(prefs = prefs, drafts = drafts) { model, _ ->
            advanceUntilIdle()

            assertEquals(25, model.uiState.value.frameRateFps)
            assertEquals(25, model.uiState.value.effectiveFrameRateFps)
            assertEquals(listOf("restored" to 25), drafts.frameRates)

            prefs.setLegacyFrameRate(24)
            advanceUntilIdle()
            assertEquals(25, model.uiState.value.effectiveFrameRateFps)
            assertEquals("迁移完成后不得被后续全局配置覆盖", listOf("restored" to 25), drafts.frameRates)
        }
    }

    @Test
    fun legacyDraftWithoutFrameRateOrRecoverableLegacyDefaultsTo30() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = null))
        exercise(drafts = drafts) { model, _ ->
            advanceUntilIdle()

            assertEquals(30, model.uiState.value.frameRateFps)
            assertEquals(30, model.uiState.value.effectiveFrameRateFps)
            assertEquals(listOf("restored" to 30), drafts.frameRates)
        }
    }

    @Test
    fun legacyInvalidFrameRateMigratesByPriorityAndNeverCrashes() {
        val prefs = FakePreferences().apply { setLegacyFrameRate(25) }
        val drafts = listOf(
            restoredDraft(frameRateFps = 29),
            restoredDraft(frameRateFps = null).copy(frameRateFieldState = FrameRateFieldState.InvalidType),
        )
        for ((index, draft) in drafts.withIndex()) {
            val recording = RecordingDrafts(draft)
            exercise(prefs = prefs, drafts = recording) { model, _ ->
                advanceUntilIdle()
                assertEquals("合法历史全局配置优先于默认值", 25, model.uiState.value.frameRateFps)
                assertEquals(ProjectFrameRateStatus.Valid, model.uiState.value.projectFrameRateStatus)
                assertFalse(model.uiState.value.frameRateInvalidType)
                assertEquals(listOf("restored" to 25), recording.frameRates)
            }
        }
        // 历史全局配置非法时回落 30。
        val invalidLegacy = FakePreferences().apply { setLegacyFrameRate(29) }
        val fallback = RecordingDrafts(restoredDraft(frameRateFps = 29))
        exercise(prefs = invalidLegacy, drafts = fallback) { model, _ ->
            advanceUntilIdle()
            assertEquals(30, model.uiState.value.frameRateFps)
            assertEquals(listOf("restored" to 30), fallback.frameRates)
        }
    }

    @Test
    fun changingProjectFrameRatePersistsOnlyForCurrentProject() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts) { model, _ ->
            model.onEvent(EditorUiEvent.FrameRateChanged(24))
            advanceUntilIdle()
            assertEquals(24, model.uiState.value.frameRateFps)
            assertEquals(listOf("restored" to 24), drafts.frameRates)

            model.openFileFixture("content://second")
            advanceUntilIdle()
            assertEquals(30, model.uiState.value.frameRateFps)
            assertEquals(30, model.uiState.value.effectiveFrameRateFps)
            assertNotEquals("restored", model.uiState.value.projectId)
            assertEquals("新项目草稿必须记录默认 30 FPS 且不得继承旧项目帧率", 30, drafts.replaced.single().frameRateFps)
            assertEquals(listOf("restored" to 24), drafts.frameRates)
        }
    }

    @Test
    fun reimportingSameSourcePersistsCurrentProjectFrameRate() {
        val sameSource = CommentSource.File("content://same")
        val drafts = RecordingDrafts(restoredDraft(source = sameSource, frameRateFps = 60))
        exercise(drafts = drafts) { model, _ ->
            model.openFileFixture(sameSource.uri)
            advanceUntilIdle()

            assertEquals(60, model.uiState.value.frameRateFps)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)
            val persisted = drafts.replaced.single()
            assertEquals(60, persisted.frameRateFps)
            assertEquals(model.uiState.value.projectId, persisted.id)
            assertTrue(drafts.frameRates.isEmpty())
        }
    }

    @Test
    fun reimportingSameSourcePreservesMigratedProjectFrameRate() {
        val sameSource = CommentSource.File("content://same")
        val prefs = FakePreferences().apply { setLegacyFrameRate(25) }
        val drafts = RecordingDrafts(restoredDraft(source = sameSource, frameRateFps = null))
        exercise(prefs = prefs, drafts = drafts) { model, _ ->
            model.openFileFixture(sameSource.uri)
            advanceUntilIdle()

            assertEquals(25, model.uiState.value.frameRateFps)
            assertEquals(25, model.uiState.value.effectiveFrameRateFps)
            assertEquals(25, drafts.replaced.single().frameRateFps)
            assertEquals(listOf("restored" to 25), drafts.frameRates)
        }
    }

    @Test
    fun editingNonFrameRateFieldsKeepsSavedProjectFrameRate() {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 60))
        exercise(drafts = drafts) { model, _ ->
            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            model.onEvent(EditorUiEvent.DurationChanged("9"))
            advanceUntilIdle()

            assertEquals(60, model.uiState.value.frameRateFps)
            assertEquals(60, model.uiState.value.effectiveFrameRateFps)
            assertTrue(drafts.frameRates.isEmpty())
        }
    }

    @Test
    fun lateDefaultTextCannotOverwriteANewerTextEdit() {
        val prefs = FakePreferences()
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = null))
        exercise(prefs, drafts = drafts) { model, _ ->
            val gate = CompletableDeferred<Unit>()
            prefs.defaultsGate = gate
            model.onEvent(EditorUiEvent.ApplyDefaultTextStyle)
            runCurrent()
            val edited = model.uiState.value.style.text.copy(fontSizePx = 32)
            model.onEvent(EditorUiEvent.TextStyleChanged(edited))
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(edited, model.uiState.value.style.text)
            assertEquals(edited, drafts.currentDraft?.style?.text)
        }
    }

    @Test
    fun lateDefaultTextCannotOverwriteAConfirmedTemplate() {
        val prefs = FakePreferences()
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        val template = original.style.copy(text = original.style.text.copy(fontSizePx = 32))
        exercise(prefs, drafts = drafts, templates = TrialTemplates(template)) { model, _ ->
            val gate = CompletableDeferred<Unit>()
            prefs.defaultsGate = gate
            model.onEvent(EditorUiEvent.ApplyDefaultTextStyle)
            runCurrent()
            model.onEvent(EditorUiEvent.PreviewTemplate("large"))
            runCurrent()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertEquals(template.text, drafts.currentDraft?.style?.text)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(template.text, model.uiState.value.style.text)
            assertEquals(template.text, drafts.currentDraft?.style?.text)
            assertTrue(drafts.styleEdits.isEmpty())
        }
    }

    @Test
    fun defaultTextReturningDuringTrialCannotChangeItsBaseOrSaveTheDraft() {
        val prefs = FakePreferences()
        val original = restoredDraft(videoSourceId = null)
        val drafts = RecordingDrafts(original)
        exercise(prefs, drafts = drafts, templates = TrialTemplates(VideoStyle(background = VideoStyle.BLUE))) { model, _ ->
            prefs.updateDefaults { it.copy(text = it.text.copy(fontSizePx = 32)) }
            val gate = CompletableDeferred<Unit>()
            prefs.defaultsGate = gate
            model.onEvent(EditorUiEvent.ApplyDefaultTextStyle)
            runCurrent()
            model.onEvent(EditorUiEvent.PreviewTemplate("blue"))
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(VideoStyle.BLUE, model.uiState.value.previewStyle.background)
            assertEquals(original.style, model.uiState.value.style)
            assertEquals(original, drafts.currentDraft)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals(VideoStyle.BLUE, drafts.currentDraft?.style?.background)
        }
    }

    @Test
    fun applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject() {
        val prefs = FakePreferences()
        exercise(prefs) { model, _ ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            val project = model.uiState.value.style.copy(
                size = VideoSize.SMALL, background = VideoStyle.BLUE, offsetMs = -150,
                row = 80, visible = 4, animationMs = 500,
            )
            model.onEvent(EditorUiEvent.StyleChanged(project))
            val updated = ProjectDefaults(text = project.text.copy(nicknameFormat = TextFormat(underline = true)))
            prefs.updateDefaults { updated }
            model.onEvent(EditorUiEvent.ApplyDefaultTextStyle)
            advanceUntilIdle()
            assertEquals(project.copy(text = updated.text), model.uiState.value.style)
            assertEquals(updated, prefs.loadDefaults())
        }
    }

    @Test
    fun paletteCorrectsBothColorsAndDoesNotChangeAnAlreadySubmittedExport() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        val text = model.uiState.value.style.text.copy(
            nicknameColor = 0xffa8e6cf.toInt(), messageColor = 0xffffffff.toInt(),
            messageFormat = TextFormat(italic = true, underline = true),
        )
        model.onEvent(EditorUiEvent.TextStyleChanged(text))
        assertTrue(model.uiState.value.formValid)
        assertEquals(text, model.uiState.value.style.text)
        assertEquals(0xffa8e6cf.toInt(), model.uiState.value.style.nickname)
        assertEquals(0xffffffff.toInt(), model.uiState.value.style.bodyColor)
        advanceUntilIdle()
        assertEquals(VideoStyle.DEFAULT_NICKNAME, exports.plans.single().style.nickname)
        assertEquals(VideoStyle.DEFAULT_BODY_COLOR, exports.plans.single().style.bodyColor)
    }

    @Test
    fun customDurationBeyondFourHoursCannotBeSubmitted() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.DurationChanged("14400.001"))
        assertTrue(model.uiState.value.durationError)
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertTrue(exports.plans.isEmpty())
        model.onEvent(EditorUiEvent.DurationChanged(""))
        assertEquals(8_000L, model.uiState.value.durationMs)
        assertTrue(model.uiState.value.canExport)
    }

    @Test
    fun emptyRegistryAndFailedQueryPermitAllProjectFrameRates() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            exercise(
                declarationQuery = FakeDeclarationQuery { CapabilityQueryResult.QueryFailed },
                registrySource = FixedRegistryVersionSource(emptyRegistry()),
            ) { model, exports ->
                model.openFileFixture("content://sample")
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.FrameRateChanged(fps))
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.Generate(null))
                advanceUntilIdle()
                assertEquals(fps, exports.plans.single().frameRateFps)
                assertNull(exports.plans.single().warningConfirmationToken)
                assertNull(model.uiState.value.exportError)
            }
        }
    }

    @Test
    fun customOutputStillRequiresStoragePermissionAndAllowsRetry() = exercise(
        registrySource = FixedRegistryVersionSource(emptyRegistry()),
    ) { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        val size = VideoFrameSize.Custom(960, 540)
        model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = size)))
        advanceUntilIdle()
        for (granted in listOf(false, true)) {
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Storage))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Storage))
            assertTrue(exports.plans.isEmpty())
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, granted))
            advanceUntilIdle()
            assertFalse(model.uiState.value.awaitingPermission)
            if (!granted) assertTrue(model.uiState.value.exportError.orEmpty().contains("存储权限"))
        }
        assertEquals(size, exports.plans.single().style.size)
    }

    @Test
    fun illegalHistoricalFrameRateMigratesTo30AndAuthorizesExportWithMigratedValue() {
        val drafts = listOf(
            restoredDraft(frameRateFps = 29),
            restoredDraft(frameRateFps = null).copy(frameRateFieldState = FrameRateFieldState.InvalidType),
        )
        for (draft in drafts) {
            val recording = RecordingDrafts(draft)
            exercise(drafts = recording) { model, exports ->
                advanceUntilIdle()
                assertEquals(30, model.uiState.value.frameRateFps)
                assertEquals(30, model.uiState.value.effectiveFrameRateFps)
                assertTrue(model.uiState.value.frameRateAuthorizedForExport)
                assertTrue(model.uiState.value.capabilityPermitsExport)
                assertEquals(listOf("restored" to 30), recording.frameRates)

                model.onEvent(EditorUiEvent.Generate(null))
                advanceUntilIdle()

                val plan = exports.plans.single()
                assertEquals(30, plan.frameRateFps)
                assertFalse(model.uiState.value.submitting)
            }
        }
    }

    @Test
    fun changingStyleWhileAwaitingPermissionAbortsStaleSnapshot() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

        model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(background = VideoStyle.BLUE)))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
        assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
        assertFalse(model.uiState.value.awaitingPermission)
    }

    @Test
    fun changingFrameRateWhileAwaitingPermissionAbortsStaleSnapshot() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

        model.onEvent(EditorUiEvent.FrameRateChanged(60))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
        assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
    }

    @Test
    fun changingExportModeWhileAwaitingPermissionAbortsStaleSnapshot() {
        val drafts = RecordingDrafts(restoredDraft(exportMode = null))
        exercise(drafts = drafts, videos = ImportableVideos()) { model, exports ->
            advanceUntilIdle()
            assertEquals(ExportMode.Composition, model.uiState.value.effectiveExportMode)
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.PureDanmu))
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue(exports.plans.isEmpty())
            assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
        }
    }

    @Test
    fun projectSwitchAttemptWhileAwaitingPermissionIsIgnored() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

        model.onEvent(EditorUiEvent.ImportRecent(RecentImport("其他项目", CommentSource.File("content://other"))))
        advanceUntilIdle()
        assertEquals(CommentSource.File("content://sample"), model.uiState.value.currentSource)
        assertTrue(model.uiState.value.awaitingPermission)

        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()
        assertEquals(1, exports.plans.size)
    }

    @Test
    fun registryChangeWhileAwaitingPermissionDoesNotBlockSubmit() {
        val source = FixedRegistryVersionSource(permissiveRegistry())
        exercise(registrySource = source) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            source.currentSnapshot = emptyRegistry()
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertEquals(1, exports.plans.size)
            assertNull(model.uiState.value.exportError)
            assertFalse(model.uiState.value.awaitingPermission)
        }
    }

    @Test
    fun environmentChangeWhileAwaitingPermissionDoesNotBlockSubmit() {
        val collector = FakeEnvironmentCollector()
        val declaration = FakeDeclarationQuery()
        exercise(environmentCollector = collector, declarationQuery = declaration) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            collector.next = DeviceEnvironmentCollection(
                DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                EnvironmentResolution.Ready(
                    DeviceEnvironmentFingerprint("changed", listOf(encoderA), "1.11.1", 1),
                ),
            )
            declaration.next = { CapabilityQueryResult.Unsupported }
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertEquals(1, exports.plans.size)
            assertNull(model.uiState.value.exportError)
        }
    }

    @Test
    fun pendingEnvironmentCollectionDoesNotDelayExport() {
        val collector = FakeEnvironmentCollector().apply { gate = CompletableDeferred() }
        exercise(environmentCollector = collector) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            collector.gate?.complete(Unit)
        }
    }

    private val replayLink = "https://h5.48.cn/2019appshare/memberLiveShare/?id=123456"

    private val otherReplayLink = "https://h5.48.cn/2019appshare/memberLiveShare/?id=777"

    @Test
    fun fileSourceDoesNotEnableReplayDownload() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        assertFalse(model.uiState.value.replayDownloadable)
    }

    @Test
    fun linkSourceEnablesReplayDownloadAndResolveFlow() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            assertTrue(model.uiState.value.replayDownloadable)
            // P2：导入时 best-effort 解析回放并填充 replayInfo。
            assertEquals("123456", model.uiState.value.replayInfo?.liveId)

            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            assertFalse(model.uiState.value.replayResolving)
            assertEquals("标题_主播", model.uiState.value.replaySource?.displayName)

            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(null, model.uiState.value.replaySource)
            assertEquals(1, downloads.submitted.size)
        }
    }

    @Test
    fun replayDownloadIsIsolatedToTheCurrentProject() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()

            downloads.state.value = ReplayDownloadState.Interrupted("replay-999", resumable = true)
            advanceUntilIdle()
            assertEquals(ReplayDownloadState.Idle, model.uiState.value.replayDownload)

            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = true)
            advanceUntilIdle()
            assertEquals(
                ReplayDownloadState.Interrupted("replay-123456", resumable = true),
                model.uiState.value.replayDownload,
            )
        }
    }

    @Test
    fun resumeReplayDownloadSubmitsThePersistedReplayInfoWithoutReparsing() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            val resolvedBefore = downloads.resolved.size

            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = true)
            advanceUntilIdle()

            model.onEvent(EditorUiEvent.ResumeReplayDownload)
            advanceUntilIdle()

            // 不重新解析，直接用持久化的 replayInfo 提交。
            assertEquals(resolvedBefore, downloads.resolved.size)
            assertEquals(1, downloads.submitted.size)
            assertEquals("123456", downloads.submitted.first().liveId)
        }
    }

    @Test
    fun redownloadReplayFromNeedsReparseUsesExplicitRedownloadPath() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()

            // 中断任务分片不可续传：必须落到“重新下载”，且提交走 redownload 而不是严格续传提交。
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            assertTrue(model.uiState.value.replayResume is ReplayResumeState.NeedsReparse)

            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            // 重新解析来源并展示显式确认弹窗。
            assertEquals(ReplayDownloadState.Idle, model.uiState.value.replayDownload)
            val resolvedSource = model.uiState.value.replaySource
            assertTrue("重新下载必须重新解析来源", resolvedSource != null)

            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.redownloads.size)
            assertEquals(0, downloads.submitted.size)
        }
    }

    @Test
    fun redownloadWithManualVideoNeverClearsProtectionOrAutoReplaces() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(
            restoredDraft(
                videoSourceId = "video-2",
                source = CommentSource.Link(replayLink),
                videoSelection = VideoSelection.ManualReplace,
            ),
        )
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            assertEquals("重新解析期间手动素材保持不变", "video-2", model.uiState.value.video?.id)
            assertNotNull(model.uiState.value.replaySource)
            assertTrue("重新解析不得改写手动素材绑定", drafts.videoBindings.isEmpty())

            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.redownloads.size)
            assertTrue("提交重新下载不得清除手动保护", drafts.videoBindings.isEmpty())
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)

            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("完成回调不得覆盖手动素材", "video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun reusableReplayAssetDoesNotSilentlyReplaceManualSelectionAndDismissKeepsBinding() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            reusableAssetIdValue = "replay-video"
        }
        val drafts = RecordingDrafts(
            restoredDraft(
                videoSourceId = "video-2",
                source = CommentSource.Link(replayLink),
                videoSelection = VideoSelection.ManualPick,
            ),
        )
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            assertEquals("已有可复用文件也不得自动替换手动素材", "video-2", model.uiState.value.video?.id)
            assertNotNull("显式重新下载仍需确认来源", model.uiState.value.replaySource)
            assertTrue("不得静默改写手动绑定", drafts.videoBindings.isEmpty())

            model.onEvent(EditorUiEvent.DismissReplayConfirm)
            advanceUntilIdle()
            assertTrue("取消确认框不得提交下载", downloads.redownloads.isEmpty())
            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualPick, drafts.currentDraft?.videoSelection)
            assertTrue(drafts.videoBindings.isEmpty())
        }
    }

    @Test
    fun replaySubmitFailureKeepsOriginalBindingUnchanged() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            submitError = IllegalStateException("service start failed")
        }
        val drafts = RecordingDrafts(
            restoredDraft(
                videoSourceId = null,
                source = CommentSource.Link(replayLink),
                videoSelection = VideoSelection.Removed,
            ),
        )
        exercise(
            drafts = drafts,
            videos = ImportableVideos(listOf("replay-video").associateWith { availableVideo(it) }),
            replayDownloads = downloads,
        ) { model, _ ->
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.replaySource)
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.submitted.size)
            assertTrue("提交失败不得改写原视频绑定", drafts.videoBindings.isEmpty())
            assertEquals(VideoSelection.Removed, drafts.currentDraft?.videoSelection)
            assertNotNull(model.uiState.value.replayError)
        }
    }

    @Test
    fun redownloadSubmitFailureKeepsManualBinding() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            redownloadError = IllegalStateException("service start failed")
        }
        val drafts = RecordingDrafts(
            restoredDraft(
                videoSourceId = "video-2",
                source = CommentSource.Link(replayLink),
                videoSelection = VideoSelection.ManualReplace,
            ),
        )
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.redownloads.size)
            assertTrue("重新下载提交失败不得改写原视频绑定", drafts.videoBindings.isEmpty())
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
            assertEquals("video-2", model.uiState.value.video?.id)
            assertNotNull(model.uiState.value.replayError)
        }
    }

    @Test
    fun manualChangeDuringRedownloadResolveAndDownloadIsNeverOverwritten() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val gate = CompletableDeferred<Unit>()
        downloads.resolveGate = gate
        val drafts = RecordingDrafts(
            restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)),
        )
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            assertTrue(model.uiState.value.replayResolving)

            // 重新解析期间用户手动更换素材。
            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals("重新解析结果不得替换手动素材", "video-2", model.uiState.value.video?.id)
            assertNotNull(model.uiState.value.replaySource)

            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.redownloads.size)
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("旧下载完成回调不得覆盖新素材选择", "video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun redownloadCompletionBeforeProjectSwitchDoesNotBindIntoOtherProject() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        val draftA = restoredDraft(
            videoSourceId = "video-2",
            source = CommentSource.Link(replayLink),
            videoSelection = VideoSelection.ManualReplace,
        ).copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Interrupted("replay-123456", resumable = false)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.RedownloadReplay)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.redownloads.size)

            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("项目B", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            assertNotEquals("project-a", model.uiState.value.projectId)
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "A 回放.mp4", 2_048L)
            advanceUntilIdle()
            assertNull("项目 B 不得被 A 的重新下载结果污染", model.uiState.value.video)

            val entryA = model.uiState.value.recentImports.first { it.projectId == "project-a" }
            model.onEvent(EditorUiEvent.ImportRecent(entryA))
            advanceUntilIdle()
            assertEquals("project-a", model.uiState.value.projectId)
            assertEquals("返回 A 后仍保留手动素材", "video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun cancelReplayDownloadDoubleClickIsDeduplicatedPerTask() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            val source = ReplayMediaSource(
                liveId = "123456",
                playlistUrl = "https://idol-vod.48.cn/x.m3u8",
                title = "标题",
                streamerName = "主播",
                startedAtMs = 0L,
            )
            downloads.state.value = ReplayDownloadState.Working(
                id = "replay-123456",
                source = source,
                progress = ReplayDownloadProgress(ReplayDownloadStage.Downloading),
            )
            advanceUntilIdle()

            model.onEvent(EditorUiEvent.CancelReplayDownload)
            model.onEvent(EditorUiEvent.CancelReplayDownload)
            advanceUntilIdle()
            assertEquals(listOf("replay-123456"), downloads.cancelled)
        }
    }

    @Test
    fun rapidReplayProjectSwitchKeepsDownloadCardBoundToCurrentProject() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            val source = ReplayMediaSource(
                liveId = "123456",
                playlistUrl = "https://idol-vod.48.cn/x.m3u8",
                title = "标题",
                streamerName = "主播",
                startedAtMs = 0L,
            )
            downloads.state.value = ReplayDownloadState.Working(
                id = "replay-123456",
                source = source,
                progress = ReplayDownloadProgress(ReplayDownloadStage.Downloading),
            )
            advanceUntilIdle()
            assertTrue(model.uiState.value.replayDownload is ReplayDownloadState.Working)

            // 快速切到另一场回放项目：本项目的下载进度不得串入。
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("另一场回放", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            assertEquals(ReplayDownloadState.Idle, model.uiState.value.replayDownload)

            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            assertTrue(model.uiState.value.replayDownload is ReplayDownloadState.Working)
        }
    }

    @Test
    fun deletingTheCurrentReplayProjectDiscardsItsDownloadTask() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()

            model.onEvent(EditorUiEvent.DeleteCurrentProject)
            advanceUntilIdle()

            // P4：删除项目时丢弃该回放的下载任务，释放分片目录与快照。
            assertEquals(listOf("replay-123456"), downloads.discarded)
        }
    }

    @Test
    fun deletingAnotherRecentReplayProjectReleasesItsDownloadTask() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("另一场回放", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()

            // 首页列表删除的是「另一场回放」的记录，当前项目不用这个任务，应当释放分片。
            model.onEvent(EditorUiEvent.DeleteRecentProject(CommentSource.Link(otherReplayLink)))
            advanceUntilIdle()

            assertEquals(listOf("replay-777"), downloads.discarded)
            assertTrue(
                model.uiState.value.recentImports.none { it.source == CommentSource.Link(otherReplayLink) },
            )
        }
    }

    @Test
    fun openingARecentProjectKeepsItsLastEditedTimeAndOrder() {
        val first = CommentSource.File("content://first")
        val second = CommentSource.File("content://second")
        val recent = FakeRecent(listOf(RecentImport("旧项目", first), RecentImport("样例", second)))
        exercise(recent = recent) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("旧项目", first)))
            advanceUntilIdle()

            // 只是打开、没有改动项目配置：不写入编辑时间，旧记录顺序保持稳定。
            val entries = model.uiState.value.recentImports
            assertEquals(listOf("旧项目", "样例"), entries.map { it.displayName })
            assertTrue(entries.all { it.lastEditedAt == null })
        }
    }

    @Test
    fun editingAProjectStampsItsLastEditedTime() {
        val source = CommentSource.File("content://first")
        val recent = FakeRecent(listOf(RecentImport("旧项目", source)))
        exercise(recent = recent) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("旧项目", source)))
            advanceUntilIdle()
            assertEquals(null, recent.all.single().lastEditedAt)

            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            advanceUntilIdle()

            val entry = recent.all.single()
            assertEquals(entry.lastEditedAt, model.uiState.value.recentImports.single().lastEditedAt)
            assertNotNull(entry.lastEditedAt)
        }
    }

    @Test
    fun importedLinkSharesOneNameBetweenTheProjectAndItsRecentRow() {
        exercise(replayDownloads = FakeReplayDownloads(downloadables = setOf(replayLink))) { model, _ ->
            model.onEvent(EditorUiEvent.AddressChanged(replayLink))
            model.onEvent(EditorUiEvent.ImportLink)
            advanceUntilIdle()

            val entry = model.uiState.value.recentImports.single {
                it.source == CommentSource.Link(replayLink)
            }
            assertEquals(model.uiState.value.sourceName, entry.displayName)
            // 新项目默认 16:9，副标题的比例随之写入最近记录。
            assertEquals("16:9", entry.aspectLabel)
        }
    }

    @Test
    fun rawLrcAddressIsRejectedAtTheImportEntry() {
        exercise { model, _ ->
            model.onEvent(EditorUiEvent.AddressChanged("https://live.example/replay.lrc"))
            model.onEvent(EditorUiEvent.ImportLink)
            advanceUntilIdle()

            assertTrue(model.uiState.value.linkError)
            assertEquals("请输入有效的口袋48成员直播分享链接", model.uiState.value.importError)
            assertTrue(model.uiState.value.recentImports.isEmpty())
            assertNull(model.uiState.value.document)
        }
    }

    @Test
    fun reopeningAProjectWithAnAvailableVideoRestoresCompositionExportMode() = exercise(
        drafts = RestoredDraft,
        videos = AvailableVideos,
    ) { model, _ ->
        val state = model.uiState.value

        assertNotNull(state.video)
        assertEquals(ExportMode.Composition, state.exportMode)
        assertEquals(ExportMode.Composition, state.effectiveExportMode)
    }

    @Test
    fun reopeningAProjectWhoseVideoIsGoneKeepsPureDanmuExportMode() = exercise(
        drafts = RestoredDraft,
        videos = MissingVideos,
    ) { model, _ ->
        val state = model.uiState.value

        assertNull(state.video)
        assertEquals(ExportMode.PureDanmu, state.exportMode)
    }

    @Test
    fun reopeningAProjectRestoresTheManuallyChosenExportMode() {
        val drafts = RecordingDrafts(restoredDraft(exportMode = ExportMode.PureDanmu))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            val state = model.uiState.value

            assertNotNull(state.video)
            assertEquals(ExportMode.PureDanmu, state.exportMode)
            assertEquals(ExportMode.PureDanmu, state.effectiveExportMode)
            // 恢复草稿本身不视为用户修改，不应回写。
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun changingExportModePersistsTheManualChoice() {
        val drafts = RecordingDrafts(restoredDraft())
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            assertEquals(ExportMode.Composition, model.uiState.value.exportMode)

            model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.PureDanmu))
            advanceUntilIdle()

            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)
            assertEquals(listOf(ExportMode.PureDanmu), drafts.exportModes)
        }
    }

    @Test
    fun changingToAnUnavailableExportModeDoesNotPersist() {
        val drafts = RecordingDrafts()
        exercise(drafts = drafts) { model, _ ->
            model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.Composition))
            advanceUntilIdle()

            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun localVideoCreatesAnEditableDraftWithoutComments() {
        val drafts = RecordingDrafts()
        exercise(drafts = drafts, videos = ImportableVideos()) { model, _ ->
            model.onEvent(EditorUiEvent.CreateVideoProject("video-2"))
            advanceUntilIdle()
            val current = model.uiState.value
            assertEquals(current.projectId, drafts.replaced.single().id)
            assertEquals("video-2", drafts.replaced.single().videoSourceId)
            assertTrue(current.document!!.comments.isEmpty())
            assertEquals(ExportMode.Composition, current.effectiveExportMode)
            assertTrue(current.canExport)
        }
    }

    @Test
    fun reopeningCurrentLiveIdKeepsTheDraftAndVideo() {
        val draft = restoredDraft(exportMode = ExportMode.PureDanmu, source = CommentSource.Link(replayLink))
        val drafts = RecordingDrafts(draft)
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.AddressChanged("123456"))
            model.onEvent(EditorUiEvent.ImportLink)
            advanceUntilIdle()
            assertEquals(draft.id, model.uiState.value.projectId)
            assertEquals("video-1", model.uiState.value.video?.id)
            assertEquals(1, model.uiState.value.importRevision)
            assertTrue(drafts.replaced.isEmpty())
        }
    }

    @Test
    fun replacingTheVideoKeepsTheManuallyChosenExportMode() {
        val drafts = RecordingDrafts(restoredDraft(exportMode = ExportMode.PureDanmu))
        exercise(drafts = drafts, videos = ImportableVideos()) { model, _ ->
            assertEquals("video-1", model.uiState.value.video?.id)
            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)

            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()

            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)
            // 保持的是已保存的手动选择，不应被默认值覆盖写回。
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun replacingTheVideoFallsBackToTheDefaultWhenTheChosenModeIsUnavailable() {
        val videos = ImportableVideos(
            mapOf(
                "video-1" to availableVideo("video-1"),
                "video-2" to availableVideo("video-2", access = VideoAssetAccess.Unavailable),
            ),
        )
        val drafts = RecordingDrafts(restoredDraft(exportMode = ExportMode.Composition))
        exercise(drafts = drafts, videos = videos) { model, _ ->
            assertEquals(ExportMode.Composition, model.uiState.value.exportMode)

            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()

            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun replacingTheVideoWithoutAManualChoiceUsesTheDefaultExportMode() {
        val drafts = RecordingDrafts(restoredDraft(exportMode = null))
        exercise(drafts = drafts, videos = ImportableVideos()) { model, _ ->
            assertEquals(ExportMode.Composition, model.uiState.value.exportMode)

            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()

            assertEquals(ExportMode.Composition, model.uiState.value.exportMode)
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun adoptingADownloadedReplayKeepsTheManuallyChosenExportMode() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(
            restoredDraft(exportMode = ExportMode.PureDanmu, source = CommentSource.Link(replayLink)),
        )
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)

            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-2", "回放.mp4", 1_024L)
            advanceUntilIdle()

            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)
            assertTrue(drafts.exportModes.isEmpty())
        }
    }

    @Test
    fun reopeningRecentProjectsKeepsStableProjectIdentityAndLocatesByProjectId() {
        val drafts = RecordingDrafts()
        exercise(drafts = drafts) { model, _ ->
            val firstSource = CommentSource.File("content://first")
            val secondSource = CommentSource.File("content://second")
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("第一场", firstSource)))
            advanceUntilIdle()
            val firstId = checkNotNull(model.uiState.value.projectId)
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("第二场", secondSource)))
            advanceUntilIdle()
            val secondId = checkNotNull(model.uiState.value.projectId)
            assertNotEquals(firstId, secondId)
            assertEquals(firstId, model.uiState.value.recentImports.first { it.source == firstSource }.projectId)
            assertEquals(secondId, model.uiState.value.recentImports.first { it.source == secondSource }.projectId)

            val firstEntry = model.uiState.value.recentImports.first { it.source == firstSource }
            model.onEvent(EditorUiEvent.ImportRecent(firstEntry))
            advanceUntilIdle()
            assertEquals(firstId, model.uiState.value.projectId)
            assertEquals(2, model.uiState.value.recentImports.size)
            assertEquals(listOf(firstId, secondId), drafts.replaced.map { it.id })

            // 已有 AI 任务携带项目 ID 时可定位回对应项目，不新建副本或重复最近记录。
            model.onEvent(EditorUiEvent.OpenProject(secondId))
            advanceUntilIdle()
            assertEquals(secondId, model.uiState.value.projectId)
            assertEquals(2, model.uiState.value.recentImports.size)
        }
    }

    @Test
    fun localVideoProjectCanBeReopenedAfterSwitchingProjects() {
        val drafts = RecordingDrafts()
        val videos = ImportableVideos()
        exercise(drafts = drafts, videos = videos) { model, _ ->
            model.onEvent(EditorUiEvent.CreateVideoProject("video-1"))
            advanceUntilIdle()
            val first = checkNotNull(model.uiState.value.projectId)
            val entry = model.uiState.value.recentImports.single { it.projectId == first }
            assertEquals(CommentSource.VideoProject(first), entry.source)
            model.onEvent(EditorUiEvent.CreateVideoProject("video-2"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ImportRecent(entry))
            advanceUntilIdle()
            assertEquals(first, model.uiState.value.projectId)
            assertEquals("video-1", model.uiState.value.video?.id)
            assertEquals(2, drafts.replaced.size)
        }
    }

    @Test
    fun removingVideoKeepsAssetAvailableToOtherConsumers() {
        val videos = ImportableVideos()
        val drafts = RecordingDrafts(restoredDraft())
        exercise(drafts = drafts, videos = videos) { model, _ ->
            model.onEvent(EditorUiEvent.RemoveVideo)
            advanceUntilIdle()
            assertNull(model.uiState.value.video)
            assertTrue(drafts.videoRefs.contains("restored" to null))
            assertTrue(videos.removed.isEmpty())
        }
    }

    @Test
    fun linkImportLoadsDanmakuWithoutLoginOrDownloadingReplay() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            resolveError = IllegalStateException("offline")
        }
        exercise(replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.AddressChanged(replayLink))
            model.onEvent(EditorUiEvent.ImportLink)
            advanceUntilIdle()
            val state = model.uiState.value
            assertEquals(1, state.document?.comments?.size)
            assertTrue(state.recentImports.any { it.source == CommentSource.Link(replayLink) })
            assertNull(state.video)
            assertTrue("仅导入弹幕时不得提交整场回放下载", downloads.submitted.isEmpty())
        }
    }

    @Test
    fun linkProjectReusesExistingReplayAssetWithoutDownloadingAgain() {
        val reused = availableVideo("video-reuse", sourceId = "replay:123456")
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            reusableAssetIdValue = reused.id
        }
        val drafts = RecordingDrafts()
        val videos = ImportableVideos(mapOf(reused.id to reused))
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("回放", CommentSource.Link(replayLink))))
            advanceUntilIdle()
            val state = model.uiState.value
            assertEquals(reused.id, state.video?.id)
            assertEquals(ExportMode.Composition, state.effectiveExportMode)
            assertEquals(reused.id, drafts.replaced.single().videoSourceId)
            assertTrue("已有有效下载时不得重复提交下载", downloads.submitted.isEmpty())
        }
    }

    @Test
    fun replayDownloadActionReusesExistingAssetWithoutResolvingOrSubmitting() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            reusableAssetIdValue = "video-2"
        }
        val drafts = RecordingDrafts(restoredDraft(source = CommentSource.Link(replayLink)))
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertTrue(downloads.resolved.isEmpty())
            assertTrue(downloads.submitted.isEmpty())
            assertTrue(drafts.videoRefs.contains("restored" to "video-2"))
        }
    }

    @Test
    fun manualReplacementWinsBeforeReplayCompletion() = checkLateReplay(false)

    @Test
    fun manualReplacementWinsDuringReplayVerification() = checkLateReplay(true)

    private fun checkLateReplay(replaceDuringVerification: Boolean) {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(
            restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)),
        )
        val videos = ImportableVideos(listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) })
        val gate = CompletableDeferred<Unit>()
        videos.replayVerification = gate
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            val saved = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            if (replaceDuringVerification) {
                downloads.state.value = saved
                runCurrent()
            }
            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()
            if (!replaceDuringVerification) downloads.state.value = saved
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals("restored" to "video-2", drafts.videoRefs.last())
        }
    }

    @Test
    fun replayCompletedByAnotherInitiatorIsAdoptedIntoBoundProject() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(restoredDraft(source = CommentSource.Link(replayLink)))
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-2", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertTrue(drafts.videoRefs.contains("restored" to "video-2"))
        }
    }

    @Test
    fun savedReplayAlreadyBoundToProjectIsNotAdoptedOrRewrittenAgain() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-1", "回放.mp4", 1_024L)
        val drafts = RecordingDrafts(
            restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)),
        )
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            assertEquals("video-1", model.uiState.value.video?.id)
            advanceUntilIdle()
            assertTrue("已绑定同一素材时不得重复写入回放绑定", drafts.videoBindings.isEmpty())
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "片段", ExportRange(1_000_000L, 2_000_000L)),
                    requestId = "after-replay",
                ),
            )
            advanceUntilIdle()
            assertTrue(model.uiState.value.clipOperationResult?.success == true)
        }
    }

    @Test
    fun manualReplacementIsPersistedAndSurvivesForceStopRestore() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(
            restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)),
        )
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        // 手动替换并等待项目级容器落盘。
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(
                Triple("restored", "video-2", VideoSelection.ManualReplace),
                drafts.videoBindings.last(),
            )
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
        // 强制停止后全新进程：没有 SavedStateHandle，仍从项目级存储恢复手动保护。
        exercise(
            drafts = drafts,
            videos = videos,
            replayDownloads = downloads,
            savedState = SavedStateHandle(),
        ) { model, _ ->
            assertEquals("video-2", model.uiState.value.video?.id)
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("迟到的回放不得覆盖强停前的手动替换", "video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun removedVideoStaysRemovedAfterRestartUntilExplicitRedownloadRestoresBinding() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(
            restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)),
        )
        val videos = ImportableVideos(
            listOf("video-1", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.RemoveVideo)
            advanceUntilIdle()
            assertNull(model.uiState.value.video)
            assertEquals(Triple("restored", null, VideoSelection.Removed), drafts.videoBindings.last())
            assertEquals(VideoSelection.Removed, drafts.currentDraft?.videoSelection)
        }
        // 强停重启后旧下载完成，也不得自动挂回已主动移除的素材。
        exercise(
            drafts = drafts,
            videos = videos,
            replayDownloads = downloads,
            savedState = SavedStateHandle(),
        ) { model, _ ->
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertNull("主动移除后不得自动重新绑定旧素材", model.uiState.value.video)
            assertEquals(VideoSelection.Removed, drafts.currentDraft?.videoSelection)
            downloads.state.value = ReplayDownloadState.Idle

            // 用户明确重新下载：解除手动保护并允许完成后恢复关联。
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            assertNotNull(model.uiState.value.replaySource)
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.submitted.size)
            assertEquals(Triple("restored", null, VideoSelection.Automatic), drafts.videoBindings.last())
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("replay-video", model.uiState.value.video?.id)
            assertEquals(VideoSelection.Automatic, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun manualBindingAndAutomaticBindingAreIsolatedAcrossProjectSwitch() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        val draftA = restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink))
            .copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        val videos = ImportableVideos(
            listOf("video-1", "video-2", "replay-video").associateWith { availableVideo(it) },
        )
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ReplaceVideo)
            assertTrue(model.takeVideoPick(VideoPick.Replace))
            model.onEvent(EditorUiEvent.VideoPicked("video-2"))
            advanceUntilIdle()
            assertEquals(Triple("project-a", "video-2", VideoSelection.ManualReplace), drafts.videoBindings.last())

            // 切换到项目 B：自动关联独立生效，不被 A 的手动状态影响。
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("项目B", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            val projectB = checkNotNull(model.uiState.value.projectId)
            assertNotEquals("project-a", projectB)
            assertNull(model.uiState.value.video)
            downloads.state.value = ReplayDownloadState.Saved("replay-777", "replay-video", "B 回放.mp4", 2_048L)
            advanceUntilIdle()
            assertEquals("项目 B 自动关联回放", "replay-video", model.uiState.value.video?.id)

            // 返回项目 A：恢复其持久手动选择；A 的迟到回放仍被阻止。
            val entryA = model.uiState.value.recentImports.first { it.projectId == "project-a" }
            model.onEvent(EditorUiEvent.ImportRecent(entryA))
            advanceUntilIdle()
            assertEquals("project-a", model.uiState.value.projectId)
            assertEquals("video-2", model.uiState.value.video?.id)
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "A 回放.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            assertEquals(VideoSelection.ManualReplace, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun replayCompletedWhileEditingAnotherProjectIsAdoptedAfterReturningAndRestart() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        val draftA = restoredDraft(videoSourceId = null, source = CommentSource.Link(replayLink))
            .copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        val videos = ImportableVideos(listOf("replay-video").associateWith { availableVideo(it) })
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            assertEquals("project-a", model.uiState.value.projectId)
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            assertEquals(1, downloads.submitted.size)

            // 下载期间切换到项目 B；A 的回放完成后不得把素材或状态写入 B。
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("项目B", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            val projectB = checkNotNull(model.uiState.value.projectId)
            assertNotEquals("project-a", projectB)
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "A 回放.mp4", 2_048L)
            advanceUntilIdle()
            assertNull("项目 B 不得被 A 的异步下载结果污染", model.uiState.value.video)

            // 返回项目 A：补一次自动关联，并持久化引用。
            val entryA = model.uiState.value.recentImports.first { it.projectId == "project-a" }
            model.onEvent(EditorUiEvent.ImportRecent(entryA))
            advanceUntilIdle()
            assertEquals("project-a", model.uiState.value.projectId)
            assertEquals("replay-video", model.uiState.value.video?.id)
            assertEquals(Triple("project-a", "replay-video", VideoSelection.Automatic), drafts.videoBindings.last())
            assertEquals("replay-video", drafts.currentDraft?.videoSourceId)
        }
        // 强制停止后从旧任务入口重新进入（全新 SavedStateHandle）：直接恢复已关联素材。
        exercise(
            drafts = drafts,
            videos = videos,
            replayDownloads = downloads,
            savedState = SavedStateHandle(),
        ) { model, _ ->
            assertEquals("project-a", model.uiState.value.projectId)
            assertEquals("replay-video", model.uiState.value.video?.id)
        }
    }

    @Test
    fun restoredLegacyVideoSurvivesCompletedReplayForSameLink() {
        val record = JSONObject().put("video", "video-1")
        val draft = restoredDraft(videoSourceId = record.getString("video"), source = CommentSource.Link(replayLink))
            .copy(videoSelection = ProjectDraftRecordRules.videoSelection(record))
        val drafts = RecordingDrafts(draft)
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            state.value = ReplayDownloadState.Saved("replay-123456", "video-2", "A.mp4", 1_024L)
        }
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            advanceUntilIdle()
            assertEquals("video-1", model.uiState.value.video?.id)
            assertTrue(drafts.videoBindings.isEmpty())
        }
    }

    @Test
    fun indexedReplayDoesNotUndoExplicitRemovalOnRestore() {
        val draft = restoredDraft(videoSourceId = null, source = CommentSource.Link(replayLink))
            .copy(videoSelection = VideoSelection.Removed)
        val drafts = RecordingDrafts(draft)
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink)).apply {
            reusableAssetIdValue = "video-1"
        }
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            advanceUntilIdle()
            assertNull(model.uiState.value.video)
            assertTrue(drafts.videoBindings.isEmpty())
        }
    }

    @Test
    fun returningToProjectFindsIndexedReplayAfterAnotherDownloadReplacesSharedState() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink, otherReplayLink))
        val draft = restoredDraft(videoSourceId = null, source = CommentSource.Link(replayLink))
        val drafts = RecordingDrafts(draft)
        exercise(drafts = drafts, videos = ImportableVideos(), replayDownloads = downloads) { model, _ ->
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("B", CommentSource.Link(otherReplayLink))))
            advanceUntilIdle()
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "video-1", "A.mp4", 1_024L)
            advanceUntilIdle()
            downloads.state.value = ReplayDownloadState.Saved("replay-777", "video-2", "B.mp4", 1_024L)
            advanceUntilIdle()
            assertEquals("video-2", model.uiState.value.video?.id)
            downloads.reusableAssetIdValue = "video-1"
            val entry = model.uiState.value.recentImports.first { it.projectId == draft.id }
            model.onEvent(EditorUiEvent.ImportRecent(entry))
            advanceUntilIdle()
            assertEquals("video-1", model.uiState.value.video?.id)
            assertEquals(Triple(draft.id, "video-1", VideoSelection.Automatic), drafts.videoBindings.last())
            assertTrue(downloads.submitted.isEmpty())
        }
    }

    @Test
    fun removingVideoDuringReplayVerificationIsNotOverwritten() {
        val downloads = FakeReplayDownloads(downloadables = setOf(replayLink))
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1", source = CommentSource.Link(replayLink)))
        val videos = ImportableVideos(listOf("video-1", "replay-video").associateWith { availableVideo(it) })
        val gate = CompletableDeferred<Unit>()
        videos.replayVerification = gate
        exercise(drafts = drafts, videos = videos, replayDownloads = downloads) { model, _ ->
            assertEquals("video-1", model.uiState.value.video?.id)
            model.onEvent(EditorUiEvent.ResolveReplayVideo)
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmReplayDownload)
            advanceUntilIdle()
            downloads.state.value = ReplayDownloadState.Saved("replay-123456", "replay-video", "回放.mp4", 1_024L)
            runCurrent()
            model.onEvent(EditorUiEvent.RemoveVideo)
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            assertNull("移除后回放异步校验完成不得挂回", model.uiState.value.video)
            assertEquals(VideoSelection.Removed, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun pickPanelKeepsProjectStateAndRestoresPanelAfterRecreation() {
        val savedState = SavedStateHandle()
        val draft = restoredDraft(source = CommentSource.File("content://a")).copy(
            id = "project-a",
            clips = listOf(ProjectClip("clip-1", "第一段", ExportRange(1_000_000, 3_000_000), true)),
        )
        val firstDrafts = RecordingDrafts(draft)
        exercise(drafts = firstDrafts, savedState = savedState) { model, _ ->
            val initial = model.uiState.value
            assertEquals(Panel.Style, initial.panel)
            model.onEvent(EditorUiEvent.OffsetChanged("1.5"))
            model.onEvent(EditorUiEvent.ExportRangeChanged(ExportRange(500_000, 3_000_000)))
            Panel.entries.forEach { panel ->
                model.onEvent(EditorUiEvent.PickPanel(panel))
                advanceUntilIdle()
                val current = model.uiState.value
                assertEquals(panel, current.panel)
                assertEquals("project-a", current.projectId)
                assertEquals(initial.document, current.document)
                assertEquals("1.5", current.offsetInput)
                assertEquals(1_500, current.style.offsetMs)
                assertEquals(ExportRange(500_000, 3_000_000), current.exportRange)
                assertEquals(initial.clips, current.clips)
            }
        }
        // 屏幕/进程重建后从 SavedStateHandle 恢复上次面板与临时输入。
        exercise(drafts = firstDrafts, savedState = savedState) { recreated, _ ->
            val state = recreated.uiState.value
            assertEquals(Panel.Clips, state.panel)
            assertEquals("project-a", state.projectId)
            assertEquals("1.5", state.offsetInput)
            assertEquals(1_500, state.style.offsetMs)
            assertEquals(ExportRange(500_000, 3_000_000), state.exportRange)
        }
    }

    @Test
    fun transientTimingInputIsIsolatedPerProjectAndRestoredForOwner() {
        val savedState = SavedStateHandle()
        val draftA = restoredDraft(source = CommentSource.File("content://a")).copy(id = "project-a")
        exercise(drafts = RecordingDrafts(draftA), savedState = savedState) { model, _ ->
            model.onEvent(EditorUiEvent.OffsetChanged("1.."))
            assertEquals("1..", model.uiState.value.offsetInput)
            assertTrue(model.uiState.value.offsetError)

            model.openFileFixture("content://b")
            advanceUntilIdle()
            val projectB = model.uiState.value
            assertTrue(projectB.projectId != "project-a")
            assertEquals("0", projectB.offsetInput)
            assertFalse(projectB.offsetError)
            assertEquals(Panel.Style, projectB.panel)
        }
        // 返回 A 时恢复 A 的未提交输入，而不是 B 的默认值。
        exercise(drafts = RecordingDrafts(draftA), savedState = savedState) { restoredA, _ ->
            assertEquals("project-a", restoredA.uiState.value.projectId)
            assertEquals("1..", restoredA.uiState.value.offsetInput)
            assertTrue(restoredA.uiState.value.offsetError)
        }
    }

    @Test
    fun resetStyleClearsCachedTimingInputsAcrossProjectSwitchAndRecreation() {
        val savedState = SavedStateHandle()
        val draftA = restoredDraft(source = CommentSource.File("content://a"), videoSourceId = null).copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        val recent = FakeRecent()
        exercise(drafts = drafts, recent = recent, savedState = savedState) { model, _ ->
            model.onEvent(EditorUiEvent.OffsetChanged("5"))
            model.onEvent(EditorUiEvent.DurationChanged("12"))
            advanceUntilIdle()
            assertEquals("5", model.uiState.value.offsetInput)
            assertEquals("12", model.uiState.value.durationInput)

            model.onEvent(EditorUiEvent.ResetStyle)
            advanceUntilIdle()
            val reset = model.uiState.value
            assertEquals("project-a", reset.projectId)
            assertEquals("0", reset.offsetInput)
            assertEquals("", reset.durationInput)
            assertFalse(reset.offsetError)
            assertFalse(reset.durationError)
            assertEquals(0, reset.style.offsetMs)
            assertEquals(0, reset.style.durationMs)
            assertTrue(reset.formValid)

            model.openFileFixture("content://b")
            advanceUntilIdle()
            assertNotEquals("project-a", model.uiState.value.projectId)
            val entryA = model.uiState.value.recentImports.first { it.projectId == "project-a" }
            model.onEvent(EditorUiEvent.ImportRecent(entryA))
            advanceUntilIdle()
            val backA = model.uiState.value
            assertEquals("project-a", backA.projectId)
            assertEquals("0", backA.offsetInput)
            assertEquals("", backA.durationInput)
            assertFalse(backA.offsetError)
            assertFalse(backA.durationError)
        }
        exercise(drafts = drafts, recent = recent, savedState = savedState) { recreated, _ ->
            val state = recreated.uiState.value
            assertEquals("project-a", state.projectId)
            assertEquals("0", state.offsetInput)
            assertEquals("", state.durationInput)
            assertFalse(state.offsetError)
            assertFalse(state.durationError)
            assertTrue(state.formValid)
        }
    }

    @Test
    fun resetStyleClearsInvalidTimingErrorsAcrossRecreation() {
        val savedState = SavedStateHandle()
        val draftA = restoredDraft(source = CommentSource.File("content://a"), videoSourceId = null).copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        exercise(drafts = drafts, savedState = savedState) { model, _ ->
            model.onEvent(EditorUiEvent.OffsetChanged("1.."))
            model.onEvent(EditorUiEvent.DurationChanged("abc"))
            advanceUntilIdle()
            assertTrue(model.uiState.value.offsetError)
            assertTrue(model.uiState.value.durationError)
            assertFalse(model.uiState.value.formValid)

            model.onEvent(EditorUiEvent.ResetStyle)
            advanceUntilIdle()
            val reset = model.uiState.value
            assertEquals("0", reset.offsetInput)
            assertEquals("", reset.durationInput)
            assertFalse(reset.offsetError)
            assertFalse(reset.durationError)
            assertTrue(reset.formValid)
        }
        exercise(drafts = drafts, savedState = savedState) { recreated, _ ->
            val state = recreated.uiState.value
            assertEquals("0", state.offsetInput)
            assertEquals("", state.durationInput)
            assertFalse(state.offsetError)
            assertFalse(state.durationError)
            assertTrue(state.formValid)
        }
    }

    @Test
    fun templateConfirmationKeepsInvalidTimingInputsUntilRepairedAndPreservesExportSnapshot() {
        val savedState = SavedStateHandle()
        val draftA = restoredDraft(source = CommentSource.File("content://a"), videoSourceId = null).copy(id = "project-a")
        val drafts = RecordingDrafts(draftA)
        val templates = TrialTemplates(VideoStyle(size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000))
        exercise(drafts = drafts, savedState = savedState, templates = templates) { model, exports ->
            model.onEvent(EditorUiEvent.OffsetChanged("5"))
            model.onEvent(EditorUiEvent.DurationChanged("12"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.OffsetChanged("1.."))
            model.onEvent(EditorUiEvent.DurationChanged("abc"))
            advanceUntilIdle()
            assertTrue(model.uiState.value.offsetError)
            assertTrue(model.uiState.value.durationError)

            model.onEvent(EditorUiEvent.PreviewTemplate("old"))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            val kept = model.uiState.value
            assertEquals(5_000, kept.style.offsetMs)
            assertEquals(12_000, kept.style.durationMs)
            assertEquals("1..", kept.offsetInput)
            assertEquals("abc", kept.durationInput)
            assertTrue(kept.offsetError)
            assertTrue(kept.durationError)
            assertFalse(kept.formValid)
            assertFalse(kept.canExport)
            model.onEvent(EditorUiEvent.OffsetChanged("5"))
            model.onEvent(EditorUiEvent.DurationChanged("12"))
            advanceUntilIdle()
            assertEquals(6_000L, kept.timeline.single().timeMs)

            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            val plan = exports.plans.single()
            assertEquals(5_000, plan.style.offsetMs)
            assertEquals(12_000, plan.style.durationMs)
            assertEquals(6_000L, plan.timeline.single().timeMs)
        }
        exercise(drafts = drafts, savedState = savedState) { recreated, _ ->
            val state = recreated.uiState.value
            assertEquals("project-a", state.projectId)
            assertEquals(5_000, state.style.offsetMs)
            assertEquals(12_000, state.style.durationMs)
            assertEquals("5", state.offsetInput)
            assertEquals("12", state.durationInput)
            assertFalse(state.offsetError)
            assertFalse(state.durationError)
            assertTrue(state.formValid)
        }
    }

    @Test
    fun repeatedAiHistoryOpenWithFreshRequestIdsReturnsToTargetProject() {
        val recent = FakeRecent()
        val drafts = RecordingDrafts()
        exercise(drafts = drafts, recent = recent) { model, _ ->
            model.openFileFixture("content://a")
            advanceUntilIdle()
            val projectA = requireNotNull(model.uiState.value.projectId)
            model.openFileFixture("content://b")
            advanceUntilIdle()
            val projectB = requireNotNull(model.uiState.value.projectId)
            assertNotEquals(projectA, projectB)

            // 第一次主动打开 A 的历史任务。
            model.onEvent(
                EditorUiEvent.OpenProjectTarget(
                    OpenTarget(projectA, panel = Panel.Ai, jobId = "job-1", requestId = "ai-history:req-1"),
                ),
            )
            advanceUntilIdle()
            assertEquals(projectA, model.uiState.value.projectId)
            assertEquals(Panel.Ai, model.uiState.value.panel)

            // 切到 B 后再次点击同一历史任务：新的 requestId 必须再次定位 A 与 AI 面板。
            model.onEvent(EditorUiEvent.ImportRecent(model.uiState.value.recentImports.first { it.projectId == projectB }))
            advanceUntilIdle()
            assertEquals(projectB, model.uiState.value.projectId)
            model.onEvent(
                EditorUiEvent.OpenProjectTarget(
                    OpenTarget(projectA, panel = Panel.Ai, jobId = "job-1", requestId = "ai-history:req-2"),
                ),
            )
            advanceUntilIdle()
            assertEquals(projectA, model.uiState.value.projectId)
            assertEquals(Panel.Ai, model.uiState.value.panel)
        }
    }

    @Test
    fun styleUpdatesAreDebouncedAndFlushedOnPanelSwitch() {
        val drafts = RecordingDrafts(restoredDraft())
        exercise(drafts = drafts) { model, _ ->
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(offsetMs = 100)))
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(offsetMs = 200)))
            testScheduler.advanceTimeBy(200)
            runCurrent()
            assertTrue("拖动期间不得高频写入：${drafts.styleEdits}", drafts.styleEdits.isEmpty())

            testScheduler.advanceTimeBy(60)
            advanceUntilIdle()
            assertEquals(1, drafts.styleEdits.size)
            assertEquals(200, drafts.styleEdits.single().second.offsetMs)

            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(offsetMs = 300)))
            model.onEvent(EditorUiEvent.PickPanel(Panel.Video))
            advanceUntilIdle()
            assertEquals(2, drafts.styleEdits.size)
            assertEquals(300, drafts.styleEdits.last().second.offsetMs)
        }
    }

    @Test
    fun explicitlyReplacingUnavailableVideoImportsNewAssetWithoutRelinking() = exerciseWithModel { model, _, videos ->
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.DismissRelink)
        model.onEvent(EditorUiEvent.ReplaceVideo)
        assertTrue(model.takeVideoPick(VideoPick.Replace))
        model.onEvent(EditorUiEvent.VideoPicked("content://new"))
        advanceUntilIdle()
        assertTrue(videos.relinkCalls.isEmpty())
        assertEquals("video-2", model.uiState.value.video?.id)
    }

    @Test
    fun arbitraryHistoricalRatioOffersAnExactSizeWithoutApplyingItImplicitly() {
        val original = restoredDraft(videoSourceId = null).copy(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM))
        val source = VideoFrameSize.Custom(1280, 854)
        val templates = TrialTemplates(VideoStyle(size = source))
        exercise(drafts = RecordingDrafts(original), templates = templates) { model, _ ->
            model.onEvent(EditorUiEvent.PreviewTemplate("custom"))
            advanceUntilIdle()
            val ui = model.uiState.value
            assertTrue(source in checkNotNull(ui.trial).options)
            assertEquals(original.style, ui.previewStyle)
            model.onEvent(EditorUiEvent.SelectTrialSize(source))
            assertEquals(source, model.uiState.value.previewStyle.size)
            assertEquals(original.style, model.uiState.value.style)
        }
    }

    @Test
    fun unavailableVideoShowsRelinkSheetAndRejectsMismatchedFileWithoutChangingDraft() = exerciseWithModel { model, drafts, videos ->
        advanceUntilIdle()
        val state = model.uiState.value
        assertEquals("海边日落.mp4", state.relink?.videoName)
        assertEquals(1_816_000L, state.relink?.durationMs)
        assertEquals(1920, state.relink?.widthPx)
        assertEquals(1080, state.relink?.heightPx)
        assertEquals(3, state.relink?.clipCount)
        assertEquals(4L, state.revision)
        val clips = state.clips
        val style = state.style

        model.onEvent(EditorUiEvent.DismissRelink)
        assertNull(model.uiState.value.relink)
        // 稍后处理只关闭弹层，不丢弃片段、样式与素材引用。
        assertEquals(clips, model.uiState.value.clips)
        assertEquals(style, model.uiState.value.style)
        assertEquals("video-1", model.uiState.value.video?.id)
        assertTrue(drafts.videoRefs.isEmpty())

        model.onEvent(EditorUiEvent.RequestRelinkVideo)
        assertNotNull(model.uiState.value.relink)
        model.onEvent(EditorUiEvent.RelinkVideo)
        assertEquals(VideoPick.Reauthorize, model.uiState.value.videoPick)
        model.onEvent(EditorUiEvent.VideoPicked("content://wrong"))
        advanceUntilIdle()

        val mismatchCall = videos.relinkCalls.single()
        assertEquals("video-1", mismatchCall.first)
        assertEquals("fp-video-1", mismatchCall.third)
        val failed = model.uiState.value
        assertNotNull(failed.relink?.error)
        assertEquals("video-1", failed.video?.id)
        assertEquals(clips, failed.clips)
        assertEquals(style, failed.style)
        assertTrue("错片不得更新草稿引用", drafts.videoRefs.isEmpty())

        videos.mismatch = false
        model.onEvent(EditorUiEvent.RelinkVideo)
        model.onEvent(EditorUiEvent.VideoPicked("content://original"))
        advanceUntilIdle()
        val restored = model.uiState.value
        assertNull(restored.relink)
        assertEquals("原片匹配，已恢复关联", restored.videoNotice)
        assertEquals("video-1", restored.video?.id)
        assertEquals(clips, restored.clips)
        assertEquals(style, restored.style)
        assertEquals("原片匹配，已恢复关联", model.takeVideoNotice())
        assertNull(model.takeVideoNotice())
    }

    @Test
    fun openTargetIsConsumedOnceAcrossRecreationAndMissingTargetKeepsCurrentProject() {
        val savedState = SavedStateHandle()
        val drafts = RecordingDrafts()
        val source = CommentSource.File("content://target")
        val recent = FakeRecent(listOf(RecentImport("目标", source, projectId = "project-target")))
        exercise(drafts = drafts, recent = recent, savedState = savedState) { model, _ ->
            val target = OpenTarget("project-target", panel = Panel.Ai, jobId = "job-1", requestId = "req-1")
            model.onEvent(EditorUiEvent.OpenProjectTarget(target))
            advanceUntilIdle()

            assertEquals("project-target", model.uiState.value.projectId)
            assertEquals(Panel.Ai, model.uiState.value.panel)
            assertNull(model.uiState.value.pendingPanel)
            assertEquals(1, drafts.replaced.size)

            // 相同 requestId 重复投递不再重新打开或创建副本。
            model.onEvent(EditorUiEvent.OpenProjectTarget(target))
            advanceUntilIdle()
            assertEquals(1, drafts.replaced.size)

            // 保留当前项目：不存在的目标只展示可恢复错误。
            val currentId = model.uiState.value.projectId
            val currentDocument = model.uiState.value.document
            model.onEvent(EditorUiEvent.OpenProjectTarget(OpenTarget("missing", requestId = "req-missing")))
            advanceUntilIdle()
            assertEquals(currentId, model.uiState.value.projectId)
            assertEquals(currentDocument, model.uiState.value.document)
            assertNotNull(model.uiState.value.projectActionError)
        }

        // 旋转/重建后使用同一 SavedStateHandle：已消费的 requestId 不重放。
        exercise(drafts = drafts, recent = recent, savedState = savedState) { recreated, _ ->
            recreated.onEvent(
                EditorUiEvent.OpenProjectTarget(OpenTarget("project-target", panel = Panel.Ai, jobId = "job-1", requestId = "req-1")),
            )
            advanceUntilIdle()
            assertNull(recreated.uiState.value.projectId)
            assertEquals(1, drafts.replaced.size)
        }
    }

    @Test
    fun galleryImportFinishingDuringTemplateTrialRefreshesPreviewBeforeConfirmation() {
        val original = restoredDraft(videoSourceId = null, frameRateFps = 30)
            .copy(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM))
        val drafts = RecordingDrafts(original)
        val videos = GatedImportVideos()
        val template = VideoStyle(
            size = VideoSize.PORTRAIT_MEDIUM,
            videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Fit,
            videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0f, .75f, 1f, 1.75f),
        )
        exercise(drafts = drafts, videos = videos, templates = TrialTemplates(template)) { model, _ ->
            model.onEvent(EditorUiEvent.VideoPicked("content://slow"))
            videos.started.await()
            model.onEvent(EditorUiEvent.PickPanel(Panel.Template))
            model.onEvent(EditorUiEvent.PreviewTemplate("portrait"))
            advanceUntilIdle()
            val initial = model.uiState.value
            assertTrue(initial.videoLoading)
            assertEquals(ExportMode.PureDanmu, initial.trial?.mode)
            assertEquals(template.videoRegion, initial.previewStyle.videoRegion)

            videos.gate.complete(Unit)
            advanceUntilIdle()
            val refreshed = model.uiState.value
            assertFalse(refreshed.videoLoading)
            assertEquals("slow-video", refreshed.video?.id)
            assertEquals(ExportMode.Composition, refreshed.effectiveExportMode)
            assertEquals(refreshed.effectiveExportMode, refreshed.trial?.mode)
            assertEquals(VideoSize.PORTRAIT_MEDIUM, refreshed.previewStyle.size)
            assertEquals(0f, refreshed.previewStyle.videoRegion.top, .001f)
            assertEquals(original.style, drafts.currentDraft?.style)
            model.onEvent(EditorUiEvent.ConfirmTrial)
            advanceUntilIdle()
            assertNull(model.uiState.value.trial)
            assertEquals(refreshed.previewStyle, drafts.currentDraft?.style)
            assertEquals("slow-video", drafts.currentDraft?.videoSourceId)
            assertEquals(VideoSelection.ManualPick, drafts.currentDraft?.videoSelection)
        }
    }

    @Test
    fun projectSwitchDuringVideoImportDoesNotWriteResultIntoNewProject() {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = null))
        val videos = GatedImportVideos()
        exercise(drafts = drafts, videos = videos) { model, _ ->
            model.onEvent(EditorUiEvent.VideoPicked("content://slow"))
            videos.started.await()
            assertTrue(model.uiState.value.videoLoading)
            val projectA = model.uiState.value.projectId

            model.openFileFixture("content://b")
            advanceUntilIdle()
            val projectB = model.uiState.value.projectId
            assertNotEquals(projectA, projectB)
            videos.gate.complete(Unit)
            advanceUntilIdle()

            val state = model.uiState.value
            assertEquals(projectB, state.projectId)
            assertNull("旧项目导入结果不得回写到新项目", state.video)
            assertFalse(state.videoLoading)
            assertTrue("旧项目导入不得写入新项目草稿引用", drafts.videoRefs.isEmpty())
        }
    }


    @Test
    fun longerVideoAndOffsetShareDurationPolicyBetweenPreviewAndExport() = exerciseWithVideos(LongVideoAssets()) { model, exports, _ ->
        val initial = model.uiState.value
        assertEquals(1_816_000L, initial.durationMs)
        assertEquals(1_816_000_000L, initial.playbackDurationUs)
        assertEquals(54, initial.timelineDensity.size)
        assertEquals(2, initial.timelineDensity.sum())
        assertEquals(1_816_000_000L, initial.clip?.endUs)

        // 偏移 -500ms：只应用一次，原片时长与时轴可浏览范围不变。
        model.onEvent(EditorUiEvent.OffsetChanged("-0.5"))
        advanceUntilIdle()
        val negative = model.uiState.value
        assertEquals(1_787_065L, negative.timeline.last().timeMs)
        assertEquals(1_816_000L, negative.durationMs)
        assertEquals(1_816_000_000L, negative.playbackDurationUs)

        // 偏移 +500ms：预览时间与导出计划使用同一时长与时间线。
        model.onEvent(EditorUiEvent.OffsetChanged("0.5"))
        advanceUntilIdle()
        val positive = model.uiState.value
        assertEquals(1_788_065L, positive.timeline.last().timeMs)
        assertEquals(1_816_000L, positive.durationMs)
        assertEquals(1_816_000_000L, positive.clip?.endUs)

        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        val plan = exports.plans.single()
        assertEquals(1_816_000L, plan.durationMs)
        assertEquals(1_816_000_000L, plan.clip.endUs)
        assertEquals(listOf(13_028L, 1_788_065L), plan.timeline.map { it.timeMs })
    }

    @Test
    fun timelineDensityUsesAccessibleDurationWhenExplicitOutputIsShort() =
        exerciseWithVideos(LongVideoAssets(), style = VideoStyle(durationMs = 60_000)) { model, _, _ ->
            val state = model.uiState.value
            assertEquals(60_000L, state.durationMs)
            assertEquals(60_000_000L, state.durationUs)
            assertEquals(1_816_000_000L, state.playbackDurationUs)
            assertEquals(60_000_000L, state.clip?.endUs)
            assertEquals("原片尾部留言也必须进入时间轴密度", 2, state.timelineDensity.sum())
            assertEquals(1, state.timelineDensity.last())
        }

    @Test
    fun previewPositionSaveIgnoresStaleProjectId() {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = null))
        exercise(drafts = drafts) { model, _ ->
            val currentDraftId = requireNotNull(model.uiState.value.projectId)
            model.savePreviewPosition("other-project", 123_000L)
            advanceUntilIdle()
            assertTrue("旧项目 ID 的播放位置不得写入当前草稿", drafts.positions.isEmpty())
            model.savePreviewPosition(currentDraftId, 456_000L)
            advanceUntilIdle()
            assertEquals(listOf(currentDraftId to 456_000L), drafts.positions)
        }
    }

    @Test
    fun permissionReturnedAfterAppEnteredBackgroundDoesNotStartExport() {
        val foreground = com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession().apply {
            attachHost()
            onActivityResumed()
        }
        exercise(foreground = foreground) { model, exports ->
            model.openFileFixture("content://permission-background")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            // 权限对话框返回时应用已进入后台/锁屏：不得提交导出，也不把后台当成用户取消。
            foreground.onActivityPaused()
            foreground.onActivityStopped(changingConfigurations = false)
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue(exports.plans.isEmpty())
            val state = model.uiState.value
            assertTrue(state.exportError.orEmpty().contains("前台"))
            assertFalse(state.submitting)
            assertFalse(state.awaitingPermission)
        }
    }

    @Test
    fun permissionReturnedBeforeWindowFocusRestoredStillSubmitsExport() {
        val foreground = com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession().apply {
            attachHost()
            onActivityResumed()
        }
        exercise(foreground = foreground) { model, exports ->
            model.openFileFixture("content://permission-focus")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            // 权限对话框关闭瞬间窗口焦点可能尚未恢复：应用仍在前台，应正常提交；
            // 编码准入会等待焦点恢复后再真正开始，不会在失焦时启动。
            foreground.onWindowFocusChanged(false)
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertEquals(1, exports.plans.size)
            assertNull(model.uiState.value.exportError)
            assertFalse(model.uiState.value.awaitingPermission)
        }
    }

    private fun exerciseWithVideos(
        videos: com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets,
        style: VideoStyle = VideoStyle(),
        test: suspend TestScope.(EditorViewModel, FakeExports, RecordingDrafts) -> Unit,
    ) {
        val timeline = listOf(Comment(12_528L, "甲", "开始"), Comment(1_787_565L, "乙", "结束"))
        val draft = restoredDraft(videoSourceId = "video-long").copy(
            imported = ImportedComments("30分回放", LrcDocument(timeline, emptyList())),
            style = style,
        )
        val drafts = RecordingDrafts(draft)
        exercise(drafts = drafts, videos = videos) { model, exports ->
            test(model, exports, drafts)
        }
    }

    private class LongVideoAssets : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        private val asset = availableVideo("video-long").copy(
            fingerprint = "fp-video-long",
            metadata = availableVideo("video-long").metadata.copy(durationUs = 1_816_000_000L),
        )
        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = asset
        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = asset
        override suspend fun verify(id: String) = asset.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String) = error("unused")
    }

    private class GatedImportVideos : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        private val asset = availableVideo("slow-video")

        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ): VideoAsset {
            started.complete(Unit)
            gate.await()
            return asset
        }

        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = asset
        override suspend fun verify(id: String) = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String) = error("unused")
    }

    private fun exerciseWithModel(
        test: suspend TestScope.(EditorViewModel, RecordingDrafts, RelinkVideos) -> Unit,
    ) {
        val clips = listOf(
            ProjectClip("clip-1", "第一段", ExportRange(10_000_000, 13_000_000), true, "video-1", "fp-video-1"),
            ProjectClip("clip-2", "第二段", ExportRange(20_000_000, 25_000_000), true, "video-1", "fp-video-1"),
            ProjectClip("clip-3", "第三段", ExportRange(30_000_000, 33_000_000), false, "video-1", "fp-video-1"),
        )
        val draft = restoredDraft(clips = clips, revision = 4L, previewPositionUs = 842_000L)
        val drafts = RecordingDrafts(draft)
        val videos = RelinkVideos()
        exercise(drafts = drafts, videos = videos) { model, _ ->
            test(model, drafts, videos)
        }
    }

    private class RelinkVideos : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        val relinkCalls = mutableListOf<Triple<String, String, String?>>()
        var mismatch = true
        private val original = availableVideo("video-1").copy(
            fingerprint = "fp-video-1",
            access = VideoAssetAccess.Unavailable,
            metadata = availableVideo("video-1").metadata.copy(
                displayName = "海边日落.mp4",
                durationUs = 1_816_000_000L,
                displayWidth = 1920,
                displayHeight = 1080,
            ),
        )

        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = availableVideo("video-2")

        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("应通过 relink 校验指纹")

        override suspend fun relink(
            id: String,
            uri: String,
            expectedFingerprint: String?,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ): VideoAsset {
            relinkCalls += Triple(id, uri, expectedFingerprint)
            if (mismatch) throw VideoRelinkMismatchException("原片指纹不匹配，无法恢复关联；已保留原关联与编辑内容")
            return original.copy(access = VideoAssetAccess.Uri(uri), version = original.version + 1)
        }

        override suspend fun verify(id: String) = original.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String) = error("unused")
    }

    @Test
    fun clipCrudMoveSelectionUndoAndConflictPersistInUserOrder() = runTest {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1"))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            assertTrue(model.uiState.value.playbackDurationUs >= 10_000_000L)
            assertTrue(model.uiState.value.clips.isEmpty())

            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "   ", ExportRange(1_000_000L, 4_000_000L)),
                    requestId = "req-save-1",
                ),
            )
            assertEquals("req-save-1", model.uiState.value.pendingClipSaveRequestId)
            advanceUntilIdle()
            val afterFirst = model.uiState.value
            assertNull(afterFirst.pendingClipSaveRequestId)
            assertEquals(1, afterFirst.clips.size)
            val first = afterFirst.clips.single()
            assertTrue(first.id.isNotBlank())
            assertEquals("片段 1", first.title)
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.Manual, first.origin)
            assertTrue(first.selected)
            assertEquals("video-1", first.assetId)
            assertEquals("fp-1", first.fingerprint)
            assertEquals(1L, afterFirst.revision)
            assertTrue(afterFirst.clipOperationResult?.success == true)
            assertEquals("req-save-1", afterFirst.clipOperationResult?.requestId)

            // 手动片段允许重叠/相同范围；每个片段使用稳定 UUID，不依赖列表下标。
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "手动二", ExportRange(2_000_000L, 4_000_000L)),
                    requestId = "req-save-2",
                ),
            )
            advanceUntilIdle()
            val two = model.uiState.value
            assertEquals(2, two.clips.size)
            val second = two.clips[1]
            assertEquals("手动二", second.title)
            assertTrue(second.id != first.id)

            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "坏区间", ExportRange(-1L, 1_000_000L)),
                    requestId = "req-bad",
                ),
            )
            advanceUntilIdle()
            val afterBad = model.uiState.value
            assertEquals(2, afterBad.clips.size)
            assertEquals("req-bad", afterBad.clipOperationResult?.requestId)
            assertEquals(false, afterBad.clipOperationResult?.success)
            assertTrue(afterBad.clipFeedback?.error?.contains("区间无效") == true)

            // 编辑仅修改本地标题与区间，身份、来源和顺序不变。
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClipRules.editedClip(first, "改名", ExportRange(1_500_000L, 3_500_000L)),
                    requestId = "req-edit",
                ),
            )
            advanceUntilIdle()
            val editedState = model.uiState.value
            val edited = editedState.clips.first { it.id == first.id }
            assertEquals("改名", edited.title)
            assertEquals(1_500_000L, edited.range.startUs)
            assertEquals(3_500_000L, edited.range.endUs)
            assertEquals(first.assetId, edited.assetId)
            assertEquals(first.origin, edited.origin)
            assertEquals(first.id, editedState.activeClipId)
            assertEquals(listOf(first.id, second.id), editedState.clips.map { it.id })

            model.onEvent(EditorUiEvent.SetClipSelected(second.id, false))
            advanceUntilIdle()
            assertTrue(model.uiState.value.clips[1].selected.not())
            assertEquals(first.id, model.uiState.value.clips[0].id)

            model.onEvent(EditorUiEvent.SelectAllClips)
            advanceUntilIdle()
            assertTrue(model.uiState.value.clips.all { it.selected })
            model.onEvent(EditorUiEvent.ClearClipSelection)
            advanceUntilIdle()
            assertTrue(model.uiState.value.clips.none { it.selected })
            model.onEvent(EditorUiEvent.SetClipSelected(first.id, true))
            advanceUntilIdle()
            assertTrue(model.uiState.value.clips.first { it.id == first.id }.selected)

            // 按 ID 重排：把第二段移到第一段之前；选择状态随 ID 保持。
            model.onEvent(EditorUiEvent.MoveClip(second.id, first.id, placeAfter = false))
            advanceUntilIdle()
            val movedState = model.uiState.value
            assertEquals(listOf(second.id, first.id), movedState.clips.map { it.id })
            assertTrue(movedState.clips.first { it.id == first.id }.selected)
            assertTrue(movedState.clips.first { it.id == second.id }.selected.not())

            // 删除当前 active 片段：activeClipId 清理，并提供可撤销副本。
            model.onEvent(EditorUiEvent.RemoveClip(first.id))
            advanceUntilIdle()
            val removedState = model.uiState.value
            assertEquals(listOf(second.id), removedState.clips.map { it.id })
            assertNull(removedState.activeClipId)
            val undo = removedState.clipUndo
            assertNotNull(undo)
            assertEquals(first.id, undo?.clip?.id)
            assertEquals(1, undo?.index)

            model.onEvent(EditorUiEvent.UndoRemoveClip)
            advanceUntilIdle()
            val undone = model.uiState.value
            assertEquals(listOf(second.id, first.id), undone.clips.map { it.id })
            assertNull(undone.clipUndo)
            assertTrue(undone.clips.first { it.id == first.id }.selected)

            // 外部修改造成 revision 冲突：重排不静默覆盖，重载最新草稿并提示重试。
            drafts.simulateExternalEdit { latest ->
                latest.copy(
                    revision = latest.revision + 1,
                    clips = latest.clips.map { clip ->
                        if (clip.id == second.id) clip.copy(title = "外部更新标题") else clip
                    },
                )
            }
            model.onEvent(EditorUiEvent.MoveClip(first.id, second.id, placeAfter = false))
            advanceUntilIdle()
            val conflictState = model.uiState.value
            assertEquals("外部更新标题", conflictState.clips.first { it.id == second.id }.title)
            assertEquals(listOf(second.id, first.id), conflictState.clips.map { it.id })
            assertTrue(conflictState.clipFeedback?.error?.contains("更新") == true)
            assertEquals(drafts.currentDraft?.revision, conflictState.revision)

            // 编辑已有片段可基于最新草稿重放一次（目标片段未变时）。
            val currentSecond = conflictState.clips.first { it.id == second.id }
            drafts.simulateExternalEdit { latest -> latest.copy(revision = latest.revision + 1) }
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClipRules.editedClip(currentSecond, "重新保存", ExportRange(2_100_000L, 3_900_000L)),
                    requestId = "req-replay",
                ),
            )
            advanceUntilIdle()
            val replayed = model.uiState.value
            assertEquals("重新保存", replayed.clips.first { it.id == second.id }.title)
            assertEquals(2_100_000L, replayed.clips.first { it.id == second.id }.range.startUs)
            assertEquals(drafts.currentDraft?.revision, replayed.revision)
        }
    }

    @Test
    fun aiHighlightClipsDedupePreserveOriginalRangeAndSupportRestore() = runTest {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1"))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            val import = aiClipImport()
            model.onEvent(EditorUiEvent.AddAiClip(import, requestId = "add-1"))
            advanceUntilIdle()
            val added = model.uiState.value
            assertEquals(1, added.clips.size)
            val aiClip = added.clips.single()
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.AiHighlight, aiClip.origin)
            assertEquals("片段 1", aiClip.title)
            assertEquals(1_500_000L, aiClip.range.startUs)
            assertEquals(ExportRange(1_000_000L, 4_000_000L, keepContext = true), aiClip.originalRange)
            assertEquals(2L, aiClip.sourceResultVersion)
            assertTrue(aiClip.recommendationRef!!.startsWith("ai:"))
            assertEquals("video-1", aiClip.assetId)
            assertTrue(aiClip.selected)

            // 同一推荐重复加入：仅反馈，不新增片段。
            model.onEvent(EditorUiEvent.AddAiClip(import, requestId = "add-dup"))
            advanceUntilIdle()
            val dup = model.uiState.value
            assertEquals(1, dup.clips.size)
            assertEquals("add-dup", dup.clipOperationResult?.requestId)
            assertEquals(false, dup.clipOperationResult?.success)
            assertEquals(aiClip.id, dup.clipOperationResult?.duplicateClipId)
            assertTrue(dup.clipFeedback?.notice?.contains("已在片段列表") == true)

            // 用户编辑不覆盖 AI 原始推荐区间。
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClipRules.editedClip(aiClip, "我的高光", ExportRange(2_000_000L, 3_000_000L)),
                    requestId = "edit-ai",
                ),
            )
            advanceUntilIdle()
            val edited = model.uiState.value.clips.single()
            assertEquals("我的高光", edited.title)
            assertEquals(2_000_000L, edited.range.startUs)
            assertEquals(aiClip.originalRange, edited.originalRange)
            assertEquals(aiClip.recommendationRef, edited.recommendationRef)
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.AiHighlight, edited.origin)

            // 恢复推荐区间只重置当前区间，不改其它本地字段。
            model.onEvent(EditorUiEvent.RestoreRecommendation(aiClip.id, requestId = "restore"))
            advanceUntilIdle()
            val restored = model.uiState.value.clips.single()
            assertEquals(1_000_000L, restored.range.startUs)
            assertEquals(4_000_000L, restored.range.endUs)
            assertEquals("我的高光", restored.title)
            assertEquals(aiClip.originalRange, restored.originalRange)

            // 重新分析产生新版本推荐：不覆盖旧片段；新推荐单独加入。
            val newVersionImport = import.copy(
                recommendationRef = ProjectClipRules.recommendationRef("s|demo", "job-1", 3L, "h1"),
                effectiveRange = ExportRange(1_200_000L, 3_800_000L),
                sourceResultVersion = 3L,
            )
            model.onEvent(EditorUiEvent.AddAiClip(newVersionImport, requestId = "add-v3"))
            advanceUntilIdle()
            val afterReanalysis = model.uiState.value
            assertEquals(2, afterReanalysis.clips.size)
            assertEquals("我的高光", afterReanalysis.clips.first { it.id == aiClip.id }.title)
            assertEquals(1_000_000L, afterReanalysis.clips.first { it.id == aiClip.id }.range.startUs)
            assertEquals(3L, afterReanalysis.clips[1].sourceResultVersion)

            // 混入手动片段并调整顺序/选择，持久化快照保持用户顺序与选择。
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "手动片段", ExportRange(5_000_000L, 6_000_000L)),
                    requestId = "manual",
                ),
            )
            advanceUntilIdle()
            val mixed = model.uiState.value
            val manual = mixed.clips.last()
            assertEquals(3, mixed.clips.size)
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.Manual, manual.origin)
            model.onEvent(EditorUiEvent.MoveClip(manual.id, aiClip.id, placeAfter = false))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.SetClipSelected(afterReanalysis.clips[1].id, false))
            advanceUntilIdle()
            val finalState = model.uiState.value
            assertEquals(listOf(manual.id, aiClip.id, afterReanalysis.clips[1].id), finalState.clips.map { it.id })
            val persisted = drafts.currentDraft
            assertNotNull(persisted)
            assertEquals(finalState.clips, persisted?.clips)
            assertEquals(listOf(true, true, false), persisted?.clips?.map { it.selected })
            assertEquals(ExportRange(1_000_000L, 4_000_000L, keepContext = true), persisted?.clips?.first { it.id == aiClip.id }?.originalRange)

            // 来源不一致的导入不得进入当前项目片段。
            model.onEvent(
                EditorUiEvent.AddAiClip(import.copy(recommendationRef = "ai:other", assetId = "other-asset"), requestId = "bad-asset"),
            )
            advanceUntilIdle()
            assertEquals(3, model.uiState.value.clips.size)
            assertEquals(false, model.uiState.value.clipOperationResult?.success)
            assertTrue(model.uiState.value.clipFeedback?.error?.contains("不一致") == true)

            // 超出素材范围的导入被拒绝。
            model.onEvent(
                EditorUiEvent.AddAiClip(
                    import.copy(
                        recommendationRef = "ai:oob",
                        effectiveRange = ExportRange(9_900_000L, 12_000_000L),
                        originalRange = ExportRange(9_900_000L, 12_000_000L),
                    ),
                    requestId = "bad-range",
                ),
            )
            advanceUntilIdle()
            assertEquals(3, model.uiState.value.clips.size)
            assertTrue(model.uiState.value.clipFeedback?.error?.contains("区间无效") == true)
        }
    }

    @Test
    fun editingDeletedClipFailsInsteadOfCreatingManualReplacement() = runTest {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1"))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "待删除", ExportRange(1_000_000L, 2_000_000L)),
                    requestId = "create",
                ),
            )
            advanceUntilIdle()
            val created = model.uiState.value.clips.single()
            model.onEvent(EditorUiEvent.RemoveClip(created.id))
            advanceUntilIdle()
            assertTrue(model.uiState.value.clips.isEmpty())

            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClipRules.editedClip(created, "改名", ExportRange(1_200_000L, 1_800_000L)),
                    requestId = "edit-deleted",
                ),
            )
            advanceUntilIdle()
            val after = model.uiState.value
            assertTrue("编辑已被删除的片段不得静默创建新的手动片段", after.clips.isEmpty())
            assertEquals("edit-deleted", after.clipOperationResult?.requestId)
            assertEquals(false, after.clipOperationResult?.success)
            assertTrue(after.clipFeedback?.error?.contains("不存在") == true)
            assertEquals(created.assetId, created.copy(title = "待删除").assetId)
        }
    }

    @Test
    fun clipStorageFailureKeepsStateAndAllowsRetry() = runTest {
        val drafts = RecordingDrafts(restoredDraft(videoSourceId = "video-1"))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            val before = model.uiState.value
            drafts.failNextCommit = com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult.StorageFailure(
                IllegalStateException("disk full"),
            )
            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "待重试片段", ExportRange(1_000_000L, 2_000_000L)),
                    requestId = "retry-save",
                ),
            )
            assertEquals("retry-save", model.uiState.value.pendingClipSaveRequestId)
            advanceUntilIdle()
            val failed = model.uiState.value
            assertNull(failed.pendingClipSaveRequestId)
            assertTrue(failed.clips.isEmpty())
            assertEquals(before.revision, failed.revision)
            assertEquals("retry-save", failed.clipOperationResult?.requestId)
            assertEquals(false, failed.clipOperationResult?.success)
            assertTrue(failed.clipFeedback?.error?.contains("保存片段失败") == true)

            model.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "待重试片段", ExportRange(1_000_000L, 2_000_000L)),
                    requestId = "retry-save-2",
                ),
            )
            advanceUntilIdle()
            val recovered = model.uiState.value
            assertEquals(1, recovered.clips.size)
            assertEquals("待重试片段", recovered.clips.single().title)
            assertEquals(true, recovered.clipOperationResult?.success)
            assertEquals(1L, recovered.revision)
            assertEquals(recovered.clips, drafts.currentDraft?.clips)
        }
    }

    @Test
    fun frameRateAndExportModePersistenceFailureRevertsOptimisticDisplayAndShowsError() = runTest {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.PureDanmu))
            advanceUntilIdle()
            assertEquals(ExportMode.PureDanmu, model.uiState.value.exportMode)

            drafts.failUpdateExportMode = true
            model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.Composition))
            advanceUntilIdle()
            val modeFailed = model.uiState.value
            assertEquals(ExportMode.PureDanmu, modeFailed.exportMode)
            assertTrue(modeFailed.settingsError?.contains("导出模式") == true)

            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            val fpsFailed = model.uiState.value
            assertEquals(30, fpsFailed.frameRateFps)
            assertEquals(30, fpsFailed.effectiveFrameRateFps)
            assertTrue(fpsFailed.settingsError?.contains("帧率") == true)
        }
    }

    @Test
    fun persistenceFailureOfPreviousProjectDoesNotLeakErrorIntoNextProject() = runTest {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            drafts.failUpdateFrameRate = true
            model.onEvent(EditorUiEvent.FrameRateChanged(60))
            advanceUntilIdle()
            assertTrue(model.uiState.value.settingsError?.contains("帧率") == true)

            drafts.failUpdateFrameRate = false
            model.openFileFixture("content://second")
            advanceUntilIdle()
            val next = model.uiState.value
            assertNotEquals("restored", next.projectId)
            assertNull("切换项目后不得继承上一个项目的保存错误", next.settingsError)
        }
    }

    @Test
    fun styleSaveFailureFromPreviousProjectDoesNotMarkCurrentProjectAsFailed() = runTest {
        val drafts = RecordingDrafts(restoredDraft(frameRateFps = 30))
        exercise(drafts = drafts, videos = AvailableVideos) { model, _ ->
            model.onEvent(EditorUiEvent.OffsetChanged("1"))
            advanceUntilIdle()
            drafts.failUpdateStyle = true
            // 触发当前项目样式保存失败。
            model.onEvent(EditorUiEvent.OffsetChanged("2"))
            advanceUntilIdle()
            assertTrue(model.uiState.value.settingsError?.contains("样式") == true)

            // 清除旧项目错误后，旧项目迟到的保存失败不应写入新项目。
            drafts.failUpdateStyle = false
            model.onEvent(EditorUiEvent.OffsetChanged("0"))
            advanceUntilIdle()
            assertNull(model.uiState.value.settingsError)
            model.openFileFixture("content://second")
            advanceUntilIdle()
            assertNull(model.uiState.value.settingsError)
        }
    }

    private fun restoredDraft(
        exportMode: ExportMode? = null,
        source: CommentSource? = null,
        frameRateFps: Int? = null,
        videoSourceId: String? = "video-1",
        videoSelection: com.pockt48.lrc_to_cc_video.domain.model.VideoSelection =
            com.pockt48.lrc_to_cc_video.domain.model.VideoSelection.Automatic,
        clips: List<ProjectClip> = emptyList(),
        revision: Long = 0L,
        previewPositionUs: Long? = null,
    ) = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
        id = "restored",
        imported = ImportedComments(
            name = "样例",
            document = LrcDocument(listOf(Comment(1_000, "甲", "你好")), emptyList()),
        ),
        style = VideoStyle(),
        source = source,
        videoSourceId = videoSourceId,
        videoSelection = videoSelection,
        exportMode = exportMode,
        frameRateFps = frameRateFps,
        revision = revision,
        clips = clips,
        previewPositionUs = previewPositionUs,
    )

    @Test
    fun startProjectExportFullDanmuSubmitsUnifiedPlan() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(
            EditorUiEvent.StartProjectExport(
                ExportContent.PureDanmu,
                ExportScope.Full,
                Delivery.Separate,
            ),
        )
        advanceUntilIdle()
        val plan = exports.plans.single()
        assertEquals(ExportMode.PureDanmu, plan.mode)
        assertEquals(8_000L, plan.durationMs)
        assertNull(plan.concatenation)
        assertNull(model.uiState.value.projectExportError)
    }

    @Test
    fun startProjectExportSelectedClipsUsesContractOrderNamesAndBatchQueue() {
        val draft = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
            id = "clip-project",
            imported = ImportedComments(
                name = "片段项目",
                document = LrcDocument(
                    listOf(Comment(500, "甲", "一"), Comment(2_500, "乙", "二")),
                    emptyList(),
                ),
            ),
            style = VideoStyle(size = VideoSize.MEDIUM),
            source = CommentSource.File("content://clip-project"),
            clips = listOf(
                ProjectClip("c1", "第一段", ExportRange(2_500_000L, 5_000_000L), selected = true),
                ProjectClip("c2", "第二段", ExportRange(500_000L, 2_000_000L), selected = true),
                ProjectClip("c3", "未选", ExportRange(0L, 500_000L), selected = false),
            ),
            frameRateFps = 30,
        )
        exercise(drafts = RecordingDrafts(draft)) { clipModel, clipExports ->
            clipExports.autoSaved = true
            clipModel.onEvent(
                EditorUiEvent.StartProjectExport(
                    ExportContent.PureDanmu,
                    ExportScope.Selected,
                    Delivery.Separate,
                ),
            )
            advanceUntilIdle()
            assertEquals(2, clipExports.plans.size)
            assertEquals(listOf(2_500_000L, 500_000L), clipExports.plans.map { it.clip.startUs })
            assertEquals(2, clipExports.plans.mapNotNull { it.outputName }.distinct().size)
            val batch = clipModel.uiState.value.projectExport
            assertNotNull(batch)
            assertEquals(listOf("c1", "c2"), batch!!.items.map { it.itemId })
            assertEquals(2, batch.succeededCount)
            assertTrue(clipModel.uiState.value.projectExportVisible)
        }
    }

    @Test
    fun startProjectExportConcatenateSubmitsOneMergedPlanInUserOrder() {
        val draft = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
            id = "merge-project",
            imported = ImportedComments(
                name = "合并项目",
                document = LrcDocument(
                    listOf(Comment(500, "甲", "一"), Comment(2_500, "乙", "二")),
                    emptyList(),
                ),
            ),
            style = VideoStyle(size = VideoSize.MEDIUM),
            source = CommentSource.File("content://merge-project"),
            clips = listOf(
                ProjectClip("c1", "第一段", ExportRange(2_500_000L, 5_000_000L), selected = true),
                ProjectClip("c2", "第二段", ExportRange(500_000L, 2_000_000L), selected = true),
            ),
            frameRateFps = 30,
        )
        exercise(drafts = RecordingDrafts(draft)) { clipModel, clipExports ->
            clipModel.onEvent(
                EditorUiEvent.StartProjectExport(
                    ExportContent.PureDanmu,
                    ExportScope.Selected,
                    Delivery.Concatenate,
                ),
            )
            advanceUntilIdle()
            val plan = clipExports.plans.single()
            val concat = plan.concatenation
            assertNotNull(concat)
            assertEquals(listOf("c1", "c2"), concat!!.segments.map { it.clipId })
            assertEquals(4_000_000L, concat.totalDurationUs)
            assertEquals(120L, concat.frameCount)
            assertEquals(4_000_000L, plan.clip.durationUs)
            assertTrue(plan.outputName!!.endsWith("_合并.mp4"))
        }
    }

    @Test
    fun startProjectExportInvalidSelectedBlocksWithClipTitleAndReason() {
        val draft = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
            id = "invalid-project",
            imported = ImportedComments(
                name = "无效片段项目",
                document = LrcDocument(listOf(Comment(500, "甲", "一"), Comment(2_500, "乙", "二")), emptyList()),
            ),
            style = VideoStyle(size = VideoSize.MEDIUM),
            source = CommentSource.File("content://invalid-project"),
            clips = listOf(ProjectClip("bad", "越界片段", ExportRange(0L, 60_000_000L), selected = true)),
            frameRateFps = 30,
        )
        exercise(drafts = RecordingDrafts(draft)) { clipModel, clipExports ->
            clipModel.onEvent(
                EditorUiEvent.StartProjectExport(
                    ExportContent.PureDanmu,
                    ExportScope.Selected,
                    Delivery.Separate,
                ),
            )
            advanceUntilIdle()
            assertTrue(clipExports.plans.isEmpty())
            val error = clipModel.uiState.value.projectExportError.orEmpty()
            assertTrue(error.contains("越界片段"))
            assertTrue(error.contains("超出"))
            assertNull(clipModel.uiState.value.projectExport)
        }
    }

    @Test
    fun projectExportPermissionRevalidatesSnapshotAndSubmitsOnce() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(
            EditorUiEvent.StartProjectExport(
                ExportContent.PureDanmu,
                ExportScope.Full,
                Delivery.Separate,
                ExportPermission.Notifications,
            ),
        )
        advanceUntilIdle()
        assertTrue(model.uiState.value.awaitingPermission)
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))
        // 权限等待期间修改参数：旧快照必须失效，不得静默用新参数提交。
        model.onEvent(EditorUiEvent.OffsetChanged("1"))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()
        assertTrue(exports.plans.isEmpty())
        assertTrue(model.uiState.value.projectExportError!!.contains("已变更"))

        model.onEvent(
            EditorUiEvent.StartProjectExport(
                ExportContent.PureDanmu,
                ExportScope.Full,
                Delivery.Separate,
                ExportPermission.Notifications,
            ),
        )
        advanceUntilIdle()
        assertTrue(model.takePermissionRequest(ExportPermission.Notifications))
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
        advanceUntilIdle()
        assertEquals(1, exports.plans.size)
    }

    private fun EditorViewModel.openFileFixture(uri: String) {
        onEvent(EditorUiEvent.ImportRecent(RecentImport("样例", CommentSource.File(uri))))
    }

    private fun exercise(
        prefs: FakePreferences = FakePreferences(),
        replayDownloads: FakeReplayDownloads = FakeReplayDownloads(),
        recent: FakeRecent = FakeRecent(),
        drafts: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts = FakeDrafts,
        videos: com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets = FakeVideos,
        environmentCollector: DeviceEnvironmentCollector = FakeEnvironmentCollector(),
        declarationQuery: DeclarationCapabilityQuery = FakeDeclarationQuery(),
        registrySource: RegistryVersionSource = FixedRegistryVersionSource(permissiveRegistry()),
        coordinator: CapabilityQueryCoordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = registrySource,
            tracker = RequestGenerationTracker(),
        ),
        savedState: SavedStateHandle = SavedStateHandle(),
        foreground: com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession =
            com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession(),
        templates: TrialTemplates? = null,
        test: suspend TestScope.(EditorViewModel, FakeExports) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val exports = FakeExports()
        val planner = com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner(PrepareExportUseCase())
        val projectExports = com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator(
            exports, videos, planner,
            com.pockt48.lrc_to_cc_video.data.export.InMemoryProjectExportQueueStore(),
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + dispatcher),
        )
        val model = EditorViewModel(
            comments = FakeComments,
            exports = exports,
            prepareExport = PrepareExportUseCase(),
            cpuDispatcher = dispatcher,
            recent = recent,
            preferences = prefs,
            drafts = drafts,
            videos = videos,
            replayDownloads = replayDownloads,
            environmentCollector = environmentCollector,
            declarationQuery = declarationQuery,
            capabilityCoordinator = coordinator,
            projectExportPlanner = planner,
            projectExports = projectExports,
            savedState = savedState,
            foreground = foreground,
            templates = templates,
        )
        try {
            advanceUntilIdle()
            test(model, exports)
        } finally {
            model.viewModelScope.cancel()
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    private class FixedRegistryVersionSource(
        override var currentSnapshot: VerifiedOutputRegistry,
    ) : RegistryVersionSource

    private class FakeEnvironmentCollector(
        var next: DeviceEnvironmentCollection = readyEnvironment(),
    ) : DeviceEnvironmentCollector {
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun collect(): DeviceEnvironmentCollection {
            gate?.await()
            return next
        }
    }

    private class FakeDeclarationQuery(
        var next: (OutputSpec) -> CapabilityQueryResult = { CapabilityQueryResult.Supported(listOf(encoderA)) },
    ) : DeclarationCapabilityQuery {
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult = next(spec)
    }

    private object FakeDrafts : com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts {
        override suspend fun restore(): com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft? = null
        override suspend fun replace(draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) = Unit
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?) = Unit
        override suspend fun updateVideo(id: String, videoSourceId: String?) = Unit
        override suspend fun updatePosition(id: String, positionUs: Long) = Unit
        override suspend fun updateExportMode(id: String, mode: ExportMode) = Unit
        override suspend fun updateFrameRate(id: String, frameRateFps: Int?) = Unit
    }

    private object FakeVideos : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("单元测试未启用视频导入")
        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("单元测试未启用视频导入")
        override suspend fun verify(id: String) = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(
            file: java.io.File,
            displayName: String,
            sourceId: String,
        ) = error("单元测试未启用回放下载")
    }

    private object RestoredDraft : com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts {
        private val draft = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
            id = "restored",
            imported = ImportedComments(
                name = "样例",
                document = LrcDocument(listOf(Comment(1_000, "甲", "你好")), emptyList()),
            ),
            style = VideoStyle(),
            videoSourceId = "video-1",
        )
        override suspend fun restore() = draft
        override suspend fun replace(draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) = Unit
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?) = Unit
        override suspend fun updateVideo(id: String, videoSourceId: String?) = Unit
        override suspend fun updatePosition(id: String, positionUs: Long) = Unit
        override suspend fun updateExportMode(id: String, mode: ExportMode) = Unit
        override suspend fun updateFrameRate(id: String, frameRateFps: Int?) = Unit
    }

    private class RecordingDrafts(
        draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft? = null,
    ) : com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts,
        com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditRepository {
        var persistNew = false
        private var persisted = draft
        val currentDraft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft?
            get() = persisted
        var failNextCommit: com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult? = null
        val commitRevisions = mutableListOf<Long>()
        fun simulateExternalEdit(transform: (com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) -> com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) {
            persisted?.let { persisted = transform(it) }
        }
        override suspend fun read(id: String): com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft? =
            persisted?.takeIf { it.id == id }
        override suspend fun commit(
            id: String,
            expectedRevision: Long,
            mutation: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraftMutation,
        ): com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult {
            failNextCommit?.let { failure ->
                failNextCommit = null
                return failure
            }
            val latest = persisted?.takeIf { it.id == id }
                ?: return com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult.Missing
            commitRevisions += expectedRevision
            val conflict = latest.revision != expectedRevision
            if (conflict && !mutation.canReplayOnConflict(latest)) {
                return com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult.Conflict(latest)
            }
            val mutated = mutation.apply(latest)
            if (mutated == latest) {
                return com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult.Applied(latest)
            }
            val updated = mutated.copy(revision = latest.revision + 1)
            persisted = updated
            return com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult.Applied(updated)
        }
        val exportModes = mutableListOf<ExportMode>()
        val frameRates = mutableListOf<Pair<String, Int?>>()
        val videoRefs = mutableListOf<Pair<String, String?>>()
        val videoBindings = mutableListOf<Triple<String, String?, com.pockt48.lrc_to_cc_video.domain.model.VideoSelection>>()
        val positions = mutableListOf<Pair<String, Long>>()
        val styleEdits = mutableListOf<Triple<String, VideoStyle, ExportRange?>>()
        val replaced = mutableListOf<com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft>()
        var styleGate: CompletableDeferred<Unit>? = null
        var frameRateGate: CompletableDeferred<Unit>? = null
        var videoBindingReturnGate: CompletableDeferred<Unit>? = null
        var failUpdateStyle = false
        var failUpdateExportMode = false
        var failUpdateFrameRate = false
        var failUpdateVideoBinding = false
        override suspend fun restore() = persisted
        override suspend fun open(id: String) =
            replaced.lastOrNull { it.id == id } ?: persisted?.takeIf { it.id == id }
        override suspend fun replace(draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) {
            replaced += draft
            if (persistNew) persisted = draft
        }
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?) {
            styleGate?.await()
            if (failUpdateStyle) throw java.io.IOException("disk full")
            styleEdits += Triple(id, style, range)
            val current = persisted
            if (current?.id == id) {
                persisted = current.copy(style = style, exportRange = range ?: current.exportRange, revision = current.revision + 1)
            }
        }
        override suspend fun updateVideo(id: String, videoSourceId: String?) {
            videoRefs += id to videoSourceId
        }
        override suspend fun updateVideoBinding(
            id: String,
            videoSourceId: String?,
            selection: com.pockt48.lrc_to_cc_video.domain.model.VideoSelection,
        ) {
            if (failUpdateVideoBinding) throw java.io.IOException("disk full")
            videoRefs += id to videoSourceId
            videoBindings += Triple(id, videoSourceId, selection)
            persisted?.takeIf { it.id == id }?.let { current ->
                persisted = current.copy(
                    videoSourceId = videoSourceId,
                    videoSelection = selection,
                    revision = current.revision + 1,
                )
            }
            // 模拟存储已写入，调用方仍在等待 IO 调度器返回的窗口。
            videoBindingReturnGate?.await()
        }
        override suspend fun updatePosition(id: String, positionUs: Long) {
            positions += id to positionUs
        }
        override suspend fun updateExportMode(id: String, mode: ExportMode) {
            if (failUpdateExportMode) throw java.io.IOException("disk full")
            exportModes += mode
        }
        override suspend fun updateFrameRate(id: String, frameRateFps: Int?) {
            if (failUpdateFrameRate) throw java.io.IOException("disk full")
            frameRateGate?.await()
            frameRates += id to frameRateFps
            persisted?.takeIf { it.id == id && it.frameRateFps != null }?.let { current ->
                persisted = current.copy(frameRateFps = frameRateFps, revision = current.revision + 1)
            }
        }
    }

    private object AvailableVideos : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        private val asset = VideoAsset(
            id = "video-1",
            fingerprint = "fp-1",
            access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
            metadata = VideoMetadata(
                displayName = "clip.mp4",
                durationUs = 10_000_000,
                rotationDegrees = 0,
                displayWidth = 1280,
                displayHeight = 720,
                frameRate = 30f,
                containerMime = "video/mp4",
                videoMime = "video/avc",
                audioMime = null,
                hasAudio = false,
                sizeBytes = 1_024,
                hdr = false,
                seekable = true,
                modifiedMs = 0L,
            ),
        )
        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("单元测试未启用视频导入")
        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("单元测试未启用视频导入")
        override suspend fun verify(id: String) = asset
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(
            file: java.io.File,
            displayName: String,
            sourceId: String,
        ) = error("单元测试未启用回放下载")
    }

    private object MissingVideos : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets by AvailableVideos {
        override suspend fun verify(id: String) = null
    }

    private class ImportableVideos(
        private val assets: Map<String, VideoAsset> = mapOf(
            "video-1" to availableVideo("video-1"),
            "video-2" to availableVideo("video-2"),
        ),
    ) : com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets {
        val removed = mutableListOf<String>()
        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = assets.getValue(uri)
        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = assets.getValue(id)
        var replayVerification: CompletableDeferred<Unit>? = null
        override suspend fun verify(id: String): VideoAsset? {
            if (id == "replay-video") replayVerification?.await()
            return assets[id]
        }
        override suspend fun findReusableBySourceId(sourceId: String): VideoAsset? =
            assets.values.firstOrNull { it.sourceId == sourceId && it.available }
        override suspend fun remove(id: String) { removed += id }
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(
            file: java.io.File,
            displayName: String,
            sourceId: String,
        ) = error("单元测试未启用回放下载")
    }

    private object FakeComments : CommentRepository {
        override suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit): ImportedComments {
            if (source == CommentSource.File("content://blocked")) kotlinx.coroutines.awaitCancellation()
            return ImportedComments("样例", LrcDocument(listOf(Comment(5_000, "观众", "你好")), emptyList()))
        }
    }

    private class FakeRecent(initial: List<RecentImport> = emptyList()) : RecentImports {
        private var entries = initial
        val all: List<RecentImport> get() = entries

        override suspend fun list() = RecentImportRules.ordered(entries)

        override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> {
            entries = RecentImportRules.remember(entries, entry, editedAt)
            return list()
        }

        override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> {
            entries = RecentImportRules.touch(entries, source, editedAt, aspectLabel)
            return list()
        }

        override suspend fun rename(source: CommentSource, name: String): List<RecentImport> {
            entries = entries.map { if (it.source == source) it.copy(customName = name) else it }
            return list()
        }

        override suspend fun remove(source: CommentSource): List<RecentImport> {
            entries = entries.filterNot { it.source == source }
            return list()
        }
    }

    private class FakePreferences : AppPreferencesRepository {
        override val preferences = MutableStateFlow(AppPreferences())
        var defaultsGate: CompletableDeferred<Unit>? = null
        private var legacyFrameRate: Int? = null
        fun setLegacyFrameRate(fps: Int?) {
            legacyFrameRate = fps
        }
        override suspend fun saveAppearance(appearance: Appearance) {
            preferences.value = preferences.value.copy(appearance = appearance)
        }
        override suspend fun saveExportFolder(folder: String) {
            preferences.value = preferences.value.copy(output = preferences.value.output.copy(folder = folder))
        }
        override suspend fun loadDefaults(): ProjectDefaults {
            defaultsGate?.await()
            return preferences.value.projectDefaults ?: ProjectDefaults()
        }
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults {
            val updated = update(loadDefaults())
            preferences.value = preferences.value.copy(projectDefaults = updated)
            return updated
        }
        override suspend fun legacyFrameRateFps(): Int? = legacyFrameRate
    }

    private class FakeReplayDownloads(
        private val downloadables: Set<String> = emptySet(),
    ) : ReplayDownloads {
        override val state = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
        val resolved = mutableListOf<String>()
        val submitted = mutableListOf<ReplayMediaSource>()
        val redownloads = mutableListOf<ReplayMediaSource>()
        val cancelled = mutableListOf<String>()
        val discarded = mutableListOf<String>()
        var reusableAssetIdValue: String? = null
        var resolveError: Exception? = null
        var submitError: Exception? = null
        var redownloadError: Exception? = null
        var resolveGate: CompletableDeferred<Unit>? = null

        override fun downloadable(address: String) = address in downloadables

        override fun taskId(address: String): String? =
            if ("id=" in address) "replay-" + address.substringAfterLast('=') else null

        override suspend fun reusableAssetId(address: String): String? = reusableAssetIdValue

        override suspend fun resolve(address: String): ReplayMediaSource {
            resolved += address
            resolveGate?.await()
            resolveError?.let { throw it }
            return ReplayMediaSource(
                liveId = "123456",
                playlistUrl = "https://idol-vod.48.cn/x.m3u8",
                title = "标题",
                streamerName = "主播",
                startedAtMs = 0L,
            )
        }

        override suspend fun submit(source: ReplayMediaSource) {
            submitted += source
            submitError?.let { throw it }
        }

        override suspend fun redownload(source: ReplayMediaSource) {
            redownloads += source
            redownloadError?.let { throw it }
        }

        override fun cancel(id: String) {
            cancelled += id
        }
        override suspend fun discard(id: String) {
            discarded += id
        }
        override suspend fun restore() = Unit

        override suspend fun checkResumable(
            id: String,
            expectedLiveId: String?,
        ): com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck {
            val current = state.value as? ReplayDownloadState.Interrupted
            return com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck(
                if (current?.id == id && current.resumable) {
                    com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus.Available
                } else {
                    com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus.NeedsReparse
                },
            )
        }
    }

    private class FakeExports : ExportRepository {
        override val state = MutableStateFlow<ExportState>(ExportState.Idle)
        val plans = mutableListOf<ExportPlan>()
        var autoSaved = false
        private var counter = 0

        override suspend fun restore() = Unit

        override suspend fun submit(plan: ExportPlan) {
            plans += plan
            if (autoSaved) {
                val id = plan.requestId ?: "saved-${++counter}"
                val name = plan.outputName ?: "$id.mp4"
                state.value = ExportState.Saved(id, "content://saved/$name", name)
            } else {
                state.value = ExportState.Working(plan.requestId ?: "test-id")
            }
        }

        override fun cancel(id: String) {
            state.value = ExportState.Cancelled(id)
        }
    }
}

private val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)

private fun readyEnvironment() = DeviceEnvironmentCollection(
    device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
    resolution = EnvironmentResolution.Ready(
        DeviceEnvironmentFingerprint(
            buildFingerprint = "fingerprint",
            avcEncoders = listOf(encoderA),
            media3Version = "1.11.1",
            pipelineVersion = 1,
        ),
    ),
)

private fun emptyRegistry(schemaVersion: Int = 1): VerifiedOutputRegistry {
    val result = VerifiedOutputRegistry.build(schemaVersion, emptyList())
    check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
    return result.registry
}

/** 单元测试夹具 Registry：仅覆盖本文件编辑器导出所需规格/模式，不用于生产。 */
private fun permissiveRegistry(): VerifiedOutputRegistry {
    val specs = listOf(
        OutputSpec(1920, 1080, 24),
        OutputSpec(1920, 1080, 25),
        OutputSpec(1920, 1080, 30),
        OutputSpec(1920, 1080, 50),
        OutputSpec(1920, 1080, 60),
        OutputSpec(1280, 480, 24),
        OutputSpec(1280, 480, 25),
        OutputSpec(1280, 480, 30),
        OutputSpec(1280, 480, 50),
        OutputSpec(1280, 480, 60),
    )
    val environment = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoderA),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    val records = specs.flatMap { spec ->
        ExportMode.entries.map { mode ->
            VerifiedOutputRecord(
                device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                environment = environment,
                encoder = encoderA,
                spec = spec,
                mode = mode,
                evidenceRef = "fixture-${spec.width}x${spec.height}-${spec.fps}-${mode.name}",
                verifiedAtUtc = "2026-12-15T00:00:00Z",
            )
        }
    }
    val result = VerifiedOutputRegistry.build(1, records)
    check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
    return result.registry
}

private fun registryWith(records: List<VerifiedOutputRecord>): VerifiedOutputRegistry {
    val result = VerifiedOutputRegistry.build(1, records)
    check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
    return result.registry
}

private fun matchedRecord(
    spec: OutputSpec,
    mode: ExportMode = ExportMode.PureDanmu,
    encoder: EncoderIdentity = encoderA,
    evidenceRef: String = "fixture-record",
) = VerifiedOutputRecord(
    device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
    environment = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoderA),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    ),
    encoder = encoder,
    spec = spec,
    mode = mode,
    evidenceRef = evidenceRef,
    verifiedAtUtc = "2026-12-15T00:00:00Z",
)

private fun availableVideo(
    id: String,
    access: VideoAssetAccess = VideoAssetAccess.File("/data/user/0/test/files/$id.mp4"),
    sourceId: String? = null,
) = VideoAsset(
    id = id,
    fingerprint = "fp-$id",
    access = access,
    sourceId = sourceId,
    metadata = VideoMetadata(
        displayName = "$id.mp4",
        durationUs = 10_000_000,
        rotationDegrees = 0,
        displayWidth = 1280,
        displayHeight = 720,
        frameRate = 30f,
        containerMime = "video/mp4",
        videoMime = "video/avc",
        audioMime = null,
        hasAudio = false,
        sizeBytes = 1_024,
        hdr = false,
        seekable = true,
        modifiedMs = 0L,
    ),
)
