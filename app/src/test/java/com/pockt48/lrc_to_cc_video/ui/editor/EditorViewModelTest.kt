package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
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
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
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
    fun templateAppliesItsTimelineAndReturningToBlueRestoresThePreviousSolidSize() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.StyleChanged(VideoStyle(size = VideoSize.LARGE)))
        val background = CustomBackground(BackgroundImage("draft", 1920, 1080))
        model.onEvent(EditorUiEvent.ApplyTemplate(VideoStyle(
            size = VideoSize.LANDSCAPE_LARGE, offsetMs = -750, customBackground = background,
        )))
        advanceUntilIdle()
        assertEquals(background, model.uiState.value.style.customBackground)
        assertEquals(4_250L, model.uiState.value.timeline.single().timeMs)
        model.onEvent(EditorUiEvent.SolidBackgroundChanged(VideoStyle.BLUE))
        assertEquals(VideoSize.LARGE, model.uiState.value.style.size)
        assertEquals(VideoStyle.BLUE, model.uiState.value.style.background)
        assertEquals(null, model.uiState.value.style.customBackground)
    }

    @Test
    fun quickTemplateKeepsProjectSizeOffsetAndDuration() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.StyleChanged(VideoStyle(size = VideoSize.LARGE)))
        model.onEvent(EditorUiEvent.OffsetChanged("-1"))
        model.onEvent(EditorUiEvent.DurationChanged("12"))
        val picture = CustomBackground(BackgroundImage("draft", 1920, 1080))
        model.onEvent(EditorUiEvent.ApplyTemplate(
            VideoStyle(size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000,
                customBackground = picture), keepProjectTiming = true,
        ))
        advanceUntilIdle()
        assertEquals(picture, model.uiState.value.style.customBackground)
        assertEquals(VideoSize.LARGE, model.uiState.value.style.size)
        assertEquals(4_000L, model.uiState.value.timeline.single().timeMs)
        assertEquals(12_000L, model.uiState.value.durationMs)
    }

    @Test
    fun d2FullTemplateApplyKeepsProjectTimingAndRangeUntilTimingOverrideIsSelected() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("-1"))
        model.onEvent(EditorUiEvent.DurationChanged("12"))
        val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
        model.onEvent(EditorUiEvent.ExportRangeChanged(range))
        advanceUntilIdle()
        val picture = CustomBackground(BackgroundImage("draft", 1920, 1080))
        val template = VideoStyle(
            size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000, customBackground = picture,
        )

        // 默认完整应用（未勾选）：应用模板尺寸/背景，但保留项目导出区间与弹幕偏移。
        model.onEvent(EditorUiEvent.ApplyTemplate(template, keepProjectTiming = true, keepProjectLayout = false))
        advanceUntilIdle()
        val preserved = model.uiState.value
        assertEquals(picture, preserved.style.customBackground)
        assertEquals(VideoSize.LANDSCAPE_LARGE, preserved.style.size)
        assertEquals(-1_000, preserved.style.offsetMs)
        assertEquals(4_000L, preserved.timeline.single().timeMs)
        assertEquals(12_000L, preserved.durationMs)
        assertEquals(range, preserved.exportRange)
        assertNotNull(preserved.clip)

        // 主动勾选「同时应用模板的时间设置」：用模板时间覆盖并复位非全量导出区间。
        model.onEvent(EditorUiEvent.ApplyTemplate(template, keepProjectTiming = false, keepProjectLayout = false))
        advanceUntilIdle()
        val overridden = model.uiState.value
        assertEquals(300, overridden.style.offsetMs)
        assertEquals(5_300L, overridden.timeline.single().timeMs)
        assertEquals(9_000L, overridden.durationMs)
        assertEquals(ExportRange(), overridden.exportRange)
    }

    @Test
    fun d2RepeatedTemplateApplicationsKeepSingleOffsetWithoutAccumulation() = exercise { model, _ ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("-1"))
        model.onEvent(EditorUiEvent.DurationChanged("12"))
        val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
        model.onEvent(EditorUiEvent.ExportRangeChanged(range))
        advanceUntilIdle()
        val picture = CustomBackground(BackgroundImage("draft", 1920, 1080))
        val template = VideoStyle(
            size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000, customBackground = picture,
        )

        repeat(2) {
            model.onEvent(EditorUiEvent.ApplyTemplate(template, keepProjectTiming = true, keepProjectLayout = false))
            advanceUntilIdle()
            assertEquals("保留模式下重复应用不得累计偏移", -1_000, model.uiState.value.style.offsetMs)
            assertEquals(12_000L, model.uiState.value.durationMs)
            assertEquals(range, model.uiState.value.exportRange)
        }

        repeat(2) {
            model.onEvent(EditorUiEvent.ApplyTemplate(template, keepProjectTiming = false, keepProjectLayout = false))
            advanceUntilIdle()
            assertEquals("覆盖模式重复应用应保持模板固定值而非叠加", 300, model.uiState.value.style.offsetMs)
            assertEquals(9_000L, model.uiState.value.durationMs)
            assertEquals(ExportRange(), model.uiState.value.exportRange)
        }
    }

    @Test
    fun d2DefaultTemplateApplyKeepsExportClipAndOffsetWhenExportedImmediately() = exercise { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.OffsetChanged("-2.5"))
        model.onEvent(EditorUiEvent.DurationChanged("12"))
        val range = ExportRange(1_500_000, 3_400_000, keepContext = false)
        model.onEvent(EditorUiEvent.ExportRangeChanged(range))
        advanceUntilIdle()
        val picture = CustomBackground(BackgroundImage("draft", 1920, 1080))
        model.onEvent(EditorUiEvent.ApplyTemplate(
            VideoStyle(size = VideoSize.LANDSCAPE_LARGE, offsetMs = 300, durationMs = 9_000, customBackground = picture),
            keepProjectTiming = true, keepProjectLayout = false,
        ))
        advanceUntilIdle()

        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        val plan = exports.plans.single()
        assertEquals(range.resolve(model.uiState.value.durationUs), plan.clip)
        assertEquals(1_500_000L, plan.clip.startUs)
        assertEquals(3_400_000L, plan.clip.endUs)
        assertEquals(-2_500, plan.style.offsetMs)
        assertEquals("弹幕偏移仍只应用一次", 2_500L, plan.timeline.single().timeMs)
        assertEquals(picture, plan.style.customBackground)
        assertFalse(plan.fullProject)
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
    fun directGenerateCannotBypassBlockPolicy() = exercise(
        registrySource = FixedRegistryVersionSource(emptyRegistry()),
    ) { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        assertFalse("空 Registry 标准预设策略应为 Block", model.uiState.value.capabilityPermitsExport)

        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        assertTrue("Block 策略拒绝时不得提交导出", exports.plans.isEmpty())
        assertTrue(model.uiState.value.exportError.orEmpty().contains("暂不可导出"))
        assertFalse(model.uiState.value.submitting)
        assertFalse(model.uiState.value.awaitingPermission)
        assertFalse(model.uiState.value.pendingExportWarning)
        assertNull(model.uiState.value.permissionToLaunch)
    }

    @Test
    fun directGenerateCannotBypassUnsupportedPreGate() = exercise(
        declarationQuery = FakeDeclarationQuery { CapabilityQueryResult.Unsupported },
    ) { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
        assertEquals("设备明确不支持当前规格", model.uiState.value.exportError)
        assertFalse(model.uiState.value.submitting)
    }

    @Test
    fun directGenerateCannotBypassFpsGateAt24And25EvenForCustomSpec() {
        for (fps in listOf(24, 25)) {
            val prefs = FakePreferences()
            exercise(
                prefs = prefs,
                declarationQuery = FakeDeclarationQuery { CapabilityQueryResult.QueryFailed },
                registrySource = FixedRegistryVersionSource(emptyRegistry()),
            ) { model, exports ->
                model.openFileFixture("content://sample")
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.FrameRateChanged(fps))
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
                advanceUntilIdle()

                model.onEvent(EditorUiEvent.Generate(null))
                advanceUntilIdle()

                assertTrue("$fps fps 门禁拒绝时不得提交导出", exports.plans.isEmpty())
                assertEquals("当前帧率需通过设备验证后才能导出", model.uiState.value.exportError)
                assertFalse(model.uiState.value.pendingExportWarning)
            }
        }
    }

    @Test
    fun directGenerateRejectsPendingDecision() = exercise(
        registrySource = FixedRegistryVersionSource(
            registryWith(listOf(matchedRecord(OutputSpec(1920, 1080, 30), ExportMode.PureDanmu))),
        ),
        declarationQuery = FakeDeclarationQuery { CapabilityQueryResult.QueryFailed },
    ) { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
        assertEquals("当前规格等待人工确认，暂不可导出", model.uiState.value.exportError)
        assertFalse(model.uiState.value.submitting)
    }

    @Test
    fun directGenerateRejectsNonReadyEnvironmentsByEnvironmentRules() {
        for ((environment, expected) in listOf(
            EnvironmentResolution.Pending to "正在确认当前规格的设备能力，请稍后重试",
            EnvironmentResolution.Incomplete to "设备环境信息不完整，暂不可导出",
        )) {
            val collector = FakeEnvironmentCollector().apply {
                next = DeviceEnvironmentCollection(
                    DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                    environment,
                )
            }
            exercise(
                environmentCollector = collector,
                declarationQuery = FakeDeclarationQuery { CapabilityQueryResult.QueryFailed },
            ) { model, exports ->
                model.openFileFixture("content://sample")
                advanceUntilIdle()
                model.onEvent(EditorUiEvent.Generate(null))
                advanceUntilIdle()
                assertTrue(exports.plans.isEmpty())
                assertEquals(expected, model.uiState.value.exportError)
            }
        }
    }

    @Test
    fun generateWaitsForUnresolvedGateThenSubmitsAfterResolution() {
        val collector = FakeEnvironmentCollector().apply { gate = CompletableDeferred() }
        exercise(environmentCollector = collector) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            assertFalse("能力尚未解析时 UI 不得允许导出", model.uiState.value.capabilityPermitsExport)

            model.onEvent(EditorUiEvent.Generate(null))
            runCurrent()
            assertTrue("能力未解析时 Generate 应等待", model.uiState.value.submitting)
            assertTrue(exports.plans.isEmpty())

            collector.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertFalse(model.uiState.value.submitting)
        }
    }

    @Test
    fun allowWithWarningRequiresConfirmationAndCancelDoesNotSubmit() {
        val authority = ExportWarningAuthority()
        exercise(
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            assertTrue(model.uiState.value.capabilityPermitsExport)

            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)
            assertFalse(model.uiState.value.submitting)
            assertTrue(exports.plans.isEmpty())

            model.onEvent(EditorUiEvent.DismissExportWarning)
            advanceUntilIdle()
            assertFalse(model.uiState.value.pendingExportWarning)
            assertNull(model.uiState.value.exportError)
            assertTrue(exports.plans.isEmpty())
            assertEquals(0, authority.activeCount)

            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertNotNull("确认后计划必须携带绑定授权上下文的警告确认令牌", exports.plans.single().warningConfirmationToken)
            assertFalse(model.uiState.value.pendingExportWarning)
            assertFalse(model.uiState.value.submitting)
            assertEquals(0, authority.activeCount)
        }
    }

    @Test
    fun allowWithWarningConfirmThenRequestsPermissionBeforeSubmit() {
        val authority = ExportWarningAuthority()
        exercise(
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()

            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)
            assertFalse(model.uiState.value.awaitingPermission)
            assertNull(model.uiState.value.permissionToLaunch)
            assertTrue(exports.plans.isEmpty())

            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertFalse(model.uiState.value.pendingExportWarning)
            assertTrue(model.uiState.value.awaitingPermission)
            assertEquals(ExportPermission.Notifications, model.uiState.value.permissionToLaunch)
            assertEquals(1, authority.activeCount)
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertNotNull(exports.plans.single().warningConfirmationToken)
            assertEquals(0, authority.activeCount)
        }
    }

    @Test
    fun permissionLaunchFailureRevokesWarningConfirmation() {
        val authority = ExportWarningAuthority()
        exercise(
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Storage))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertTrue(model.uiState.value.awaitingPermission)
            assertEquals(1, authority.activeCount)
            assertTrue(model.takePermissionRequest(ExportPermission.Storage))

            model.onEvent(EditorUiEvent.PermissionLaunchFailed(ExportPermission.Storage))
            advanceUntilIdle()

            assertFalse(model.uiState.value.awaitingPermission)
            assertFalse(model.uiState.value.pendingExportWarning)
            assertNotNull(model.uiState.value.exportError)
            assertTrue(exports.plans.isEmpty())
            assertEquals("权限启动失败必须撤销已签发确认令牌", 0, authority.activeCount)
        }
    }

    @Test
    fun storagePermissionDenialRevokesWarningConfirmation() {
        val authority = ExportWarningAuthority()
        exercise(
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Storage))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertTrue(model.uiState.value.awaitingPermission)
            assertEquals(1, authority.activeCount)
            assertTrue(model.takePermissionRequest(ExportPermission.Storage))

            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, false))
            advanceUntilIdle()

            assertFalse(model.uiState.value.awaitingPermission)
            assertTrue(model.uiState.value.exportError.orEmpty().contains("存储权限"))
            assertTrue(exports.plans.isEmpty())
            assertEquals("权限拒绝必须撤销已签发确认令牌", 0, authority.activeCount)
        }
    }

    @Test
    fun snapshotChangeAfterWarningConfirmRevokesIssuedToken() {
        val authority = ExportWarningAuthority()
        exercise(
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertTrue(model.uiState.value.awaitingPermission)
            assertEquals(1, authority.activeCount)
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(background = VideoStyle.BLUE)))
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue(exports.plans.isEmpty())
            assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
            assertEquals("权限等待快照失效必须撤销已签发确认令牌", 0, authority.activeCount)
        }
    }

    @Test
    fun deniedAuthorizationAfterWarningConfirmRevokesIssuedToken() {
        val authority = ExportWarningAuthority()
        val collector = FakeEnvironmentCollector()
        val declaration = FakeDeclarationQuery()
        exercise(
            environmentCollector = collector,
            declarationQuery = declaration,
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            warningAuthority = authority,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)

            val oldEnvironment = readyEnvironment()
            val changedEnvironment = DeviceEnvironmentCollection(
                DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                EnvironmentResolution.Ready(
                    DeviceEnvironmentFingerprint("changed-on-confirm", listOf(encoderA), "1.11.1", 1),
                ),
            )
            // 确认时第一次评估仍使用旧环境（与警告上下文一致），紧接的再次授权遇到新环境 + Unsupported。
            collector.sequence.addLast(oldEnvironment)
            collector.sequence.addLast(changedEnvironment)
            declaration.next = { CapabilityQueryResult.Unsupported }

            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()

            assertTrue("签发后紧接授权被拒不得执行", exports.plans.isEmpty())
            assertEquals("设备明确不支持当前规格", model.uiState.value.exportError)
            assertEquals("确认后授权失败必须撤销已签发令牌", 0, authority.activeCount)
        }
    }

    @Test
    fun exportEvaluatorEnvironmentInvalidationDoesNotDoubleInvalidateDuringAutoRefresh() {
        val collector = FakeEnvironmentCollector()
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = FixedRegistryVersionSource(emptyRegistry()),
            tracker = RequestGenerationTracker(),
        )
        exercise(
            environmentCollector = collector,
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
            coordinator = coordinator,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)

            val epochBefore = coordinator.invalidations.value
            collector.next = DeviceEnvironmentCollection(
                DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                EnvironmentResolution.Ready(
                    DeviceEnvironmentFingerprint("changed-cross", listOf(encoderA), "1.11.1", 1),
                ),
            )
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()

            assertEquals(
                "评估器失效后 ViewModel 自动刷新不得再次全局失效",
                epochBefore + 1,
                coordinator.invalidations.value,
            )
            assertTrue(exports.plans.isEmpty())
            assertTrue(model.uiState.value.exportError.orEmpty().contains("警告条件已变化"))
        }
    }

    @Test
    fun warningConfirmationExpiresWhenRegistryChangesDuringPermissionWait() {
        val source = FixedRegistryVersionSource(emptyRegistry())
        exercise(registrySource = source) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertTrue(model.uiState.value.awaitingPermission)
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            source.currentSnapshot = emptyRegistry(schemaVersion = 2)
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue("Registry 变化后旧确认不得直接授权执行", exports.plans.isEmpty())
            assertTrue("应重新进入警告确认", model.uiState.value.pendingExportWarning)
            assertFalse(model.uiState.value.awaitingPermission)

            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertNotNull(exports.plans.single().warningConfirmationToken)
        }
    }

    @Test
    fun warningConfirmationExpiresWhenEnvironmentChangesDuringPermissionWait() {
        val collector = FakeEnvironmentCollector()
        exercise(
            environmentCollector = collector,
            registrySource = FixedRegistryVersionSource(emptyRegistry()),
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertTrue(model.uiState.value.awaitingPermission)
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            collector.next = DeviceEnvironmentCollection(
                DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                EnvironmentResolution.Ready(
                    DeviceEnvironmentFingerprint("changed-env", listOf(encoderA), "1.11.1", 1),
                ),
            )
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue("环境变化后旧确认不得直接授权执行", exports.plans.isEmpty())
            assertTrue(model.uiState.value.pendingExportWarning)

            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertNotNull(exports.plans.single().warningConfirmationToken)
        }
    }

    @Test
    fun policyChangingFromAllowToAllowWithWarningDuringPermissionWaitRequiresConfirmation() {
        val source = FixedRegistryVersionSource(
            registryWith(listOf(matchedRecord(OutputSpec(1280, 480, 30), ExportMode.PureDanmu))),
        )
        exercise(registrySource = source) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(ExportPermission.Notifications))
            advanceUntilIdle()
            assertTrue("Allow 路径无需警告", model.uiState.value.awaitingPermission)
            assertFalse(model.uiState.value.pendingExportWarning)
            assertTrue(model.takePermissionRequest(ExportPermission.Notifications))

            source.currentSnapshot = emptyRegistry()
            model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, true))
            advanceUntilIdle()

            assertTrue("Allow 变为 AllowWithWarning 后不得无确认执行", exports.plans.isEmpty())
            assertTrue(model.uiState.value.pendingExportWarning)
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()
            assertEquals(1, exports.plans.size)
            assertNotNull(exports.plans.single().warningConfirmationToken)
        }
    }

    @Test
    fun changingAuthorizationContextWhileWarningPendingRejectsOldConfirmation() {
        val source = FixedRegistryVersionSource(emptyRegistry())
        exercise(registrySource = source) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(null))
            advanceUntilIdle()
            assertTrue(model.uiState.value.pendingExportWarning)

            source.currentSnapshot = emptyRegistry(schemaVersion = 2)
            model.onEvent(EditorUiEvent.ConfirmExportWarning)
            advanceUntilIdle()

            assertTrue("警告条件变化后旧确认不得执行", exports.plans.isEmpty())
            assertFalse(model.uiState.value.pendingExportWarning)
            assertTrue(model.uiState.value.exportError.orEmpty().contains("警告条件已变化"))
        }
    }

    @Test
    fun changingSettingsWhileWarningPendingAbortsConfirm() = exercise(
        registrySource = FixedRegistryVersionSource(emptyRegistry()),
    ) { model, exports ->
        model.openFileFixture("content://sample")
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
        advanceUntilIdle()
        model.onEvent(EditorUiEvent.Generate(null))
        advanceUntilIdle()
        assertTrue(model.uiState.value.pendingExportWarning)

        model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(background = VideoStyle.BLUE)))
        model.onEvent(EditorUiEvent.ConfirmExportWarning)
        advanceUntilIdle()

        assertTrue(exports.plans.isEmpty())
        assertFalse(model.uiState.value.pendingExportWarning)
        assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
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
    fun registryChangeWhileAwaitingPermissionRejectsBeforeSubmit() {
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

            assertTrue("实际执行前再次校验必须拒绝旧策略", exports.plans.isEmpty())
            assertTrue(model.uiState.value.exportError.orEmpty().contains("暂不可导出"))
            assertFalse(model.uiState.value.awaitingPermission)
        }
    }

    @Test
    fun environmentChangeWhileAwaitingPermissionRejectsBeforeSubmit() {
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

            assertTrue(exports.plans.isEmpty())
            assertEquals("设备明确不支持当前规格", model.uiState.value.exportError)
        }
    }

    @Test
    fun changingSpecDuringGateResolutionAbortsStaleResponse() {
        val collector = FakeEnvironmentCollector().apply { gate = CompletableDeferred() }
        exercise(environmentCollector = collector) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()
            model.onEvent(EditorUiEvent.Generate(null))
            runCurrent()
            assertTrue(model.uiState.value.submitting)

            model.onEvent(EditorUiEvent.StyleChanged(model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
            collector.gate?.complete(Unit)
            advanceUntilIdle()

            assertTrue(exports.plans.isEmpty())
            assertTrue(model.uiState.value.exportError.orEmpty().contains("变更"))
            assertFalse(model.uiState.value.submitting)
        }
    }

    @Test
    fun supersededGateRequestDoesNotAuthorizeExport() {
        val registrySource = FixedRegistryVersionSource(permissiveRegistry())
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = registrySource,
            tracker = RequestGenerationTracker(),
        )
        val collector = FakeEnvironmentCollector()
        val declaration = FakeDeclarationQuery()
        exercise(
            environmentCollector = collector,
            declarationQuery = declaration,
            registrySource = registrySource,
            coordinator = coordinator,
        ) { model, exports ->
            model.openFileFixture("content://sample")
            advanceUntilIdle()

            // 让 ViewModel 的失效联动刷新停在环境采集，只让导出前校验发起唯一的手动查询。
            val refreshGate = CompletableDeferred<Unit>()
            collector.gateNext = refreshGate
            coordinator.invalidateEnvironment()
            runCurrent()
            assertTrue(model.uiState.value.capability.loading)
            declaration.manual = true

            model.onEvent(EditorUiEvent.Generate(null))
            runCurrent()
            assertEquals(1, declaration.requests.size)
            val pending = declaration.requests.single()
            coordinator.invalidateEnvironment()
            declaration.manual = false
            pending.second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
            refreshGate.complete(Unit)
            advanceUntilIdle()

            assertEquals("失效重查不得产生多余门禁请求", 1, declaration.requests.size)
            assertTrue(exports.plans.isEmpty())
            assertEquals("设备能力策略已过期，请重试", model.uiState.value.exportError)
            assertFalse(model.uiState.value.submitting)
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

    private fun restoredDraft(
        exportMode: ExportMode? = null,
        source: CommentSource? = null,
        frameRateFps: Int? = null,
    ) = com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft(
        id = "restored",
        imported = ImportedComments(
            name = "样例",
            document = LrcDocument(listOf(Comment(1_000, "甲", "你好")), emptyList()),
        ),
        style = VideoStyle(),
        source = source,
        videoSourceId = "video-1",
        exportMode = exportMode,
        frameRateFps = frameRateFps,
    )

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
        warningAuthority: ExportWarningAuthority = ExportWarningAuthority(),
        test: suspend TestScope.(EditorViewModel, FakeExports) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val exports = FakeExports()
        val model = EditorViewModel(
            FakeComments, exports, PrepareExportUseCase(), dispatcher, recent, prefs, drafts, videos, replayDownloads,
            environmentCollector, declarationQuery, coordinator, warningAuthority,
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
        var calls = 0
        var gate: CompletableDeferred<Unit>? = null
        var gateNext: CompletableDeferred<Unit>? = null
        val sequence = ArrayDeque<DeviceEnvironmentCollection>()
        override suspend fun collect(): DeviceEnvironmentCollection {
            calls++
            val nextGate = gateNext
            if (nextGate != null) {
                gateNext = null
                nextGate.await()
            }
            gate?.await()
            return sequence.removeFirstOrNull() ?: next
        }
    }

    private class FakeDeclarationQuery(
        var next: (OutputSpec) -> CapabilityQueryResult = { CapabilityQueryResult.Supported(listOf(encoderA)) },
    ) : DeclarationCapabilityQuery {
        var calls = 0
        var manual = false
        val specs = mutableListOf<OutputSpec>()
        val requests = mutableListOf<Pair<OutputSpec, CompletableDeferred<CapabilityQueryResult>>>()
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult {
            calls++
            specs += spec
            if (!manual) return next(spec)
            val deferred = CompletableDeferred<CapabilityQueryResult>()
            requests += spec to deferred
            return deferred.await()
        }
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
        private val draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft? = null,
    ) : com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts {
        val exportModes = mutableListOf<ExportMode>()
        val frameRates = mutableListOf<Pair<String, Int?>>()
        val replaced = mutableListOf<com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft>()
        override suspend fun restore() = draft
        override suspend fun replace(draft: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) {
            replaced += draft
        }
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?) = Unit
        override suspend fun updateVideo(id: String, videoSourceId: String?) = Unit
        override suspend fun updatePosition(id: String, positionUs: Long) = Unit
        override suspend fun updateExportMode(id: String, mode: ExportMode) {
            exportModes += mode
        }
        override suspend fun updateFrameRate(id: String, frameRateFps: Int?) {
            frameRates += id to frameRateFps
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
        override suspend fun import(
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = assets.getValue(uri)
        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = assets.getValue(id)
        override suspend fun verify(id: String) = assets[id]
        override suspend fun remove(id: String) = Unit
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
        override suspend fun loadDefaults() = preferences.value.projectDefaults ?: ProjectDefaults()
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
        val discarded = mutableListOf<String>()

        override fun downloadable(address: String) = address in downloadables

        override fun taskId(address: String): String? =
            if ("id=" in address) "replay-" + address.substringAfterLast('=') else null

        override suspend fun resolve(address: String): ReplayMediaSource {
            resolved += address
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
        }

        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) {
            discarded += id
        }
        override suspend fun restore() = Unit
    }

    private class FakeExports : ExportRepository {
        override val state = MutableStateFlow<ExportState>(ExportState.Idle)
        val plans = mutableListOf<ExportPlan>()

        override suspend fun restore() = Unit

        override suspend fun submit(plan: ExportPlan) {
            plans += plan
            state.value = ExportState.Working("test-id")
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
) = VideoAsset(
    id = id,
    fingerprint = "fp-$id",
    access = access,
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
