package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.policy.SpecCategoryClassifier
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B-02-B：EditorViewModel 能力查询状态、竞态、环境/Registry 失效与策略接线。 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorCapabilityViewModelTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    private fun fingerprint(vararg encoders: EncoderIdentity = arrayOf(encoderA)) = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = encoders.toList(),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )

    private fun readyCollection(vararg encoders: EncoderIdentity = arrayOf(encoderA)) =
        DeviceEnvironmentCollection(device, EnvironmentResolution.Ready(fingerprint(*encoders)))

    private fun emptyRegistry(schemaVersion: Int = 1): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(schemaVersion, emptyList())
        check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
        return result.registry
    }

    private fun registryWith(record: VerifiedOutputRecord): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(1, listOf(record))
        check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
        return result.registry
    }

    private fun draft(
        style: VideoStyle = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
        exportMode: ExportMode? = null,
        frameRateFps: Int? = 30,
        videoSourceId: String? = null,
    ) = ProjectDraft(
        id = "restored",
        imported = ImportedComments(
            name = "样例",
            document = LrcDocument(listOf(Comment(1_000, "甲", "你好")), emptyList()),
        ),
        style = style,
        exportMode = exportMode,
        frameRateFps = frameRateFps,
        videoSourceId = videoSourceId,
    )

    private fun verifiedRecord(
        spec: OutputSpec,
        encoder: EncoderIdentity = encoderA,
        mode: ExportMode = ExportMode.PureDanmu,
    ) = VerifiedOutputRecord(
        device = device,
        environment = fingerprint(encoder),
        encoder = encoder,
        spec = spec,
        mode = mode,
        evidenceRef = "evidence-1",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )

    private fun modelTest(
        collector: ControllableEnvironmentCollector = ControllableEnvironmentCollector(),
        declaration: ControllableDeclarationQuery = ControllableDeclarationQuery(),
        registrySource: MutableRegistrySource = MutableRegistrySource(emptyRegistry()),
        projectDraft: ProjectDraft? = null,
        videos: VideoAssets = TestVideos,
        block: suspend TestScope.(Harness) -> Unit,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val preferences = TestPreferences()
        val drafts = TestDrafts(projectDraft)
        val exports = TestExports()
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = registrySource,
            tracker = RequestGenerationTracker(),
        )
        val planner = com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner(PrepareExportUseCase())
        val projectExports = com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator(
            exports, videos, planner,
            com.pockt48.lrc_to_cc_video.data.export.InMemoryProjectExportQueueStore(),
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()),
        )
        val model = EditorViewModel(
            comments = TestComments,
            exports = exports,
            prepareExport = PrepareExportUseCase(),
            cpuDispatcher = dispatcher,
            recent = TestRecent,
            preferences = preferences,
            drafts = drafts,
            videos = videos,
            replayDownloads = TestReplayDownloads,
            environmentCollector = collector,
            declarationQuery = declaration,
            capabilityCoordinator = coordinator,
            projectExportPlanner = planner,
            projectExports = projectExports,
        )
        val harness = Harness(model, collector, declaration, registrySource, preferences, drafts, coordinator)
        try {
            block(harness)
        } finally {
            model.viewModelScope.cancel()
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun initialLoadingAndSupportedWithoutVerifiedRecordIsNotVerified() = modelTest(
        collector = ControllableEnvironmentCollector().apply { gate = CompletableDeferred() },
    ) { h ->
        assertEquals(null, h.model.uiState.value.capability.policy)

        runCurrent()
        assertTrue(h.model.uiState.value.capability.loading)

        h.collector.gate?.complete(Unit)
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertFalse(capability.loading)
        assertEquals(EnvironmentResolution.Ready(fingerprint()), capability.environment)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), capability.declaration)
        assertEquals(VerifiedMatchResult.NotMatched, capability.verifiedMatch)
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        // 新项目默认 1080p@30（标准预设）且 Registry 为空 → Supported 但未验证 → Block，而不是设备不支持。
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
        assertEquals(OutputSpec(1920, 1080, 30), capability.spec)
        assertTrue(capability.requestToken > 0)

        val notice = capabilityNoticeOf(capability)
        assertEquals(R.string.capability_status_unverified_block, notice?.text)
        assertNotEquals(R.string.capability_status_verified_available, notice?.text)
        assertNotEquals(R.string.capability_status_unsupported, notice?.text)
    }

    @Test
    fun outputSpecSwitchUpdatesDeclarationAndPolicy() = modelTest { h ->
        advanceUntilIdle()
        val firstToken = h.model.uiState.value.capability.requestToken

        val currentStyle = h.model.uiState.value.style
        h.model.onEvent(EditorUiEvent.StyleChanged(currentStyle.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(OutputSpec(1280, 720, 30), capability.spec)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), capability.declaration)
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
        assertTrue(capability.requestToken > firstToken)
        assertEquals(OutputSpec(1280, 720, 30), h.declaration.queriedSpecs.last())
        assertEquals(R.string.capability_status_unverified_block, capabilityNoticeOf(capability)?.text)
    }

    @Test
    fun rapidSpecSwitchKeepsOnlyLatestResult() = modelTest { h ->
        advanceUntilIdle()
        h.declaration.manual = true

        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.LANDSCAPE_SMALL)))
        runCurrent()

        assertEquals(2, h.declaration.requests.size)
        assertEquals(OutputSpec(1280, 720, 30), h.declaration.requests[0].first)
        assertEquals(OutputSpec(960, 540, 30), h.declaration.requests[1].first)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        val latest = h.model.uiState.value.capability
        assertEquals(OutputSpec(960, 540, 30), latest.spec)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), latest.declaration)
        assertFalse(latest.loading)

        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        advanceUntilIdle()
        assertEquals(latest, h.model.uiState.value.capability)
    }

    @Test
    fun cancelledRequestDoesNotPublishAfterViewModelCleared() = modelTest { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        assertEquals(1, h.declaration.requests.size)
        val before = h.model.uiState.value.capability
        assertTrue(before.loading)

        h.model.viewModelScope.cancel()
        advanceUntilIdle()
        h.declaration.requests[0].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        advanceUntilIdle()

        assertEquals(before, h.model.uiState.value.capability)
    }

    @Test
    fun unsupportedPrecedesNonReadyEnvironment() = modelTest(
        collector = ControllableEnvironmentCollector().apply {
            next = DeviceEnvironmentCollection(device, EnvironmentResolution.Pending)
        },
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.Unsupported }
        },
    ) { h ->
        advanceUntilIdle()

        val pendingCapability = h.model.uiState.value.capability
        assertEquals(EnvironmentResolution.Pending, pendingCapability.environment)
        assertEquals(CapabilityQueryResult.Unsupported, pendingCapability.declaration)
        assertEquals(CapabilityState.Unsupported, pendingCapability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), pendingCapability.policy)
        assertEquals(R.string.capability_status_unsupported, capabilityNoticeOf(pendingCapability)?.text)

        h.collector.next = DeviceEnvironmentCollection(device, EnvironmentResolution.Incomplete)
        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()

        val incompleteCapability = h.model.uiState.value.capability
        assertEquals(EnvironmentResolution.Incomplete, incompleteCapability.environment)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), incompleteCapability.policy)
        assertEquals(R.string.capability_status_unsupported, capabilityNoticeOf(incompleteCapability)?.text)
    }

    @Test
    fun incompleteEnvironmentWithQueryFailedIsNotPresentedAsUnsupported() = modelTest(
        collector = ControllableEnvironmentCollector().apply {
            next = DeviceEnvironmentCollection(device, EnvironmentResolution.Incomplete)
        },
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.QueryFailed }
        },
    ) { h ->
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(CapabilityQueryResult.QueryFailed, capability.declaration)
        assertNotEquals(CapabilityQueryResult.Unsupported, capability.declaration)
        assertEquals(CapabilityState.QueryFailed, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
        val notice = capabilityNoticeOf(capability)
        assertEquals(R.string.capability_status_environment_incomplete, notice?.text)
        assertNotEquals(R.string.capability_status_unsupported, notice?.text)
    }

    @Test
    fun pendingEnvironmentWithQueryFailedResolvesThenDecide() = modelTest(
        collector = ControllableEnvironmentCollector().apply {
            next = DeviceEnvironmentCollection(device, EnvironmentResolution.Pending)
        },
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.QueryFailed }
        },
    ) { h ->
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(CapabilityQueryResult.QueryFailed, capability.declaration)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide), capability.policy)
        assertEquals(R.string.capability_status_resolve_then_decide, capabilityNoticeOf(capability)?.text)
    }

    @Test
    fun readyEnvironmentWithQueryFailedAllowsWithWarningAt30AndFpsGateAt24() = modelTest(
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.QueryFailed }
        },
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE)),
    ) { h ->
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(CapabilityQueryResult.QueryFailed, capability.declaration)
        assertEquals(CapabilityState.QueryFailed, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), capability.policy)
        val notice = capabilityNoticeOf(capability)
        assertEquals(R.string.capability_status_query_failed_warning, notice?.text)
        assertNotEquals(R.string.capability_status_unsupported, notice?.text)

        h.model.onEvent(EditorUiEvent.FrameRateChanged(24))
        advanceUntilIdle()

        val fpsGate = h.model.uiState.value.capability
        assertEquals(OutputSpec(1920, 1080, 24), fpsGate.spec)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), fpsGate.policy)
        assertEquals(R.string.capability_status_fps_gate, capabilityNoticeOf(fpsGate)?.text)
        assertNotEquals(R.string.capability_status_unsupported, capabilityNoticeOf(fpsGate)?.text)
    }

    @Test
    fun environmentChangeInvalidatesOldCacheAndSameEnvironmentReusesCache() = modelTest { h ->
        advanceUntilIdle()
        val initialCalls = h.declaration.calls
        val initialCollects = h.collector.calls

        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()
        assertEquals(initialCollects + 1, h.collector.calls)
        assertEquals(initialCalls, h.declaration.calls)

        h.collector.next = readyCollection(encoderB)
        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()
        assertEquals(EnvironmentResolution.Ready(fingerprint(encoderB)), h.model.uiState.value.capability.environment)
        assertEquals(initialCalls + 1, h.declaration.calls)

        h.collector.next = readyCollection(encoderA)
        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()
        // A → B 时环境变化已清空两层缓存，切回 A 必须重新查询而不是复用旧 A。
        assertEquals(initialCalls + 2, h.declaration.calls)
        assertEquals(EnvironmentResolution.Ready(fingerprint(encoderA)), h.model.uiState.value.capability.environment)
    }

    @Test
    fun environmentChangeDuringRequestDoesNotPublishOldResult() = modelTest { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        assertEquals(1, h.declaration.requests.size)

        h.collector.next = readyCollection(encoderB)
        h.model.refreshCapabilityEnvironment()
        runCurrent()
        assertEquals(2, h.declaration.requests.size)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(EnvironmentResolution.Ready(fingerprint(encoderB)), capability.environment)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), capability.declaration)
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        assertNotEquals(CapabilityState.Unsupported, capability.capabilityState)
        assertEquals(OutputSpec(1280, 720, 30), capability.spec)
        println("env=${capability.environment}")
    }

    @Test
    fun registryChangeOnlyInvalidatesVerificationAndReusesDeclarationCache() = modelTest(
        registrySource = MutableRegistrySource(
            registryWith(
                VerifiedOutputRecord(
                    device = device,
                    environment = fingerprint(),
                    encoder = encoderA,
                    spec = OutputSpec(1280, 720, 30),
                    mode = ExportMode.PureDanmu,
                    evidenceRef = "evidence-1",
                    verifiedAtUtc = "2026-12-15T00:00:00Z",
                ),
            ),
        ),
        projectDraft = draft(),
    ) { h ->
        advanceUntilIdle()
        val verified = h.model.uiState.value.capability
        assertEquals(OutputSpec(1280, 720, 30), verified.spec)
        assertEquals(CapabilityState.Available, verified.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), verified.policy)
        assertTrue(verified.verifiedMatch is VerifiedMatchResult.Matched)
        assertEquals(R.string.capability_status_verified_available, capabilityNoticeOf(verified)?.text)
        val declarationCalls = h.declaration.calls

        h.registrySource.currentSnapshot = emptyRegistry()
        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()

        val afterRegistryChange = h.model.uiState.value.capability
        assertEquals(OutputSpec(1280, 720, 30), afterRegistryChange.spec)
        assertEquals(CapabilityState.Unverified, afterRegistryChange.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), afterRegistryChange.policy)
        assertEquals(VerifiedMatchResult.NotMatched, afterRegistryChange.verifiedMatch)
        assertEquals(R.string.capability_status_unverified_block, capabilityNoticeOf(afterRegistryChange)?.text)
        // 环境未变：第一层声明缓存复用，只重新查找第二层验证记录。
        assertEquals(declarationCalls, h.declaration.calls)
    }

    @Test
    fun restoredProjectFrameRateDrivesSpecAndIgnoresGlobalPreference() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM), frameRateFps = 60),
    ) { h ->
        advanceUntilIdle()
        val state = h.model.uiState.value
        assertEquals(60, state.frameRateFps)
        assertEquals(60, state.effectiveFrameRateFps)
        assertEquals(OutputSpec(1280, 720, 60), state.outputSpec)
        assertEquals("restored", state.projectId)
        val capability = state.capability
        assertEquals("restored", capability.projectId)
        assertEquals(OutputSpec(1280, 720, 60), capability.spec)
        assertEquals(OutputSpec(1280, 720, 60), h.declaration.queriedSpecs.last())
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        assertTrue("恢复草稿不得回写项目帧率", h.drafts.frameRates.isEmpty())

        h.preferences.setLegacyFrameRate(24)
        advanceUntilIdle()
        assertEquals(60, h.model.uiState.value.effectiveFrameRateFps)
        assertEquals(OutputSpec(1280, 720, 60), h.model.uiState.value.outputSpec)
        assertEquals(OutputSpec(1280, 720, 60), h.model.uiState.value.capability.spec)
    }

    @Test
    fun legacyDraftWithoutFrameRateMigratesToLegacyGlobalPreferenceAndPersistsOnce() = modelTest(
        projectDraft = draft(frameRateFps = null),
    ) { h ->
        h.preferences.setLegacyFrameRate(25)
        advanceUntilIdle()
        assertEquals(25, h.model.uiState.value.frameRateFps)
        assertEquals(ProjectFrameRateStatus.Valid, h.model.uiState.value.projectFrameRateStatus)
        assertEquals(25, h.model.uiState.value.effectiveFrameRateFps)
        assertEquals(OutputSpec(1280, 720, 25), h.model.uiState.value.outputSpec)
        assertEquals(OutputSpec(1280, 720, 25), h.model.uiState.value.capability.spec)
        assertEquals(listOf("restored" to 25), h.drafts.frameRates)

        h.preferences.setLegacyFrameRate(24)
        advanceUntilIdle()
        assertEquals(25, h.model.uiState.value.frameRateFps)
        assertEquals(25, h.model.uiState.value.effectiveFrameRateFps)
        assertEquals("迁移已完成的项目不得被后续全局配置覆盖", listOf("restored" to 25), h.drafts.frameRates)
    }

    @Test
    fun legacyDraftWithoutFrameRateOrRecoverableLegacyDefaultsTo30AndPersists() = modelTest(
        projectDraft = draft(frameRateFps = null),
    ) { h ->
        h.preferences.setLegacyFrameRate(29)
        advanceUntilIdle()
        assertEquals(30, h.model.uiState.value.frameRateFps)
        assertEquals(ProjectFrameRateStatus.Valid, h.model.uiState.value.projectFrameRateStatus)
        assertEquals(30, h.model.uiState.value.effectiveFrameRateFps)
        assertEquals(OutputSpec(1280, 720, 30), h.model.uiState.value.outputSpec)
        assertEquals(listOf("restored" to 30), h.drafts.frameRates)
    }

    @Test
    fun frameRateChangedPersistsUpdatesSpecAndDoesNotLeakToNewProject() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM)),
    ) { h ->
        advanceUntilIdle()
        val beforeToken = h.model.uiState.value.capability.requestToken
        assertEquals(30, h.model.uiState.value.frameRateFps)

        h.model.onEvent(EditorUiEvent.FrameRateChanged(60))
        advanceUntilIdle()
        val after = h.model.uiState.value
        assertEquals(60, after.frameRateFps)
        assertEquals(OutputSpec(1280, 720, 60), after.outputSpec)
        assertEquals(listOf("restored" to 60), h.drafts.frameRates)
        assertEquals(OutputSpec(1280, 720, 60), h.declaration.queriedSpecs.last())
        assertEquals(OutputSpec(1280, 720, 60), after.capability.spec)
        assertEquals("restored", after.capability.projectId)
        assertTrue(after.capability.requestToken > beforeToken)

        h.model.onEvent(EditorUiEvent.ImportRecent(RecentImport("新项目", CommentSource.File("content://second"))))
        advanceUntilIdle()
        val next = h.model.uiState.value
        assertEquals(30, next.frameRateFps)
        assertEquals(30, next.effectiveFrameRateFps)
        assertEquals(1, h.drafts.replaced.size)
        assertEquals("新建项目默认 30 FPS", 30, h.drafts.replaced.single().frameRateFps)
        assertEquals(listOf("restored" to 60), h.drafts.frameRates)
        assertNotEquals("restored", next.projectId)
        assertEquals(next.projectId, next.capability.projectId)
    }

    @Test
    fun selecting480pAnd50FpsUpdatesExactSpecQueryAndPersistsProjectFrameRate() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.MEDIUM)),
    ) { h ->
        advanceUntilIdle()

        h.model.onEvent(
            EditorUiEvent.StyleChanged(
                h.model.uiState.value.style.copy(size = VideoFrameSize.Custom(854, 480)),
            ),
        )
        advanceUntilIdle()
        val afterResolution = h.model.uiState.value
        assertEquals(VideoFrameSize.Custom(854, 480), afterResolution.style.size)
        assertEquals(OutputSpec(854, 480, 30), afterResolution.outputSpec)
        assertEquals(OutputSpec(854, 480, 30), afterResolution.capability.spec)
        assertEquals(OutputSpec(854, 480, 30), afterResolution.capability.request?.spec)
        assertEquals(OutputSpec(854, 480, 30), h.declaration.queriedSpecs.last())
        assertEquals(
            listOf("restored" to VideoFrameSize.Custom(854, 480)),
            h.drafts.styles.map { it.first to it.second.size },
        )

        h.model.onEvent(EditorUiEvent.FrameRateChanged(50))
        advanceUntilIdle()
        val afterFps = h.model.uiState.value
        assertEquals(50, afterFps.frameRateFps)
        assertEquals(50, afterFps.effectiveFrameRateFps)
        assertEquals(OutputSpec(854, 480, 50), afterFps.outputSpec)
        assertEquals(OutputSpec(854, 480, 50), afterFps.capability.spec)
        assertEquals(OutputSpec(854, 480, 50), afterFps.capability.request?.spec)
        assertEquals(OutputSpec(854, 480, 50), h.declaration.queriedSpecs.last())
        assertEquals(listOf("restored" to 50), h.drafts.frameRates)
        assertTrue(afterFps.capabilityAppliesToCurrentState)
    }

    @Test
    fun invalidProjectFrameRateIsRejectedAtBusinessLayer() = modelTest(
        projectDraft = draft(frameRateFps = 30),
    ) { h ->
        advanceUntilIdle()
        val before = h.model.uiState.value.capability
        val beforeSpecs = h.declaration.queriedSpecs.toList()

        h.model.onEvent(EditorUiEvent.FrameRateChanged(29))
        advanceUntilIdle()

        assertEquals(30, h.model.uiState.value.frameRateFps)
        assertEquals(before, h.model.uiState.value.capability)
        assertEquals(beforeSpecs, h.declaration.queriedSpecs)
        assertTrue(h.drafts.frameRates.isEmpty())
    }

    @Test
    fun nonFrameRateEditsPreserveProjectFrameRate() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM), frameRateFps = 60),
    ) { h ->
        advanceUntilIdle()
        val base = h.model.uiState.value.style
        h.model.onEvent(EditorUiEvent.StyleChanged(base.copy(size = VideoSize.LANDSCAPE_SMALL)))
        h.model.onEvent(EditorUiEvent.TextStyleChanged(h.model.uiState.value.style.text.copy(fontSizePx = 22)))
        h.model.onEvent(EditorUiEvent.OffsetChanged("-1"))
        h.model.onEvent(EditorUiEvent.DurationChanged("12"))
        advanceUntilIdle()

        val state = h.model.uiState.value
        assertEquals(60, state.frameRateFps)
        assertEquals(60, state.effectiveFrameRateFps)
        assertEquals(OutputSpec(960, 540, 60), state.outputSpec)
        assertEquals(OutputSpec(960, 540, 60), h.declaration.queriedSpecs.last())
        assertTrue(h.drafts.frameRates.isEmpty())
    }

    @Test
    fun readyUnsupportedDeclarationBlocksRegardlessOfRegistry() = modelTest(
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.Unsupported }
        },
    ) { h ->
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(CapabilityQueryResult.Unsupported, capability.declaration)
        assertEquals(CapabilityState.Unsupported, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
        assertEquals(R.string.capability_status_unsupported, capabilityNoticeOf(capability)?.text)
        assertFalse(editorCapabilityPermitsExport(capability))
    }

    @Test
    fun staleUnsupportedFromPreviousSpecDoesNotPolluteCurrentCustomSpec() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE)),
    ) { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
        runCurrent()
        assertEquals(2, h.declaration.requests.size)
        assertEquals(OutputSpec(1280, 720, 30), h.declaration.requests[0].first)
        assertEquals(OutputSpec(1280, 480, 30), h.declaration.requests[1].first)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        val published = h.model.uiState.value.capability
        assertEquals(OutputSpec(1280, 480, 30), published.spec)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), published.policy)

        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        advanceUntilIdle()

        val after = h.model.uiState.value.capability
        assertEquals(published, after)
        assertEquals(CapabilityState.Unverified, after.capabilityState)
        assertFalse(after.declaration == CapabilityQueryResult.Unsupported)
    }

    @Test
    fun aToBToARapidSpecSwitchPublishesOnlyLatestRequest() = modelTest { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        val base = h.model.uiState.value.style
        h.model.onEvent(EditorUiEvent.StyleChanged(base.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        h.model.onEvent(EditorUiEvent.StyleChanged(base.copy(size = VideoSize.MEDIUM)))
        runCurrent()
        h.model.onEvent(EditorUiEvent.StyleChanged(base.copy(size = VideoSize.LANDSCAPE_MEDIUM)))
        runCurrent()
        assertEquals(3, h.declaration.requests.size)

        val latest = h.declaration.requests[2]
        latest.second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        val published = h.model.uiState.value.capability
        assertEquals(OutputSpec(1280, 720, 30), published.spec)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), published.declaration)

        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        h.declaration.requests[1].second.complete(CapabilityQueryResult.QueryFailed)
        advanceUntilIdle()
        assertEquals(published, h.model.uiState.value.capability)
    }

    @Test
    fun projectSwitchDoesNotPublishOldProjectCapabilityResult() = modelTest(
        projectDraft = draft(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM)),
    ) { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
        runCurrent()
        assertEquals(1, h.declaration.requests.size)
        assertEquals(OutputSpec(1280, 480, 30), h.declaration.requests[0].first)

        h.model.onEvent(EditorUiEvent.ImportRecent(RecentImport("新项目", CommentSource.File("content://second"))))
        advanceUntilIdle()
        val newProjectId = h.model.uiState.value.projectId
        assertNotEquals("restored", newProjectId)
        assertEquals(2, h.declaration.requests.size)
        assertEquals(OutputSpec(1920, 1080, 30), h.declaration.requests[1].first)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(newProjectId, capability.projectId)
        assertEquals(OutputSpec(1920, 1080, 30), capability.spec)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), capability.declaration)
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
    }

    @Test
    fun verifiedMatchWithQueryFailedPropagatesPendingDecision() = modelTest(
        declaration = ControllableDeclarationQuery().apply {
            auto = { CapabilityQueryResult.QueryFailed }
        },
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1920, 1080, 30))),
        ),
    ) { h ->
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(OutputSpec(1920, 1080, 30), capability.spec)
        assertEquals(CapabilityQueryResult.QueryFailed, capability.declaration)
        assertTrue(capability.verifiedMatch is VerifiedMatchResult.Matched)
        assertTrue(capability.policy is ExportPolicyResolution.PendingDecision)
        assertEquals(
            "query-failed-matched",
            (capability.policy as ExportPolicyResolution.PendingDecision).decisionId,
        )
        assertFalse(editorCapabilityPermitsExport(capability))
        assertEquals(R.string.capability_status_pending_decision, capabilityNoticeOf(capability)?.text)
    }

    @Test
    fun environmentChangeDoesNotReuseVerifiedRecordFromOldEnvironment() = modelTest(
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1920, 1080, 30))),
        ),
    ) { h ->
        advanceUntilIdle()
        assertEquals(CapabilityState.Available, h.model.uiState.value.capability.capabilityState)
        assertEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            h.model.uiState.value.capability.policy,
        )

        h.collector.next = readyCollection(encoderB)
        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()

        val capability = h.model.uiState.value.capability
        assertEquals(EnvironmentResolution.Ready(fingerprint(encoderB)), capability.environment)
        assertEquals(VerifiedMatchResult.NotMatched, capability.verifiedMatch)
        assertEquals(CapabilityState.Unverified, capability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), capability.policy)
        assertNotEquals(R.string.capability_status_verified_available, capabilityNoticeOf(capability)?.text)
    }

    @Test
    fun restoredValidProjectFrameRatesEnterSpecConsistently() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            modelTest(projectDraft = draft(frameRateFps = fps)) { h ->
                advanceUntilIdle()
                val state = h.model.uiState.value
                assertEquals(fps, state.frameRateFps)
                assertEquals(ProjectFrameRateStatus.Valid, state.projectFrameRateStatus)
                assertEquals(fps, state.effectiveFrameRateFps)
                assertEquals(OutputSpec(1280, 720, fps), state.outputSpec)
                assertEquals(OutputSpec(1280, 720, fps), state.capability.spec)
                assertEquals(OutputSpec(1280, 720, fps), state.capability.request?.spec)
                assertEquals(fps, state.capability.request?.spec?.fps)
                assertTrue(h.drafts.frameRates.isEmpty())
            }
        }
    }

    @Test
    fun restoredInvalidTypeFrameRateMigratesSafelyAndPersists() = modelTest(
        projectDraft = draft(frameRateFps = null).copy(frameRateFieldState = FrameRateFieldState.InvalidType),
    ) { h ->
        h.preferences.setLegacyFrameRate(25)
        advanceUntilIdle()
        val state = h.model.uiState.value
        assertEquals(25, state.frameRateFps)
        assertEquals(ProjectFrameRateStatus.Valid, state.projectFrameRateStatus)
        assertFalse(state.frameRateInvalidType)
        assertEquals(25, state.effectiveFrameRateFps)
        assertEquals(OutputSpec(1280, 720, 25), state.outputSpec)
        assertEquals(OutputSpec(1280, 720, 25), state.capability.spec)
        assertNotNull(state.clip)
        assertEquals(25, state.clip?.frameRateFps)
        assertEquals(listOf("restored" to 25), h.drafts.frameRates)
    }

    @Test
    fun restoredBusinessInvalidFrameRatesMigrateByPriorityAndNeverEnterSpecAsInvalid() {
        for (fps in listOf(0, -1, 29, Int.MIN_VALUE, Int.MAX_VALUE)) {
            modelTest(projectDraft = draft(frameRateFps = fps)) { h ->
                h.preferences.setLegacyFrameRate(25)
                advanceUntilIdle()
                val state = h.model.uiState.value
                assertEquals(25, state.frameRateFps)
                assertEquals(ProjectFrameRateStatus.Valid, state.projectFrameRateStatus)
                assertEquals(25, state.effectiveFrameRateFps)
                assertEquals(OutputSpec(1280, 720, 25), state.outputSpec)
                assertEquals(OutputSpec(1280, 720, 25), state.capability.request?.spec)
                assertEquals(25, h.declaration.queriedSpecs.last().fps)
                assertTrue(h.declaration.queriedSpecs.all { it.fps in OutputPresets.FRAME_RATES })
                assertNotNull(state.clip)
                assertEquals(25, state.clip?.frameRateFps)
                assertEquals("非法业务帧率迁移后必须写回合法项目帧率", listOf("restored" to 25), h.drafts.frameRates)
            }
        }
    }

    @Test
    fun rapidFrameRateSwitchKeepsOnlyLatestResult() = modelTest(projectDraft = draft()) { h ->
        advanceUntilIdle()
        h.declaration.manual = true

        h.model.onEvent(EditorUiEvent.FrameRateChanged(60))
        runCurrent()
        h.model.onEvent(EditorUiEvent.FrameRateChanged(25))
        runCurrent()

        assertEquals(2, h.declaration.requests.size)
        assertEquals(60, h.declaration.requests[0].first.fps)
        assertEquals(25, h.declaration.requests[1].first.fps)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        val published = h.model.uiState.value.capability
        assertEquals(25, published.request?.spec?.fps)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), published.declaration)

        h.declaration.requests[0].second.complete(CapabilityQueryResult.Unsupported)
        advanceUntilIdle()
        assertEquals(published, h.model.uiState.value.capability)
    }

    @Test
    fun exportModeSwitchUpdatesContextAndDoesNotReuseOldModeResult() = modelTest(
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1280, 720, 30), mode = ExportMode.PureDanmu)),
        ),
        projectDraft = draft(
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.PureDanmu,
            videoSourceId = "video-1",
        ),
        videos = AvailableVideos,
    ) { h ->
        advanceUntilIdle()
        val pureCapability = h.model.uiState.value.capability
        assertEquals(ExportMode.PureDanmu, pureCapability.request?.mode)
        assertEquals(CapabilityState.Available, pureCapability.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), pureCapability.policy)

        h.model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.Composition))
        advanceUntilIdle()
        val composition = h.model.uiState.value.capability
        assertEquals(ExportMode.Composition, composition.request?.mode)
        assertEquals(VerifiedMatchResult.NotMatched, composition.verifiedMatch)
        assertEquals(CapabilityState.Unverified, composition.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), composition.policy)

        h.model.onEvent(EditorUiEvent.ExportModeChanged(ExportMode.PureDanmu))
        advanceUntilIdle()
        val back = h.model.uiState.value.capability
        assertEquals(ExportMode.PureDanmu, back.request?.mode)
        assertEquals(CapabilityState.Available, back.capabilityState)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), back.policy)
    }

    @Test
    fun supersededResultKeepsUnresolvedThenRecoversWithFreshRequest() = modelTest { h ->
        advanceUntilIdle()
        h.declaration.manual = true
        h.model.onEvent(EditorUiEvent.StyleChanged(h.model.uiState.value.style.copy(size = VideoSize.MEDIUM)))
        runCurrent()
        assertEquals(1, h.declaration.requests.size)

        h.coordinator.invalidateEnvironment()
        h.declaration.requests[0].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        // Superseded 不得被当作成功解析：保持加载未解析，并自动发起新请求恢复。
        assertTrue(h.model.uiState.value.capability.loading)
        assertEquals(null, h.model.uiState.value.capability.policy)
        assertFalse(h.model.uiState.value.capabilityPermitsExport)
        assertEquals(2, h.declaration.requests.size)

        h.declaration.requests[1].second.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        advanceUntilIdle()
        val recovered = h.model.uiState.value.capability
        assertFalse(recovered.loading)
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), recovered.declaration)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), recovered.policy)
        assertTrue("应使用消费者自身有效令牌", h.coordinator.isCurrent(recovered.requestToken))
    }

    @Test
    fun unresolvedStateWithoutPolicyDoesNotPermitExport() = modelTest(
        collector = ControllableEnvironmentCollector().apply { gate = CompletableDeferred() },
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1920, 1080, 30))),
        ),
    ) { h ->
        runCurrent()
        assertTrue(h.model.uiState.value.capability.loading)
        assertFalse(h.model.uiState.value.capabilityPermitsExport)

        h.collector.gate?.complete(Unit)
        advanceUntilIdle()
        assertTrue(h.model.uiState.value.capabilityPermitsExport)
    }

    @Test
    fun registryInvalidationMarksPublishedCapabilityUnusableAndRequeues() = modelTest(
        projectDraft = draft(),
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1280, 720, 30))),
        ),
    ) { h ->
        advanceUntilIdle()
        val published = h.model.uiState.value.capability
        assertTrue(h.model.uiState.value.capabilityPermitsExport)
        assertTrue(h.coordinator.isCurrent(published.requestToken))

        h.collector.gate = CompletableDeferred()
        h.coordinator.invalidateRegistryVersion()
        runCurrent()

        val invalidated = h.model.uiState.value.capability
        assertTrue("Registry 失效后应立即进入未解析/不可执行状态", invalidated.loading)
        assertEquals(null, invalidated.policy)
        assertFalse(h.model.uiState.value.capabilityPermitsExport)
        assertFalse(h.coordinator.isCurrent(published.requestToken))

        h.collector.gate?.complete(Unit)
        advanceUntilIdle()
        val recovered = h.model.uiState.value.capability
        assertFalse(recovered.loading)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), recovered.policy)
        assertTrue("恢复结果应使用新的消费者自身令牌", h.coordinator.isCurrent(recovered.requestToken))
        assertNotEquals(published.requestToken, recovered.requestToken)
        assertTrue(h.model.uiState.value.capabilityPermitsExport)
    }

    @Test
    fun environmentInvalidationMarksPublishedCapabilityUnusableAndRequeues() = modelTest(
        projectDraft = draft(),
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1280, 720, 30))),
        ),
    ) { h ->
        advanceUntilIdle()
        val published = h.model.uiState.value.capability
        assertTrue(h.model.uiState.value.capabilityPermitsExport)

        h.collector.gate = CompletableDeferred()
        h.coordinator.invalidateEnvironment()
        runCurrent()

        val invalidated = h.model.uiState.value.capability
        assertTrue(invalidated.loading)
        assertEquals(null, invalidated.policy)
        assertFalse(h.model.uiState.value.capabilityPermitsExport)
        assertFalse(h.coordinator.isCurrent(published.requestToken))

        h.collector.gate?.complete(Unit)
        advanceUntilIdle()
        val recovered = h.model.uiState.value.capability
        assertFalse(recovered.loading)
        assertTrue(h.model.uiState.value.capabilityPermitsExport)
        assertTrue(h.coordinator.isCurrent(recovered.requestToken))
        assertNotEquals(published.requestToken, recovered.requestToken)
    }

    @Test
    fun anotherConsumerAdvancingGlobalTokenDoesNotInvalidatePublishedCapability() = modelTest(
        projectDraft = draft(),
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1280, 720, 30))),
        ),
    ) { h ->
        advanceUntilIdle()
        val published = h.model.uiState.value.capability
        assertTrue(h.coordinator.isCurrent(published.requestToken))

        val otherScope = Any()
        h.coordinator.resolve(
            device = device,
            environment = EnvironmentResolution.Ready(fingerprint(encoderA)),
            spec = OutputSpec(1280, 720, 30),
            mode = ExportMode.PureDanmu,
            specCategory = SpecCategoryClassifier.categoryOf(OutputSpec(1280, 720, 30)),
            queryDeclaration = { CapabilityQueryResult.Supported(listOf(encoderA)) },
            scope = otherScope,
        )

        assertTrue("其他消费者不应使本消费者已发布令牌失效", h.coordinator.isCurrent(published.requestToken))
        assertTrue(h.model.uiState.value.capabilityPermitsExport)
    }

    @Test
    fun environmentInvalidationDuringRefreshCollectDiscardsStaleSnapshotAndRequeries() = modelTest(
        projectDraft = draft(),
        registrySource = MutableRegistrySource(
            registryWith(verifiedRecord(OutputSpec(1280, 720, 30))),
        ),
    ) { h ->
        advanceUntilIdle()
        assertEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            h.model.uiState.value.capability.policy,
        )
        val callsBeforeRefresh = h.collector.calls
        val changedEnvironment = DeviceEnvironmentCollection(
            DeviceIdentity("HUAWEI", "NOH-AN00", 31),
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint("changed-refresh", listOf(encoderA), "1.11.1", 1),
            ),
        )
        var invalidatedOnce = false
        h.collector.onCollect = {
            if (!invalidatedOnce) {
                invalidatedOnce = true
                // collect 内部发生全局失效；本次调用返回的仍是失效前捕获的旧环境。
                h.coordinator.invalidateEnvironment()
                // 下次重新采集将返回新环境。
                h.collector.next = changedEnvironment
            }
        }

        h.model.refreshCapabilityEnvironment()
        advanceUntilIdle()

        assertEquals("采集期间失效必须丢弃旧快照并重新采集一次", 2, h.collector.calls - callsBeforeRefresh)
        val capability = h.model.uiState.value.capability
        assertEquals(
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint("changed-refresh", listOf(encoderA), "1.11.1", 1),
            ),
            capability.environment,
        )
        assertEquals(
            "不得把失效前环境 Allow 结果重新发布",
            ExportPolicyResolution.Resolved(ExportPolicy.Block),
            capability.policy,
        )
        assertFalse(h.model.uiState.value.capabilityPermitsExport)
    }

    private class Harness(
        val model: EditorViewModel,
        val collector: ControllableEnvironmentCollector,
        val declaration: ControllableDeclarationQuery,
        val registrySource: MutableRegistrySource,
        val preferences: TestPreferences,
        val drafts: TestDrafts,
        val coordinator: CapabilityQueryCoordinator,
    )

    private class ControllableEnvironmentCollector : DeviceEnvironmentCollector {
        var next: DeviceEnvironmentCollection = DeviceEnvironmentCollection(
            DeviceIdentity("HUAWEI", "NOH-AN00", 31),
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(
                    buildFingerprint = "fingerprint",
                    avcEncoders = listOf(EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)),
                    media3Version = "1.11.1",
                    pipelineVersion = 1,
                ),
            ),
        )
        var gate: CompletableDeferred<Unit>? = null
        var onCollect: (suspend (Int) -> Unit)? = null
        var calls = 0
        override suspend fun collect(): DeviceEnvironmentCollection {
            calls++
            gate?.await()
            val snapshot = next
            onCollect?.invoke(calls)
            return snapshot
        }
    }

    private class ControllableDeclarationQuery : DeclarationCapabilityQuery {
        var auto: (OutputSpec) -> CapabilityQueryResult = {
            CapabilityQueryResult.Supported(listOf(EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)))
        }
        var manual = false
        var calls = 0
        val queriedSpecs = mutableListOf<OutputSpec>()
        val requests = mutableListOf<Pair<OutputSpec, CompletableDeferred<CapabilityQueryResult>>>()
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult {
            calls++
            queriedSpecs += spec
            if (!manual) return auto(spec)
            val deferred = CompletableDeferred<CapabilityQueryResult>()
            requests += spec to deferred
            return deferred.await()
        }
    }

    private class MutableRegistrySource(override var currentSnapshot: VerifiedOutputRegistry) : RegistryVersionSource

    private class TestPreferences : AppPreferencesRepository {
        override val preferences = MutableStateFlow(AppPreferences())
        private var legacyFrameRate: Int? = null
        fun setLegacyFrameRate(fps: Int?) {
            legacyFrameRate = fps
        }
        override suspend fun saveAppearance(appearance: Appearance) {
            preferences.update { it.copy(appearance = appearance) }
        }
        override suspend fun saveExportFolder(folder: String) {
            preferences.update { it.copy(output = it.output.copy(folder = folder)) }
        }
        override suspend fun loadDefaults() = ProjectDefaults()
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults) = update(ProjectDefaults())
        override suspend fun legacyFrameRateFps(): Int? = legacyFrameRate
    }

    private class TestDrafts(private val draft: ProjectDraft?) : ProjectDrafts {
        val frameRates = mutableListOf<Pair<String, Int?>>()
        val styles = mutableListOf<Pair<String, VideoStyle>>()
        val replaced = mutableListOf<ProjectDraft>()
        override suspend fun restore(): ProjectDraft? = draft
        override suspend fun replace(draft: ProjectDraft) {
            replaced += draft
        }
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?) {
            styles += id to style
        }
        override suspend fun updateVideo(id: String, videoSourceId: String?) = Unit
        override suspend fun updatePosition(id: String, positionUs: Long) = Unit
        override suspend fun updateExportMode(id: String, mode: ExportMode) = Unit
        override suspend fun updateFrameRate(id: String, frameRateFps: Int?) {
            frameRates += id to frameRateFps
        }
    }

    private object TestComments : CommentRepository {
        override suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit): ImportedComments =
            ImportedComments("样例", LrcDocument(listOf(Comment(1_000, "甲", "你好")), emptyList()))
    }

    private object TestRecent : RecentImports {
        override suspend fun list(): List<RecentImport> = emptyList()
        override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> = emptyList()
        override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> = emptyList()
        override suspend fun rename(source: CommentSource, name: String): List<RecentImport> = emptyList()
        override suspend fun remove(source: CommentSource): List<RecentImport> = emptyList()
    }

    private class TestExports : ExportRepository {
        override val state = MutableStateFlow<ExportState>(ExportState.Idle)
        override suspend fun restore() = Unit
        override suspend fun submit(plan: com.pockt48.lrc_to_cc_video.domain.model.ExportPlan) = Unit
        override fun cancel(id: String) = Unit
    }

    private object TestVideos : VideoAssets {
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun verify(id: String) = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String) = error("unused")
    }

    private object AvailableVideos : VideoAssets {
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
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun verify(id: String) = asset.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String) = error("unused")
    }

    private object TestReplayDownloads : ReplayDownloads {
        override val state = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
        override fun downloadable(address: String) = false
        override fun taskId(address: String): String? = null
        override suspend fun resolve(address: String): ReplayMediaSource = error("unused")
        override suspend fun submit(source: ReplayMediaSource) = Unit
        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) = Unit
        override suspend fun restore() = Unit
    }
}
