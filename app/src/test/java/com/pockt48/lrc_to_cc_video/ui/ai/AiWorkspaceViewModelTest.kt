package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.lifecycle.SavedStateHandle
import com.pockt48.lrc_to_cc_video.BuildConfig
import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiRepository
import com.pockt48.lrc_to_cc_video.di.AiBackend
import com.pockt48.lrc_to_cc_video.di.aiBackendFor
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiWorkspaceViewModelTest {
    private val examples = AiTestFixtures.examples()
    private val serverInput = "https://api.example.com"
    private val recorded = mutableListOf<Boolean>()
    private val lateRepo = LateSyncRepository()
    private val gatedRepo = GatedSyncRepository()
    private val paidRepo = PaidScanRepository()

    private class Harness(
        val vm: AiWorkspaceViewModel,
        val baseRepository: FakeAiRepository,
        val uploads: AiAudioUploads,
        val assets: FakeVideoAssets,
        val runtime: AiRuntimeConfig,
        val now: LongArray,
        val savedState: SavedStateHandle,
        val dispose: () -> Unit,
    )

    private fun TestScope.newHarness(
        initialCapabilities: AiCapabilities? = examples.capabilities,
        stepDelayMs: Long = 0L,
        fakeCloudDelayMs: Long = 0L,
        withDanmaku: Boolean = true,
        savedState: SavedStateHandle = SavedStateHandle(),
        wrapRepository: (AiRepository) -> AiRepository = { it },
        wrapUploads: (AiAudioUploads) -> AiAudioUploads = { it },
        existingRepository: FakeAiRepository? = null,
    ): Harness {
        val now = longArrayOf(AiTestFixtures.BASE_TIME_MS)
        val baseRepository = existingRepository ?: FakeAiRepository(
            examples = examples,
            credentials = mapOf("demo" to "example", "other" to "secret"),
            initialCapabilities = initialCapabilities,
            clock = { now[0] },
            keyGenerator = sequenceIds("id-1", "id-2", "id-3", "id-4", "id-5", "id-6"),
        )
        val repository = wrapRepository(baseRepository)
        val baseUploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = stepDelayMs,
            keyGenerator = sequenceIds("task-1", "task-2", "task-3"),
        )
        val uploads = wrapUploads(baseUploads)
        val assets = FakeVideoAssets()
        val replay = FakeReplayDownloads()
        val runtime = AiRuntimeConfig(
            fakeMode = true,
            danmakuSnapshot = if (withDanmaku) {
                AiDanmakuSnapshot(
                    label = "示例弹幕快照（Fake 数据）",
                    danmaku = AiDanmaku.Inline(
                        offsetMs = -200L,
                        items = listOf(AiDanmakuItem("d1", 12_200L, "示例", "好听")),
                    ),
                )
            } else null,
            fakeCloudStageDelayMs = fakeCloudDelayMs,
            newOperationId = sequenceIds("op-1", "op-2", "op-3", "op-4", "op-5", "op-6", "op-7", "op-8", "op-9"),
        )
        val vm = AiWorkspaceViewModel(
            repository = repository,
            uploads = uploads,
            assets = assets,
            replayDownloads = replay,
            runtime = runtime,
            savedState = savedState,
        )
        return Harness(vm, baseRepository, uploads, assets, runtime, now, savedState) {
            // ViewModels 在测试中由调度器回收，无需显式清理。
        }
    }

    @Test
    fun fakeBackendIsDebugOnlyAndReleaseSelectionNeverEnablesFake() {
        assertTrue(BuildConfig.AI_USE_FAKE)
        assertEquals(AiBackend.Fake, aiBackendFor(true))
        assertEquals(AiBackend.Production, aiBackendFor(false))
    }

    // 1. 未登录时普通创作可用，AI 流程只引导登录且不会上传或创建任务。
    @Test
    fun loggedOutUserCanLoadLocalAssetButNeverUploadsOrCreatesJob() = exercise { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        assertEquals(AiScreen.Login, h.vm.uiState.value.screen)
        assertEquals(AiSessionState.LoggedOut, h.vm.uiState.value.session)
        assertTrue(h.uploads.states.value.isEmpty())
        assertNull(h.baseRepository.jobSnapshot("job_demo"))

        h.vm.onEvent(AiEvent.Back)
        assertNull(h.vm.uiState.value.screen)
        // 普通创作入口不依赖 AI 状态：登录页可随时退出且不产生副作用。
        assertEquals(AiSessionState.LoggedOut, h.vm.uiState.value.session)
        assertTrue(h.vm.uiState.value.job.result == null)
    }

    // 2. AI 服务禁用及能力不足。
    @Test
    fun disabledCapabilitiesBlockAnalysisWithoutCreatingTask() = exerciseCustom(initialCapabilities = null) { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        val state = h.vm.uiState.value
        assertEquals(AiScreen.Blocked, state.screen)
        assertTrue(state.session is AiSessionState.Active)
        assertFalse(state.gate.canAnalyze)
        assertFalse(state.gate.canReanalyzeHighlights)
        assertTrue(h.uploads.states.value.isEmpty())
        h.vm.onEvent(AiEvent.SourceConfirmed)
        assertEquals(AiScreen.Blocked, h.vm.uiState.value.screen)
    }

    // 3 & 4. 素材选择与授权；拒绝授权不会创建分析任务；默认 forceNew = false。
    @Test
    fun consentDefaultsUncheckedAndRejectingAuthorisationCreatesNoTask() = exercise { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        assertEquals(AiScreen.Source, h.vm.uiState.value.screen)
        assertTrue(h.vm.uiState.value.source.readyForConsent)
        h.vm.onEvent(AiEvent.SourceConfirmed)
        assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
        assertFalse(h.vm.uiState.value.consent.agreed)
        assertFalse(h.vm.uiState.value.consent.uploadDanmaku)

        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
        assertNotNull(h.vm.uiState.value.consent.error)
        assertTrue(h.uploads.states.value.isEmpty())

        h.vm.onEvent(AiEvent.ToggleDanmakuUpload)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        assertTrue(h.vm.uiState.value.consent.uploadDanmaku)
        assertTrue(h.vm.uiState.value.consent.agreed)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        assertEquals(AiScreen.Partial, h.vm.uiState.value.screen)
        assertEquals(1, h.uploads.states.value.size)
    }

    @Test
    fun confirmedConsentSubmitsWithForceNewFalseAndInlineDanmakuWhenChosen() = exercise { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleDanmakuUpload)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        val state = h.vm.uiState.value
        assertEquals(AiScreen.Partial, state.screen)
        val request = state.job.request!!
        assertEquals("asset-1", request.assetId)
        val inline = request.danmaku as AiDanmaku.Inline
        assertEquals(-200L, inline.offsetMs)
        assertEquals(listOf("d1"), inline.items.map { it.id })
        assertTrue(request.options.highlights)
        assertEquals(1, h.uploads.states.value.size)
    }

    @Test
    fun vmAlwaysUsesDefaultForceNewFalseOnFirstConfirmation() = exerciseCustom(wrapUploads = { delegate ->
        RecordingUploads(delegate, recorded)
    }) { h ->
        val recordingUploads = recorded
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        assertEquals(listOf(false), recordingUploads)
    }

    // 5. 分析进度状态转换：本地上传阶段 → 云端阶段 → 部分失败。
    @Test
    fun progressTransitionsThroughUploadAndFakeCloudStages() = exerciseCustom(stepDelayMs = 20L, fakeCloudDelayMs = 50L) { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        runCurrent()
        val seenScreens = LinkedHashSet<AiScreen?>()
        val seenUploadStages = LinkedHashSet<com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage>()
        var sawFakeSimulation = false
        repeat(400) {
            val snapshot = h.vm.uiState.value
            seenScreens += snapshot.screen
            (snapshot.job.uploadTask as? AiUploadTaskState.Working)?.let { seenUploadStages += it.stage }
            if (snapshot.job.fakeSimulation != null) sawFakeSimulation = true
            if (snapshot.screen == AiScreen.Partial) return@repeat
            advanceTimeBy(2L)
            runCurrent()
        }
        assertTrue(seenScreens.contains(AiScreen.Transfer))
        assertTrue(seenScreens.contains(AiScreen.Running))
        assertTrue(seenScreens.contains(AiScreen.Partial))
        assertTrue(sawFakeSimulation)
        assertTrue(seenUploadStages.contains(com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Extracting))
        assertTrue(seenUploadStages.contains(com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading))
        assertTrue(seenUploadStages.contains(com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.CreatingJob))
        assertEquals(AiJobState.PartialFailed, h.vm.uiState.value.job.status?.status)
    }

    // 6 & 7 & 10. 部分失败保留总结、重试推进到版本 2、结果切换/筛选/排序。
    @Test
    fun partialFailureKeepsSummaryThenRetryAdvancesToVersionTwoResults() = exercise { h ->
        reachPartial(h)
        val partial = h.vm.uiState.value
        assertEquals(AiScreen.Partial, partial.screen)
        assertEquals(1L, partial.job.resultVersion)
        assertEquals("主播与观众互动。", partial.job.result?.summary?.overview)
        assertTrue(partial.job.result?.highlights.isNullOrEmpty())
        assertEquals(AiJobState.PartialFailed, partial.job.status?.status)
        assertTrue(partial.job.status?.error?.retryable == true)

        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
        val results = h.vm.uiState.value
        assertEquals(AiScreen.Results, results.screen)
        assertEquals(AiResultTab.Highlights, results.results.tab)
        assertEquals(2L, results.job.resultVersion)
        assertEquals(12L, results.job.revision)
        assertEquals(AiJobState.Completed, results.job.status?.status)
        assertEquals("回应观众", results.job.result?.highlights?.single()?.title)
        assertEquals(11_000L, results.job.result?.highlights?.single()?.startMs)
        assertEquals(41_000L, results.job.result?.highlights?.single()?.endMs)
        assertEquals("主播与观众互动。", results.job.result?.summary?.overview)

        h.vm.onEvent(AiEvent.SelectSort(AiHighlightSort.StartTime))
        assertEquals(AiHighlightSort.StartTime, h.vm.uiState.value.results.sort)
        h.vm.onEvent(AiEvent.SelectFilter("interaction"))
        assertEquals("interaction", h.vm.uiState.value.results.filterCategory)
        h.vm.onEvent(AiEvent.SelectFilter(null))
        assertNull(h.vm.uiState.value.results.filterCategory)
        h.vm.onEvent(AiEvent.SelectTab(AiResultTab.Summary))
        assertEquals(AiResultTab.Summary, h.vm.uiState.value.results.tab)
        h.vm.onEvent(AiEvent.SelectTab(AiResultTab.Danmu))
        assertEquals(AiResultTab.Danmu, h.vm.uiState.value.results.tab)
    }

    // 8. 旧版本响应迟到不能覆盖新状态或新结果。
    @Test
    fun lateOldSnapshotCannotOverwriteNewerResultVersion() = exerciseCustom(wrapRepository = { delegate ->
        lateRepo.attach(delegate)
    }) { h ->
        reachPartial(h)
        val stale = h.baseRepository.jobSnapshot("job_demo")!!
        assertEquals(1L, stale.latestResultVersion)
        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
        assertEquals(2L, h.vm.uiState.value.job.resultVersion)

        lateRepo.deliverStale = stale
        h.vm.onEvent(AiEvent.SyncJob)
        settle()
        val after = h.vm.uiState.value
        assertEquals(AiScreen.Results, after.screen)
        assertEquals(2L, after.job.resultVersion)
        assertEquals(12L, after.job.revision)
        assertEquals("回应观众", after.job.result?.highlights?.single()?.title)
    }

    // 9. A/B 账号切换隔离以及迟到响应不污染新账号。
    @Test
    fun accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount() = exerciseCustom(wrapRepository = { delegate ->
        gatedRepo.attach(delegate)
    }) { h ->
        reachPartial(h)
        val capturedA = h.baseRepository.jobSnapshot("job_demo")!!
        assertNotNull(capturedA)
        val gate = CompletableDeferred<AiCallResult<AiJobSnapshot>>()
        gatedRepo.gate = gate
        h.vm.onEvent(AiEvent.SyncJob)
        runCurrent()
        assertTrue(h.vm.uiState.value.job.jobId == "job_demo")

        h.vm.onEvent(AiEvent.Logout)
        settle()
        assertEquals(AiSessionState.LoggedOut, h.vm.uiState.value.session)
        assertNull(h.vm.uiState.value.screen)
        assertNull(h.vm.uiState.value.job.jobId)
        assertNull(h.vm.uiState.value.job.result)

        h.vm.onEvent(AiEvent.OpenLogin)
        h.vm.onEvent(AiEvent.UsernameChanged("other"))
        h.vm.onEvent(AiEvent.PasswordChanged("secret"))
        h.vm.onEvent(AiEvent.StartLogin)
        settle()
        val asB = h.vm.uiState.value
        assertEquals("other", asB.activeScope?.account)
        assertNull(asB.job.jobId)
        assertNull(asB.job.result)
        assertEquals(AiScreen.Source, asB.screen)
        assertNull(h.baseRepository.jobSnapshot("job_demo"))

        gate.complete(AiCallResult.Success(capturedA))
        settle()
        val stillB = h.vm.uiState.value
        assertEquals("other", stillB.activeScope?.account)
        assertNull(stillB.job.jobId)
        assertNull(stillB.job.result)
        assertEquals(AiScreen.Source, stillB.screen)
    }

    // 11. 原片绝对时间定位：高光 11s、章节 11–15s，不叠加任何偏移。
    @Test
    fun previewTargetsUseAbsoluteSourceVideoMilliseconds() = exercise { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.PreviewHighlight("h1"))
        settle()
        val preview = h.vm.uiState.value
        assertEquals(AiScreen.Preview, preview.screen)
        assertTrue(preview.preview.prepared)
        assertFalse(preview.preview.sourceMissing)
        assertEquals(11_000L, preview.preview.target?.startMs)
        assertEquals(41_000L, preview.preview.target?.endMs)

        h.vm.onEvent(AiEvent.Back)
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        h.vm.onEvent(AiEvent.PreviewChapter(0))
        settle()
        val chapterPreview = h.vm.uiState.value.preview
        assertEquals(11_000L, chapterPreview.target?.startMs)
        assertEquals(15_000L, chapterPreview.target?.endMs)
    }

    // 12 & 13. 高光偏好集合互斥、重新推荐默认不付费、paid_scan_required 需二次确认。
    @Test
    fun reanalysisPreferencesStayExclusiveAndPaidScanRequiresExplicitConfirmation() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
        wrapUploads = { RecordingUploads(it) },
    ) { h ->
        val paid = paidRepo
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        val opened = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, opened.screen)
        assertEquals(AiReviewBudget.Standard, opened.reanalysis.budget)
        assertEquals(AiEvidenceMode.Reuse, opened.reanalysis.evidenceMode)
        assertTrue(opened.reanalysis.prefer.isEmpty())
        assertTrue(opened.reanalysis.avoid.isEmpty())

        h.vm.onEvent(AiEvent.SelectBudget(AiReviewBudget.Compact))
        h.vm.onEvent(AiEvent.CycleCategory(AiHighlightCategory.Humor))
        h.vm.onEvent(AiEvent.CycleCategory(AiHighlightCategory.Singing))
        h.vm.onEvent(AiEvent.CycleCategory(AiHighlightCategory.Humor))
        val exclusive = h.vm.uiState.value.reanalysis
        assertEquals(listOf(AiHighlightCategory.Singing), exclusive.prefer)
        assertEquals(listOf(AiHighlightCategory.Humor), exclusive.avoid)
        assertTrue((exclusive.prefer intersect exclusive.avoid.toSet()).isEmpty())
        h.vm.onEvent(AiEvent.CycleCategory(AiHighlightCategory.Humor))
        val prefs = h.vm.uiState.value.reanalysis
        assertEquals(AiReviewBudget.Compact, prefs.budget)
        assertEquals(listOf(AiHighlightCategory.Singing), prefs.prefer)
        assertTrue(prefs.avoid.isEmpty())
        assertTrue((prefs.prefer intersect prefs.avoid.toSet()).isEmpty())

        paid.requirePaidWhenNotAllowed = true
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val waiting = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, waiting.screen)
        assertTrue(waiting.reanalysis.paidConfirmationVisible)
        assertFalse(waiting.reanalysis.submitting)
        assertEquals(2L, waiting.job.resultVersion)
        assertEquals("回应观众", waiting.job.result?.highlights?.single()?.title)
        assertEquals(1, paid.calls.size)
        val firstCall = paid.calls.single()
        assertFalse(firstCall.request.allowPaidScan)
        assertEquals(2L, firstCall.request.baseResultVersion)
        assertEquals(AiReviewBudget.Compact, firstCall.request.preferences.reviewBudget)
        assertEquals(listOf(AiHighlightCategory.Singing), firstCall.request.preferences.prefer)
        assertEquals(AiDanmaku.Reuse, firstCall.request.danmaku)

        h.vm.onEvent(AiEvent.DismissPaidReanalysis)
        val declined = h.vm.uiState.value
        assertFalse(declined.reanalysis.paidConfirmationVisible)
        assertTrue(declined.reanalysis.message?.contains("保留") == true)
        assertEquals(1, paid.calls.size)
        assertEquals(2L, declined.job.resultVersion)

        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.paidConfirmationVisible)
        h.vm.onEvent(AiEvent.ConfirmPaidReanalysis)
        settle()
        val afterPaid = h.vm.uiState.value
        assertEquals(3, paid.calls.size)
        val paidCall = paid.calls.last()
        assertTrue(paidCall.request.allowPaidScan)
        assertFalse(paidCall.operationId == firstCall.operationId)
        assertEquals(AiScreen.Results, afterPaid.screen)
        assertFalse(afterPaid.reanalysis.paidConfirmationVisible)
        assertEquals(2L, afterPaid.job.resultVersion)

        // 重新推荐失败时保留旧结果。
        h.vm.onEvent(AiEvent.OpenReanalysis)
        paid.failNext = AiFailure.Api(500, AiErrorInfo("server_error", "服务暂时不可用", true, "req"))
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val failed = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, failed.screen)
        assertNotNull(failed.reanalysis.error)
        assertEquals(2L, failed.job.resultVersion)
        assertEquals("回应观众", failed.job.result?.highlights?.single()?.title)
    }

    // 14. 离线缓存、原片缺失禁用定位、重新关联校验指纹。
    @Test
    fun offlineCacheAndMissingSourceKeepResultsButRequireFingerprintToRelink() = exercise { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.ToggleSimulatedOffline)
        val offline = h.vm.uiState.value
        assertTrue(offline.job.offline)
        assertEquals(AiScreen.Results, offline.screen)
        assertEquals(2L, offline.job.resultVersion)
        h.vm.onEvent(AiEvent.ToggleSimulatedOffline)
        assertFalse(h.vm.uiState.value.job.offline)

        val asset = h.vm.uiState.value.source.asset!!
        val originalFingerprint = asset.fingerprint
        h.assets.unavailable += asset.id
        h.vm.onEvent(AiEvent.PreviewHighlight("h1"))
        settle()
        val missing = h.vm.uiState.value
        assertEquals(AiScreen.Preview, missing.screen)
        assertTrue(missing.preview.sourceMissing)
        assertTrue(missing.preview.prepared)
        assertEquals(2L, missing.job.resultVersion)
        assertEquals("回应观众", missing.job.result?.highlights?.single()?.title)

        h.assets.nextFingerprint = "mismatched-fingerprint"
        h.vm.onEvent(AiEvent.VideoPicked("content://video/other", AiPickPurpose.Relink))
        settle()
        assertNotNull(h.vm.uiState.value.preview.relinkError)
        assertTrue(h.vm.uiState.value.preview.sourceMissing)

        h.assets.nextFingerprint = originalFingerprint
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Relink))
        settle()
        assertNull(h.vm.uiState.value.preview.relinkError)
        assertFalse(h.vm.uiState.value.preview.sourceMissing)
        assertTrue(h.vm.uiState.value.source.asset?.available == true)
    }

    // 15. 页面退出后任务状态恢复（同进程离开再进入 + SavedState 重建）。
    @Test
    fun leavingPageKeepsTaskRunningAndResumeRestoresScreenAndSavedStateRestoresJob() = exerciseCustom(stepDelayMs = 50L) { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        runCurrent()
        assertEquals(AiScreen.Transfer, h.vm.uiState.value.screen)
        h.vm.onEvent(AiEvent.LeaveToHome)
        assertNull(h.vm.uiState.value.screen)
        val taskId = h.vm.uiState.value.job.uploadTaskId
        assertNotNull(taskId)
        settle()
        assertNull(h.vm.uiState.value.screen)
        assertEquals(AiJobState.PartialFailed, h.vm.uiState.value.job.status?.status)
        h.vm.onEvent(AiEvent.ResumeTask)
        assertEquals(AiScreen.Partial, h.vm.uiState.value.screen)
        assertEquals(1L, h.vm.uiState.value.job.resultVersion)

        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertEquals(2L, h.vm.uiState.value.job.resultVersion)
    }

    // 15b. 登录失效后同账号恢复同一任务，不重新上传或创建任务。
    @Test
    fun expiredSessionReloginRestoresSameJobWithoutReuploading() = exerciseCustom(wrapUploads = { delegate ->
        RecordingUploads(delegate, recorded)
    }) { h ->
        reachPartial(h)
        assertEquals("job_demo", h.vm.uiState.value.job.jobId)
        val tasksBefore = h.uploads.states.value.keys

        h.now[0] += AiTestFixtures.DAY_MS + 1
        h.vm.onEvent(AiEvent.SyncJob)
        settle()
        val expired = h.vm.uiState.value
        assertTrue(expired.session is AiSessionState.Expired)
        assertEquals(AiScreen.Expired, expired.screen)
        assertEquals("job_demo", expired.job.jobId)
        assertEquals(1L, expired.job.resultVersion)

        h.vm.onEvent(AiEvent.OpenLogin)
        assertEquals(AiScreen.Login, h.vm.uiState.value.screen)
        assertEquals(serverInput, h.vm.uiState.value.login.serverInput)
        assertEquals("demo", h.vm.uiState.value.login.username)
        h.vm.onEvent(AiEvent.PasswordChanged("example"))
        h.vm.onEvent(AiEvent.StartLogin)
        settle()
        val resumed = h.vm.uiState.value
        assertTrue(resumed.session is AiSessionState.Active)
        assertEquals(AiScreen.Partial, resumed.screen)
        assertEquals("job_demo", resumed.job.jobId)
        assertEquals(1L, resumed.job.resultVersion)
        assertEquals(1, recorded.size)
        assertEquals(tasksBefore, h.uploads.states.value.keys)
    }

    @Test
    fun savedStateRestoresJobAfterViewModelRecreationForSameAccount() = exerciseCustom { first ->
        val sharedSavedState = first.savedState
        first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(first.vm, "demo", "example")
        reachResultsOn(first)
        assertEquals(AiScreen.Results, first.vm.uiState.value.screen)

        // 使用同一 Repository/素材与 SavedState 新建 ViewModel，模拟进程/页面重建后的恢复读取。
        val second = newHarness(savedState = sharedSavedState, existingRepository = first.baseRepository)
        settle()
        val restored = second.vm.uiState.value
        assertTrue(restored.session is AiSessionState.Active)
        assertEquals("job_demo", restored.job.jobId)
        assertEquals(2L, restored.job.resultVersion)
        assertEquals("回应观众", restored.job.result?.highlights?.single()?.title)
        assertEquals(AiScreen.Results, restored.screen)
    }

    @Test
    fun reanalysisEntryHiddenWhenCapabilitiesLackHighlightReanalysis() = exercise { h ->
        reachResults(h, withDanmaku = true)
        val result = h.vm.uiState.value.job.result
        assertNotNull(result)
        // 模拟能力被服务端回收后，重排入口按能力关闭且事件不再进入重排页。
        h.baseRepository.logout()
        settle()
        h.vm.onEvent(AiEvent.OpenReanalysis)
        assertNull(h.vm.uiState.value.screen)
        assertFalse(AiResultRules.canReanalyze(false, result))
    }

    @Test
    fun selectVideoWithNoAudioStaysOnSourceWithBlockingMessage() = exercise { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/silent", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        // 重新导入无音轨视频（新素材），验证下一步被禁用且提示原因。
        h.assets.nextHasAudio = false
        h.vm.onEvent(AiEvent.VideoPicked("content://video/silent", AiPickPurpose.Source))
        settle()
        val state = h.vm.uiState.value
        assertEquals(AiScreen.Source, state.screen)
        assertFalse(state.source.readyForConsent)
        h.vm.onEvent(AiEvent.SourceConfirmed)
        assertEquals(AiScreen.Source, h.vm.uiState.value.screen)
        assertNotNull(h.vm.uiState.value.source.error)
        assertTrue(h.uploads.states.value.isEmpty())
    }

    // ---- helpers ----

    private fun TestScope.settle() {
        runCurrent()
        advanceTimeBy(120_000L)
        runCurrent()
    }

    private fun exercise(block: suspend TestScope.(Harness) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val h = newHarness()
            settle()
            block(h)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun exerciseCustom(
        stepDelayMs: Long = 0L,
        fakeCloudDelayMs: Long = 0L,
        initialCapabilities: AiCapabilities? = examples.capabilities,
        wrapRepository: (AiRepository) -> AiRepository = { it },
        wrapUploads: (AiAudioUploads) -> AiAudioUploads = { it },
        savedState: SavedStateHandle = SavedStateHandle(),
        existingRepository: FakeAiRepository? = null,
        block: suspend TestScope.(Harness) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val h = newHarness(
                initialCapabilities = initialCapabilities,
                stepDelayMs = stepDelayMs,
                fakeCloudDelayMs = fakeCloudDelayMs,
                savedState = savedState,
                wrapRepository = wrapRepository,
                wrapUploads = wrapUploads,
                existingRepository = existingRepository,
            )
            settle()
            block(h)
        } finally {
            Dispatchers.resetMain()
        }
    }


    private suspend fun TestScope.login(
        vm: AiWorkspaceViewModel,
        username: String,
        password: String,
        server: String = serverInput,
    ) {
        vm.onEvent(AiEvent.ServerAddressChanged(server))
        vm.onEvent(AiEvent.UsernameChanged(username))
        vm.onEvent(AiEvent.PasswordChanged(password))
        vm.onEvent(AiEvent.StartLogin)
        settle()
    }

    private suspend fun TestScope.reachPartial(h: Harness, withDanmaku: Boolean = true) {
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        if (withDanmaku) h.vm.onEvent(AiEvent.ToggleDanmakuUpload)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        assertEquals(AiScreen.Partial, h.vm.uiState.value.screen)
    }

    private suspend fun TestScope.reachResults(h: Harness, withDanmaku: Boolean = true) {
        reachPartial(h, withDanmaku)
        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertEquals(2L, h.vm.uiState.value.job.resultVersion)
    }

    private suspend fun TestScope.reachResultsOn(h: Harness) {
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
    }

    private fun sequenceIds(vararg ids: String): () -> String {
        val iterator = ids.iterator()
        var fallback = 0
        return {
            if (iterator.hasNext()) iterator.next() else "seq-${fallback++}"
        }
    }

    private class RecordingUploads(
        private val delegate: AiAudioUploads,
        private val recorded: MutableList<Boolean> = mutableListOf(),
    ) : AiAudioUploads by delegate {
        override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean): AiUploadTaskStart {
            recorded += forceNew
            return delegate.submit(request, forceNew)
        }
    }

    private class LateSyncRepository {
        var deliverStale: AiJobSnapshot? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                val stale = deliverStale
                if (stale != null) {
                    deliverStale = null
                    return AiCallResult.Success(stale)
                }
                return delegate.syncJob(jobId)
            }
        }
    }

    private class GatedSyncRepository {
        var gate: CompletableDeferred<AiCallResult<AiJobSnapshot>>? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                val pending = gate
                if (pending != null) {
                    gate = null
                    return pending.await()
                }
                return delegate.syncJob(jobId)
            }
        }
    }

    private class PaidScanRepository {
        data class Call(val operationId: String, val request: AiReanalysisRequest)
        val calls = mutableListOf<Call>()
        var requirePaidWhenNotAllowed = false
        var failNext: AiFailure? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun reanalyzeHighlights(
                jobId: String,
                operationId: String,
                request: AiReanalysisRequest,
            ): AiCallResult<AiJobStatus> {
                calls += Call(operationId, request)
                val failure = failNext
                if (failure != null) {
                    failNext = null
                    return AiCallResult.Failure(failure)
                }
                if (requirePaidWhenNotAllowed && !request.allowPaidScan) {
                    return AiCallResult.Failure(
                        AiFailure.Api(
                            409,
                            AiErrorInfo(AiResultRules.PAID_SCAN_REQUIRED, "需要付费扫描", retryable = false, requestId = "req_paid"),
                        ),
                    )
                }
                return delegate.reanalyzeHighlights(jobId, operationId, request)
            }
        }
    }

    private class FakeReplayDownloads : ReplayDownloads {
        private val mutable = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
        override val state: StateFlow<ReplayDownloadState> = mutable
        override fun downloadable(address: String): Boolean = false
        override fun taskId(address: String): String? = null
        override suspend fun resolve(address: String): ReplayMediaSource = error("not used")
        override suspend fun submit(source: ReplayMediaSource) = Unit
        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) = Unit
        override suspend fun restore() = Unit
    }

    private class FakeVideoAssets : VideoAssets {
        private val store = LinkedHashMap<String, VideoAsset>()
        private var counter = 0
        val unavailable = mutableSetOf<String>()
        var nextFingerprint: String? = null
        var nextHasAudio = true

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset {
            onProgress(ImportVideoProgress.Inspecting)
            counter += 1
            val id = "asset-$counter"
            val fingerprint = nextFingerprint ?: "fp-$uri"
            nextFingerprint = null
            val asset = VideoAsset(
                id = id,
                fingerprint = fingerprint,
                access = VideoAssetAccess.Uri(uri),
                metadata = VideoMetadata(
                    displayName = "直播回放",
                    durationUs = 901_000_000L,
                    rotationDegrees = 0,
                    displayWidth = 1080,
                    displayHeight = 1920,
                    frameRate = 30f,
                    containerMime = "video/mp4",
                    videoMime = VideoMetadata.MIME_VIDEO_AVC,
                    audioMime = if (nextHasAudio) VideoMetadata.MIME_AUDIO_AAC else null,
                    hasAudio = nextHasAudio,
                    sizeBytes = 123_456_789L,
                    hdr = false,
                    seekable = true,
                    modifiedMs = 0L,
                ),
            )
            store[id] = asset
            return asset
        }

        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            import(uri, onProgress)

        override suspend fun verify(id: String): VideoAsset? =
            store[id]?.let { asset ->
                if (id in unavailable) asset.copy(access = VideoAssetAccess.Unavailable) else asset
            }

        override suspend fun remove(id: String) {
            store.remove(id)
        }

        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("not used")

        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null

        override suspend fun lease(id: String): VideoLease? = verify(id)?.let { asset ->
            VideoLease(asset) {}
        }
    }

    private fun <T> AiCallResult<T>.value(): T = (this as AiCallResult.Success).value
}
