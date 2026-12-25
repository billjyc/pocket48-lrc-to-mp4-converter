package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import androidx.lifecycle.SavedStateHandle
import com.pockt48.lrc_to_cc_video.BuildConfig
import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiSourceRegistry
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiUploadStore
import com.pockt48.lrc_to_cc_video.data.ai.fake.Phase11Examples
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.di.AiBackend
import com.pockt48.lrc_to_cc_video.di.aiBackendFor
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardUnreadableException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipPrepared
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.editor.AiClipImportResolution
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.resolveAiHighlightClip
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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

    @Test
    fun mergeGateSessionExpiresWhileSaving() = expireDuringReviewSave(reloginBeforeWrite = false)

    @Test
    fun reloginWaitsForPendingReviewSaveBeforeReopeningAndEditing() =
        expireDuringReviewSave(reloginBeforeWrite = true)

    private fun expireDuringReviewSave(reloginBeforeWrite: Boolean) {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cloud-new", "replay:$liveId")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            cloud.syncResponse = { AiCallResult.Success(requireNotNull(cloudLookup(liveId).snapshot)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            val id = requireNotNull(h.vm.uiState.value.job.result).highlights.first().id
            h.vm.onEvent(AiEvent.OpenReview(id))
            runCurrent()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            h.reviewStore.saveEntered = entered
            h.reviewStore.saveGate = release
            h.vm.onEvent(AiEvent.SaveReviewReject)
            runUntil("本地审核写入应挂起") { entered.isCompleted }
            h.now[0] += AiTestFixtures.DAY_MS + 1
            h.baseRepository.syncJob("job_cloud")
            runCurrent()
            val expired = h.vm.uiState.value
            assertTrue(expired.session is AiSessionState.Expired)
            if (!reloginBeforeWrite) {
                release.complete(Unit)
                settle()
                assertEquals(AiScreen.Expired, h.vm.uiState.value.screen)
            }
            h.vm.onEvent(AiEvent.OpenLogin)
            h.vm.onEvent(AiEvent.PasswordChanged("example"))
            h.vm.onEvent(AiEvent.StartLogin)
            settle()
            assertTrue(h.vm.uiState.value.session is AiSessionState.Active)
            assertEquals("job_cloud", h.vm.uiState.value.job.jobId)
            if (reloginBeforeWrite) {
                val pending = h.vm.uiState.value
                assertTrue(pending.review.saving)
                h.vm.onEvent(AiEvent.OpenReview(id))
                assertEquals(pending.screen, h.vm.uiState.value.screen)
                release.complete(Unit)
                settle()
            }
            val resumed = h.vm.uiState.value
            assertEquals(AiScreen.Results, resumed.screen)
            assertFalse(resumed.review.saving)
            assertFalse(resumed.review.loading)
            assertEquals(AiReviewStatus.Rejected, resumed.review.reviews[id]?.status)
            assertTrue(resumed.review.reviews[id]?.pendingSync == true)
            h.vm.onEvent(AiEvent.SyncJob)
            settle()
            val restored = h.vm.uiState.value
            val key = requireNotNull(restored.resultIdentity())
            h.vm.onEvent(AiEvent.OpenProjectResult(key, AiResultTab.Highlights))
            settle()
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            h.vm.onEvent(AiEvent.OpenReview(id))
            settle()
            val state = h.vm.uiState.value
            assertEquals(AiScreen.Review, state.screen)
            assertFalse(state.review.saving)
            assertEquals(AiReviewStatus.Rejected, state.review.reviews[id]?.status)
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            val edited = h.vm.uiState.value.review
            assertFalse(edited.saving)
            assertEquals(AiReviewStatus.Adopted, edited.reviews[id]?.status)
            assertEquals(AiTimeRange(1_500L, 4_500L), edited.reviews[id]?.edited)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun mergeGateReopenResultsObservesUpdatedVersion() = checkResultRefresh(openReview = false)

    @Test
    fun delayedReopenRefreshDoesNotReplaceResultUnderReview() = checkResultRefresh(openReview = true)

    private fun checkResultRefresh(openReview: Boolean) {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cloud-new", "replay:$liveId")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            val identity = requireNotNull(h.vm.uiState.value.resultIdentity())
            h.vm.onForeground(true)
            h.vm.onEvent(AiEvent.OpenProjectResult(identity, AiResultTab.Highlights))
            settle()
            assertEquals(0, cloud.syncCalls)
            h.vm.onEvent(AiEvent.LeaveToHome)
            settle()
            assertNull(h.vm.uiState.value.screen)
            val before = cloud.syncCalls
            val latest = cloudLookup(liveId, revision = 13L, resultVersion = 3L)
            val release = CompletableDeferred<Unit>()
            cloud.response = { AiCallResult.Success(latest) }
            cloud.syncResponse = { jobId ->
                assertEquals(identity.jobId, jobId)
                release.await()
                AiCallResult.Success(requireNotNull(latest.snapshot))
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            assertNull(h.vm.uiState.value.screen)
            assertEquals(before, cloud.syncCalls)
            h.vm.onEvent(AiEvent.OpenProjectResult(identity, AiResultTab.Highlights))
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            runCurrent()
            assertEquals(before + 1, cloud.syncCalls)
            h.vm.onEvent(AiEvent.OpenProjectResult(identity, AiResultTab.Highlights))
            if (openReview) {
                val id = requireNotNull(h.vm.uiState.value.job.result).highlights.first().id
                h.vm.onEvent(AiEvent.OpenReview(id))
                h.vm.onEvent(AiEvent.ReviewStartChanged("1.234"))
                release.complete(Unit)
                settle()
                val editing = h.vm.uiState.value
                assertEquals(AiScreen.Review, editing.screen)
                assertEquals(identity, editing.resultIdentity())
                assertEquals("1.234", editing.review.startInput)
                h.vm.onEvent(AiEvent.SaveReviewReject)
                settle()
                assertEquals(AiReviewStatus.Rejected, h.vm.uiState.value.review.reviews[id]?.status)
                assertEquals(before + 1, cloud.syncCalls)
                assertEquals(0, cloud.createCalls)
                return@exerciseCustom
            }
            h.vm.onEvent(AiEvent.SelectTab(AiResultTab.Summary))
            release.complete(Unit)
            settle()
            val state = h.vm.uiState.value
            assertEquals(3L, state.job.resultVersion)
            assertEquals(3L, state.resultIdentity()?.version)
            assertEquals(AiScreen.Results, state.screen)
            assertEquals(AiResultTab.Summary, state.results.tab)
            assertEquals(before + 1, cloud.syncCalls)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun newerSnapshotDuringRejectWaitsForLocalSaveAndKeepsReviewNavigable() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cloud-new", "replay:$liveId")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            val id = requireNotNull(h.vm.uiState.value.job.result).highlights.first().id
            val sync = CompletableDeferred<Unit>()
            cloud.syncResponse = {
                sync.await()
                AiCallResult.Success(requireNotNull(cloudLookup(liveId, revision = 13L, resultVersion = 3L).snapshot))
            }
            h.vm.onEvent(AiEvent.SyncJob)
            h.vm.onEvent(AiEvent.OpenReview(id))
            runCurrent()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            h.reviewStore.saveEntered = entered
            h.reviewStore.saveGate = release
            h.vm.onEvent(AiEvent.SaveReviewReject)
            runUntil("审核写入应挂起") { entered.isCompleted }
            sync.complete(Unit)
            runCurrent()
            val pending = h.vm.uiState.value
            release.complete(Unit)
            settle()
            assertTrue(pending.review.saving)
            assertEquals(2L, pending.job.resultVersion)
            val updated = h.vm.uiState.value
            assertEquals(3L, updated.job.resultVersion)
            assertFalse(updated.review.saving)
            assertFalse(updated.review.loading)
            assertEquals(AiScreen.Results, updated.screen)
            assertEquals(AiReviewStatus.Rejected, updated.review.reviews[id]?.status)
            assertEquals(3L, updated.review.reviews[id]?.sourceResultVersion)
            h.vm.onEvent(AiEvent.Back)
            assertNull(h.vm.uiState.value.screen)
        }
    }

    @Test
    fun backDuringRejectKeepsImportBlockedUntilRejectedReviewIsPersisted() =
        exerciseBackDuringSave(AiEvent.SaveReviewReject)

    @Test
    fun backDuringAdjustedReviewSaveImportsOnlyThePersistedRange() =
        exerciseBackDuringSave(AiEvent.SaveReviewAdopt)

    @Test
    fun backDuringFailedSavePreservesAdjustedRangeForRetry() =
        exerciseBackDuringSave(AiEvent.SaveReviewAdopt, failFirst = true)

    private fun exerciseBackDuringSave(saveEvent: AiEvent, failFirst: Boolean = false) {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cloud-new", "replay:$liveId")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            val editor = EditorUiState(
                ready = true, projectId = "project-cloud", video = asset, style = VideoStyle(durationMs = 901_000),
            )
            val first = h.vm.uiState.value.job.result!!.highlights.first()
            assertTrue(editor.resolveAiHighlightClip(h.vm.uiState.value, first.id) is AiClipImportResolution.Ready)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            h.reviewStore.saveEntered = entered
            h.reviewStore.saveGate = release
            h.vm.onEvent(AiEvent.OpenReview(first.id))
            settle()
            if (saveEvent == AiEvent.SaveReviewAdopt) {
                h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
                h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            }
            if (failFirst) h.reviewStore.saveFailure = IllegalStateException("disk full")
            h.vm.onEvent(saveEvent)
            runUntil("审核写入应挂起") { entered.isCompleted }
            h.vm.onEvent(AiEvent.Back)
            h.vm.onEvent(AiEvent.LeaveToHome)
            runCurrent()
            val pending = h.vm.uiState.value
            release.complete(Unit)
            assertEquals(AiScreen.Review, pending.screen)
            assertTrue(pending.review.saving)
            assertTrue(editor.resolveAiHighlightClip(pending, first.id) is AiClipImportResolution.Invalid)
            settle()
            if (failFirst) {
                val failed = h.vm.uiState.value
                assertEquals(AiScreen.Review, failed.screen)
                assertFalse(failed.review.saving)
                assertEquals("无法保存审核记录，请重试", failed.review.error)
                assertEquals("1.500", failed.review.startInput)
                assertEquals("4.500", failed.review.endInput)
                h.reviewStore.saveFailure = null
                h.vm.onEvent(saveEvent)
                settle()
            }
            val saved = h.vm.uiState.value
            assertEquals(AiScreen.Results, saved.screen)
            assertFalse(saved.review.saving)
            val resolution = editor.resolveAiHighlightClip(saved, first.id)
            if (saveEvent == AiEvent.SaveReviewReject) {
                assertEquals(AiReviewStatus.Rejected, saved.review.reviews[first.id]?.status)
                assertTrue(resolution is AiClipImportResolution.Invalid)
            } else {
                assertEquals(AiReviewStatus.Adopted, saved.review.reviews[first.id]?.status)
                val range = (resolution as AiClipImportResolution.Ready).import.effectiveRange
                assertEquals(1_500_000L, range.startUs)
                assertEquals(4_500_000L, range.endUs)
            }
        }
    }

    private val examples = AiTestFixtures.examples()

    private fun twoHighlightFixture(): Phase11Examples {
        val extra = examples.resultV2.highlights.first().copy(
            id = "h2",
            startMs = 50_000L,
            endMs = 80_000L,
            title = "第二段高光",
            reason = "主播再次回应弹幕",
        )
        val highlights = listOf(examples.resultV2.highlights.first(), extra)
        return examples.copy(
            resultV2 = examples.resultV2.copy(highlights = highlights),
        )
    }
    private val serverInput = "https://api.example.com"
    private val liveId = "1341159893559480320"
    private val replayMedia = ReplayMediaSource(
        liveId = liveId,
        playlistUrl = "https://idol-vod.48.cn/live/$liveId/index.m3u8",
        title = "测试回放",
        streamerName = "成员A",
        startedAtMs = 1_800_000_000_000L,
    )
    private val recorded = mutableListOf<Boolean>()
    private val resumedTaskIds = mutableListOf<String>()
    private val restoreCalls = mutableListOf<Unit>()
    private val lateRepo = LateSyncRepository()
    private val gatedRepo = GatedSyncRepository()
    private val gatedSnapshotRepo = GatedSnapshotRepository()
    private val paidRepo = PaidScanRepository()
    private var operationCounter = 0
    private val nextOperationId: () -> String = { "op-${++operationCounter}" }

    private class Harness(
        val vm: AiWorkspaceViewModel,
        val baseRepository: FakeAiRepository,
        val baseUploads: FakeAiAudioUploads,
        val uploads: AiAudioUploads,
        val assets: FakeVideoAssets,
        val runtime: AiRuntimeConfig,
        val now: LongArray,
        val savedState: SavedStateHandle,
        val uploadStore: FakeAiUploadStore,
        val guardStore: InMemoryAiReanalysisGuardStore,
        val reviewStore: FakeReviewStore,
        val clipExports: FakeClipExports,
        val replay: FakeReplayDownloads,
        val projectBindings: AiProjectBindingStore,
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
        uploadStore: FakeAiUploadStore = FakeAiUploadStore(),
        guardStore: InMemoryAiReanalysisGuardStore = InMemoryAiReanalysisGuardStore(),
        reviewStore: FakeReviewStore = FakeReviewStore(),
        clipExports: FakeClipExports = FakeClipExports(),
        assets: FakeVideoAssets = FakeVideoAssets(),
        replayDownloads: FakeReplayDownloads = FakeReplayDownloads(),
        fakeMode: Boolean = true,
        productionEnabled: Boolean = false,
        projectBindings: AiProjectBindingStore = InMemoryAiProjectBindingStore(),
        fixture: Phase11Examples = examples,
    ): Harness {
        val now = longArrayOf(AiTestFixtures.BASE_TIME_MS)
        val fakeSources = existingRepository?.sourceRegistry ?: FakeAiSourceRegistry()
        val baseRepository = existingRepository ?: FakeAiRepository(
            examples = fixture,
            credentials = mapOf("demo" to "example", "other" to "secret"),
            initialCapabilities = initialCapabilities,
            clock = { now[0] },
            keyGenerator = sequenceIds("id-1", "id-2", "id-3", "id-4", "id-5", "id-6"),
            sourceRegistry = fakeSources,
        )
        val repository = wrapRepository(baseRepository)
        val baseUploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = stepDelayMs,
            keyGenerator = sequenceIds("task-1", "task-2", "task-3"),
            store = uploadStore,
            sourceRegistry = fakeSources,
            sourceForAsset = { assetId ->
                assets.verify(assetId)?.let { asset ->
                    AiSourceIdentity(
                        sourceId = asset.id,
                        sourceFingerprint = asset.fingerprint,
                        durationMs = (asset.metadata.durationUs / 1_000L).coerceAtLeast(1L),
                    )
                }
            },
        )
        val uploads = wrapUploads(baseUploads)
        val replay = replayDownloads
        val runtime = AiRuntimeConfig(
            fakeMode = fakeMode,
            productionEnabled = productionEnabled,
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
            newOperationId = nextOperationId,
        )
        val vm = AiWorkspaceViewModel(
            repository = repository,
            uploads = uploads,
            assets = assets,
            replayDownloads = replay,
            runtime = runtime,
            savedState = savedState,
            reanalysisGuards = guardStore,
            reviews = reviewStore,
            clipExports = clipExports,
            projectBindings = projectBindings,
        )
        return Harness(
            vm, baseRepository, baseUploads, uploads, assets, runtime, now, savedState,
            uploadStore, guardStore, reviewStore, clipExports, replay, projectBindings,
        ) {
            // ViewModels 在测试中由调度器回收，无需显式清理。
        }
    }

    @Test
    fun debugBuildDefaultsToProductionAndBackendSelectionSeparatesFakeFromRelease() {
        assertFalse(BuildConfig.AI_USE_FAKE)
        assertTrue(BuildConfig.AI_PRODUCTION_ENABLED)
        assertEquals(AiBackend.Production, aiBackendFor(BuildConfig.AI_USE_FAKE, BuildConfig.AI_PRODUCTION_ENABLED))
        assertEquals(AiBackend.Fake, aiBackendFor(useFake = true, productionEnabled = false))
        assertEquals(AiBackend.Fake, aiBackendFor(useFake = true, productionEnabled = true))
        assertEquals(AiBackend.Production, aiBackendFor(useFake = false, productionEnabled = true))
        assertEquals(AiBackend.Disabled, aiBackendFor(useFake = false, productionEnabled = false))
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
        // Fake 成功响应后版本未前进：保护记录保留，需核验到更高版本且终态后才解除。
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        paid.overrideNextSync = AiJobSnapshot(
            jobId = "job_demo",
            status = examples.statusV2.copy(revision = 13L, resultVersion = 3L),
            source = null,
            result = examples.resultV2.copy(resultVersion = 3L),
            resultVersion = 3L,
            resultSyncPending = false,
            updatedAtMs = 1_800_000_000_000L,
        )
        h.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertFalse(h.vm.uiState.value.reanalysis.outcomeProtected)

        // 重新推荐明确失败时保留旧结果。
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paid.failNext = AiFailure.Api(422, AiErrorInfo("invalid_analysis_request", "请求参数不被接受", false, "req"))
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val failed = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, failed.screen)
        assertNotNull(failed.reanalysis.error)
        assertEquals(3L, failed.job.resultVersion)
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
    fun legacyCapabilitiesDisableReanalysisSafelyAndKeepResults() = exerciseCustom(
        initialCapabilities = examples.capabilities.copy(
            features = listOf("inline_danmaku", "highlights"),
        ),
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        val paid = paidRepo
        reachResults(h, withDanmaku = true)
        val state = h.vm.uiState.value
        assertTrue(state.gate.canRequestHighlights)
        assertFalse(state.gate.canReanalyzeHighlights)
        assertEquals(2L, state.job.resultVersion)
        assertNotNull(state.job.result?.highlights?.firstOrNull())
        // Legacy/旧后端未宣告重分析能力：不进入重分析页、不发送请求、不清除原结果。
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertTrue(paid.calls.isEmpty())
        assertEquals(2L, h.vm.uiState.value.job.resultVersion)
        assertNotNull(h.vm.uiState.value.job.result)
    }

    @Test
    fun reanalysisAuthorizationScopeRejectionKeepsResultsAndStopsSubmitting() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        val paid = paidRepo
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        assertEquals(AiScreen.Reanalysis, h.vm.uiState.value.screen)
        paid.failNext = AiFailure.Api(
            403,
            AiErrorInfo(
                AiErrorCodes.AuthorizationScopeMismatch,
                "当前授权范围不包含请求能力",
                retryable = false,
                requestId = "req_auth",
            ),
        )
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val failed = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, failed.screen)
        assertFalse(failed.reanalysis.submitting)
        assertTrue(failed.reanalysis.authorizationRejected)
        assertFalse(failed.reanalysis.outcomeProtected)
        assertFalse(failed.reanalysis.verifyingOutcome)
        assertTrue(failed.reanalysis.error?.contains("当前授权策略不支持高光重新推荐") == true)
        assertEquals(2L, failed.job.resultVersion)
        assertNotNull(failed.job.result?.highlights?.firstOrNull())
        assertEquals(1, paid.calls.size)
        // 明确的永久授权拒绝不会自动或手动继续提交。
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paid.calls.size)
        assertNotNull(h.vm.uiState.value.job.result)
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

    @Test
    fun replayDownloadCanBeCancelledKeepsLinkForRetryAndSeparatesTransferFromVerificationStages() =
        exerciseCustom(
            replay = FakeReplayDownloads().apply {
                downloadable = true
                taskIdValue = "replay-task-1"
                resolveResult = { replayMedia }
            },
        ) { h ->
            h.vm.onEvent(AiEvent.LinkSubmitted("https://h5.48.cn/2019appshare/memberLiveShare/?id=$liveId"))
            settle()
            assertEquals(AiScreen.Source, h.vm.uiState.value.screen)
            assertEquals(listOf(replayMedia), h.replay.submitted)

            val transfer = ReplayDownloadProgress(
                stage = ReplayDownloadStage.Downloading,
                downloadedBytes = 500_000_000L,
                totalBytes = 654_000_000L,
                totalBytesEstimated = true,
                completedSegments = 4,
                segmentCount = 10,
            )
            h.replay.emit(ReplayDownloadState.Working("replay-task-1", replayMedia, transfer))
            settle()
            val downloading = h.vm.uiState.value.source.loading as AiSourceLoad.Downloading
            assertEquals(transfer, downloading.progress)
            assertTrue(downloading.progress.totalBytesEstimated)
            assertFalse(downloading.cancelling)

            h.vm.onEvent(AiEvent.CancelSourceLoad)
            assertEquals(listOf("replay-task-1"), h.replay.cancelled)
            assertTrue((h.vm.uiState.value.source.loading as AiSourceLoad.Downloading).cancelling)

            h.replay.emit(ReplayDownloadState.Cancelled("replay-task-1"))
            settle()
            val cancelled = h.vm.uiState.value.source
            assertNull(cancelled.loading)
            assertTrue(cancelled.canRetryLink)
            assertTrue(cancelled.error.orEmpty().contains("链接已保留"))
            assertEquals(listOf("replay-task-1"), h.replay.discarded)

            // 重试直接复用保留的链接，无需重新粘贴。
            h.vm.onEvent(AiEvent.RetryLinkDownload)
            settle()
            assertEquals(2, h.replay.submitted.size)
            assertFalse(h.vm.uiState.value.source.canRetryLink)

            val assembling = transfer.copy(
                stage = ReplayDownloadStage.Assembling,
                completedSegments = 10,
            )
            h.replay.emit(ReplayDownloadState.Working("replay-task-1", replayMedia, assembling))
            settle()
            val stage = (h.vm.uiState.value.source.loading as AiSourceLoad.Downloading).progress
            assertEquals(ReplayDownloadStage.Assembling, stage.stage)
            // 封装/校验阶段不再以 100% 字节比例冒充已就绪；asset 仍为空，下一步保持禁用。
            assertNull(h.vm.uiState.value.source.asset)
            assertFalse(h.vm.uiState.value.source.readyForConsent)
        }

    @Test
    fun inFlightReplayDownloadStartedByEditorIsSharedWithoutSecondTaskOrRegistration() = exerciseCustom(
        replay = FakeReplayDownloads().apply {
            downloadable = true
            taskIdValue = "replay-task-1"
            resolveResult = { replayMedia }
        },
    ) { h ->
        val asset = h.assets.addReusable("shared-1", "replay:$liveId")
        // 普通编辑入口已发起同一场回放下载，AI 入口随后进入。
        h.replay.startFromOtherEntry(replayMedia)
        h.vm.onEvent(AiEvent.LinkSubmitted("https://h5.48.cn/2019appshare/memberLiveShare/?id=$liveId"))
        settle()
        assertEquals("AI 入口应尝试提交但合并进在途任务", 1, h.replay.submitCalls)
        assertEquals("同一来源只允许一个有效下载任务", 1, h.replay.startedTasks.size)
        assertEquals(AiScreen.Source, h.vm.uiState.value.screen)
        assertTrue(h.vm.uiState.value.source.loading is AiSourceLoad.Downloading)

        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 123_456L,
            totalBytes = 654_000L,
            totalBytesEstimated = true,
            completedSegments = 1,
            segmentCount = 4,
        )
        h.replay.emit(ReplayDownloadState.Working("replay-task-1", replayMedia, progress))
        settle()
        assertEquals(
            progress,
            (h.vm.uiState.value.source.loading as AiSourceLoad.Downloading).progress,
        )

        // 下载完成：共享结果只登记一次，AI 直接复用同一素材。
        h.replay.emit(ReplayDownloadState.Saved("replay-task-1", asset.id, "回放.mp4", 2_048L))
        settle()
        assertEquals(asset.id, h.vm.uiState.value.source.asset?.id)
        assertEquals(1, h.replay.startedTasks.size)
    }

    @Test
    fun linkDownloadReusesExistingReplayAssetAndBindsProjectWithoutSubmitting() = exerciseCustom(
        replay = FakeReplayDownloads().apply {
            downloadable = true
            taskIdValue = "replay-task-1"
            reusableAssetIdValue = "reused-1"
        },
    ) { h ->
        h.assets.addReusable("reused-1", "replay:$liveId")
        h.vm.onEvent(
            AiEvent.LinkSubmitted(
                "https://h5.48.cn/2019appshare/memberLiveShare/?id=$liveId",
                projectId = "project-stable-1",
            ),
        )
        settle()
        assertTrue("已有有效回放时不得再次提交下载", h.replay.submitted.isEmpty())
        assertEquals("reused-1", h.vm.uiState.value.source.asset?.id)
        assertEquals("project-stable-1", h.vm.uiState.value.projectId)
    }

    @Test
    fun analyzeVideoBindsStableProjectIdForTaskLocation() = exercise { h ->
        val asset = h.assets.addReusable("reused-1", "replay:$liveId")
        h.vm.analyzeVideo(asset, projectId = "project-stable-1")
        settle()
        assertEquals("project-stable-1", h.vm.uiState.value.projectId)
        assertEquals(asset.id, h.vm.uiState.value.source.asset?.id)
    }

    // ---- #44 defect fixes ----

    @Test
    fun serviceDisabledGateBlocksEventsWithoutNetworkOrImport() = exerciseCustom(
        fakeMode = false,
        productionEnabled = false,
        wrapUploads = { RecordingUploads(it, recorded, resumedTaskIds, restoreCalls) },
    ) { h ->
        val initial = h.vm.uiState.value
        assertFalse(initial.serviceEnabled)
        assertNull(initial.screen)
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        h.vm.onEvent(AiEvent.LinkSubmitted("https://h5.48.cn/?id=1"))
        h.vm.onEvent(AiEvent.OpenLogin)
        h.vm.onEvent(AiEvent.StartLogin)
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        val blocked = h.vm.uiState.value
        assertEquals(AiScreen.Blocked, blocked.screen)
        assertFalse(blocked.serviceEnabled)
        assertEquals(0, h.assets.importCalls)
        assertEquals(AiSessionState.LoggedOut, h.baseRepository.session.value)
        assertTrue(recorded.isEmpty())
        assertTrue(h.uploads.states.value.isEmpty())
        assertNull(blocked.job.result)
        h.vm.onEvent(AiEvent.Back)
        assertNull(h.vm.uiState.value.screen)
    }

    @Test
    fun interruptedUploadRestoresWithoutJobIdAndResumesSameTaskAfterRecreation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val store = FakeAiUploadStore()
            val guards = InMemoryAiReanalysisGuardStore()
            val saved = SavedStateHandle()
            val first = newHarness(
                stepDelayMs = 50L,
                savedState = saved,
                uploadStore = store,
                guardStore = guards,
                wrapUploads = { RecordingUploads(it, recorded, resumedTaskIds, restoreCalls) },
            )
            settle()
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            first.vm.onEvent(AiEvent.SourceConfirmed)
            first.vm.onEvent(AiEvent.ToggleAgreement)
            first.vm.onEvent(AiEvent.ConfirmAnalysis)
            runCurrent()
            assertEquals(AiScreen.Transfer, first.vm.uiState.value.screen)
            assertEquals("task-1", first.vm.uiState.value.job.uploadTaskId)
            assertNull(first.vm.uiState.value.job.jobId)
            first.baseUploads.abortWorkForTest()
            runCurrent()

            saved["ai_project_id"] = "stable-project"
            val second = newHarness(
                stepDelayMs = 50L,
                savedState = saved,
                existingRepository = first.baseRepository,
                uploadStore = store,
                guardStore = guards,
                assets = first.assets,
                wrapUploads = { RecordingUploads(it, recorded, resumedTaskIds, restoreCalls) },
            )
            settle()
            val restored = second.vm.uiState.value
            assertEquals("stable-project", restored.projectId)
            assertEquals(AiScreen.Transfer, restored.screen)
            assertEquals("task-1", restored.job.uploadTaskId)
            assertNull(restored.job.jobId)
            assertTrue(restored.job.uploadTask is AiUploadTaskState.Interrupted)
            assertTrue((restored.job.uploadTask as AiUploadTaskState.Interrupted).recoverable)
            assertEquals("asset-1", restored.source.asset?.id)
            assertTrue(restoreCalls.isNotEmpty())
            assertTrue(resumedTaskIds.isEmpty())

            second.vm.onEvent(AiEvent.RetryLocalUpload)
            settle()
            val resumed = second.vm.uiState.value
            assertEquals(AiScreen.Partial, resumed.screen)
            assertEquals("task-1", resumed.job.uploadTaskId)
            assertEquals("job_demo", resumed.job.jobId)
            assertTrue(resumed.job.uploadTask is AiUploadTaskState.Completed)
            assertEquals(listOf("task-1"), resumedTaskIds)
            assertEquals(listOf(false), recorded)
            assertEquals(setOf("job_demo"), store.createdJobs)
            val keys = store.createKeysByTask.getValue("task-1")
            assertEquals(1, keys.distinct().size)
            assertEquals(1, second.uploads.states.value.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val store = FakeAiUploadStore()
            val guards = InMemoryAiReanalysisGuardStore()
            val saved = SavedStateHandle()
            val first = newHarness(
                savedState = saved,
                uploadStore = store,
                guardStore = guards,
            )
            settle()
            first.baseUploads.unknownCreateOnce = true
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            first.vm.onEvent(AiEvent.SourceConfirmed)
            first.vm.onEvent(AiEvent.ToggleAgreement)
            first.vm.onEvent(AiEvent.ConfirmAnalysis)
            settle()
            val unknown = first.vm.uiState.value
            assertEquals(AiScreen.Transfer, unknown.screen)
            assertNull(unknown.job.jobId)
            val interrupted = unknown.job.uploadTask as AiUploadTaskState.Interrupted
            assertEquals("task-1", interrupted.taskId)
            assertEquals(com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.CreatingJob, interrupted.stage)
            assertTrue(interrupted.recoverable)
            assertTrue(interrupted.needsVerification)
            assertTrue(store.createdJobs.isEmpty())
            assertEquals(1, store.createKeysByTask.getValue("task-1").size)
            assertEquals(1, first.uploads.states.value.size)

            val second = newHarness(
                savedState = saved,
                existingRepository = first.baseRepository,
                uploadStore = store,
                guardStore = guards,
                assets = first.assets,
            )
            settle()
            val restored = second.vm.uiState.value
            assertEquals(AiScreen.Transfer, restored.screen)
            assertEquals("task-1", restored.job.uploadTaskId)
            assertNull(restored.job.jobId)
            val restoredTask = restored.job.uploadTask as AiUploadTaskState.Interrupted
            assertEquals(
                com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.CreatingJob,
                restoredTask.stage,
            )
            assertTrue(restoredTask.recoverable)
            assertTrue(restoredTask.needsVerification)
            assertTrue(store.createdJobs.isEmpty())
            assertEquals(1, second.uploads.states.value.size)

            // 创建结果未知：首次点击只展示费用确认，不发送任何请求。
            second.vm.onEvent(AiEvent.RetryLocalUpload)
            settle()
            val pending = second.vm.uiState.value
            assertTrue(pending.job.showVerifyOriginalDialog)
            assertTrue(store.createdJobs.isEmpty())
            assertEquals(1, second.uploads.states.value.size)
            assertEquals(1, store.createKeysByTask.getValue("task-1").size)

            // 用户明确确认后，复用原幂等键与冻结参数核验原请求。
            second.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
            settle()
            val done = second.vm.uiState.value
            assertFalse(done.job.showVerifyOriginalDialog)
            assertEquals(AiScreen.Partial, done.screen)
            assertEquals("task-1", done.job.uploadTaskId)
            assertEquals("job_demo", done.job.jobId)
            assertEquals(setOf("job_demo"), store.createdJobs)
            val keys = store.createKeysByTask.getValue("task-1")
            assertEquals(2, keys.size)
            assertEquals(1, keys.distinct().size)
            assertEquals(1, second.uploads.states.value.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun nonRetryableUploadFailureDoesNotAutoSubmitNewTask() = exerciseCustom(
        wrapUploads = { RecordingUploads(it, recorded, resumedTaskIds, restoreCalls) },
    ) { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.baseUploads.nonRetryableFailOnceAtStage =
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        val failed = h.vm.uiState.value
        assertEquals(AiScreen.Transfer, failed.screen)
        val task = failed.job.uploadTask as AiUploadTaskState.Failed
        assertFalse(task.retryable)
        assertNull(failed.job.jobId)
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        val after = h.vm.uiState.value
        assertEquals(AiScreen.Transfer, after.screen)
        assertTrue(after.job.actionMessage?.contains("不可重试") == true)
        assertEquals(listOf(false), recorded)
        assertTrue(resumedTaskIds.isEmpty())
        assertEquals(1, h.uploads.states.value.size)
        assertNull(after.job.jobId)
    }

    @Test
    fun unknownReanalysisOutcomeProtectsAcrossExitReentryAndRecreation() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { first ->
        reachResults(first, withDanmaku = true)
        first.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paidRepo.failNext = AiFailure.Api(
            409,
            AiErrorInfo(AiErrorCodes.HighlightOutcomeUnknown, "高光结果未知", true, "req_unknown"),
        )
        first.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val guarded = first.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, guarded.screen)
        assertTrue(guarded.reanalysis.outcomeProtected)
        assertFalse(guarded.reanalysis.proceedConfirmationRequired)
        assertNotNull(guarded.reanalysis.message)
        assertEquals(2L, guarded.job.resultVersion)
        assertEquals("回应观众", guarded.job.result?.highlights?.single()?.title)
        assertEquals(1, paidRepo.calls.size)
        val firstCall = paidRepo.calls.single()
        val storedGuard = first.guardStore.load(
            AiAccountScope.of(AiTestFixtures.server, "demo"),
            "job_demo",
        )
        assertEquals(firstCall.operationId, storedGuard?.operationId)
        assertTrue(storedGuard?.uncertain == true)

        // 退出重进：加载保留的保护记录，不能新建操作 ID 或直接提交。
        first.vm.onEvent(AiEvent.Back)
        assertEquals(AiScreen.Results, first.vm.uiState.value.screen)
        first.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        val reopened = first.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, reopened.screen)
        assertTrue(reopened.reanalysis.outcomeProtected)
        first.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)
        assertEquals(2L, first.vm.uiState.value.job.resultVersion)

        // 进程重建：新 ViewModel + 同一持久保护记录，仍不可绕过保护。
        val second = newHarness(
            savedState = first.savedState,
            existingRepository = first.baseRepository,
            uploadStore = first.uploadStore,
            guardStore = first.guardStore,
            assets = first.assets,
            wrapRepository = { delegate -> paidRepo.attach(delegate) },
        )
        settle()
        assertEquals(AiScreen.Results, second.vm.uiState.value.screen)
        second.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        val rebuilt = second.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, rebuilt.screen)
        assertTrue(rebuilt.reanalysis.outcomeProtected)
        assertEquals(2L, rebuilt.job.resultVersion)
        second.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)

        // 优先核验远端结果：未发现新版本时保持保护并要求明确确认。
        second.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        val verified = second.vm.uiState.value
        assertTrue(verified.reanalysis.outcomeProtected)
        assertTrue(verified.reanalysis.proceedConfirmationRequired)
        assertFalse(verified.reanalysis.verifyingOutcome)
        assertEquals(1, paidRepo.calls.size)
        assertEquals(2L, verified.job.resultVersion)
        assertEquals("回应观众", verified.job.result?.highlights?.single()?.title)

        second.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)

        second.vm.onEvent(AiEvent.ConfirmProceedAfterUnknown)
        settle()
        val confirmed = second.vm.uiState.value
        assertFalse(confirmed.reanalysis.outcomeProtected)
        assertFalse(confirmed.reanalysis.proceedConfirmationRequired)
        assertEquals(1, paidRepo.calls.size)

        second.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(2, paidRepo.calls.size)
        assertFalse(paidRepo.calls.last().operationId == firstCall.operationId)
        assertFalse(paidRepo.calls.last().request.allowPaidScan)
        assertEquals(AiScreen.Results, second.vm.uiState.value.screen)
        assertEquals(2L, second.vm.uiState.value.job.resultVersion)
        // Fake 成功响应后版本未前进，保护记录按新操作 ID 保留。
        assertEquals(
            paidRepo.calls.last().operationId,
            first.guardStore.load(AiAccountScope.of(AiTestFixtures.server, "demo"), "job_demo")?.operationId,
        )
    }

    @Test
    fun verificationFindingNewResultVersionClearsReanalysisGuard() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paidRepo.failNext = AiFailure.Api(
            409,
            AiErrorInfo(AiErrorCodes.RemoteMayBill, "远端可能已计费", true, "req_bill"),
        )
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)

        val resultV3 = examples.resultV2.copy(
            resultVersion = 3L,
            highlights = examples.resultV2.highlights.map { it.copy(title = "新版本高光") },
        )
        val statusV3 = examples.statusV2.copy(revision = 13L, resultVersion = 3L)
        paidRepo.overrideNextSync = AiJobSnapshot(
            jobId = "job_demo",
            status = statusV3,
            source = null,
            result = resultV3,
            resultVersion = 3L,
            resultSyncPending = false,
            updatedAtMs = 1_800_000_000_000L,
        )
        h.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        val verified = h.vm.uiState.value
        assertEquals(AiScreen.Results, verified.screen)
        assertEquals(3L, verified.job.resultVersion)
        assertEquals("新版本高光", verified.job.result?.highlights?.single()?.title)
        assertFalse(verified.reanalysis.outcomeProtected)
        assertEquals(1, paidRepo.calls.size)
        assertNull(h.guardStore.load(AiAccountScope.of(AiTestFixtures.server, "demo"), "job_demo"))
    }

    @Test
    fun successfulReanalysisWithoutNewResultVersionKeepsPersistedGuard() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        // 同步到的版本不高于基线版本：远端结果尚未核验，保护记录必须保留。
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)
        val scope = AiAccountScope.of(AiTestFixtures.server, "demo")
        val stored = h.guardStore.load(scope, "job_demo")
        assertNotNull(stored)
        assertEquals(paidRepo.calls.single().operationId, stored?.operationId)
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        h.vm.onEvent(AiEvent.Back)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)
    }

    @Test
    fun newerVersionOnNonTerminalJobDoesNotClearGuard() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paidRepo.failNext = AiFailure.Api(
            409,
            AiErrorInfo(AiErrorCodes.RemoteMayBill, "远端可能已计费", true, "req_bill"),
        )
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        val resultV3 = examples.resultV2.copy(resultVersion = 3L)
        paidRepo.overrideNextSync = AiJobSnapshot(
            jobId = "job_demo",
            status = examples.statusV2.copy(
                status = AiJobState.Highlighting,
                revision = 13L,
                resultVersion = 3L,
            ),
            source = null,
            result = resultV3,
            resultVersion = 3L,
            resultSyncPending = false,
            updatedAtMs = 1_800_000_000_000L,
        )
        h.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        val scope = AiAccountScope.of(AiTestFixtures.server, "demo")
        assertNotNull(h.guardStore.load(scope, "job_demo"))
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        assertEquals(1, paidRepo.calls.size)
    }

    private fun pendingV3Snapshot(withResult: AiAnalysisResult?, pending: Boolean) = AiJobSnapshot(
        jobId = "job_demo",
        status = examples.statusV2.copy(revision = 13L, resultVersion = 3L),
        source = null,
        result = withResult,
        resultVersion = 3L,
        resultSyncPending = pending,
        updatedAtMs = 1_800_000_000_000L,
    )

    @Test
    fun oldFullResultV2WithTerminalStatusV3AndSyncPendingKeepsGuardOnVerify() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paidRepo.failNext = AiFailure.Api(
            409,
            AiErrorInfo(AiErrorCodes.RemoteMayBill, "远端可能已计费", true, "req_bill"),
        )
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        val scope = AiAccountScope.of(AiTestFixtures.server, "demo")
        val original = h.guardStore.load(scope, "job_demo")
        assertNotNull(original)
        // 旧完整结果 V2 + 服务端终态 V3 + 完整结果仍待同步。
        paidRepo.overrideNextSync = pendingV3Snapshot(examples.resultV2, pending = true)
        h.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        val waiting = h.vm.uiState.value
        assertEquals(AiScreen.Reanalysis, waiting.screen)
        assertTrue(waiting.reanalysis.outcomeProtected)
        assertFalse(waiting.reanalysis.proceedConfirmationRequired)
        assertEquals(original, h.guardStore.load(scope, "job_demo"))
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        assertEquals(1, paidRepo.calls.size)
        // 完整 V3 结果取回且不再 pending 后才解除。
        paidRepo.overrideNextSync = pendingV3Snapshot(examples.resultV2.copy(resultVersion = 3L), pending = false)
        h.vm.onEvent(AiEvent.VerifyReanalysisOutcome)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertFalse(h.vm.uiState.value.reanalysis.outcomeProtected)
        assertNull(h.guardStore.load(scope, "job_demo"))
    }

    @Test
    fun oldFullResultV2WithTerminalStatusV3AndSyncPendingKeepsGuardOnPlainSync() = exerciseCustom(
        wrapRepository = { delegate -> paidRepo.attach(delegate) },
    ) { h ->
        reachResults(h, withDanmaku = true)
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        paidRepo.failNext = AiFailure.Api(
            409,
            AiErrorInfo(AiErrorCodes.RemoteMayBill, "远端可能已计费", true, "req_bill"),
        )
        h.vm.onEvent(AiEvent.SubmitReanalysis)
        settle()
        h.vm.onEvent(AiEvent.Back)
        val scope = AiAccountScope.of(AiTestFixtures.server, "demo")
        paidRepo.overrideNextSync = pendingV3Snapshot(examples.resultV2, pending = true)
        h.vm.onEvent(AiEvent.SyncJob)
        settle()
        assertNotNull(h.guardStore.load(scope, "job_demo"))
        h.vm.onEvent(AiEvent.OpenReanalysis)
        settle()
        assertTrue(h.vm.uiState.value.reanalysis.outcomeProtected)
        assertEquals(1, paidRepo.calls.size)
        // 服务端状态版本与本地完整结果版本不一致（V3 结果 + V4 状态）同样不解除。
        paidRepo.overrideNextSync = pendingV3Snapshot(examples.resultV2.copy(resultVersion = 3L), pending = false)
            .let { it.copy(status = it.status.copy(resultVersion = 4L), resultVersion = 4L) }
        h.vm.onEvent(AiEvent.Back)
        h.vm.onEvent(AiEvent.SyncJob)
        settle()
        assertNotNull(h.guardStore.load(scope, "job_demo"))
    }

    /** 断网：能力未知 + 同步失败；会话与本地缓存仍在。 */
    private class OfflineRepository {
        val capabilities = MutableStateFlow(AiCapabilitiesState.Disabled)
        var offline = false
        var syncCalls = 0
        var reanalysisCalls = 0

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override val capabilities: StateFlow<AiCapabilitiesState>
                get() = if (offline) this@OfflineRepository.capabilities else delegate.capabilities

            override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                syncCalls += 1
                return if (offline) AiCallResult.Failure(AiFailure.Network("offline")) else delegate.syncJob(jobId)
            }

            override suspend fun reanalyzeHighlights(
                jobId: String,
                operationId: String,
                request: AiReanalysisRequest,
            ): AiCallResult<AiJobStatus> {
                reanalysisCalls += 1
                return delegate.reanalyzeHighlights(jobId, operationId, request)
            }
        }
    }

    @Test
    fun offlineCachedCompleteResultOpensReadOnlyAndNewAnalysisStaysGated() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = newHarness()
            settle()
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            reachResultsOn(first)
            assertEquals(AiScreen.Results, first.vm.uiState.value.screen)
            // 进程重建且断网：同服务同账号重新进入首页并点「查看」。
            val net = OfflineRepository().apply { offline = true }
            val second = newHarness(
                savedState = first.savedState,
                existingRepository = first.baseRepository,
                uploadStore = first.uploadStore,
                guardStore = first.guardStore,
                assets = first.assets,
                wrapRepository = { delegate -> net.attach(delegate) },
            )
            settle()
            second.vm.onEvent(AiEvent.LeaveToHome)
            settle()
            assertFalse(second.vm.uiState.value.gate.canAnalyze)
            second.vm.onEvent(AiEvent.ResumeTask)
            settle()
            val opened = second.vm.uiState.value
            assertEquals(AiScreen.Results, opened.screen)
            assertEquals("回应观众", opened.job.result?.highlights?.single()?.title)
            assertTrue("同步失败后才标记离线缓存", opened.job.offline)
            // 只读：重新推荐与新建分析仍受能力门禁。
            second.vm.onEvent(AiEvent.OpenReanalysis)
            settle()
            assertFalse(second.vm.uiState.value.screen == AiScreen.Reanalysis)
            assertEquals(0, net.reanalysisCalls)
            second.vm.onEvent(AiEvent.LeaveToHome)
            second.vm.onEvent(AiEvent.VideoPicked("content://video/other", AiPickPurpose.Source))
            settle()
            assertTrue(second.vm.uiState.value.screen != AiScreen.Consent)
            // 退出登录后旧账号缓存不再可见。
            second.vm.onEvent(AiEvent.Logout)
            settle()
            assertNull(second.vm.uiState.value.job.result)
            second.vm.onEvent(AiEvent.ResumeTask)
            settle()
            assertEquals(AiScreen.Login, second.vm.uiState.value.screen)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun coldStartRestoresSourceDisplayNameWhenOriginalAssetIsUnavailable() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = newHarness()
            settle()
            first.assets.nextDisplayName = "12min.mp4"
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            reachResultsOn(first)
            assertEquals("12min.mp4", AiHomePresentation.taskTitle(first.vm.uiState.value))
            // 冷启动：SavedStateHandle 为空，且重启后原片访问权限不可用。
            first.assets.unavailable += "asset-1"
            val second = newHarness(
                savedState = SavedStateHandle(),
                existingRepository = first.baseRepository,
                uploadStore = first.uploadStore,
                guardStore = first.guardStore,
                assets = first.assets,
            )
            settle()
            val restored = second.vm.uiState.value
            // 冷启动后停留在创作首页任务卡，标题仍应为源文件名而不是通用「直播回放」。
            assertNull(restored.screen)
            assertEquals("asset-1", restored.source.asset?.id)
            assertEquals(VideoAssetAccess.Unavailable, restored.source.asset?.access)
            assertEquals("12min.mp4", restored.source.asset?.metadata?.displayName)
            assertEquals("12min.mp4", AiHomePresentation.taskTitle(restored))
            second.vm.onEvent(AiEvent.ResumeTask)
            settle()
            val opened = second.vm.uiState.value
            assertEquals(AiScreen.Results, opened.screen)
            assertEquals("12min.mp4", AiHomePresentation.taskTitle(opened))
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun restoredResultIsNotLabelledOfflineWhenTheConfirmingSyncSucceeds() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = newHarness()
            settle()
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            reachResultsOn(first)
            val net = OfflineRepository()
            val second = newHarness(
                savedState = first.savedState,
                existingRepository = first.baseRepository,
                uploadStore = first.uploadStore,
                guardStore = first.guardStore,
                assets = first.assets,
                wrapRepository = { delegate -> net.attach(delegate) },
            )
            settle()
            val restored = second.vm.uiState.value
            assertEquals(AiScreen.Results, restored.screen)
            assertTrue(net.syncCalls >= 1)
            assertFalse(restored.job.offline)
            assertFalse(AiHomePresentation.taskSummary(restored) == "离线缓存")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun warningCodesAreShownAsChineseTextWithoutInternalIdentifiers() {
        val text = AiWarningText.summary(
            listOf("asr_may_be_inaccurate", "channel_0_only", "no_candidates", "review_budget_too_small", "danmaku_outside:3", "x_new_code"),
        )!!
        assertFalse(text.contains("asr_may_be_inaccurate") || text.contains("x_new_code") || text.contains("_"))
        assertTrue(text.contains("3 条弹幕"))
        assertTrue(text.contains("另有 1 条服务提示"))
        assertNull(AiWarningText.summary(emptyList()))
    }

    @Test
    fun unreadableGuardRecordFailsClosedWithoutNewOperationOrPaidRequest() {
        val unreadable = object : InMemoryAiReanalysisGuardStore() {
            override suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard? =
                throw AiReanalysisGuardUnreadableException("corrupt")
        }
        exerciseCustom(
            guardStore = unreadable,
            wrapRepository = { delegate -> paidRepo.attach(delegate) },
        ) { h ->
            reachResults(h, withDanmaku = true)
            h.vm.onEvent(AiEvent.OpenReanalysis)
            settle()
            val ui = h.vm.uiState.value
            assertEquals(AiScreen.Reanalysis, ui.screen)
            assertTrue(ui.reanalysis.outcomeProtected)
            h.vm.onEvent(AiEvent.SubmitReanalysis)
            settle()
            assertEquals(0, paidRepo.calls.size)
        }
    }

    @Test
    fun activeToActiveAccountSwitchDiscardsLateRestoreResponseAndKeepsAccountsIsolated() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val first = newHarness()
            settle()
            first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(first.vm, "demo", "example")
            reachResultsOn(first)
            assertEquals(AiScreen.Results, first.vm.uiState.value.screen)
            val capturedA = first.baseRepository.jobSnapshot("job_demo")!!

            val gate = CompletableDeferred<AiJobSnapshot>()
            val entered = CompletableDeferred<Unit>()
            gatedSnapshotRepo.snapshotGate = gate
            gatedSnapshotRepo.snapshotEntered = entered
            val second = newHarness(
                savedState = first.savedState,
                existingRepository = first.baseRepository,
                uploadStore = first.uploadStore,
                guardStore = first.guardStore,
                assets = first.assets,
                wrapRepository = { delegate -> gatedSnapshotRepo.attach(delegate) },
            )
            repeat(20) {
                runCurrent()
                if (entered.isCompleted) return@repeat
            }
            assertTrue(entered.isCompleted)

            // Active(A) -> Active(B) 直接切换，旧账号迟到恢复响应不得污染新账号。
            first.baseRepository.login(AiTestFixtures.server, "other", "secret").requireSuccess()
            settle()
            assertEquals("other", second.vm.uiState.value.activeScope?.account)
            assertNull(second.vm.uiState.value.job.jobId)
            assertNull(second.vm.uiState.value.job.result)

            gate.complete(capturedA)
            settle()
            val afterLate = second.vm.uiState.value
            assertEquals("other", afterLate.activeScope?.account)
            assertNull(afterLate.job.jobId)
            assertNull(afterLate.job.result)
            assertNull(afterLate.job.uploadTaskId)

            // A -> B -> A：切回 A 后仍不显示 B 的数据，且不会自动展示 B 的缓存。
            first.baseRepository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
            settle()
            val backToA = second.vm.uiState.value
            assertEquals("demo", backToA.activeScope?.account)
            assertNull(backToA.job.jobId)
            assertNull(backToA.job.result)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // ---- AI-03 review & clip export ----

    @Test
    fun reviewPersistsEditedRangeAdoptionAndRejectsInvalidInput() = exercise { h ->
        h.assets.nextFingerprint = "demo-fingerprint"
        reachResults(h)
        val result = checkNotNull(h.vm.uiState.value.job.result)
        val highlight = result.highlights.first()
        assertEquals(0, h.reviewStore.saves.size)

        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        assertEquals(AiScreen.Review, h.vm.uiState.value.screen)
        assertEquals("11.000", h.vm.uiState.value.review.startInput)
        assertEquals("41.000", h.vm.uiState.value.review.endInput)

        h.vm.onEvent(AiEvent.ReviewStartChanged("12.5"))
        h.vm.onEvent(AiEvent.ReviewEndChanged("40.5"))
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        val review = checkNotNull(h.vm.uiState.value.review.reviews[highlight.id])
        assertEquals(AiReviewStatus.Adopted, review.status)
        assertEquals(AiTimeRange(12_500L, 40_500L), review.edited)
        assertEquals(AiTimeRange(11_000L, 41_000L), review.original)
        assertEquals(1, h.reviewStore.saves.size)
        assertEquals(review, h.reviewStore.saves.single().second.first { it.highlightId == highlight.id })

        // 非法区间（结束早于开始）不保存且保留当前页。
        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.ReviewStartChanged("60"))
        h.vm.onEvent(AiEvent.ReviewEndChanged("50"))
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        assertEquals(AiScreen.Review, h.vm.uiState.value.screen)
        assertNotNull(h.vm.uiState.value.review.inputError)
        assertEquals(1, h.reviewStore.saves.size)

        // 恢复原区间后再保存：不再标记已修改。
        h.vm.onEvent(AiEvent.ResetReviewRange)
        assertEquals("11.000", h.vm.uiState.value.review.startInput)
        assertEquals("41.000", h.vm.uiState.value.review.endInput)
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        assertNull(h.vm.uiState.value.review.reviews[highlight.id]?.edited)
        assertEquals(2, h.reviewStore.saves.size)
    }

    @Test
    fun restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt() = exerciseCustom { h ->
        val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
        val highlight = examples.resultV2.highlights.first()
        h.reviewStore.seed(
            scope,
            "job_demo",
            AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
            listOf(
                AiHighlightReview(
                    highlightId = highlight.id,
                    original = AiTimeRange(highlight.startMs, highlight.endMs),
                    edited = AiTimeRange(12_000L, 20_000L),
                    status = AiReviewStatus.Adopted,
                    sourceResultVersion = 1L,
                    updatedAtMs = 123L,
                ),
            ),
        )
        h.assets.nextFingerprint = "demo-fingerprint"
        reachResults(h)
        val review = checkNotNull(h.vm.uiState.value.review.reviews[highlight.id])
        assertEquals(AiReviewStatus.Adopted, review.status)
        assertEquals(AiTimeRange(12_000L, 20_000L), review.edited)
        assertEquals(2L, review.sourceResultVersion)

        h.vm.onEvent(AiEvent.Logout)
        settle()
        assertTrue(h.vm.uiState.value.review.reviews.isEmpty())
        assertTrue(h.vm.uiState.value.review.selectedIds.isEmpty())
        assertNull(h.vm.uiState.value.clipExport.queue)
    }

    @Test
    fun coldStartRestoresReviewedRangeAndDanmakuForClipExportWithoutRequestSnapshot() {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val first = newHarness()
                settle()
                first.assets.nextFingerprint = "demo-fingerprint"
                reachResults(first)
                val highlight = first.vm.uiState.value.job.result!!.highlights.first()
                first.vm.onEvent(AiEvent.OpenReview(highlight.id))
                settle()
                first.vm.onEvent(AiEvent.ReviewStartChanged("12.0"))
                first.vm.onEvent(AiEvent.ReviewEndChanged("30.0"))
                first.vm.onEvent(AiEvent.SaveReviewAdopt)
                settle()
                assertNotNull("保存审核记录应同时持久化提交弹幕快照", first.reviewStore.savedDanmaku.last())

                val second = newHarness(
                    savedState = first.savedState,
                    existingRepository = first.baseRepository,
                    uploadStore = first.uploadStore,
                    guardStore = first.guardStore,
                    reviewStore = first.reviewStore,
                    assets = first.assets,
                )
                settle()
                val restored = second.vm.uiState.value
                assertNull("任务记录未带 request 时仍需从审核记录恢复弹幕快照", restored.job.request)
                assertEquals(AiReviewStatus.Adopted, restored.review.reviews[highlight.id]?.status)
                assertEquals(AiTimeRange(12_000L, 30_000L), restored.review.reviews[highlight.id]?.edited)
                second.vm.onEvent(AiEvent.ResumeTask)
                settle()
                assertEquals(AiScreen.Results, second.vm.uiState.value.screen)
                second.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
                settle()
                assertEquals(setOf(highlight.id), second.vm.uiState.value.review.selectedIds)
                assertEquals("demo-fingerprint", second.vm.uiState.value.source.asset?.fingerprint)
                assertEquals("demo-fingerprint", second.vm.uiState.value.job.result?.sourceFingerprint)
                second.vm.onEvent(AiEvent.OpenBatchExport)
                settle()
                assertNull(second.vm.uiState.value.review.error)
                val clip = second.clipExports.prepared.single()
                assertEquals(AiTimeRange(12_000L, 30_000L), clip.range)
                assertEquals(-200L, clip.danmaku.offsetMs)
                assertEquals("好听", clip.danmaku.items.single().text)
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun reviewRejectsChangesWhenStoredRecordIsUnreadable() {
        val store = FakeReviewStore().apply { unreadable = true }
        exerciseCustom(reviewStore = store) { h ->
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(AiScreen.Review, h.vm.uiState.value.screen)
            assertNotNull(h.vm.uiState.value.review.error)
            assertTrue(store.saves.isEmpty())
        }
    }

    @Test
    fun batchConfirmBuildsIndependentClipWithEditedRangeOffsetAndStartsQueue() = exercise { h ->
        h.assets.nextFingerprint = "demo-fingerprint"
        reachResults(h)
        val result = h.vm.uiState.value.job.result!!
        val highlight = result.highlights.first()
        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.ReviewStartChanged("12.5"))
        h.vm.onEvent(AiEvent.ReviewEndChanged("30.0"))
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        settle()
        assertEquals(setOf(highlight.id), h.vm.uiState.value.review.selectedIds)

        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        assertEquals(AiScreen.Batch, h.vm.uiState.value.screen)
        assertTrue(h.vm.uiState.value.clipExport.confirming)
        val clip = h.clipExports.prepared.single()
        assertEquals("job_demo:${highlight.id}", clip.clipId)
        assertEquals(AiTimeRange(12_500L, 30_000L), clip.range)
        assertEquals(AiTimeRange(highlight.startMs, highlight.endMs), clip.original)
        assertTrue(clip.edited)
        assertEquals(AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L), clip.source)
        assertEquals("asset-1", clip.assetId)
        assertEquals(-200L, clip.danmaku.offsetMs)
        assertEquals(1, clip.danmaku.items.size)
        assertEquals(901_000, clip.style.durationMs)
        assertEquals(-200, clip.style.offsetMs)
        assertEquals(com.pockt48.lrc_to_cc_video.domain.model.VideoSize.PORTRAIT_MEDIUM, clip.style.size)
        assertEquals(30, clip.frameRateFps)
        assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ExportMode.Composition, clip.mode)
        assertEquals("直播回放", clip.sourceName)

        h.vm.onEvent(AiEvent.ConfirmBatchExport)
        settle()
        val start = h.clipExports.starts.single()
        assertEquals("job_demo", start.jobId)
        assertEquals(false, start.acceptWarning)
        assertEquals(listOf(clip), start.clips)
        assertFalse(h.vm.uiState.value.clipExport.confirming)

        val succeeded = AiClipExportQueue(
            jobId = "job_demo",
            warningAccepted = false,
            items = listOf(
                AiClipExportItem(
                    clip = clip,
                    status = AiClipExportStatus.Succeeded,
                    progress = 100,
                    outputUri = "content://media/external/video/media/7",
                    filename = "直播回放_回应观众_00h00m12s-00h00m30s.mp4",
                    retryable = false,
                    updatedAtMs = 5L,
                ),
            ),
            updatedAtMs = 5L,
        )
        h.clipExports.emit(succeeded)
        settle()
        assertEquals(succeeded, h.vm.uiState.value.clipExport.queue)
        h.vm.onEvent(AiEvent.CancelBatchExport)
        settle()
        assertEquals(1, h.clipExports.cancelCalls)
        h.vm.onEvent(AiEvent.RetryClip(clip.clipId))
        settle()
        assertEquals(listOf<String?>(clip.clipId), h.clipExports.retries)
    }

    @Test
    fun batchWarningRequiresExplicitConfirmationBeforeStart() {
        val exports = FakeClipExports().apply {
            preparationOverride = { clips ->
                AiClipExportPreparation(
                    clips = clips.map { clip ->
                        AiClipPrepared(
                            clip = clip,
                            allowed = true,
                            requiresWarning = true,
                            message = "需要确认导出警告",
                            durationMs = clip.range.durationMs,
                            outputWidth = clip.style.size.width,
                            outputHeight = clip.style.size.height,
                            frameRateFps = clip.frameRateFps,
                            audio = com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original,
                            mode = clip.mode,
                        )
                    },
                    requiresWarning = true,
                    warningMessage = "当前输出规格尚未通过设备验证",
                )
            }
        }
        exerciseCustom(clipExports = exports) { h ->
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
            h.vm.onEvent(AiEvent.OpenBatchExport)
            settle()
            assertTrue(h.vm.uiState.value.clipExport.warningRequired)
            assertFalse(h.vm.uiState.value.clipExport.warningAccepted)

            h.vm.onEvent(AiEvent.ConfirmBatchExport)
            settle()
            assertTrue("未确认警告不得启动导出", exports.starts.isEmpty())

            h.vm.onEvent(AiEvent.ToggleBatchWarning)
            h.vm.onEvent(AiEvent.ConfirmBatchExport)
            settle()
            assertEquals(true, exports.starts.single().acceptWarning)
        }
    }

    @Test
    fun debugRetryUsesInputAssetMetadataAndAllowsBatchExport() = exercise { h ->
        reachPartial(h)
        val asset = checkNotNull(h.vm.uiState.value.source.asset)
        val durationMs = asset.metadata.durationUs / 1_000L
        val v1 = checkNotNull(h.vm.uiState.value.job.result)
        assertEquals(asset.id, v1.sourceId)
        assertEquals(asset.fingerprint, v1.sourceFingerprint)
        assertEquals(durationMs, v1.durationMs)

        h.vm.onEvent(AiEvent.RetryHighlights)
        settle()
        val result = checkNotNull(h.vm.uiState.value.job.result)
        assertEquals(2L, result.resultVersion)
        assertEquals(asset.id, result.sourceId)
        assertEquals(asset.fingerprint, result.sourceFingerprint)
        assertEquals(durationMs, result.durationMs)
        val highlight = result.highlights.first()
        assertTrue(highlight.startMs >= 0L)
        assertTrue(highlight.endMs > highlight.startMs)
        assertTrue(highlight.endMs <= result.durationMs)

        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        assertEquals(AiScreen.Batch, h.vm.uiState.value.screen)
        val clip = h.clipExports.prepared.single()
        assertEquals(asset.id, clip.assetId)
        assertEquals(asset.fingerprint, clip.source.sourceFingerprint)
        assertEquals(durationMs.toInt(), clip.style.durationMs)
    }

    @Test
    fun batchExportRejectsFingerprintMismatchAndMissingSource() = exercise { h ->
        reachResults(h)
        val result = checkNotNull(h.vm.uiState.value.job.result)
        val highlight = result.highlights.first()
        val asset = checkNotNull(h.vm.uiState.value.source.asset)
        // 分析完成后原片被替换（指纹变化），真实来源不匹配仍必须拦截导出。
        h.assets.changeFingerprint(asset.id, "changed-fingerprint")
        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertTrue(h.clipExports.prepared.isEmpty())
        assertNull(h.vm.uiState.value.review.error)
        assertEquals(
            "原片指纹与高光来源不一致，不能继续使用旧高光区间导出",
            h.vm.uiState.value.clipExport.error,
        )
        assertTrue(h.vm.uiState.value.clipExport.relinkRequired)
    }

    @Test
    fun batchExportFailureKeepsSelectionClearsStaleHintsAndRecoversAfterRelink() = exercise { h ->
        reachResults(h)
        val result = checkNotNull(h.vm.uiState.value.job.result)
        val highlight = result.highlights.first()
        val asset = checkNotNull(h.vm.uiState.value.source.asset)
        val originalFingerprint = asset.fingerprint
        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.ReviewStartChanged("12.0"))
        h.vm.onEvent(AiEvent.ReviewEndChanged("30.0"))
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        assertEquals("已保留片段并保存时间调整", h.vm.uiState.value.review.message)
        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        settle()
        assertNull(h.vm.uiState.value.review.message)
        h.assets.changeFingerprint(asset.id, "changed-fingerprint")

        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        val failed = h.vm.uiState.value
        assertEquals(AiScreen.Results, failed.screen)
        assertEquals(
            "原片指纹与高光来源不一致，不能继续使用旧高光区间导出",
            failed.clipExport.error,
        )
        assertTrue(failed.clipExport.relinkRequired)
        assertFalse(failed.clipExport.preparing)
        assertNull(failed.review.error)
        assertNull(failed.review.message)
        assertEquals(setOf(highlight.id), failed.review.selectedIds)
        assertEquals(AiTimeRange(12_000L, 30_000L), failed.review.reviews[highlight.id]?.edited)
        assertTrue(h.clipExports.prepared.isEmpty())

        // 重试开始时立即清理旧错误，并阻止重复提交。
        h.vm.onEvent(AiEvent.OpenBatchExport)
        h.vm.onEvent(AiEvent.OpenBatchExport)
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertTrue(h.vm.uiState.value.clipExport.preparing)
        assertNull(h.vm.uiState.value.clipExport.error)
        assertFalse(h.vm.uiState.value.clipExport.relinkRequired)
        settle()
        assertEquals(
            "原片指纹与高光来源不一致，不能继续使用旧高光区间导出",
            h.vm.uiState.value.clipExport.error,
        )
        assertTrue(h.clipExports.prepared.isEmpty())

        // 重新关联到原指纹后清除过期错误，保留勾选与剪辑参数。
        h.assets.nextFingerprint = originalFingerprint
        h.vm.onEvent(AiEvent.VideoPicked("content://video/relinked", AiPickPurpose.Relink))
        settle()
        val relinked = h.vm.uiState.value
        assertEquals(AiScreen.Results, relinked.screen)
        assertNull(relinked.clipExport.error)
        assertFalse(relinked.clipExport.relinkRequired)
        assertNull(relinked.preview.relinkError)
        assertEquals(originalFingerprint, relinked.source.asset?.fingerprint)
        assertEquals(setOf(highlight.id), relinked.review.selectedIds)
        assertEquals(AiTimeRange(12_000L, 30_000L), relinked.review.reviews[highlight.id]?.edited)

        h.vm.onEvent(AiEvent.OpenBatchExport)
        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        assertEquals(AiScreen.Batch, h.vm.uiState.value.screen)
        assertEquals(1, h.clipExports.prepared.size)
        assertEquals(AiTimeRange(12_000L, 30_000L), h.clipExports.prepared.single().range)
    }

    @Test
    fun batchExportMissingSourceRequiresRelinkAndSelectionChangeClearsError() = exercise { h ->
        reachResults(h)
        val result = checkNotNull(h.vm.uiState.value.job.result)
        val highlight = result.highlights.first()
        val asset = checkNotNull(h.vm.uiState.value.source.asset)
        h.vm.onEvent(AiEvent.OpenReview(highlight.id))
        settle()
        h.vm.onEvent(AiEvent.SaveReviewAdopt)
        settle()
        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        settle()
        h.assets.unavailable += asset.id

        h.vm.onEvent(AiEvent.OpenBatchExport)
        settle()
        assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
        assertEquals("原片不可用，请重新关联原片后再导出", h.vm.uiState.value.clipExport.error)
        assertTrue(h.vm.uiState.value.clipExport.relinkRequired)
        assertTrue(h.clipExports.prepared.isEmpty())

        h.vm.onEvent(AiEvent.ToggleClipSelection(highlight.id))
        settle()
        assertNull(h.vm.uiState.value.clipExport.error)
        assertFalse(h.vm.uiState.value.clipExport.relinkRequired)
        assertTrue(h.vm.uiState.value.review.selectedIds.isEmpty())
        assertEquals(setOf(highlight.id), h.vm.uiState.value.review.reviews.keys)
    }

    // M3：旧独立 AI 任务带已审核片段；甲恢复、退出、乙登录、甲重新登录。
    @Test
    fun legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation() {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val sharedBindings = InMemoryAiProjectBindingStore()
                val sharedReviewStore = FakeReviewStore()
                val sharedClipExports = FakeClipExports()
                val sharedUploadStore = FakeAiUploadStore()
                val sharedGuards = InMemoryAiReanalysisGuardStore()
                val uploadCalls = mutableListOf<Boolean>()
                val first = newHarness(
                    savedState = SavedStateHandle(),
                    uploadStore = sharedUploadStore,
                    guardStore = sharedGuards,
                    reviewStore = sharedReviewStore,
                    clipExports = sharedClipExports,
                    projectBindings = sharedBindings,
                    wrapUploads = { RecordingUploads(it, uploadCalls) },
                )
                settle()
                first.assets.nextFingerprint = "demo-fingerprint"
                first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
                settle()
                login(first.vm, "demo", "example")
                reachResultsOn(first)
                val highlight = first.vm.uiState.value.job.result!!.highlights.first()
                first.vm.onEvent(AiEvent.OpenReview(highlight.id))
                settle()
                first.vm.onEvent(AiEvent.ReviewStartChanged("12.0"))
                first.vm.onEvent(AiEvent.ReviewEndChanged("30.0"))
                first.vm.onEvent(AiEvent.SaveReviewAdopt)
                settle()
                assertEquals(1, uploadCalls.size)
                assertEquals(setOf("job_demo"), first.uploadStore.createdJobs)
                val importsAfterAnalysis = first.assets.importCalls

                // 模拟进程重启且无 SavedState：仅凭账号私有任务/审核记录恢复。
                val restoredForA = newHarness(
                    savedState = SavedStateHandle(),
                    existingRepository = first.baseRepository,
                    uploadStore = sharedUploadStore,
                    guardStore = sharedGuards,
                    reviewStore = sharedReviewStore,
                    clipExports = sharedClipExports,
                    assets = first.assets,
                    projectBindings = sharedBindings,
                )
                settle()
                val restoredState = restoredForA.vm.uiState.value
                assertEquals("job_demo", restoredState.job.jobId)
                assertEquals("回应观众", restoredState.job.result?.highlights?.single()?.title)
                assertEquals(AiTimeRange(12_000L, 30_000L), restoredState.review.reviews[highlight.id]?.edited)

                // 退出后乙登录：看不到甲的云结果与调整。
                restoredForA.vm.onEvent(AiEvent.Logout)
                settle()
                assertNull(restoredForA.vm.uiState.value.job.result)
                assertTrue(restoredForA.vm.uiState.value.review.reviews.isEmpty())
                restoredForA.vm.onEvent(AiEvent.OpenLogin)
                restoredForA.vm.onEvent(AiEvent.UsernameChanged("other"))
                restoredForA.vm.onEvent(AiEvent.PasswordChanged("secret"))
                restoredForA.vm.onEvent(AiEvent.StartLogin)
                settle()
                assertEquals("other", restoredForA.vm.uiState.value.activeScope?.account)
                assertNull(restoredForA.vm.uiState.value.job.result)
                assertTrue(restoredForA.vm.uiState.value.review.reviews.isEmpty())

                // 甲重新登录：找回调整，且不新增上传或创建任务。
                restoredForA.vm.onEvent(AiEvent.Logout)
                settle()
                restoredForA.vm.onEvent(AiEvent.OpenLogin)
                restoredForA.vm.onEvent(AiEvent.UsernameChanged("demo"))
                restoredForA.vm.onEvent(AiEvent.PasswordChanged("example"))
                restoredForA.vm.onEvent(AiEvent.StartLogin)
                settle()
                val backAsA = restoredForA.vm.uiState.value
                assertEquals("demo", backAsA.activeScope?.account)
                assertEquals("job_demo", backAsA.job.jobId)
                assertEquals(AiTimeRange(12_000L, 30_000L), backAsA.review.reviews[highlight.id]?.edited)
                assertEquals(1, uploadCalls.size)
                assertEquals(setOf("job_demo"), first.uploadStore.createdJobs)
                assertEquals(importsAfterAnalysis, first.assets.importCalls)
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount() {
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val sharedBindings = InMemoryAiProjectBindingStore()
                val sharedUploadStore = FakeAiUploadStore()
                val sharedGuards = InMemoryAiReanalysisGuardStore()
                val sharedReviewStore = FakeReviewStore()
                val sharedClipExports = FakeClipExports()
                val uploadCalls = mutableListOf<Boolean>()
                val first = newHarness(
                    savedState = SavedStateHandle(),
                    uploadStore = sharedUploadStore,
                    guardStore = sharedGuards,
                    reviewStore = sharedReviewStore,
                    clipExports = sharedClipExports,
                    projectBindings = sharedBindings,
                    wrapUploads = { RecordingUploads(it, uploadCalls) },
                )
                settle()
                first.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
                settle()
                login(first.vm, "demo", "example")
                val asset = first.assets.addReusable("asset-9", "source-9")
                first.vm.analyzeVideo(asset, projectId = "project-bound")
                settle()
                assertEquals("project-bound", first.vm.uiState.value.projectId)
                reachResultsOn(first)
                val scope = first.vm.uiState.value.activeScope!!
                val binding = sharedBindings.loadByTask(scope, "task-1")
                assertEquals("project-bound", binding?.projectId)
                assertEquals("job_demo", binding?.jobId)
                assertEquals(2L, binding?.resultVersion)
                assertEquals(1, uploadCalls.size)

                val second = newHarness(
                    savedState = SavedStateHandle(),
                    existingRepository = first.baseRepository,
                    uploadStore = sharedUploadStore,
                    guardStore = sharedGuards,
                    reviewStore = sharedReviewStore,
                    clipExports = sharedClipExports,
                    assets = first.assets,
                    projectBindings = sharedBindings,
                )
                settle()
                assertEquals("project-bound", second.vm.uiState.value.projectId)
                assertEquals("job_demo", second.vm.uiState.value.job.jobId)
                assertEquals(1, uploadCalls.size)
                assertEquals(setOf("job_demo"), sharedUploadStore.createdJobs)

                second.vm.onEvent(AiEvent.Logout)
                settle()
                second.vm.onEvent(AiEvent.OpenLogin)
                second.vm.onEvent(AiEvent.UsernameChanged("other"))
                second.vm.onEvent(AiEvent.PasswordChanged("secret"))
                second.vm.onEvent(AiEvent.StartLogin)
                settle()
                assertNull("其他账号不得继承 A 的项目绑定", second.vm.uiState.value.projectId)
                assertNull(second.vm.uiState.value.job.result)
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun panelPrepareBindsProjectSnapshotAndRequiresExplicitConsentBeforeUpload() = exercise { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        val asset = h.assets.addReusable("asset-panel", "source-panel")
        val projectSnapshot = AiDanmakuSnapshot(
            label = "本项目弹幕（2 条）",
            danmaku = AiDanmaku.Inline(
                offsetMs = 500L,
                items = listOf(
                    AiDanmakuItem("c0", 1_000L, "甲", "你好"),
                    AiDanmakuItem("c1", 2_000L, "乙", "来了"),
                ),
            ),
        )

        h.vm.prepareProjectAnalysis(asset, projectId = "project-panel", danmakuSnapshot = projectSnapshot)
        runCurrent()
        val prepared = h.vm.uiState.value
        assertEquals(AiScreen.Consent, prepared.screen)
        assertEquals("project-panel", prepared.projectId)
        assertEquals(projectSnapshot, prepared.danmakuSnapshot)
        assertFalse("准备授权阶段不得自动勾选同意", prepared.consent.agreed)
        assertTrue("打开授权前不得上传或创建任务", h.uploads.states.value.isEmpty())

        // 未确认同意时不提交且不创建任务。
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
        assertNotNull(h.vm.uiState.value.consent.error)
        assertTrue(h.uploads.states.value.isEmpty())

        h.vm.onEvent(AiEvent.ToggleDanmakuUpload)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        assertTrue(h.vm.uiState.value.consent.uploadDanmaku)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        val submitted = h.vm.uiState.value
        assertEquals(AiScreen.Partial, submitted.screen)
        assertEquals("project-panel", submitted.projectId)
        val inline = submitted.job.request!!.danmaku as AiDanmaku.Inline
        assertEquals("必须提交本项目弹幕而不是全局示例快照", 500L, inline.offsetMs)
        assertEquals(listOf("c0", "c1"), inline.items.map { it.id })
        assertEquals(1, h.uploads.states.value.size)

        // 退出登录后项目快照与项目绑定一并清理，避免残留到其他项目/账号。
        h.vm.onEvent(AiEvent.Logout)
        settle()
        val loggedOut = h.vm.uiState.value
        assertNull(loggedOut.projectId)
        assertEquals(h.runtime.danmakuSnapshot, loggedOut.danmakuSnapshot)
    }

    @Test
    fun linkDownloadBindsProjectDanmakuSnapshotAndSubmitsProjectSnapshot() = exerciseCustom(
        replay = FakeReplayDownloads().apply {
            downloadable = true
            taskIdValue = "replay-task-1"
            reusableAssetIdValue = "reused-1"
        },
    ) { h ->
        login(h.vm, "demo", "example")
        h.assets.addReusable("reused-1", "replay:$liveId")
        val projectSnapshot = AiDanmakuSnapshot(
            label = "本项目弹幕（1 条）",
            danmaku = AiDanmaku.Inline(
                offsetMs = 600L,
                items = listOf(AiDanmakuItem("c0", 2_000L, "小满", "项目弹幕")),
            ),
        )
        h.vm.onEvent(
            AiEvent.LinkSubmitted(
                raw = "https://h5.48.cn/2019appshare/memberLiveShare/?id=$liveId",
                projectId = "project-link",
                danmakuSnapshot = projectSnapshot,
            ),
        )
        settle()
        val ready = h.vm.uiState.value
        assertEquals(AiScreen.Source, ready.screen)
        assertEquals("project-link", ready.projectId)
        assertEquals("reused-1", ready.source.asset?.id)
        assertEquals(projectSnapshot, ready.danmakuSnapshot)
        assertTrue("下载/复用回放不得自动上传", h.uploads.states.value.isEmpty())

        h.vm.onEvent(AiEvent.SourceConfirmed)
        assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
        h.vm.onEvent(AiEvent.ToggleDanmakuUpload)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        settle()
        val submitted = h.vm.uiState.value
        val inline = submitted.job.request!!.danmaku as AiDanmaku.Inline
        assertEquals(600L, inline.offsetMs)
        assertEquals(listOf("c0"), inline.items.map { it.id })
        assertEquals("project-link", submitted.projectId)
        assertEquals(1, h.uploads.states.value.size)
    }

    @Test
    fun activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask() = exerciseCustom(fakeCloudDelayMs = 1_000L) { h ->
        h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
        settle()
        login(h.vm, "demo", "example")
        h.vm.onEvent(AiEvent.SourceConfirmed)
        h.vm.onEvent(AiEvent.ToggleAgreement)
        h.vm.onEvent(AiEvent.ConfirmAnalysis)
        runCurrent()
        advanceTimeBy(50L)
        runCurrent()
        val running = h.vm.uiState.value
        assertNotNull("面板发起分析后应进入后台运行任务", running.job.jobId)
        assertNotNull(running.job.fakeSimulation)
        val uploadsBefore = h.uploads.states.value.size

        val assetB = h.assets.addReusable("asset-b", "replay:b")
        h.vm.prepareProjectAnalysis(assetB, projectId = "project-b")
        runCurrent()
        val afterPrepare = h.vm.uiState.value
        assertEquals("启动新项目分析不得覆盖在途任务所在项目", running.projectId, afterPrepare.projectId)
        assertEquals("不得丢失在途任务跟踪", running.job.jobId, afterPrepare.job.jobId)
        assertEquals(uploadsBefore, h.uploads.states.value.size)

        h.vm.onEvent(AiEvent.LinkSubmitted("https://h5.48.cn/?id=1", projectId = "project-b"))
        runCurrent()
        val afterLink = h.vm.uiState.value
        assertEquals(running.projectId, afterLink.projectId)
        assertEquals(running.job.jobId, afterLink.job.jobId)
        assertTrue("在途任务未结束时不得另起回放下载", h.replay.submitted.isEmpty())
        // 结束测试前完成模拟任务，避免遗留主线程协程。
        settle()
    }

    @Test
    fun leavingRunningScreenResumesSameFakeStageAndFinishesInEditor() =
        exerciseCustom(fakeCloudDelayMs = 1_000L) { h ->
            h.vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
            settle()
            login(h.vm, "demo", "example")
            h.vm.onForeground(true)
            h.vm.onEvent(AiEvent.SourceConfirmed)
            h.vm.onEvent(AiEvent.ToggleAgreement)
            h.vm.onEvent(AiEvent.ConfirmAnalysis)
            advanceTimeBy(1_050L)
            runCurrent()
            val running = h.vm.uiState.value
            assertEquals(AiScreen.Running, running.screen)
            assertEquals(1, running.job.fakeSimulation?.currentIndex)
            h.vm.onEvent(AiEvent.LeaveToHome)
            assertNull(h.vm.uiState.value.screen)
            assertEquals(1, h.vm.uiState.value.job.fakeSimulation?.currentIndex)
            advanceTimeBy(3_100L)
            runCurrent()
            val done = h.vm.uiState.value
            assertNull(done.screen)
            assertEquals(running.job.jobId, done.job.jobId)
            assertNull(done.job.fakeSimulation)
            assertEquals(AiJobState.PartialFailed, done.job.status?.status)
            assertEquals(1, h.uploads.states.value.size)
            h.vm.onForeground(false)
        }

    @Test
    fun failedCancelAfterBackSurvivesPollingAndAllowsAnotherCancellation() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            h.vm.onForeground(true)
            val pending = snapshotFor("job_cloud", AiJobState.Queued)
            cloud.response = {
                AiCallResult.Success(
                    cloudLookup(
                        liveId, status = AiLiveLookupStatus.Pending, jobStatus = AiJobState.Queued,
                        revision = 1L, resultVersion = 0L, result = null, snapshot = pending,
                    ),
                )
            }
            val release = CompletableDeferred<Unit>()
            var attempts = 0
            val cancelled = pending.copy(status = pending.status.copy(status = AiJobState.Cancelled, revision = 2L))
            cloud.syncResponse = { AiCallResult.Success(if (attempts < 2) pending else cancelled) }
            cloud.cancelResponse = { id ->
                assertEquals("job_cloud", id)
                attempts++
                release.await()
                if (attempts == 1) AiCallResult.Failure(AiFailure.Network("取消请求超时"))
                else AiCallResult.Success(cancelled.status)
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-pending"))
            runCurrent()
            h.vm.onEvent(AiEvent.RequestCancelJob)
            h.vm.onEvent(AiEvent.ConfirmCancelJob)
            runCurrent()
            assertTrue(h.vm.uiState.value.job.cancelling)
            h.vm.onEvent(AiEvent.Back)
            release.complete(Unit)
            runCurrent()
            assertFalse(h.vm.uiState.value.job.cancelling)
            advanceTimeBy(3_100L)
            runCurrent()
            assertEquals(1, cloud.syncCalls)
            assertNull(h.vm.uiState.value.screen)
            assertEquals("取消请求超时", h.vm.uiState.value.job.taskFeedback)
            h.vm.onEvent(AiEvent.RequestCancelJob)
            h.vm.onEvent(AiEvent.ConfirmCancelJob)
            runCurrent()
            assertEquals(2, attempts)
            assertEquals(AiJobState.Cancelled, h.vm.uiState.value.job.statusState)
            assertFalse(h.vm.uiState.value.job.cancelling)
            assertNull(h.vm.uiState.value.job.taskFeedback)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            h.vm.onForeground(false)
        }
    }

    @Test
    fun backFromRunningScreenPollsExistingJobOnlyInForegroundAndStopsAtCompletion() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            h.vm.onForeground(true)
            val pending = snapshotFor("job_cloud", AiJobState.Queued)
            cloud.response = {
                AiCallResult.Success(
                    cloudLookup(
                        liveId, status = AiLiveLookupStatus.Pending, jobStatus = AiJobState.Queued,
                        revision = 1L, resultVersion = 0L, result = null, snapshot = pending,
                    ),
                )
            }
            cloud.syncResponse = { jobId ->
                assertEquals("job_cloud", jobId)
                AiCallResult.Success(if (cloud.syncCalls == 1) pending else requireNotNull(cloudLookup(liveId).snapshot))
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-pending"))
            runCurrent()
            assertEquals(AiScreen.Running, h.vm.uiState.value.screen)
            h.vm.onEvent(AiEvent.Back)
            advanceTimeBy(3_100L)
            runCurrent()
            assertNull(h.vm.uiState.value.screen)
            assertEquals(1, cloud.syncCalls)
            h.vm.onForeground(false)
            advanceTimeBy(6_100L)
            assertEquals(1, cloud.syncCalls)
            h.vm.onForeground(true)
            settle()
            val done = h.vm.uiState.value
            assertNull(done.screen)
            assertEquals(AiJobState.Completed, done.job.status?.status)
            assertEquals("job_cloud", done.job.result?.jobId)
            assertEquals(2, cloud.syncCalls)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertTrue(h.uploads.states.value.isEmpty())
            h.vm.onForeground(false)
        }
    }

    @Test
    fun processRecreationRestoresRunningJobAndResumesSyncAndPolling() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val saved = SavedStateHandle()
            val first = newHarness(savedState = saved)
            settle()
            login(first.vm, "demo", "example")
            val scope = first.vm.uiState.value.activeScope!!
            val runningStatus = AiJobStatus(
                schemaVersion = 1,
                jobId = "job_demo",
                status = AiJobState.Highlighting,
                revision = 3L,
                resultVersion = 0L,
                progress = 30,
                modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Running),
                warnings = emptyList(),
                error = null,
            )
            val runningSnapshot = AiJobSnapshot(
                jobId = "job_demo",
                status = runningStatus,
                source = null,
                result = null,
                resultVersion = 0L,
                resultSyncPending = false,
                updatedAtMs = 1L,
            )
            saved["ai_server"] = scope.server.baseUrl
            saved["ai_account"] = scope.account
            saved["ai_job_id"] = "job_demo"
            saved["ai_task_id"] = "task-1"
            saved["ai_project_id"] = "project-restored"
            saved["ai_asset_id"] = "asset-1"
            var syncCalls = 0
            val second = newHarness(
                savedState = saved,
                existingRepository = first.baseRepository,
                assets = first.assets,
                wrapRepository = { delegate ->
                    object : AiRepository by delegate {
                        override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? = runningSnapshot
                        override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                            syncCalls++
                            return AiCallResult.Success(runningSnapshot)
                        }
                    }
                },
            )
            second.vm.onForeground(true)
            runCurrent()
            val restored = second.vm.uiState.value
            assertEquals("project-restored", restored.projectId)
            assertEquals("job_demo", restored.job.jobId)
            assertEquals(AiJobState.Highlighting, restored.job.status?.status)
            assertTrue("恢复运行中任务后应立即补一次同步", syncCalls >= 1)
            val callsAfterRestore = syncCalls
            advanceTimeBy(3_100L)
            runCurrent()
            assertTrue("恢复运行中任务后应继续轮询", syncCalls > callsAfterRestore)
            second.vm.onForeground(false)
            runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clearedSavedJobDoesNotFallbackRestoreOldAccountTaskAfterRecreation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val saved = SavedStateHandle()
            val first = newHarness(savedState = saved)
            settle()
            login(first.vm, "demo", "example")
            val scope = first.vm.uiState.value.activeScope!!
            saved["ai_server"] = scope.server.baseUrl
            saved["ai_account"] = scope.account
            saved["ai_project_id"] = "old-project"
            val asset = first.assets.addReusable("asset-new", "replay:new")
            first.vm.prepareProjectAnalysis(asset, projectId = "new-project")
            runCurrent()
            assertEquals("new-project", first.vm.uiState.value.projectId)
            assertNull(first.vm.uiState.value.job.jobId)

            val second = newHarness(
                savedState = saved,
                existingRepository = first.baseRepository,
                assets = first.assets,
            )
            settle()
            val restored = second.vm.uiState.value
            assertNull("新素材授权准备态重启后不得恢复旧任务", restored.job.jobId)
            assertNull("不得恢复旧项目绑定", restored.projectId)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun openingTaskFromCenterForKnownJobReusesLocalSnapshotWithoutNewAnalysisRequest() = exerciseCustom { h ->
        reachResults(h)
        val before = h.vm.uiState.value
        val jobId = requireNotNull(before.job.jobId)
        val taskId = before.job.uploadTaskId
        val scope = requireNotNull(before.activeScope)
        val createdBefore = h.uploadStore.createdJobs.toSet()
        val keysBefore = h.uploadStore.createKeysByTask.mapValues { it.value.toList() }
        val resumedBefore = h.uploadStore.createKeysByTask.values.sumOf { it.size }

        h.vm.onEvent(
            AiEvent.OpenTaskFromCenter(
                scope = scope,
                taskId = taskId,
                jobId = jobId,
                projectId = before.projectId,
            ),
        )
        settle()
        val after = h.vm.uiState.value
        // 只读打开已知 jobId：结果可见，不新建分析任务，也不新增创建幂等键。
        assertEquals(AiScreen.Results, after.screen)
        assertEquals(jobId, after.job.jobId)
        assertEquals(taskId, after.job.uploadTaskId)
        assertEquals(createdBefore, h.uploadStore.createdJobs.toSet())
        assertEquals(keysBefore, h.uploadStore.createKeysByTask.mapValues { it.value.toList() })
        assertEquals(resumedBefore, h.uploadStore.createKeysByTask.values.sumOf { it.size })
    }

    @Test
    fun openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState() = exerciseCustom { h ->
        reachResults(h)
        val before = h.vm.uiState.value
        val otherScope = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope.of(
            requireNotNull(before.activeScope).server,
            "other",
        )
        h.vm.onEvent(
            AiEvent.OpenTaskFromCenter(
                scope = otherScope,
                jobId = before.job.jobId,
                projectId = "other-project",
            ),
        )
        settle()
        val after = h.vm.uiState.value
        assertEquals(AiScreen.Results, after.screen)
        assertEquals(before.job.jobId, after.job.jobId)
        assertEquals(before.projectId, after.projectId)
    }

    @Test
    fun openingTaskDropsLateResponseFromPreviousTaskAndSupportsRapidTaskSwitch() = exerciseCustom(
        wrapRepository = { delegate -> gatedSnapshots.attach(delegate) },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val snapshotA1 = snapshotFor("job-A", AiJobState.Completed, progress = 11, revision = 1L)
        val snapshotB = snapshotFor("job-B", AiJobState.Completed, progress = 22, revision = 2L)
        val snapshotA2 = snapshotFor("job-A", AiJobState.Completed, progress = 33, revision = 3L)
        val gateA1 = CompletableDeferred<AiJobSnapshot>()
        val gateB = CompletableDeferred<AiJobSnapshot>()
        val gateA2 = CompletableDeferred<AiJobSnapshot>()
        gatedSnapshots.gate("job-A", gateA1)
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, jobId = "job-A"))
        runCurrent()
        assertTrue(gatedSnapshots.awaitEntered("job-A"))

        // A 请求尚未返回时打开 B：B 先返回，A 随后迟到，最终必须保留 B。
        gatedSnapshots.gate("job-B", gateB)
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, jobId = "job-B"))
        runCurrent()
        assertTrue(gatedSnapshots.awaitEntered("job-B"))
        gateB.complete(snapshotB)
        settle()
        assertEquals("job-B", h.vm.uiState.value.job.jobId)
        assertEquals(22, h.vm.uiState.value.job.status?.progress)

        gateA1.complete(snapshotA1)
        settle()
        assertEquals("job-B", h.vm.uiState.value.job.jobId)
        assertEquals(22, h.vm.uiState.value.job.status?.progress)

        // A -> B -> A 快速切换：旧 A1/B 响应均不得覆盖最新 A2。
        gatedSnapshots.clearGate("job-B")
        gatedSnapshots.gate("job-A", gateA2)
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, jobId = "job-A"))
        runCurrent()
        assertTrue(gatedSnapshots.awaitEntered("job-A"))
        gateA2.complete(snapshotA2)
        settle()
        assertEquals("job-A", h.vm.uiState.value.job.jobId)
        assertEquals(33, h.vm.uiState.value.job.status?.progress)
    }

    @Test
    fun leavingTaskPageBeforeResponseDropsLateReadAndClearsConfirmation() = exerciseCustom(
        wrapRepository = { delegate -> gatedSnapshots.attach(delegate) },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val gate = CompletableDeferred<AiJobSnapshot>()
        gatedSnapshots.gate("job-A", gate)
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, jobId = "job-A"))
        runCurrent()
        assertTrue(gatedSnapshots.awaitEntered("job-A"))
        h.vm.onEvent(AiEvent.LeaveToHome)
        settle()
        gate.complete(snapshotFor("job-A", AiJobState.Completed, progress = 44))
        settle()
        // 退出页面后旧读取不得再覆盖当前界面或重新设定任务/页面。
        assertNull(h.vm.uiState.value.screen)
        assertNull(h.vm.uiState.value.job.jobId)
    }

    @Test
    fun switchingFromTaskAToCancelledTaskBNeverResubmitsTaskARequestOrInheritsContext() = exerciseCustom(
        wrapUploads = { delegate ->
            RecordingRecoveryUploads(delegate, rejectSubmit = true).also { recordingUploads = it }
        },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val assetA = h.assets.addReusable("asset-A", "replay:a")
        val requestA = AiAudioUploadRequest(assetA.id, options = com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions("zh", highlights = true))
        val requestB = AiAudioUploadRequest("asset-B", options = com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions("zh", highlights = false))
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-A",
                owner = scope,
                request = requestA,
                phase = FakeAiUploadStore.Phase.Interrupted,
                state = AiUploadTaskState.Interrupted("task-A", AiAudioUploadStage.Uploading, recoverable = true),
            ),
        )
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-B",
                owner = scope,
                request = requestB,
                phase = FakeAiUploadStore.Phase.Cancelled,
                state = AiUploadTaskState.Cancelled("task-B"),
            ),
        )
        h.projectBindings.save(
            scope,
            AiProjectBinding(
                operationId = "op-A",
                projectId = "project-A",
                assetId = "asset-A",
                fingerprint = assetA.fingerprint,
                taskId = "task-A",
                updatedAtMs = 1L,
            ),
        )
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-A"))
        settle()
        assertEquals("project-A", h.vm.uiState.value.projectId)
        assertEquals("asset-A", h.vm.uiState.value.source.asset?.id)
        assertEquals(requestA, h.vm.uiState.value.job.request)

        // 切换到已取消的 B：A 的请求、素材、项目关联与确认状态全部清除。
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-B"))
        settle()
        val openedB = h.vm.uiState.value
        assertEquals("task-B", openedB.job.uploadTaskId)
        assertEquals(requestB, openedB.job.request)
        assertNull("B 无项目绑定，不得继承 A 的项目", openedB.projectId)
        assertNull("B 素材缺失，不得继承 A 的素材", openedB.source.asset)
        assertTrue(openedB.job.actionMessage?.contains("素材") == true)
        // 打开任务与切换页面本身不产生任何提交或新分析任务。
        assertTrue(recordingUploads!!.submitted.isEmpty())
        assertTrue(h.uploadStore.createdJobs.isEmpty())

        // 对 B 重试只允许使用 B 的权威请求，绝不能提交 A 的请求。
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertEquals(listOf(requestB), recordingUploads?.submitted)
        assertFalse(recordingUploads!!.submitted.contains(requestA))
    }

    @Test
    fun cancelledTaskWithoutAuthoritativeRequestRefusesResubmit() = exerciseCustom(
        wrapUploads = { delegate ->
            RecordingRecoveryUploads(delegate, hiddenRecords = setOf("task-C")).also { recordingUploads = it }
        },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val assetA = h.assets.addReusable("asset-A", "replay:a")
        val requestA = AiAudioUploadRequest(assetA.id)
        val requestC = AiAudioUploadRequest("asset-C")
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-A",
                owner = scope,
                request = requestA,
                phase = FakeAiUploadStore.Phase.Interrupted,
                state = AiUploadTaskState.Interrupted("task-A", AiAudioUploadStage.Uploading, recoverable = true),
            ),
        )
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-C",
                owner = scope,
                request = requestC,
                phase = FakeAiUploadStore.Phase.Cancelled,
                state = AiUploadTaskState.Cancelled("task-C"),
            ),
        )
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-A"))
        settle()
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-C"))
        settle()
        val opened = h.vm.uiState.value
        assertEquals("task-C", opened.job.uploadTaskId)
        assertNull("权威请求不可读时不得回退到旧任务请求", opened.job.request)
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertTrue(recordingUploads!!.submitted.isEmpty())
        assertTrue(h.vm.uiState.value.job.actionMessage?.contains("权威请求") == true)
    }

    @Test
    fun pendingCreateRequiresExplicitCostConfirmationAndBindsTaskIdentity() = exerciseCustom(
        wrapUploads = { delegate ->
            RecordingRecoveryUploads(delegate).also { recordingUploads = it }
        },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val assetD = h.assets.addReusable("asset-D", "replay:d")
        val requestD = AiAudioUploadRequest(assetD.id)
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-D",
                owner = scope,
                request = requestD,
                phase = FakeAiUploadStore.Phase.Interrupted,
                state = AiUploadTaskState.Interrupted(
                    "task-D",
                    AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = false,
                ),
            ),
        )
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-D"))
        settle()
        assertEquals(requestD, h.vm.uiState.value.job.request)

        // 上传完成尚未创建分析任务：首次点击只展示费用确认，不恢复/不提交。
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertTrue(h.vm.uiState.value.job.showVerifyOriginalDialog)
        assertTrue(recordingUploads!!.resumed.isEmpty())
        assertTrue(recordingUploads!!.submitted.isEmpty())

        // 确认后仅恢复当前任务 D，并复用原任务身份，不产生额外分析任务。
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertEquals(listOf("task-D"), recordingUploads!!.resumed)
        assertTrue(recordingUploads!!.submitted.isEmpty())
        assertTrue(h.uploadStore.createdJobs.size <= 1)
        assertTrue(h.uploadStore.createKeysByTask["task-D"].orEmpty().distinct().size <= 1)

        // 重复确认不得再次触发恢复。
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertEquals(1, recordingUploads!!.resumed.size)
    }

    @Test
    fun verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce() = exerciseCustom(
        wrapUploads = { delegate ->
            RecordingRecoveryUploads(delegate).also { recordingUploads = it }
        },
    ) { h ->
        login(h.vm, "demo", "example")
        val scope = requireNotNull(h.vm.uiState.value.activeScope)
        val assetA = h.assets.addReusable("asset-A", "replay:a")
        val assetB = h.assets.addReusable("asset-B", "replay:b")
        val requestA = AiAudioUploadRequest(assetA.id)
        val requestB = AiAudioUploadRequest(assetB.id)
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-A",
                owner = scope,
                request = requestA,
                phase = FakeAiUploadStore.Phase.NeedsVerification,
                state = AiUploadTaskState.Interrupted(
                    "task-A",
                    AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = true,
                ),
                createAttempted = true,
                createOutcomeUnknown = true,
            ),
        )
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-B",
                owner = scope,
                request = requestB,
                phase = FakeAiUploadStore.Phase.Interrupted,
                state = AiUploadTaskState.Interrupted("task-B", AiAudioUploadStage.Uploading, recoverable = true),
            ),
        )
        h.uploadStore.save(
            FakeAiUploadStore.StoredTask(
                taskId = "task-E",
                owner = scope,
                request = requestB,
                phase = FakeAiUploadStore.Phase.NeedsVerification,
                state = AiUploadTaskState.Interrupted(
                    "task-E",
                    AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = true,
                ),
                createAttempted = true,
                createOutcomeUnknown = true,
            ),
        )
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-A"))
        settle()
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertTrue(h.vm.uiState.value.job.showVerifyOriginalDialog)

        // 任务切换后旧确认失效，迟到的确认事件不得核验/恢复任务 A。
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-B"))
        settle()
        assertFalse(h.vm.uiState.value.job.showVerifyOriginalDialog)
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertTrue(recordingUploads!!.resumed.isEmpty())
        assertTrue(recordingUploads!!.submitted.isEmpty())

        // 切回 A 后重新发起确认；连续双击确认只允许一次恢复。
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-A"))
        settle()
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertEquals(listOf("task-A"), recordingUploads!!.resumed)

        // 退出页面后旧确认同样失效（使用未处理的任务 E 验证）。
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-E"))
        settle()
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertTrue(h.vm.uiState.value.job.showVerifyOriginalDialog)
        h.vm.onEvent(AiEvent.LeaveToHome)
        settle()
        assertFalse(h.vm.uiState.value.job.showVerifyOriginalDialog)
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertEquals(1, recordingUploads!!.resumed.size)

        // 退出登录/账号切换后旧确认同样失效：重新打开任务 E 的确认弹窗后登出再迟到确认。
        h.vm.onEvent(AiEvent.OpenTaskFromCenter(scope, taskId = "task-E"))
        settle()
        h.vm.onEvent(AiEvent.RetryLocalUpload)
        settle()
        assertTrue(h.vm.uiState.value.job.showVerifyOriginalDialog)
        h.vm.onEvent(AiEvent.Logout)
        settle()
        assertFalse(h.vm.uiState.value.job.showVerifyOriginalDialog)
        h.vm.onEvent(AiEvent.ConfirmVerifyOriginalRequest)
        settle()
        assertEquals(1, recordingUploads!!.resumed.size)
    }

    // ---- helpers ----

    private fun snapshotFor(
        jobId: String,
        state: AiJobState,
        progress: Int? = null,
        revision: Long = 1L,
    ): AiJobSnapshot = AiJobSnapshot(
        jobId = jobId,
        status = AiJobStatus(
            schemaVersion = 1,
            jobId = jobId,
            status = state,
            revision = revision,
            resultVersion = 0L,
            progress = progress,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            error = null,
        ),
        source = null,
        result = null,
        resultVersion = 0L,
        resultSyncPending = false,
        updatedAtMs = 1L,
    )

    private class PerJobGatedSnapshotRepository {
        private val gatesByJob = HashMap<String, CompletableDeferred<AiJobSnapshot>>()
        private val enteredByJob = HashMap<String, MutableList<CompletableDeferred<Unit>>>()

        fun gate(jobId: String, gate: CompletableDeferred<AiJobSnapshot>) {
            gatesByJob[jobId] = gate
            enteredByJob.getOrPut(jobId) { mutableListOf() } += CompletableDeferred()
        }

        fun clearGate(jobId: String) {
            gatesByJob.remove(jobId)
        }

        fun awaitEntered(jobId: String): Boolean =
            enteredByJob[jobId]?.lastOrNull()?.isCompleted == true

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
                val gate = gatesByJob[jobId] ?: return delegate.jobSnapshot(jobId)
                enteredByJob[jobId]?.lastOrNull()?.complete(Unit)
                // 模拟真实网络/磁盘读取迟到：即使调用方取消也不中断底层读取，让其最终返回以验证代次隔离。
                return withContext(NonCancellable) { gate.await() }
            }
        }
    }

    @Test
    fun openingConsentAfterMissingHistoryKeepsTheCheckedProjectAndDoesNotSubmit() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("new-replay", "replay:$liveId")
            val check = AiEvent.CheckCloudHistory(liveId, "project-new", asset)
            h.vm.onEvent(check)
            settle()
            assertEquals(AiCloudRecoveryPhase.NotFound, h.vm.uiState.value.cloud.phase)

            h.vm.prepareProjectAnalysis(asset, "project-new", liveId = liveId)
            assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
            // 从编辑器切入独立授权页时，宿主会再次派发当前项目的查询。
            h.vm.onEvent(check)
            settle()
            assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
            assertFalse(h.vm.uiState.value.consent.agreed)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun returningFromSummaryWhileReviewsLoadStillAppliesRejectionsInThePanel() =
        returnFromSummaryWithPendingReviews(delayBinding = false)

    @Test
    fun returningFromSummaryWhileBindingIsSavedStillWaitsForCloudReviews() =
        returnFromSummaryWithPendingReviews(delayBinding = true)

    private fun returnFromSummaryWithPendingReviews(delayBinding: Boolean) {
        lateinit var cloud: CloudLookupRepository
        lateinit var reviews: CloudReviewRepository
        val gate = CompletableDeferred<Unit>()
        val store = InMemoryAiProjectBindingStore()
        val bindings = object : AiProjectBindingStore by store {
            override suspend fun save(scope: AiAccountScope, binding: AiProjectBinding) {
                if (delayBinding) gate.await()
                store.save(scope, binding)
            }
        }
        exerciseCustom(
            projectBindings = bindings,
            wrapRepository = { base ->
                cloud = CloudLookupRepository(base)
                CloudReviewRepository(cloud).also { reviews = it }
            },
        ) { h ->
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(it)) }
            reviews.getResponse = { jobId ->
                gate.await()
                val rejected = AiCloudHighlightReview(
                    highlightId = "h1",
                    status = AiReviewStatus.Rejected,
                    edited = null,
                    baseResultVersion = 2L,
                    resultVersion = 2L,
                    reviewVersion = 1L,
                    updatedAtMs = 90L,
                )
                AiCallResult.Success(AiCloudReviewSnapshot(jobId, 2L, listOf(rejected)))
            }
            val asset = h.assets.addReusable("review-pending", "replay:$liveId")
            val check = AiEvent.CheckCloudHistory(liveId, "project-cloud", asset)
            h.vm.onEvent(check)
            runCurrent()
            val identity = requireNotNull(h.vm.uiState.value.resultIdentity())
            val editor = EditorUiState(ready = true, projectId = "project-cloud", video = asset)
            assertTrue(editor.resolveAiHighlightClip(h.vm.uiState.value, "h1") is AiClipImportResolution.Invalid)
            assertTrue(h.vm.uiState.value.review.loading)
            h.vm.onEvent(AiEvent.OpenProjectResult(identity, AiResultTab.Summary))
            h.vm.onEvent(AiEvent.Back)
            h.vm.onEvent(check)
            runCurrent()
            assertTrue(h.vm.uiState.value.review.loading)
            gate.complete(Unit)
            settle()

            val state = h.vm.uiState.value
            assertNull(state.screen)
            assertFalse(state.review.loading)
            assertEquals(AiReviewStatus.Rejected, state.review.reviews["h1"]?.status)
            assertTrue(editor.resolveAiHighlightClip(state, "h1") is AiClipImportResolution.Invalid)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun failedAndMissingQueriesNeverRebindAnotherProjectsResult() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(it)) }
            val original = h.assets.addReusable("existing", "replay:$liveId")
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a", original))
            settle()
            assertEquals("job_cloud", h.vm.uiState.value.job.jobId)
            val other = "1341159893559480321"
            cloud.response = { AiCallResult.Failure(AiFailure.Network("offline")) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(other, "project-b"))
            settle()
            val failed = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.Failed, failed.cloud.phase)
            assertEquals("project-a", failed.projectId)
            assertEquals(original, failed.source.asset)
            cloud.response = { AiCallResult.Success(AiLiveLookup(it, AiLiveLookupStatus.NotFound)) }
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            val missing = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.NotFound, missing.cloud.phase)
            assertEquals("project-a", missing.projectId)
            assertEquals(original, missing.source.asset)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
        }
    }

    @Test
    fun cloudRefreshKeepsSelectedResultTabAndDoesNotRestoreRemovedVideo() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(it)) }
            val original = h.assets.addReusable("existing", "replay:$liveId")
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a", original))
            settle()
            h.vm.onEvent(AiEvent.SelectTab(AiResultTab.Summary))
            assertEquals(AiResultTab.Summary, h.vm.uiState.value.results.tab)
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            assertEquals(AiResultTab.Summary, h.vm.uiState.value.results.tab)
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a", asset = null))
            settle()
            assertEquals("job_cloud", h.vm.uiState.value.job.jobId)
            assertNull(h.vm.uiState.value.source.asset)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
        }
    }

    @Test
    fun openResultsRequiresExactAccountProjectJobAndVersion() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(it)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a"))
            settle()
            val key = requireNotNull(h.vm.uiState.value.resultIdentity())
            h.vm.onEvent(AiEvent.LeaveToHome)
            for (invalid in listOf(
                key.copy(projectId = "project-b"),
                key.copy(jobId = "stale"),
                key.copy(version = 1L),
                key.copy(scope = key.scope.copy(account = "other")),
            )) {
                h.vm.onEvent(AiEvent.OpenProjectResult(invalid, AiResultTab.Summary))
                assertNull(h.vm.uiState.value.screen)
            }
            h.vm.onEvent(AiEvent.OpenProjectResult(key, AiResultTab.Summary))
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            assertEquals(AiResultTab.Summary, h.vm.uiState.value.results.tab)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun resultWithoutOriginalCannotStartPreviewOrCreateAnalysis() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(it)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-read-only"))
            settle()
            val key = requireNotNull(h.vm.uiState.value.resultIdentity())
            h.vm.onEvent(AiEvent.OpenProjectResult(key, AiResultTab.Highlights))
            h.vm.onEvent(AiEvent.PreviewHighlight("h1"))
            h.vm.onEvent(AiEvent.PreviewChapter(0))
            settle()
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            assertNull(h.vm.uiState.value.preview.target)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun cloudResponseFromAnotherAccountIsIgnoredAfterSwitch() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val hold = CompletableDeferred<Unit>()
            cloud.response = { id ->
                withContext(NonCancellable) { hold.await() }
                AiCallResult.Success(cloudLookup(id))
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a"))
            runCurrent()
            assertEquals(1, cloud.lookupCalls)
            h.vm.onEvent(AiEvent.Logout)
            settle()
            login(h.vm, "other", "secret")
            hold.complete(Unit)
            settle()
            assertEquals("other", h.vm.uiState.value.activeScope?.account)
            assertNull(h.vm.uiState.value.job.result)
            assertNull(h.vm.uiState.value.projectId)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun lateLookupCannotReplaceCurrentProjectOrCreateTasks() {
        lateinit var cloud: CloudLookupRepository
        exerciseCustom(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } }) { h ->
            login(h.vm, "demo", "example")
            val hold = CompletableDeferred<Unit>()
            cloud.response = { id ->
                if (id == liveId) withContext(NonCancellable) { hold.await() }
                AiCallResult.Success(cloudLookup(id, jobId = "job_$id"))
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-a"))
            runCurrent()
            val other = "1341159893559480321"
            h.vm.onEvent(AiEvent.CheckCloudHistory(other, "project-b"))
            runCurrent()
            hold.complete(Unit)
            settle()
            assertEquals("project-b", h.vm.uiState.value.projectId)
            assertEquals("job_$other", h.vm.uiState.value.job.jobId)
            assertEquals(0, cloud.createCalls)
        }
    }

    @Test
    fun pickerReplayRequiresOriginalFingerprintBeforeRestoringHighlightAccess() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val result = examples.resultV2.copy(jobId = "job_cloud", resultVersion = 2L, sourceFingerprint = "published")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId, result = result)) }
            val picker = h.assets.addReusable("picker", "replay:$liveId").copy(sourceId = null)
            val check = AiEvent.CheckCloudHistory(liveId, "project", picker, replayDisplayName = "直播回放")
            h.assets.publishedFingerprint = "unrelated"
            h.vm.onEvent(check)
            settle()
            val editor = EditorUiState(ready = true, projectId = "project", video = picker)
            assertTrue(editor.resolveAiHighlightClip(h.vm.uiState.value, "h1") is AiClipImportResolution.Invalid)
            val reselected = picker.copy(id = "reselected")
            h.assets.publishedFingerprint = "published"
            h.vm.onEvent(check.copy(asset = reselected))
            settle()
            val restored = h.vm.uiState.value
            assertEquals(reselected.id, restored.job.result?.sourceId)
            assertEquals(reselected.fingerprint, restored.job.result?.sourceFingerprint)
            assertTrue(editor.copy(video = reselected).resolveAiHighlightClip(restored, "h1") is AiClipImportResolution.Ready)
            assertEquals(0, cloud.createCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudRecoveryRestoresCompletedResultWithoutLocalJobOrPaidCalls() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cloud-new", "replay:$liveId")
            val result = examples.resultV2.copy(
                jobId = "job_cloud",
                resultVersion = 2L,
                sourceId = "old-device-asset",
                sourceFingerprint = "old-device-fp",
            )
            cloud.response = { AiCallResult.Success(cloudLookup(liveId, result = result)) }

            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cloud", asset))
            settle()
            val state = h.vm.uiState.value
            assertEquals(AiScreen.Results, state.screen)
            assertEquals("job_cloud", state.job.jobId)
            assertEquals(2L, state.job.resultVersion)
            assertEquals("回应观众", state.job.result?.highlights?.single()?.title)
            assertEquals(AiCloudRecoveryPhase.Restored, state.cloud.phase)
            assertEquals(liveId, state.cloud.liveId)
            assertEquals("project-cloud", state.projectId)
            assertEquals("project-cloud", state.activeScope?.let { h.projectBindings.loadByLive(it, liveId)?.projectId })
            assertEquals("job_cloud", state.activeScope?.let { h.projectBindings.loadByLive(it, liveId)?.jobId })
            // 同直播重新下载的本地素材可在时长一致时绑定云端结果，预览/剪辑使用当前素材指纹。
            assertEquals("asset-cloud-new", state.job.result?.sourceId)
            assertEquals("fp-asset-cloud-new", state.job.result?.sourceFingerprint)
            val identity = requireNotNull(state.resultIdentity())
            h.vm.onEvent(AiEvent.OpenProjectResult(identity, AiResultTab.Highlights, false))
            h.vm.restoreProjectVideo(identity, asset.copy(fingerprint = "different"))
            assertFalse(h.vm.uiState.value.canPreviewSource)
            val relinked = asset.copy(id = "relinked")
            h.vm.restoreProjectVideo(identity, relinked)
            assertTrue(h.vm.uiState.value.canPreviewSource)
            assertEquals(relinked, h.vm.uiState.value.source.asset)
            h.vm.restoreProjectVideo(identity, asset)
            assertNull(state.job.uploadTask)
            assertNull(state.job.uploadTaskId)
            // 云端结果按当前素材身份合并，可直接供项目高光导入，不覆盖已有项目草稿/片段。
            val editorState = EditorUiState(
                ready = true,
                projectId = "project-cloud",
                video = asset,
                style = VideoStyle(durationMs = 901_000),
            )
            val resolution = editorState.resolveAiHighlightClip(state, "h1")
            assertTrue(resolution is AiClipImportResolution.Ready)
            val ready = resolution as AiClipImportResolution.Ready
            assertEquals("asset-cloud-new", ready.import.assetId)
            assertEquals("fp-asset-cloud-new", ready.import.fingerprint)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertEquals(0, cloud.syncCalls)
            assertTrue(h.uploads.states.value.isEmpty())
            assertTrue(h.uploadStore.createdJobs.isEmpty())

            // 旧版本云端/缓存响应不得回退本地较新结果版本。
            val older = examples.result.copy(jobId = "job_cloud", resultVersion = 1L)
            cloud.response = {
                AiCallResult.Success(
                    cloudLookup(
                        liveId,
                        revision = 8L,
                        resultVersion = 1L,
                        result = older,
                    ),
                )
            }
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            val afterStale = h.vm.uiState.value
            assertEquals(2L, afterStale.job.resultVersion)
            assertEquals("回应观众", afterStale.job.result?.highlights?.single()?.title)
            assertEquals(2, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudFailedJobShowsFailureAndKeepsPublishedResult() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val failedStatus = examples.statusV2.copy(
                jobId = "job_failed",
                status = AiJobState.Failed,
                revision = 13L,
                resultVersion = 2L,
                error = AiErrorInfo(
                    AiErrorCodes.AuthorizationScopeMismatch,
                    "当前授权范围不包含请求能力",
                    retryable = false,
                    requestId = "req_auth",
                ),
            )
            val failedResult = examples.resultV2.copy(jobId = "job_failed", resultVersion = 2L)
            val failedSnapshot = AiJobSnapshot(
                jobId = "job_failed",
                status = failedStatus,
                source = AiSourceIdentity.from(failedResult),
                result = failedResult,
                resultVersion = 2L,
                resultSyncPending = false,
                updatedAtMs = 1L,
            )
            cloud.response = {
                AiCallResult.Success(
                    cloudLookup(
                        liveId,
                        status = AiLiveLookupStatus.Failed,
                        jobId = "job_failed",
                        jobStatus = AiJobState.Failed,
                        revision = 13L,
                        resultVersion = 2L,
                        result = failedResult,
                        snapshot = failedSnapshot,
                    ),
                )
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-failed"))
            settle()
            val failed = h.vm.uiState.value
            assertEquals(AiScreen.Partial, failed.screen)
            assertEquals("job_failed", failed.job.jobId)
            assertEquals(AiJobState.Failed, failed.job.status?.status)
            assertEquals(AiErrorCodes.AuthorizationScopeMismatch, failed.job.status?.error?.code)
            assertEquals(2L, failed.job.resultVersion)
            assertNotNull("失败状态仍应保留已发布结果", failed.job.result)
            assertEquals(AiCloudRecoveryPhase.Restored, failed.cloud.phase)
            assertEquals("已从云端恢复失败任务状态", failed.cloud.message)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudPendingJobIsRediscoveredAndSyncsWithoutCreatingNewJob() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val pendingStatus = examples.status.copy(
                jobId = "job_pending",
                status = AiJobState.Queued,
                revision = 3L,
                resultVersion = 0L,
                modules = AiModules(AiModuleState.Pending, AiModuleState.Pending, AiModuleState.Pending),
                warnings = emptyList(),
                error = null,
            )
            val pendingSnapshot = AiJobSnapshot(
                jobId = "job_pending",
                status = pendingStatus,
                source = null,
                result = null,
                resultVersion = 0L,
                resultSyncPending = false,
                updatedAtMs = 1L,
            )
            cloud.response = {
                AiCallResult.Success(
                    cloudLookup(
                        liveId,
                        status = AiLiveLookupStatus.Pending,
                        jobId = "job_pending",
                        jobStatus = AiJobState.Queued,
                        revision = 3L,
                        resultVersion = 0L,
                        result = null,
                        snapshot = pendingSnapshot,
                    ),
                )
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-pending"))
            settle()
            val pending = h.vm.uiState.value
            assertEquals(AiScreen.Running, pending.screen)
            assertEquals("job_pending", pending.job.jobId)
            assertEquals(AiJobState.Queued, pending.job.status?.status)
            assertNull(pending.job.result)
            assertEquals(AiCloudRecoveryPhase.Restored, pending.cloud.phase)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertTrue(h.uploads.states.value.isEmpty())

            val doneStatus = examples.statusV2.copy(
                jobId = "job_pending",
                status = AiJobState.Completed,
                revision = 4L,
                resultVersion = 2L,
                warnings = emptyList(),
                error = null,
            )
            val doneResult = examples.resultV2.copy(jobId = "job_pending", resultVersion = 2L)
            val doneSnapshot = AiJobSnapshot(
                jobId = "job_pending",
                status = doneStatus,
                source = AiSourceIdentity.from(doneResult),
                result = doneResult,
                resultVersion = 2L,
                resultSyncPending = false,
                updatedAtMs = 2L,
            )
            cloud.syncResponse = { AiCallResult.Success(doneSnapshot) }
            h.vm.onEvent(AiEvent.SyncJob)
            settle()
            val done = h.vm.uiState.value
            assertEquals(AiScreen.Results, done.screen)
            assertEquals(2L, done.job.resultVersion)
            assertEquals("回应观众", done.job.result?.highlights?.single()?.title)
            assertEquals(1, cloud.syncCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudNetworkFailureDoesNotReportNotFoundOrCreateAndRetryRequeries() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            var attempts = 0
            cloud.response = {
                attempts++
                if (attempts == 1) {
                    AiCallResult.Failure(AiFailure.Network("模拟网络超时"))
                } else {
                    AiCallResult.Success(cloudLookup(liveId))
                }
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-network"))
            settle()
            val failed = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.Failed, failed.cloud.phase)
            assertTrue(failed.cloud.retryable)
            assertNotNull(failed.cloud.message)
            assertEquals(AiScreen.Recovering, failed.screen)
            assertNull(failed.job.jobId)
            assertNull(failed.job.result)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertTrue(h.uploads.states.value.isEmpty())

            // 查询失败后不得直接创建任务或被误判为 not_found；重新查询成功后再恢复。
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            val restored = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.Restored, restored.cloud.phase)
            assertEquals(AiScreen.Results, restored.screen)
            assertEquals("job_cloud", restored.job.jobId)
            assertEquals(2, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertTrue(h.uploads.states.value.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudAccountSwitchAndReloginIsolateRecoveredResults() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            val asset = h.assets.addReusable("asset-account", "replay:$liveId")
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-account", asset))
            settle()
            val restoredA = h.vm.uiState.value
            assertEquals(AiScreen.Results, restoredA.screen)
            assertEquals("回应观众", restoredA.job.result?.highlights?.single()?.title)

            h.vm.onEvent(AiEvent.Logout)
            settle()
            val loggedOut = h.vm.uiState.value
            assertNull(loggedOut.projectId)
            assertNull(loggedOut.job.jobId)
            assertNull(loggedOut.job.result)
            assertEquals(AiCloudRecoveryPhase.Idle, loggedOut.cloud.phase)

            login(h.vm, "other", "secret")
            cloud.response = { AiCallResult.Success(AiLiveLookup(liveId, AiLiveLookupStatus.NotFound)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-account", asset))
            settle()
            val accountB = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.NotFound, accountB.cloud.phase)
            assertNull(accountB.job.jobId)
            assertNull(accountB.job.result)
            assertNull(accountB.activeScope?.let { h.projectBindings.loadByLive(it, liveId) })

            h.vm.onEvent(AiEvent.Logout)
            settle()
            login(h.vm, "demo", "example")
            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-account", asset))
            settle()
            val restoredAgain = h.vm.uiState.value
            assertEquals(AiScreen.Results, restoredAgain.screen)
            assertEquals("job_cloud", restoredAgain.job.jobId)
            assertEquals("回应观众", restoredAgain.job.result?.highlights?.single()?.title)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudRecoveryRequestedBeforeLoginResumesAfterRelogin() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            val asset = h.assets.addReusable("asset-prelogin", "replay:$liveId")
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-prelogin", asset))
            settle()
            assertEquals(0, cloud.lookupCalls)
            assertNull(h.vm.uiState.value.job.jobId)
            assertEquals(AiCloudRecoveryPhase.Idle, h.vm.uiState.value.cloud.phase)

            cloud.response = { AiCallResult.Success(cloudLookup(liveId)) }
            login(h.vm, "demo", "example")
            settle()
            val restored = h.vm.uiState.value
            assertEquals(AiScreen.Results, restored.screen)
            assertEquals("job_cloud", restored.job.jobId)
            assertEquals(1, cloud.lookupCalls)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertTrue(h.uploads.states.value.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudRecoveryPreservesUserReviewStatusAndEditedRange() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val reviewStore = FakeReviewStore()
            val h = newHarness(
                wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
            )
            settle()
            login(h.vm, "demo", "example")
            val scope = h.vm.uiState.value.activeScope!!
            val asset = h.assets.addReusable("asset-review", "replay:$liveId")
            val result = examples.resultV2.copy(
                jobId = "job_cloud",
                resultVersion = 2L,
                sourceId = "old-device-asset",
                sourceFingerprint = "old-device-fp",
            )
            val edited = AiTimeRange(12_000L, 30_000L)
            reviewStore.seed(
                scope,
                "job_cloud",
                AiSourceIdentity("old-device-asset", "old-device-fp", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = edited,
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 1L,
                        updatedAtMs = 5L,
                    ),
                ),
            )
            cloud.response = { AiCallResult.Success(cloudLookup(liveId, result = result)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-review", asset))
            settle()
            val state = h.vm.uiState.value
            assertEquals(AiScreen.Results, state.screen)
            val review = requireNotNull(state.review.reviews["h1"])
            assertEquals(AiReviewStatus.Adopted, review.status)
            assertEquals(edited, review.edited)
            // AI 原始推荐区间保持原样，用户调整后的有效区间不被覆盖。
            val highlight = requireNotNull(state.job.result?.highlights?.single())
            assertEquals(11_000L, highlight.startMs)
            assertEquals(41_000L, highlight.endMs)
            assertEquals(edited, AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs))
            assertTrue(
                "审核记录按当前素材身份保留并重新持久化",
                reviewStore.saves.any { it.first == "job_cloud" && it.second.first().edited == edited },
            )
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudUnsupportedOldServerAllowsNormalAnalysisWithoutLiveIdField() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-old-server", "replay:$liveId")
            cloud.response = {
                AiCallResult.Failure(AiFailure.InvalidResponse("HTTP 404 错误响应无法解析", 404))
            }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-old-server", asset))
            settle()
            val unsupported = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.Unsupported, unsupported.cloud.phase)
            assertNull(unsupported.screen)

            h.vm.prepareProjectAnalysis(asset, "project-old-server", liveId = liveId)
            runCurrent()
            assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-old-server", asset))
            settle()
            assertEquals(AiScreen.Consent, h.vm.uiState.value.screen)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.createCalls)
            h.vm.onEvent(AiEvent.ToggleAgreement)
            h.vm.onEvent(AiEvent.ConfirmAnalysis)
            settle()
            val scope = h.vm.uiState.value.activeScope!!
            val stored = h.uploadStore.load(scope).single()
            assertNull("旧服务端不支持 live_id，创建请求不得携带新字段", stored.request.liveId)
            assertTrue(h.uploadStore.createdJobs.contains("job_demo"))
            assertEquals(1, cloud.lookupCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudOfflineCachedResultIsClearlyMarkedAndRetriedOnline() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudLookupRepository
            val h = newHarness(wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } })
            settle()
            login(h.vm, "demo", "example")
            val asset = h.assets.addReusable("asset-cache", "replay:$liveId")
            val snapshot = AiJobSnapshot(
                jobId = "job_cloud",
                status = examples.statusV2.copy(
                    jobId = "job_cloud",
                    status = AiJobState.Completed,
                    revision = 12L,
                    resultVersion = 2L,
                    warnings = emptyList(),
                    error = null,
                ),
                source = AiSourceIdentity.from(examples.resultV2),
                result = examples.resultV2.copy(jobId = "job_cloud", resultVersion = 2L),
                resultVersion = 2L,
                resultSyncPending = false,
                updatedAtMs = 1L,
            )
            cloud.snapshotForOffline = snapshot
            cloud.response = { AiCallResult.Success(cloudLookup(liveId, snapshot = snapshot)) }
            h.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-cache", asset))
            settle()
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)

            cloud.response = { AiCallResult.Failure(AiFailure.Network("网络中断")) }
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            val offline = h.vm.uiState.value
            assertTrue(offline.job.offline)
            assertEquals(AiScreen.Results, offline.screen)
            assertEquals(AiCloudRecoveryPhase.Failed, offline.cloud.phase)
            assertTrue(offline.cloud.fromCache)
            assertTrue(offline.cloud.retryable)
            assertNotNull(offline.cloud.message)
            assertEquals("job_cloud", offline.job.jobId)
            assertEquals(0, cloud.createCalls)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)

            cloud.response = { AiCallResult.Success(cloudLookup(liveId, snapshot = snapshot)) }
            h.vm.onEvent(AiEvent.RetryCloudHistory)
            settle()
            val online = h.vm.uiState.value
            assertEquals(AiCloudRecoveryPhase.Restored, online.cloud.phase)
            assertFalse(online.cloud.fromCache)
            assertEquals(AiScreen.Results, online.screen)
            assertEquals(0, cloud.createCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun uninstallReinstallEquivalentClearsLocalDataAndRestoresOnlyByLiveId() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            // 第一次安装：本地完成过一次分析并持有任务/绑定/审核/上传本地数据。
            val old = newHarness()
            settle()
            reachResults(old)
            assertEquals(AiScreen.Results, old.vm.uiState.value.screen)
            assertEquals("job_demo", old.vm.uiState.value.job.jobId)

            // 模拟卸载重装：所有本地存储、SavedState、素材与任务记录均为全新空实例，无旧 jobId。
            lateinit var cloud: CloudLookupRepository
            val fresh = newHarness(
                wrapRepository = { base -> CloudLookupRepository(base).also { cloud = it } },
                savedState = SavedStateHandle(),
                uploadStore = FakeAiUploadStore(),
                reviewStore = FakeReviewStore(),
                clipExports = FakeClipExports(),
                projectBindings = InMemoryAiProjectBindingStore(),
                assets = FakeVideoAssets(),
            )
            settle()
            assertNull(fresh.vm.uiState.value.job.jobId)
            assertNull(fresh.vm.uiState.value.job.result)
            login(fresh.vm, "demo", "example")
            val redownloaded = fresh.assets.addReusable("asset-reinstall", "replay:$liveId")
            val result = examples.resultV2.copy(
                jobId = "job_cloud_reinstall",
                resultVersion = 2L,
                sourceId = "old-device-asset",
                sourceFingerprint = "old-device-fp",
            )
            cloud.response = {
                AiCallResult.Success(cloudLookup(liveId, jobId = "job_cloud_reinstall", result = result))
            }
            fresh.vm.onEvent(AiEvent.CheckCloudHistory(liveId, "project-reinstall", redownloaded))
            settle()
            val restored = fresh.vm.uiState.value
            assertEquals(AiScreen.Results, restored.screen)
            assertEquals("job_cloud_reinstall", restored.job.jobId)
            assertEquals(2L, restored.job.resultVersion)
            assertEquals("回应观众", restored.job.result?.highlights?.single()?.title)
            assertEquals("fp-asset-reinstall", restored.job.result?.sourceFingerprint)
            assertEquals(0, cloud.declareCalls)
            assertEquals(0, cloud.completeCalls)
            assertEquals(0, cloud.createCalls)
            assertTrue(fresh.uploads.states.value.isEmpty())
            assertTrue(fresh.uploadStore.createdJobs.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class RecordingRecoveryUploads(
        private val delegate: AiAudioUploads,
        private val hiddenRecords: Set<String> = emptySet(),
        private val rejectSubmit: Boolean = false,
    ) : AiAudioUploads by delegate {
        val submitted = mutableListOf<AiAudioUploadRequest>()
        val resumed = mutableListOf<String>()

        override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean): AiUploadTaskStart {
            submitted += request
            if (rejectSubmit) {
                return AiUploadTaskStart.Rejected(AiUploadTaskError("test_reject", "记录后中止", true))
            }
            return delegate.submit(request, forceNew)
        }

        override suspend fun resume(taskId: String): Boolean {
            resumed += taskId
            return delegate.resume(taskId)
        }

        override suspend fun taskRecord(
            scope: AiAccountScope,
            taskId: String,
        ): AiUploadTaskRecord? = if (taskId in hiddenRecords) null else delegate.taskRecord(scope, taskId)
    }

    private val gatedSnapshots by lazy { PerJobGatedSnapshotRepository() }
    private var recordingUploads: RecordingRecoveryUploads? = null


    private fun TestScope.settle() {
        runCurrent()
        advanceTimeBy(120_000L)
        runCurrent()
    }

    private fun TestScope.runUntil(message: String, condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            runCurrent()
        }
        assertTrue(message, condition())
    }

    private class CloudReviewRepository(
        private val delegate: AiRepository,
    ) : AiRepository by delegate {
        data class PutCall(
            val jobId: String,
            val highlightId: String,
            val requestId: String,
            val request: AiCloudReviewUpdate,
        )

        data class BatchCall(
            val jobId: String,
            val requestId: String,
            val request: AiCloudReviewBatchUpdate,
        )

        val getCalls = mutableListOf<String>()
        val putCalls = mutableListOf<PutCall>()
        val batchCalls = mutableListOf<BatchCall>()
        var batchResponder: (suspend (BatchCall) -> AiCallResult<AiCloudReviewSnapshot>)? = null
        var updateOnline = true
        var getResponse: suspend (String) -> AiCallResult<AiCloudReviewSnapshot> = { jobId ->
            AiCallResult.Success(AiCloudReviewSnapshot(jobId = jobId, resultVersion = 2L, reviews = emptyList()))
        }
        var putResponse: suspend (PutCall) -> AiCallResult<AiCloudHighlightReview> = { call ->
            AiCallResult.Success(
                AiCloudHighlightReview(
                    highlightId = call.highlightId,
                    status = call.request.status,
                    edited = call.request.edited,
                    baseResultVersion = call.request.baseResultVersion,
                    resultVersion = call.request.baseResultVersion,
                    reviewVersion = call.request.expectedReviewVersion + 1,
                    updatedAtMs = 100L,
                ),
            )
        }

        override suspend fun highlightReviews(jobId: String): AiCallResult<AiCloudReviewSnapshot> {
            getCalls += jobId
            return getResponse(jobId)
        }

        override suspend fun updateHighlightReview(
            jobId: String,
            highlightId: String,
            requestId: String,
            request: AiCloudReviewUpdate,
        ): AiCallResult<AiCloudHighlightReview> {
            val call = PutCall(jobId, highlightId, requestId, request)
            putCalls += call
            if (!updateOnline) return AiCallResult.Failure(AiFailure.Network("offline"))
            return putResponse(call)
        }

        override suspend fun updateHighlightReviews(
            jobId: String,
            requestId: String,
            request: AiCloudReviewBatchUpdate,
        ): AiCallResult<AiCloudReviewSnapshot> {
            val batchCall = BatchCall(jobId, requestId, request)
            batchCalls += batchCall
            batchResponder?.let { return it(batchCall) }
            val results = ArrayList<AiCloudHighlightReview>(request.reviews.size)
            for (item in request.reviews) {
                val update = AiCloudReviewUpdate(
                    expectedReviewVersion = item.expectedReviewVersion,
                    baseResultVersion = request.baseResultVersion,
                    status = item.status,
                    edited = item.edited,
                )
                val call = PutCall(jobId, item.highlightId, requestId, update)
                putCalls += call
                if (!updateOnline) return AiCallResult.Failure(AiFailure.Network("offline"))
                when (val result = putResponse(call)) {
                    is AiCallResult.Failure -> return result
                    is AiCallResult.Success -> results += result.value
                }
            }
            return AiCallResult.Success(
                AiCloudReviewSnapshot(
                    jobId = jobId,
                    resultVersion = request.baseResultVersion,
                    reviews = results,
                ),
            )
        }
    }

    private class ReviewServer(
        val jobId: String = "job_demo",
        var resultVersion: Long = 2L,
    ) {
        val reviews = LinkedHashMap<String, AiCloudHighlightReview>()
        private val idempotency = HashMap<String, AiCloudReviewBatchUpdate>()

        fun snapshot(): AiCloudReviewSnapshot =
            AiCloudReviewSnapshot(jobId, resultVersion, reviews.values.toList())

        fun apply(call: CloudReviewRepository.BatchCall): AiCallResult<AiCloudReviewSnapshot> {
            if (call.jobId != jobId) {
                return AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
            }
            val replay = idempotency[call.requestId]
            if (replay != null) {
                return if (replay == call.request) {
                    AiCallResult.Success(snapshot())
                } else {
                    conflict(AiErrorCodes.IdempotencyConflict)
                }
            }
            if (call.request.baseResultVersion != resultVersion) {
                return conflict(AiErrorCodes.ResultVersionConflict)
            }
            for (item in call.request.reviews) {
                val expected = reviews[item.highlightId]?.reviewVersion ?: 0L
                if (item.expectedReviewVersion != expected) {
                    return conflict(AiErrorCodes.ReviewConflict)
                }
            }
            val now = 100L + reviews.size
            for (item in call.request.reviews) {
                val existing = reviews[item.highlightId]
                reviews[item.highlightId] = AiCloudHighlightReview(
                    highlightId = item.highlightId,
                    status = item.status,
                    edited = item.edited,
                    baseResultVersion = call.request.baseResultVersion,
                    resultVersion = resultVersion,
                    reviewVersion = (existing?.reviewVersion ?: 0L) + 1L,
                    updatedAtMs = now,
                )
            }
            idempotency[call.requestId] = call.request
            return AiCallResult.Success(snapshot())
        }

        private fun conflict(code: String): AiCallResult<AiCloudReviewSnapshot> =
            AiCallResult.Failure(
                AiFailure.Api(409, AiErrorInfo(code, "冲突", false, "req_conflict")),
            )
    }

    private class CloudLookupRepository(
        private val delegate: AiRepository,
    ) : AiRepository by delegate {
        var response: suspend (String) -> AiCallResult<AiLiveLookup> = { liveId ->
            AiCallResult.Success(AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound))
        }
        var syncResponse: (suspend (String) -> AiCallResult<AiJobSnapshot>)? = null
        var cancelResponse: (suspend (String) -> AiCallResult<AiJobStatus>)? = null
        var snapshotForOffline: AiJobSnapshot? = null
        var lookupCalls = 0
        var createCalls = 0
        var declareCalls = 0
        var completeCalls = 0
        var syncCalls = 0
        var lastCreateRequest: AiCreateJobRequest? = null

        override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? =
            snapshotForOffline?.takeIf { it.jobId == jobId } ?: delegate.jobSnapshot(jobId)

        override suspend fun lookupByLive(liveId: String): AiCallResult<AiLiveLookup> {
            lookupCalls++
            return response(liveId)
        }

        override suspend fun declareAudioUpload(
            operationId: String,
            declare: AiAudioDeclare,
        ): AiCallResult<AiUploadGrant> {
            declareCalls++
            return delegate.declareAudioUpload(operationId, declare)
        }

        override suspend fun completeAudioUpload(uploadId: String): AiCallResult<AiVerifiedUpload> {
            completeCalls++
            return delegate.completeAudioUpload(uploadId)
        }

        override suspend fun createJob(
            operationId: String,
            request: AiCreateJobRequest,
        ): AiCallResult<AiJobStatus> {
            createCalls++
            lastCreateRequest = request
            return delegate.createJob(operationId, request)
        }

        override suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus> =
            cancelResponse?.invoke(jobId) ?: delegate.cancelJob(jobId)

        override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
            syncCalls++
            syncResponse?.let { return it(jobId) }
            return delegate.syncJob(jobId)
        }
    }

    private fun cloudLookup(
        liveId: String,
        status: AiLiveLookupStatus = AiLiveLookupStatus.Completed,
        jobId: String? = "job_cloud",
        jobStatus: AiJobState? = AiJobState.Completed,
        revision: Long? = 12L,
        resultVersion: Long? = 2L,
        result: AiAnalysisResult? = examples.resultV2.copy(jobId = jobId ?: "job_cloud", resultVersion = resultVersion ?: 2L),
        snapshot: AiJobSnapshot? = null,
    ): AiLiveLookup {
        val effectiveResult = result
        val effectiveSnapshot = snapshot ?: jobId?.let { id ->
            val jobStatusValue = jobStatus ?: AiJobState.Completed
            val version = resultVersion ?: 0L
            val job = examples.statusV2.copy(
                jobId = id,
                status = jobStatusValue,
                revision = revision ?: 0L,
                resultVersion = version,
                warnings = emptyList(),
                error = null,
            )
            AiJobSnapshot(
                jobId = id,
                status = job,
                source = effectiveResult?.let { AiSourceIdentity.from(it) },
                result = if (jobStatusValue == AiJobState.Completed || jobStatusValue == AiJobState.PartialFailed) effectiveResult else null,
                resultVersion = maxOf(version, effectiveResult?.resultVersion ?: 0L),
                resultSyncPending = false,
                updatedAtMs = 1L,
            )
        }
        return AiLiveLookup(
            liveId = liveId,
            status = status,
            jobId = jobId,
            jobStatus = jobStatus,
            revision = revision,
            resultVersion = resultVersion,
            modules = (snapshot?.status ?: examples.statusV2.copy(jobId = jobId ?: "job_cloud")).modules,
            warnings = emptyList(),
            error = null,
            result = effectiveResult,
            snapshot = effectiveSnapshot,
        )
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
        uploadStore: FakeAiUploadStore = FakeAiUploadStore(),
        guardStore: InMemoryAiReanalysisGuardStore = InMemoryAiReanalysisGuardStore(),
        reviewStore: FakeReviewStore = FakeReviewStore(),
        clipExports: FakeClipExports = FakeClipExports(),
        replay: FakeReplayDownloads = FakeReplayDownloads(),
        fakeMode: Boolean = true,
        productionEnabled: Boolean = false,
        projectBindings: AiProjectBindingStore = InMemoryAiProjectBindingStore(),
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
                uploadStore = uploadStore,
                guardStore = guardStore,
                reviewStore = reviewStore,
                clipExports = clipExports,
                replayDownloads = replay,
                fakeMode = fakeMode,
                productionEnabled = productionEnabled,
                projectBindings = projectBindings,
            )
            settle()
            block(h)
        } finally {
            Dispatchers.resetMain()
        }
    }


    @Test
    fun cloudReviewRestoredAfterLocalCacheMissingAndPersistedLocally() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
            )
            settle()
            val cloudReview = AiCloudHighlightReview(
                highlightId = "h1",
                status = AiReviewStatus.Adopted,
                edited = AiTimeRange(12_000L, 30_000L),
                baseResultVersion = 1L,
                resultVersion = 2L,
                reviewVersion = 3L,
                updatedAtMs = 77L,
            )
            cloud.getResponse = { jobId ->
                AiCallResult.Success(
                    AiCloudReviewSnapshot(jobId = jobId, resultVersion = 2L, reviews = listOf(cloudReview)),
                )
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val state = h.vm.uiState.value
            val restored = requireNotNull(state.review.reviews["h1"])
            assertEquals(AiReviewStatus.Adopted, restored.status)
            assertEquals(AiTimeRange(12_000L, 30_000L), restored.edited)
            assertEquals(3L, restored.reviewVersion)
            assertEquals(1L, restored.baseResultVersion)
            assertFalse(restored.pendingSync)
            assertEquals(0, state.review.pendingSyncCount)
            assertTrue(cloud.getCalls.contains("job_demo"))
            assertTrue(cloud.putCalls.isEmpty())
            val saved = reviewStore.saves.lastOrNull { it.first == "job_demo" }?.second
            assertEquals(AiTimeRange(12_000L, 30_000L), saved?.firstOrNull { it.highlightId == "h1" }?.edited)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reviewSaveSyncsOnlineAndOfflinePendingRetriesWithSameIdempotencyKey() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()

            // 在线保存：本地先落盘，随后以稳定幂等键同步云端并回写云端版本。
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("12.000"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("30.000"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(1, cloud.putCalls.size)
            val first = cloud.putCalls.single()
            assertEquals("job_demo", first.jobId)
            assertEquals(highlight.id, first.highlightId)
            assertEquals(0L, first.request.expectedReviewVersion)
            assertEquals(2L, first.request.baseResultVersion)
            assertEquals(AiReviewStatus.Adopted, first.request.status)
            assertEquals(AiTimeRange(12_000L, 30_000L), first.request.edited)
            assertTrue(first.requestId.isNotBlank())
            val synced = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id])
            assertEquals(1L, synced.reviewVersion)
            assertFalse(synced.pendingSync)
            assertEquals(0, h.vm.uiState.value.review.pendingSyncCount)

            // 断网再编辑：保留本地待同步记录与同一幂等键，不丢时间范围。
            cloud.updateOnline = false
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("13.000"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("28.000"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(2, cloud.putCalls.size)
            val offlineCall = cloud.putCalls.last()
            assertEquals(1L, offlineCall.request.expectedReviewVersion)
            assertEquals(AiTimeRange(13_000L, 28_000L), offlineCall.request.edited)
            val pending = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id])
            assertTrue(pending.pendingSync)
            assertEquals(1, h.vm.uiState.value.review.pendingSyncCount)
            assertTrue(h.vm.uiState.value.review.message.orEmpty().contains("本地"))

            // 网络恢复：前台/同步触发重试，复用相同幂等键，成功后清除 pending。
            cloud.updateOnline = true
            h.vm.onEvent(AiEvent.SyncJob)
            settle()
            assertEquals(3, cloud.putCalls.size)
            val retry = cloud.putCalls.last()
            assertEquals(offlineCall.requestId, retry.requestId)
            assertEquals(1L, retry.request.expectedReviewVersion)
            assertEquals(AiTimeRange(13_000L, 28_000L), retry.request.edited)
            val recovered = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id])
            assertEquals(AiTimeRange(13_000L, 28_000L), recovered.edited)
            assertEquals(2L, recovered.reviewVersion)
            assertFalse(recovered.pendingSync)
            assertEquals(0, h.vm.uiState.value.review.pendingSyncCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reviewConflictRefreshKeepsNewerCloudVersionAndNeverOverwritesIt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
            )
            settle()
            var serverReviews = emptyList<AiCloudHighlightReview>()
            cloud.getResponse = { jobId ->
                AiCallResult.Success(AiCloudReviewSnapshot(jobId, 2L, serverReviews))
            }
            cloud.putResponse = { call ->
                serverReviews = listOf(
                    AiCloudHighlightReview(
                        highlightId = call.highlightId,
                        status = AiReviewStatus.Adopted,
                        edited = AiTimeRange(20_000L, 26_000L),
                        baseResultVersion = 2L,
                        resultVersion = 2L,
                        reviewVersion = 2L,
                        updatedAtMs = 200L,
                    ),
                )
                AiCallResult.Failure(
                    AiFailure.Api(
                        409,
                        AiErrorInfo(AiErrorCodes.ReviewConflict, "审核记录已在其他设备更新", false, "req_conflict"),
                    ),
                )
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val getsBeforeSave = cloud.getCalls.size
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("12.000"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("30.000"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(1, cloud.putCalls.size)
            assertEquals(0L, cloud.putCalls.single().request.expectedReviewVersion)
            // 冲突后刷新云端，采用较新云端版本；不会重试旧本地编辑覆盖云端。
            assertEquals(getsBeforeSave + 1, cloud.getCalls.size)
            assertEquals(1, cloud.putCalls.size)
            val state = h.vm.uiState.value
            val resolved = requireNotNull(state.review.reviews[highlight.id])
            assertEquals(AiTimeRange(20_000L, 26_000L), resolved.edited)
            assertEquals(2L, resolved.reviewVersion)
            assertFalse(resolved.pendingSync)
            assertEquals(0, state.review.pendingSyncCount)
            assertTrue(state.review.error.orEmpty().contains("其他设备"))
            val saved = reviewStore.saves.lastOrNull { it.first == "job_demo" }?.second
            assertEquals(AiTimeRange(20_000L, 26_000L), saved?.firstOrNull { it.highlightId == highlight.id }?.edited)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun localPendingReviewNewerThanOlderCloudVersionIsKeptAndSynced() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
            )
            settle()
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
            reviewStore.seed(
                scope,
                "job_demo",
                AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(15_000L, 25_000L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 80L,
                        reviewVersion = 3L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-local-3",
                    ),
                ),
            )
            cloud.getResponse = { jobId ->
                AiCallResult.Success(
                    AiCloudReviewSnapshot(
                        jobId,
                        2L,
                        listOf(
                            AiCloudHighlightReview(
                                highlightId = "h1",
                                status = AiReviewStatus.Rejected,
                                edited = AiTimeRange(12_000L, 30_000L),
                                baseResultVersion = 2L,
                                resultVersion = 2L,
                                reviewVersion = 2L,
                                updatedAtMs = 50L,
                            ),
                        ),
                    ),
                )
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            assertEquals(1, cloud.putCalls.size)
            val call = cloud.putCalls.single()
            assertEquals("op-local-3", call.requestId)
            assertEquals(3L, call.request.expectedReviewVersion)
            assertEquals(AiTimeRange(15_000L, 25_000L), call.request.edited)
            val state = h.vm.uiState.value
            assertEquals(AiTimeRange(15_000L, 25_000L), state.review.reviews["h1"]?.edited)
            assertEquals(4L, state.review.reviews["h1"]?.reviewVersion)
            assertFalse(state.review.reviews["h1"]!!.pendingSync)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cloudReviewLoadingStateStaysVisibleUntilMergedReviewsAreApplied() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            val gate = CompletableDeferred<AiCallResult<AiCloudReviewSnapshot>>()
            cloud.getResponse = { gate.await() }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            assertTrue(h.vm.uiState.value.review.loading)
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            gate.complete(
                AiCallResult.Success(
                    AiCloudReviewSnapshot(
                        jobId = "job_demo",
                        resultVersion = 2L,
                        reviews = listOf(
                            AiCloudHighlightReview(
                                highlightId = "h1",
                                status = AiReviewStatus.Adopted,
                                edited = AiTimeRange(1_500L,4_500L),
                                baseResultVersion = 2L,
                                resultVersion = 2L,
                                reviewVersion = 1L,
                                updatedAtMs = 90L,
                            ),
                        ),
                    ),
                ),
            )
            settle()
            val state = h.vm.uiState.value
            assertFalse(state.review.loading)
            assertEquals(AiReviewStatus.Adopted, state.review.reviews["h1"]?.status)
            assertEquals(AiTimeRange(1_500L, 4_500L), state.review.reviews["h1"]?.edited)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun batchPendingReviewsSyncAtomicallyAndRetryWithSameIdempotencyKey() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
                fixture = twoHighlightFixture(),
            )
            settle()
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
            reviewStore.seed(
                scope,
                "job_demo",
                AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(1_500L, 4_500L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 80L,
                        reviewVersion = 2L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-local-h1",
                    ),
                    AiHighlightReview(
                        highlightId = "h2",
                        original = AiTimeRange(50_000L, 80_000L),
                        status = AiReviewStatus.Rejected,
                        sourceResultVersion = 2L,
                        updatedAtMs = 81L,
                        reviewVersion = 3L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-local-h2",
                    ),
                ),
            )
            cloud.updateOnline = false
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            assertEquals(2, h.vm.uiState.value.review.pendingSyncCount)
            val attemptsBefore = cloud.putCalls.size
            assertTrue(attemptsBefore >= 1)
            val offlineBatchKey = cloud.putCalls.first().requestId
            assertTrue(cloud.putCalls.take(attemptsBefore).all { it.requestId == offlineBatchKey })
            assertEquals(64, offlineBatchKey.length)
            assertTrue(offlineBatchKey != "op-local-h1" && offlineBatchKey != "op-local-h2")

            // 网络恢复后按相同批次幂等键重试，两条一起同步，不丢编辑范围与拒绝状态。
            cloud.updateOnline = true
            h.vm.onEvent(AiEvent.SyncJob)
            settle()
            assertEquals(attemptsBefore + 2, cloud.putCalls.size)
            val retried = cloud.putCalls.takeLast(2)
            assertEquals(setOf("h1", "h2"), retried.map { it.highlightId }.toSet())
            assertTrue(retried.all { it.requestId == offlineBatchKey })
            assertTrue(retried.all { it.request.baseResultVersion == 2L })
            assertEquals(AiTimeRange(1_500L, 4_500L), retried.first { it.highlightId == "h1" }.request.edited)
            assertEquals(AiReviewStatus.Rejected, retried.first { it.highlightId == "h2" }.request.status)
            val state = h.vm.uiState.value.review
            assertEquals(0, state.pendingSyncCount)
            assertFalse(requireNotNull(state.reviews["h1"]).pendingSync)
            assertFalse(requireNotNull(state.reviews["h2"]).pendingSync)
            assertEquals(AiTimeRange(1_500L, 4_500L), state.reviews["h1"]?.edited)
            assertEquals(AiReviewStatus.Rejected, state.reviews["h2"]?.status)
            assertEquals(3L, state.reviews["h1"]?.reviewVersion)
            assertEquals(4L, state.reviews["h2"]?.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun inFlightReviewSyncSuccessPreservesNewerLocalEditAndContinuesUpload() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val secondEntered = CompletableDeferred<Unit>()
            val releaseSecond = CompletableDeferred<Unit>()
            var callIndex = 0
            cloud.batchResponder = { call ->
                when (callIndex++) {
                    0 -> {
                        firstEntered.complete(Unit)
                        releaseFirst.await()
                    }
                    1 -> {
                        secondEntered.complete(Unit)
                        releaseSecond.await()
                    }
                }
                server.apply(call)
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()

            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("第一次审核应发出同步请求") { firstEntered.isCompleted }
            val firstPendingId = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id]?.pendingRequestId)
            assertEquals(
                AiTimeRange(1_500L, 4_500L),
                h.vm.uiState.value.review.reviews[highlight.id]?.edited,
            )
            assertEquals(1, cloud.batchCalls.size)
            val firstCall = cloud.batchCalls.single()

            // 第一次响应尚未返回时，用户再次修改为 1700–4300ms。
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("第二次本地审核应保存完成") {
                val review = h.vm.uiState.value.review.reviews[highlight.id]
                review?.edited == AiTimeRange(1_700L, 4_300L) &&
                    review.pendingSync &&
                    !h.vm.uiState.value.review.saving
            }
            val secondPendingId = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id]?.pendingRequestId)
            assertTrue("新的编辑应生成新的幂等键", secondPendingId != firstPendingId)
            assertEquals("在途期间不应发出第二次请求", 1, cloud.batchCalls.size)

            // 返回第一次同步成功响应：不得覆盖最新本地编辑，且应继续同步最新修改。
            releaseFirst.complete(Unit)
            runUntil("第一次响应后应继续同步最新修改") { secondEntered.isCompleted }
            val afterFirst = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), afterFirst.edited)
            assertEquals(AiReviewStatus.Adopted, afterFirst.status)
            assertTrue(afterFirst.pendingSync)
            assertEquals(1L, afterFirst.reviewVersion)
            assertEquals(secondPendingId, afterFirst.pendingRequestId)
            assertEquals(2, cloud.batchCalls.size)
            val secondCall = cloud.batchCalls[1]
            assertTrue("第二次请求应使用新的幂等键", secondCall.requestId != firstCall.requestId)
            val secondItem = secondCall.request.reviews.single()
            assertEquals(highlight.id, secondItem.highlightId)
            assertEquals(1L, secondItem.expectedReviewVersion)
            assertEquals(AiTimeRange(1_700L, 4_300L), secondItem.edited)
            assertEquals(AiReviewStatus.Adopted, secondItem.status)

            releaseSecond.complete(Unit)
            settle()
            val finalState = h.vm.uiState.value.review
            val finalReview = requireNotNull(finalState.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), finalReview.edited)
            assertEquals(AiReviewStatus.Adopted, finalReview.status)
            assertEquals(2L, finalReview.reviewVersion)
            assertFalse(finalReview.pendingSync)
            assertNull(finalReview.pendingRequestId)
            assertEquals(0, finalState.pendingSyncCount)
            val cloudReview = requireNotNull(server.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), cloudReview.edited)
            assertEquals(AiReviewStatus.Adopted, cloudReview.status)
            assertEquals(2L, cloudReview.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun inFlightBatchSyncPreservesEditedHighlightAndConfirmsUntouchedRejectedHighlight() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val server = ReviewServer()
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
                fixture = twoHighlightFixture(),
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
            reviewStore.seed(
                scope,
                "job_demo",
                AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(1_500L, 4_500L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 80L,
                        reviewVersion = 0L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-batch-h1",
                    ),
                    AiHighlightReview(
                        highlightId = "h2",
                        original = AiTimeRange(50_000L, 80_000L),
                        status = AiReviewStatus.Rejected,
                        sourceResultVersion = 2L,
                        updatedAtMs = 81L,
                        reviewVersion = 0L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-batch-h2",
                    ),
                ),
            )
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            runUntil("首批次同步应发出") { firstEntered.isCompleted }
            val firstCall = cloud.batchCalls.single()
            assertEquals(setOf("h1", "h2"), firstCall.request.reviews.map { it.highlightId }.toSet())

            // 批次在途期间把 h1 修改为 1700–4300ms。
            h.vm.onEvent(AiEvent.OpenReview("h1"))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("h1 的第二次本地编辑应保存") {
                val review = h.vm.uiState.value.review.reviews["h1"]
                review?.edited == AiTimeRange(1_700L, 4_300L) &&
                    review.pendingSync &&
                    !h.vm.uiState.value.review.saving
            }
            val newH1RequestId = requireNotNull(h.vm.uiState.value.review.reviews["h1"]?.pendingRequestId)
            assertTrue(newH1RequestId != "op-batch-h1")

            releaseFirst.complete(Unit)
            settle()
            assertEquals(2, cloud.batchCalls.size)
            val secondItem = cloud.batchCalls[1].request.reviews.singleOrNull()
                ?: throw AssertionError("第二次请求应仅包含 h1：${cloud.batchCalls[1].request.reviews.map { it.highlightId }}")
            assertEquals("h1", secondItem.highlightId)
            assertEquals(1L, secondItem.expectedReviewVersion)
            assertEquals(AiTimeRange(1_700L, 4_300L), secondItem.edited)
            val state = h.vm.uiState.value.review
            assertEquals(0, state.pendingSyncCount)
            val h1 = requireNotNull(state.reviews["h1"])
            assertEquals(AiTimeRange(1_700L, 4_300L), h1.edited)
            assertEquals(2L, h1.reviewVersion)
            assertFalse(h1.pendingSync)
            val h2 = requireNotNull(state.reviews["h2"])
            assertEquals(AiReviewStatus.Rejected, h2.status)
            assertNull(h2.edited)
            assertEquals(1L, h2.reviewVersion)
            assertFalse(h2.pendingSync)
            assertEquals(AiTimeRange(1_700L, 4_300L), server.reviews["h1"]?.edited)
            assertEquals(2L, server.reviews["h1"]?.reviewVersion)
            assertEquals(AiReviewStatus.Rejected, server.reviews["h2"]?.status)
            assertEquals(1L, server.reviews["h2"]?.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun inFlightReviewSyncPreservesStatusChangeFromAdoptToReject() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("接受请求应发出") { firstEntered.isCompleted }

            // 第一次请求返回前，用户把该高光改为拒绝。
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.SaveReviewReject)
            runUntil("拒绝状态应保存到本地") {
                val review = h.vm.uiState.value.review.reviews[highlight.id]
                review?.status == AiReviewStatus.Rejected &&
                    review.pendingSync &&
                    !h.vm.uiState.value.review.saving
            }
            val rejectedEdited = h.vm.uiState.value.review.reviews[highlight.id]?.edited
            releaseFirst.complete(Unit)
            settle()
            val state = h.vm.uiState.value.review
            assertEquals(0, state.pendingSyncCount)
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiReviewStatus.Rejected, local.status)
            assertEquals(rejectedEdited, local.edited)
            assertEquals(2L, local.reviewVersion)
            assertFalse(local.pendingSync)
            assertEquals(2, cloud.batchCalls.size)
            assertEquals(AiReviewStatus.Adopted, cloud.batchCalls[0].request.reviews.single().status)
            assertEquals(AiReviewStatus.Rejected, cloud.batchCalls[1].request.reviews.single().status)
            assertEquals(1L, cloud.batchCalls[1].request.reviews.single().expectedReviewVersion)
            val cloudReview = requireNotNull(server.reviews[highlight.id])
            assertEquals(AiReviewStatus.Rejected, cloudReview.status)
            assertEquals(rejectedEdited, cloudReview.edited)
            assertEquals(2L, cloudReview.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun accountSwitchDuringReviewSyncDiscardsLateResponseAndClearsAttempts() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("同步请求应发出") { firstEntered.isCompleted }

            h.vm.onEvent(AiEvent.Logout)
            settle()
            h.vm.onEvent(AiEvent.OpenLogin)
            h.vm.onEvent(AiEvent.UsernameChanged("other"))
            h.vm.onEvent(AiEvent.PasswordChanged("secret"))
            h.vm.onEvent(AiEvent.StartLogin)
            settle()
            assertEquals("other", h.vm.uiState.value.activeScope?.account)
            assertNull(h.vm.uiState.value.job.jobId)

            releaseFirst.complete(Unit)
            settle()
            val after = h.vm.uiState.value
            assertEquals("other", after.activeScope?.account)
            assertNull(after.job.jobId)
            assertNull(after.job.result)
            assertTrue(after.review.reviews.isEmpty())
            assertEquals(0, after.review.pendingSyncCount)
            assertEquals(1, cloud.batchCalls.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun timeoutAfterServerWriteThenNewEditRebasesAndSyncsLatestRange() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstApplied = CompletableDeferred<Unit>()
            var first = true
            cloud.batchResponder = { call ->
                val result = server.apply(call)
                if (first) {
                    first = false
                    firstApplied.complete(Unit)
                    AiCallResult.Failure(AiFailure.Network("timeout"))
                } else {
                    result
                }
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("超时请求应已写入服务端并返回失败") {
                firstApplied.isCompleted &&
                    h.vm.uiState.value.review.reviews[highlight.id]?.pendingSync == true &&
                    !h.vm.uiState.value.review.saving
            }
            repeat(5) { runCurrent() }
            val afterTimeout = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id])
            assertTrue(afterTimeout.pendingSync)
            assertEquals(AiTimeRange(1_500L, 4_500L), afterTimeout.edited)
            assertEquals(0L, afterTimeout.reviewVersion)
            assertEquals(1L, server.reviews[highlight.id]?.reviewVersion)

            // 超时后用户继续编辑为 1700–4300ms：不能因冲突刷新被旧云端值覆盖。
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(3, cloud.batchCalls.size)
            assertEquals(1_700L, cloud.batchCalls[1].request.reviews.single().edited?.startMs)
            assertEquals(0L, cloud.batchCalls[1].request.reviews.single().expectedReviewVersion)
            assertEquals(1_700L, cloud.batchCalls[2].request.reviews.single().edited?.startMs)
            assertEquals(4_300L, cloud.batchCalls[2].request.reviews.single().edited?.endMs)
            assertEquals(1L, cloud.batchCalls[2].request.reviews.single().expectedReviewVersion)
            val state = h.vm.uiState.value.review
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), local.edited)
            assertEquals(AiReviewStatus.Adopted, local.status)
            assertEquals(2L, local.reviewVersion)
            assertFalse(local.pendingSync)
            assertEquals(0, state.pendingSyncCount)
            assertNull(state.error)
            val cloudReview = requireNotNull(server.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), cloudReview.edited)
            assertEquals(2L, cloudReview.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun lostBatchResponseWithChangedPendingSetRecoversWithoutLosingEditsOrReject() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val reviewStore = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = reviewStore,
                fixture = twoHighlightFixture(),
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            var loseResponse = true
            cloud.batchResponder = { call ->
                val result = server.apply(call)
                if (loseResponse) {
                    AiCallResult.Failure(AiFailure.Network("response lost"))
                } else {
                    result
                }
            }
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
            reviewStore.seed(
                scope,
                "job_demo",
                AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(1_500L, 4_500L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 80L,
                        reviewVersion = 0L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-lost-h1",
                    ),
                    AiHighlightReview(
                        highlightId = "h2",
                        original = AiTimeRange(50_000L, 80_000L),
                        status = AiReviewStatus.Rejected,
                        sourceResultVersion = 2L,
                        updatedAtMs = 81L,
                        reviewVersion = 0L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-lost-h2",
                    ),
                ),
            )
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            runUntil("响应丢失后服务端应已写入两条审核") {
                server.reviews.size == 2 &&
                    h.vm.uiState.value.review.pendingSyncCount == 2
            }
            repeat(5) { runCurrent() }
            assertEquals(2, h.vm.uiState.value.review.pendingSyncCount)
            assertTrue("响应丢失后不应清除本地待同步", cloud.batchCalls.isNotEmpty())
            assertEquals(1L, server.reviews["h1"]?.reviewVersion)
            assertEquals(1L, server.reviews["h2"]?.reviewVersion)
            val callsBeforeEdit = cloud.batchCalls.size
            val firstBatch = cloud.batchCalls.first()

            // 响应丢失后待同步集合变化：h1 再次修改，生成新的批次键。
            loseResponse = false
            h.vm.onEvent(AiEvent.OpenReview("h1"))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            val newCalls = cloud.batchCalls.drop(callsBeforeEdit)
            assertEquals(2, newCalls.size)
            val changedBatch = newCalls[0]
            val finalCall = newCalls[1]
            assertTrue("待同步集合变化应生成不同批次键", changedBatch.requestId != firstBatch.requestId)
            assertEquals(2, changedBatch.request.reviews.size)
            assertEquals(AiReviewStatus.Adopted, changedBatch.request.reviews.first { it.highlightId == "h1" }.status)
            assertEquals("h1", finalCall.request.reviews.single().highlightId)
            assertEquals(1L, finalCall.request.reviews.single().expectedReviewVersion)
            assertEquals(AiTimeRange(1_700L, 4_300L), finalCall.request.reviews.single().edited)
            val state = h.vm.uiState.value.review
            assertEquals(0, state.pendingSyncCount)
            val h1 = requireNotNull(state.reviews["h1"])
            assertEquals(AiTimeRange(1_700L, 4_300L), h1.edited)
            assertEquals(AiReviewStatus.Adopted, h1.status)
            assertEquals(2L, h1.reviewVersion)
            assertFalse(h1.pendingSync)
            val h2 = requireNotNull(state.reviews["h2"])
            assertEquals(AiReviewStatus.Rejected, h2.status)
            assertNull(h2.edited)
            assertEquals(1L, h2.reviewVersion)
            assertFalse(h2.pendingSync)
            assertEquals(AiTimeRange(1_700L, 4_300L), server.reviews["h1"]?.edited)
            assertEquals(2L, server.reviews["h1"]?.reviewVersion)
            assertEquals(AiReviewStatus.Rejected, server.reviews["h2"]?.status)
            assertEquals(1L, server.reviews["h2"]?.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t01FirstCloudSuccessWhileSecondLocalSavePendingKeepsLatestReview() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("第一次同步请求应发出") { firstEntered.isCompleted }
            val firstPendingId = requireNotNull(h.vm.uiState.value.review.reviews[highlight.id]?.pendingRequestId)

            val secondSaveEntered = CompletableDeferred<Unit>()
            val releaseSecondSave = CompletableDeferred<Unit>()
            store.saveEntered = secondSaveEntered
            store.saveGate = releaseSecondSave
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("第二次本地保存应挂起") { secondSaveEntered.isCompleted }
            store.saveEntered = null
            store.saveGate = null

            // 第二次本地保存尚未完成时释放第一次云端响应。
            releaseFirst.complete(Unit)
            repeat(20) { runCurrent() }
            assertTrue("第一次响应不得提前完成本地保存", h.vm.uiState.value.review.saving)
            assertEquals(AiScreen.Review, h.vm.uiState.value.screen)
            assertEquals(firstPendingId, h.vm.uiState.value.review.reviews[highlight.id]?.pendingRequestId)
            assertEquals(1, cloud.batchCalls.size)

            releaseSecondSave.complete(Unit)
            settle()
            val state = h.vm.uiState.value.review
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), local.edited)
            assertEquals(AiReviewStatus.Adopted, local.status)
            assertEquals(2L, local.reviewVersion)
            assertFalse(local.pendingSync)
            assertNull(local.pendingRequestId)
            assertEquals(0, state.pendingSyncCount)
            assertNull(state.error)
            val persisted = store.saves.last().second.first { it.highlightId == highlight.id }
            assertEquals(AiTimeRange(1_700L, 4_300L), persisted.edited)
            assertFalse(persisted.pendingSync)
            assertEquals(2L, persisted.reviewVersion)
            assertEquals(2, cloud.batchCalls.size)
            assertEquals(0L, cloud.batchCalls[0].request.reviews.single().expectedReviewVersion)
            assertEquals(1L, cloud.batchCalls[1].request.reviews.single().expectedReviewVersion)
            assertEquals(AiTimeRange(1_700L, 4_300L), cloud.batchCalls[1].request.reviews.single().edited)
            val cloudReview = requireNotNull(server.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), cloudReview.edited)
            assertEquals(2L, cloudReview.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t02CloudMergePersistInterleavedWithNewerLocalSaveKeepsLatestIntent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("第一次云端请求应发出") { firstEntered.isCompleted }

            // 挂起第一次云端响应合并后的本地持久化，同时发起新的本地审核保存。
            val mergeSaveEntered = CompletableDeferred<Unit>()
            val releaseMergeSave = CompletableDeferred<Unit>()
            store.saveEntered = mergeSaveEntered
            store.saveGate = releaseMergeSave
            releaseFirst.complete(Unit)
            runUntil("云端合并持久化应进入磁盘保存") { mergeSaveEntered.isCompleted }
            store.saveEntered = null
            store.saveGate = null
            val callsWhileMergePersist = store.saveCalls

            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            repeat(20) { runCurrent() }
            assertTrue(h.vm.uiState.value.review.saving)
            assertEquals("新保存必须等待云端合并持久化完成", callsWhileMergePersist, store.saveCalls)

            releaseMergeSave.complete(Unit)
            settle()
            val state = h.vm.uiState.value.review
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), local.edited)
            assertEquals(AiReviewStatus.Adopted, local.status)
            assertEquals(2L, local.reviewVersion)
            assertFalse(local.pendingSync)
            assertNull(state.error)
            val persisted = store.saves.last().second.first { it.highlightId == highlight.id }
            assertEquals(AiTimeRange(1_700L, 4_300L), persisted.edited)
            assertFalse(persisted.pendingSync)
            assertEquals(2L, persisted.reviewVersion)
            assertEquals(AiTimeRange(1_700L, 4_300L), server.reviews[highlight.id]?.edited)
            assertEquals(2L, server.reviews[highlight.id]?.reviewVersion)
            assertEquals(2, cloud.batchCalls.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t03StatusChangeFromAdoptToRejectWhileLocalSavePendingUsesLatestIntent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            cloud.batchResponder = { call -> server.apply(call) }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            val firstSaveEntered = CompletableDeferred<Unit>()
            val releaseFirstSave = CompletableDeferred<Unit>()
            store.saveEntered = firstSaveEntered
            store.saveGate = releaseFirstSave
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("接受保存应挂起") { firstSaveEntered.isCompleted }
            store.saveEntered = null
            store.saveGate = null
            assertEquals(1, store.saveCalls)

            // 本地保存未完成时把状态改为拒绝。
            h.vm.onEvent(AiEvent.SaveReviewReject)
            repeat(20) { runCurrent() }
            assertEquals("新保存应等待前一次本地保存完成", 1, store.saveCalls)

            releaseFirstSave.complete(Unit)
            settle()
            val state = h.vm.uiState.value.review
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiReviewStatus.Rejected, local.status)
            assertFalse(local.pendingSync)
            assertEquals(1L, local.reviewVersion)
            assertEquals(0, state.pendingSyncCount)
            assertNull(state.error)
            val persisted = store.saves.last().second.first { it.highlightId == highlight.id }
            assertEquals(AiReviewStatus.Rejected, persisted.status)
            assertFalse(persisted.pendingSync)
            assertTrue("旧接受保存不得在最新拒绝后继续发起云端同步或覆盖", cloud.batchCalls.isNotEmpty())
            assertEquals(AiReviewStatus.Rejected, cloud.batchCalls.last().request.reviews.single().status)
            assertEquals(AiReviewStatus.Rejected, server.reviews[highlight.id]?.status)
            assertEquals(1L, server.reviews[highlight.id]?.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t04BatchSyncInFlightSavingNewHighlightReviewContinuesAndPreservesBoth() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
                fixture = twoHighlightFixture(),
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            var first = true
            cloud.batchResponder = { call ->
                if (first) {
                    first = false
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                server.apply(call)
            }
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "demo")
            store.seed(
                scope,
                "job_demo",
                AiSourceIdentity("asset-1", "demo-fingerprint", 901_000L),
                listOf(
                    AiHighlightReview(
                        highlightId = "h1",
                        original = AiTimeRange(11_000L, 41_000L),
                        edited = AiTimeRange(1_500L, 4_500L),
                        status = AiReviewStatus.Adopted,
                        sourceResultVersion = 2L,
                        updatedAtMs = 80L,
                        reviewVersion = 0L,
                        baseResultVersion = 2L,
                        pendingSync = true,
                        pendingRequestId = "op-t04-h1",
                    ),
                ),
            )
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            runUntil("批量同步请求应发出") { firstEntered.isCompleted }
            assertEquals(
                listOf("h1"),
                cloud.batchCalls.single().request.reviews.map { it.highlightId },
            )

            // 批量审查请求在途期间保存另一条新的审核记录（h2 拒绝）。
            val saveEntered = CompletableDeferred<Unit>()
            val releaseSave = CompletableDeferred<Unit>()
            store.saveEntered = saveEntered
            store.saveGate = releaseSave
            h.vm.onEvent(AiEvent.OpenReview("h2"))
            settle()
            h.vm.onEvent(AiEvent.SaveReviewReject)
            runUntil("h2 本地保存应挂起") { saveEntered.isCompleted }
            store.saveEntered = null
            store.saveGate = null
            releaseFirst.complete(Unit)
            repeat(20) { runCurrent() }
            assertEquals("h2 保存完成前不应提前响应批量请求", 1, cloud.batchCalls.size)
            assertTrue(h.vm.uiState.value.review.saving)

            releaseSave.complete(Unit)
            settle()
            val state = h.vm.uiState.value.review
            assertEquals(0, state.pendingSyncCount)
            val h1 = requireNotNull(state.reviews["h1"])
            assertEquals(AiTimeRange(1_500L, 4_500L), h1.edited)
            assertEquals(1L, h1.reviewVersion)
            assertFalse(h1.pendingSync)
            val h2 = requireNotNull(state.reviews["h2"])
            assertEquals(AiReviewStatus.Rejected, h2.status)
            assertEquals(1L, h2.reviewVersion)
            assertFalse(h2.pendingSync)
            assertEquals(2, cloud.batchCalls.size)
            assertEquals("h2", cloud.batchCalls[1].request.reviews.single().highlightId)
            assertEquals(AiReviewStatus.Rejected, cloud.batchCalls[1].request.reviews.single().status)
            assertEquals(AiTimeRange(1_500L, 4_500L), server.reviews["h1"]?.edited)
            assertEquals(AiReviewStatus.Rejected, server.reviews["h2"]?.status)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t05LocalSaveFailureKeepsConsistentStateAndRetrySucceeds() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            cloud.batchResponder = { call -> server.apply(call) }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            store.saveFailure = IllegalStateException("disk full")
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("本地保存失败应显示错误") {
                !h.vm.uiState.value.review.saving && h.vm.uiState.value.review.error != null
            }
            assertEquals(AiScreen.Review, h.vm.uiState.value.screen)
            assertEquals("无法保存审核记录，请重试", h.vm.uiState.value.review.error)
            assertEquals(1, store.saveCalls)
            assertTrue(store.saves.isEmpty())
            assertTrue(cloud.batchCalls.isEmpty())
            assertEquals(0, h.vm.uiState.value.review.pendingSyncCount)
            assertFalse(h.vm.uiState.value.review.reviews[highlight.id]?.pendingSync == true)

            // 清除故障后重试：应正常保存并同步。
            store.saveFailure = null
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            assertEquals(AiScreen.Results, h.vm.uiState.value.screen)
            val state = h.vm.uiState.value.review
            val local = requireNotNull(state.reviews[highlight.id])
            assertEquals(AiTimeRange(1_500L, 4_500L), local.edited)
            assertEquals(AiReviewStatus.Adopted, local.status)
            assertFalse(local.pendingSync)
            assertEquals(1L, local.reviewVersion)
            assertNull(state.error)
            val persisted = store.saves.last().second.first { it.highlightId == highlight.id }
            assertEquals(AiTimeRange(1_500L, 4_500L), persisted.edited)
            assertFalse(persisted.pendingSync)
            assertEquals(1L, server.reviews[highlight.id]?.reviewVersion)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t06AccountSwitchWhileLocalSavePendingDoesNotPolluteNewAccount() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val h = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            cloud.batchResponder = { call -> server.apply(call) }
            h.assets.nextFingerprint = "demo-fingerprint"
            reachResults(h)
            val highlight = h.vm.uiState.value.job.result!!.highlights.first()
            val saveEntered = CompletableDeferred<Unit>()
            val releaseSave = CompletableDeferred<Unit>()
            store.saveEntered = saveEntered
            store.saveGate = releaseSave
            h.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            h.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            h.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            h.vm.onEvent(AiEvent.SaveReviewAdopt)
            runUntil("本地保存应挂起") { saveEntered.isCompleted }
            store.saveEntered = null
            store.saveGate = null

            h.vm.onEvent(AiEvent.Logout)
            settle()
            h.vm.onEvent(AiEvent.OpenLogin)
            h.vm.onEvent(AiEvent.UsernameChanged("other"))
            h.vm.onEvent(AiEvent.PasswordChanged("secret"))
            h.vm.onEvent(AiEvent.StartLogin)
            settle()
            assertEquals("other", h.vm.uiState.value.activeScope?.account)

            releaseSave.complete(Unit)
            settle()
            val after = h.vm.uiState.value
            assertEquals("other", after.activeScope?.account)
            assertNull(after.job.jobId)
            assertNull(after.job.result)
            assertTrue(after.review.reviews.isEmpty())
            assertEquals(0, after.review.pendingSyncCount)
            assertNull(after.review.error)
            assertTrue(cloud.batchCalls.isEmpty())
            val scopeOther = AiAccountScope.of(requireNotNull(AiServiceAddress.parse(serverInput)), "other")
            assertTrue(store.load(scopeOther, "job_demo") is AiHighlightReviewLoad.Missing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun t07RecreatedViewModelRestoresLatestPersistedReviewAfterSync() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            lateinit var cloud: CloudReviewRepository
            val store = FakeReviewStore()
            val server = ReviewServer()
            val first = newHarness(
                wrapRepository = { base -> CloudReviewRepository(base).also { cloud = it } },
                reviewStore = store,
            )
            settle()
            cloud.getResponse = { AiCallResult.Success(server.snapshot()) }
            cloud.batchResponder = { call -> server.apply(call) }
            first.assets.nextFingerprint = "demo-fingerprint"
            reachResults(first)
            val highlight = first.vm.uiState.value.job.result!!.highlights.first()
            first.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            first.vm.onEvent(AiEvent.ReviewStartChanged("1.500"))
            first.vm.onEvent(AiEvent.ReviewEndChanged("4.500"))
            first.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            first.vm.onEvent(AiEvent.OpenReview(highlight.id))
            settle()
            first.vm.onEvent(AiEvent.ReviewStartChanged("1.700"))
            first.vm.onEvent(AiEvent.ReviewEndChanged("4.300"))
            first.vm.onEvent(AiEvent.SaveReviewAdopt)
            settle()
            val persisted = store.saves.last().second.first { it.highlightId == highlight.id }
            assertEquals(AiTimeRange(1_700L, 4_300L), persisted.edited)
            assertEquals(2L, persisted.reviewVersion)
            assertFalse(persisted.pendingSync)

            val second = newHarness(
                savedState = first.savedState,
                existingRepository = first.baseRepository,
                uploadStore = first.uploadStore,
                guardStore = first.guardStore,
                reviewStore = store,
                assets = first.assets,
            )
            settle()
            val restored = second.vm.uiState.value.review
            val restoredReview = requireNotNull(restored.reviews[highlight.id])
            assertEquals(AiTimeRange(1_700L, 4_300L), restoredReview.edited)
            assertEquals(AiReviewStatus.Adopted, restoredReview.status)
            assertEquals(2L, restoredReview.reviewVersion)
            assertFalse(restoredReview.pendingSync)
            assertEquals(0, restored.pendingSyncCount)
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

    private class FakeReviewStore : AiHighlightReviewStore {
        private data class Entry(
            val source: AiSourceIdentity,
            val reviews: List<AiHighlightReview>,
            val danmaku: com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku.Inline?,
        )

        private val byScope = mutableMapOf<String, MutableMap<String, Entry>>()
        var unreadable = false
        var saveCalls = 0
        var saveGate: CompletableDeferred<Unit>? = null
        var saveEntered: CompletableDeferred<Unit>? = null
        var saveFailure: Exception? = null
        val saves = mutableListOf<Pair<String, List<AiHighlightReview>>>()
        val savedDanmaku = mutableListOf<com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku.Inline?>()

        private fun key(scope: AiAccountScope): String = "${scope.server.baseUrl}\n${scope.account}"

        fun seed(
            scope: AiAccountScope,
            jobId: String,
            source: AiSourceIdentity,
            reviews: List<AiHighlightReview>,
        ) {
            byScope.getOrPut(key(scope)) { mutableMapOf() }[jobId] = Entry(source, reviews, null)
        }

        override suspend fun load(scope: AiAccountScope, jobId: String): AiHighlightReviewLoad {
            if (unreadable) return AiHighlightReviewLoad.Unreadable
            val entry = byScope[key(scope)]?.get(jobId) ?: return AiHighlightReviewLoad.Missing
            return AiHighlightReviewLoad.Found(entry.source, entry.reviews, entry.danmaku)
        }

        override suspend fun save(
            scope: AiAccountScope,
            jobId: String,
            source: AiSourceIdentity,
            reviews: List<AiHighlightReview>,
            danmaku: com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku.Inline?,
        ) {
            saveCalls++
            val entered = saveEntered
            val gate = saveGate
            entered?.complete(Unit)
            gate?.await()
            saveFailure?.let { throw it }
            byScope.getOrPut(key(scope)) { mutableMapOf() }[jobId] = Entry(source, reviews, danmaku)
            saves += jobId to reviews
            savedDanmaku += danmaku
        }
    }

    private class FakeClipExports : AiClipExports {
        private val flow = MutableStateFlow<AiClipExportQueue?>(null)
        override val state: StateFlow<AiClipExportQueue?> = flow
        val restored = mutableListOf<String>()
        val prepared = mutableListOf<AiClipSnapshot>()
        var preparationOverride: ((List<AiClipSnapshot>) -> AiClipExportPreparation)? = null
        data class StartCall(val jobId: String, val clips: List<AiClipSnapshot>, val acceptWarning: Boolean)
        val starts = mutableListOf<StartCall>()
        var startError: Exception? = null
        var cancelCalls = 0
        val retries = mutableListOf<String?>()
        var restoreQueue: AiClipExportQueue? = null

        override suspend fun restore(scope: AiAccountScope, jobId: String) {
            restored += jobId
            flow.value = restoreQueue
        }

        override suspend fun prepare(
            scope: AiAccountScope,
            jobId: String,
            clips: List<AiClipSnapshot>,
        ): AiClipExportPreparation {
            prepared += clips
            preparationOverride?.let { return it(clips) }
            return AiClipExportPreparation(
                clips = clips.map { clip ->
                    AiClipPrepared(
                        clip = clip,
                        allowed = true,
                        durationMs = clip.range.durationMs,
                        outputWidth = clip.style.size.width,
                        outputHeight = clip.style.size.height,
                        frameRateFps = clip.frameRateFps,
                        audio = com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original,
                        mode = clip.mode,
                    )
                },
            )
        }

        override suspend fun start(
            scope: AiAccountScope,
            jobId: String,
            clips: List<AiClipSnapshot>,
            acceptWarning: Boolean,
        ) {
            startError?.let { throw it }
            starts += StartCall(jobId, clips, acceptWarning)
            flow.value = AiClipExportQueue(
                jobId = jobId,
                warningAccepted = acceptWarning,
                items = clips.map { AiClipExportItem(it, status = AiClipExportStatus.Running, progress = 10, updatedAtMs = 1L) },
                updatedAtMs = 1L,
            )
        }

        override suspend fun cancel() {
            cancelCalls++
        }

        override suspend fun retry(clipId: String?) {
            retries += clipId
        }

        fun emit(queue: AiClipExportQueue?) {
            flow.value = queue
        }
    }

    private class RecordingUploads(
        private val delegate: AiAudioUploads,
        private val recorded: MutableList<Boolean> = mutableListOf(),
        private val resumed: MutableList<String> = mutableListOf(),
        private val restored: MutableList<Unit> = mutableListOf(),
    ) : AiAudioUploads by delegate {
        override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean): AiUploadTaskStart {
            recorded += forceNew
            return delegate.submit(request, forceNew)
        }

        override suspend fun resume(taskId: String): Boolean {
            resumed += taskId
            return delegate.resume(taskId)
        }

        override suspend fun restore(): List<AiUploadTaskState> {
            restored += Unit
            return delegate.restore()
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
        var nextJobSnapshot: CompletableDeferred<AiJobSnapshot>? = null
        var snapshotEntered: CompletableDeferred<Unit>? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                val pending = gate
                if (pending != null) {
                    gate = null
                    return pending.await()
                }
                return delegate.syncJob(jobId)
            }

            override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
                val entered = snapshotEntered
                val pending = nextJobSnapshot
                if (pending != null) {
                    entered?.complete(Unit)
                    nextJobSnapshot = null
                    return pending.await()
                }
                return delegate.jobSnapshot(jobId)
            }
        }
    }

    private class GatedSnapshotRepository {
        var snapshotEntered: CompletableDeferred<Unit>? = null
        var snapshotGate: CompletableDeferred<AiJobSnapshot>? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
                val pending = snapshotGate
                if (pending != null) {
                    snapshotGate = null
                    snapshotEntered?.complete(Unit)
                    return pending.await()
                }
                return delegate.jobSnapshot(jobId)
            }
        }
    }

    private class PaidScanRepository {
        data class Call(val operationId: String, val request: AiReanalysisRequest)
        val calls = mutableListOf<Call>()
        var requirePaidWhenNotAllowed = false
        var failNext: AiFailure? = null
        var overrideNextSync: AiJobSnapshot? = null

        fun attach(delegate: AiRepository): AiRepository = object : AiRepository by delegate {
            override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
                val override = overrideNextSync
                if (override != null) {
                    overrideNextSync = null
                    return AiCallResult.Success(override)
                }
                return delegate.syncJob(jobId)
            }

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
        var downloadable = false
        var taskIdValue: String? = null
        var reusableAssetIdValue: String? = null
        var resolveResult: suspend (String) -> ReplayMediaSource = { error("not used") }
        val submitted = mutableListOf<ReplayMediaSource>()
        val startedTasks = mutableListOf<ReplayMediaSource>()
        var submitCalls = 0
        val cancelled = mutableListOf<String>()
        val discarded = mutableListOf<String>()
        override fun downloadable(address: String): Boolean = downloadable
        override fun taskId(address: String): String? = taskIdValue
        override suspend fun reusableAssetId(address: String): String? = reusableAssetIdValue
        override suspend fun resolve(address: String): ReplayMediaSource = resolveResult(address)
        override suspend fun submit(source: ReplayMediaSource) {
            submitCalls += 1
            val current = mutable.value
            val targetId = taskIdValue ?: "replay-task"
            if (current is ReplayDownloadState.Working && current.id == targetId && !current.cancelling) {
                return
            }
            submitted += source
            startedTasks += source
            mutable.value = ReplayDownloadState.Working(
                id = targetId,
                source = source,
                progress = ReplayDownloadProgress(ReplayDownloadStage.Preparing),
            )
        }

        fun startFromOtherEntry(source: ReplayMediaSource) {
            val media = source
            startedTasks += media
            mutable.value = ReplayDownloadState.Working(
                id = taskIdValue ?: "replay-task",
                source = media,
                progress = ReplayDownloadProgress(ReplayDownloadStage.Preparing),
            )
        }
        override fun cancel(id: String) {
            cancelled += id
        }
        override suspend fun discard(id: String) {
            discarded += id
        }
        override suspend fun restore() = Unit
        fun emit(state: ReplayDownloadState) {
            mutable.value = state
        }
    }

    private class FakeVideoAssets : VideoAssets {
        var publishedFingerprint: String? = null
        override suspend fun replayFingerprint(asset: VideoAsset, displayName: String) =
            publishedFingerprint.takeIf { displayName == "直播回放" }

        private val store = LinkedHashMap<String, VideoAsset>()
        private var counter = 0
        val unavailable = mutableSetOf<String>()
        var nextFingerprint: String? = null
        var nextHasAudio = true
        var nextDisplayName = "直播回放"
        var importCalls = 0

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset {
            importCalls += 1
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
                    displayName = nextDisplayName,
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

        override suspend fun findReusableBySourceId(sourceId: String): VideoAsset? =
            store.values.firstOrNull { it.sourceId == sourceId && it.available }

        fun addReusable(id: String, sourceId: String): VideoAsset {
            val asset = VideoAsset(
                id = id,
                fingerprint = "fp-$id",
                access = VideoAssetAccess.File("/tmp/$id.mp4"),
                metadata = VideoMetadata(
                    displayName = nextDisplayName,
                    durationUs = 901_000_000L,
                    rotationDegrees = 0,
                    displayWidth = 1080,
                    displayHeight = 1920,
                    frameRate = 30f,
                    containerMime = "video/mp4",
                    videoMime = VideoMetadata.MIME_VIDEO_AVC,
                    audioMime = VideoMetadata.MIME_AUDIO_AAC,
                    hasAudio = true,
                    sizeBytes = 123_456_789L,
                    hdr = false,
                    seekable = true,
                    modifiedMs = 0L,
                ),
                sourceId = sourceId,
            )
            store[id] = asset
            return asset
        }

        fun changeFingerprint(id: String, fingerprint: String) {
            store[id]?.let { store[id] = it.copy(fingerprint = fingerprint) }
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

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value
}
