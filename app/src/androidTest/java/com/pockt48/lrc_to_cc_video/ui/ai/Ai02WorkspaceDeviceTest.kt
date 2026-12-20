package com.pockt48.lrc_to_cc_video.ui.ai

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.Ai02RepositoryFiles
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.DeviceScriptedAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiSourceRegistry
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiUploadStore
import com.pockt48.lrc_to_cc_video.data.ai.loadDeviceAiExamples
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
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
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-02 真机验收（ViewModel + 生产 Repository + 真实文件存储）：
 * 断网冷启动只读打开缓存、能力门禁、章节/高光原片定位目标、前后台切换、退出与账号切换隔离、
 * 缓存缺失与未授权时不展示假结果、不隐式发起付费操作。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai02WorkspaceDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val examples = loadDeviceAiExamples(context)
    private val server = requireNotNull(AiServiceAddress.parse("https://device.test"))
    private val now = 1_800_000_000_000L

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(message: String, timeoutMs: Long = 15_000L, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (predicate()) return
            SystemClock.sleep(40)
        }
        throw AssertionError("$message（超时 ${timeoutMs}ms）")
    }

    private fun <T> AiCallResult<T>.value(): T = when (this) {
        is AiCallResult.Success -> value
        is AiCallResult.Failure -> error("期望成功，实际失败：$failure")
    }

    private fun asset(id: String = "asset-1"): VideoAsset = VideoAsset(
        id = id,
        fingerprint = "device-fingerprint-$id",
        access = VideoAssetAccess.Uri("content://device/video/$id"),
        metadata = VideoMetadata(
            displayName = "设备验收原片.mp4",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 540,
            displayHeight = 960,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 100L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private class StaticVideoAssets(private val assets: List<VideoAsset>) : VideoAssets {
        override suspend fun verify(id: String): VideoAsset? = assets.firstOrNull { it.id == id }
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            assets.firstOrNull() ?: error("未配置测试素材")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            assets.firstOrNull() ?: error("未配置测试素材")
        override suspend fun remove(id: String) = Unit
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("测试未使用")
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String): VideoLease? = null
    }

    private class StubReplayDownloads : ReplayDownloads {
        override fun downloadable(address: String): Boolean = false
        override fun taskId(address: String): String? = null
        override suspend fun resolve(address: String): ReplayMediaSource = error("测试未使用")
        override suspend fun submit(source: ReplayMediaSource) = Unit
        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) = Unit
        override val state: StateFlow<ReplayDownloadState> = MutableStateFlow(ReplayDownloadState.Idle)
        override suspend fun restore() = Unit
    }

    private class StubClipExports : AiClipExports {
        override val state: StateFlow<AiClipExportQueue?> = MutableStateFlow(null)
        val prepared = mutableListOf<List<AiClipSnapshot>>()
        override suspend fun restore(scope: AiAccountScope, jobId: String) = Unit
        override suspend fun prepare(scope: AiAccountScope, jobId: String, clips: List<AiClipSnapshot>): AiClipExportPreparation {
            prepared += clips
            return AiClipExportPreparation()
        }
        override suspend fun start(
            scope: AiAccountScope,
            jobId: String,
            clips: List<AiClipSnapshot>,
            acceptWarning: Boolean,
        ) = Unit
        override suspend fun cancel() = Unit
        override suspend fun retry(clipId: String?) = Unit
    }

    private data class Harness(
        val repository: DefaultAiRepository,
        val api: DeviceScriptedAiMobileApi,
        val vm: AiWorkspaceViewModel,
        val uploadScope: CoroutineScope,
        val uploads: FakeAiAudioUploads,
        val files: Ai02RepositoryFiles,
        val reviews: FileAiHighlightReviewStore,
    )

    private fun buildHarness(
        files: Ai02RepositoryFiles,
        api: DeviceScriptedAiMobileApi,
        savedState: SavedStateHandle,
        assets: List<VideoAsset>,
    ): Harness {
        val repository = files.repository(api, now = { now })
        val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val uploads = FakeAiAudioUploads(repository, uploadScope, stepDelayMs = 0, store = FakeAiUploadStore())
        val reviews = FileAiHighlightReviewStore(File(files.root, "reviews"), Dispatchers.IO)
        val runtime = AiRuntimeConfig(
            fakeMode = false,
            productionEnabled = true,
            danmakuSnapshot = null,
            newOperationId = { UUID.randomUUID().toString() },
        )
        lateinit var vm: AiWorkspaceViewModel
        onMain {
            vm = AiWorkspaceViewModel(
                repository = repository,
                uploads = uploads,
                assets = StaticVideoAssets(assets),
                replayDownloads = StubReplayDownloads(),
                runtime = runtime,
                savedState = savedState,
                reanalysisGuards = InMemoryAiReanalysisGuardStore(),
                reviews = reviews,
                clipExports = StubClipExports(),
            )
        }
        return Harness(repository, api, vm, uploadScope, uploads, files, reviews)
    }

    private fun seedOnlineCache(files: Ai02RepositoryFiles): DeviceScriptedAiMobileApi {
        val api = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
            jobOwner["job_demo"] = "alice"
            statusByJob["job_demo"] = examples.statusV2
            resultByJob["job_demo"] = examples.resultV2
        }
        runBlocking {
            val repository = files.repository(api, now = { now })
            repository.login(server, "alice", "secret").value()
            repository.syncJob("job_demo").value()
        }
        return api
    }

    @Test
    fun offlineColdStartRestoresCachedResultReadOnlyAndKeepsPreviewTargets() {
        val root = File(context.filesDir, "ai02-workspace-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/workspace-offline").apply { mkdirs() }
        var harness: Harness? = null
        try {
            seedOnlineCache(files)
            val api = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
                offline = true
                jobOwner["job_demo"] = "alice"
                statusByJob["job_demo"] = examples.statusV2
                resultByJob["job_demo"] = examples.resultV2
            }
            val savedState = SavedStateHandle(
                mapOf(
                    "ai_server" to server.baseUrl,
                    "ai_account" to "alice",
                    "ai_job_id" to "job_demo",
                    "ai_asset_id" to "asset-1",
                ),
            )
            harness = buildHarness(files, api, savedState, listOf(asset()))
            val vm = harness.vm
            waitFor("离线冷启动应恢复缓存结果并标记离线") {
                val state = vm.uiState.value
                state.job.result != null && state.job.offline
            }
            val restored = vm.uiState.value
            assertEquals(AiScreen.Results, restored.screen)
            assertEquals(AiSessionState.Active(AiAccountScope.of(server, "alice"), now + 24L * 60 * 60 * 1000), restored.session)
            assertEquals("job_demo", restored.job.jobId)
            assertEquals("回应观众", restored.job.result?.highlights?.single()?.title)
            assertEquals("主播与观众互动。", restored.job.result?.summary?.overview)
            assertEquals(1, restored.job.result?.summary?.chapters?.size)
            assertTrue("恢复结果后确认同步失败应标记离线缓存", restored.job.offline)
            assertNotNull(restored.job.syncError)
            assertFalse("离线/能力不可用时应关闭新建与重新推荐门禁", restored.gate.canAnalyze)
            assertEquals("读取/同步缓存不得创建任务", 0, api.createCalls)
            assertEquals("读取/同步缓存不得重试高光", 0, api.retryCalls)
            assertEquals("读取/同步缓存不得重新推荐", 0, api.reanalyzeCalls)

            // 只读：离线时尝试重新推荐/新分析不进入提交路径。
            onMain { vm.onEvent(AiEvent.OpenReanalysis) }
            SystemClock.sleep(150)
            assertFalse(vm.uiState.value.screen == AiScreen.Reanalysis)
            assertEquals(0, api.reanalyzeCalls)

            // 点击章节/高光定位目标使用原片绝对毫秒，与结果一致且仅一次微秒转换（由预览页消费）。
            val chapter = restored.job.result!!.summary.chapters[0]
            onMain { vm.onEvent(AiEvent.PreviewChapter(0)) }
            waitFor("章节预览目标应准备就绪") {
                val state = vm.uiState.value
                state.screen == AiScreen.Preview && state.preview.prepared && state.preview.target?.chapterIndex == 0
            }
            val chapterTarget = vm.uiState.value.preview.target!!
            assertEquals(chapter.startMs, chapterTarget.startMs)
            assertEquals(chapter.endMs, chapterTarget.endMs)
            assertEquals(chapter.title, chapterTarget.title)
            assertFalse(vm.uiState.value.preview.sourceMissing)
            onMain { vm.onEvent(AiEvent.Back) }
            waitFor("返回结果页") { vm.uiState.value.screen == AiScreen.Results }

            val highlight = restored.job.result!!.highlights.single()
            onMain { vm.onEvent(AiEvent.PreviewHighlight(highlight.id)) }
            waitFor("高光预览目标应准备就绪") {
                val state = vm.uiState.value
                state.screen == AiScreen.Preview && state.preview.prepared && state.preview.target?.highlightId == highlight.id
            }
            val highlightTarget = vm.uiState.value.preview.target!!
            assertEquals(11_000L, highlightTarget.startMs)
            assertEquals(41_000L, highlightTarget.endMs)
            assertEquals(highlight.startMs, highlightTarget.startMs)
            assertEquals(highlight.endMs, highlightTarget.endMs)

            // 前后台切换：终态缓存结果不丢、不重复拉取、不产生付费调用。
            val statusBefore = api.statusCalls
            val resultBefore = api.resultCalls
            onMain { vm.onForeground(false) }
            SystemClock.sleep(120)
            onMain { vm.onForeground(true) }
            SystemClock.sleep(250)
            val afterForeground = vm.uiState.value
            assertEquals("回应观众", afterForeground.job.result?.highlights?.single()?.title)
            assertTrue(afterForeground.job.offline)
            assertEquals("终态任务回前台不应触发状态同步", statusBefore, api.statusCalls)
            assertEquals("终态任务回前台不应重新拉取结果", resultBefore, api.resultCalls)
            assertEquals(0, api.reanalyzeCalls)

            // 退出登录：界面清空，旧账号缓存不再可读。
            onMain { vm.onEvent(AiEvent.Logout) }
            waitFor("退出登录应清空可见结果") {
                val state = vm.uiState.value
                state.session is AiSessionState.LoggedOut && state.job.result == null && state.screen == null
            }
            assertNull(runBlocking { harness.repository.jobSnapshot("job_demo") })

            // 账号 B 登录：不得显示或恢复 A 的任务。
            api.offline = false
            onMain {
                vm.onEvent(AiEvent.ServerAddressChanged(server.baseUrl))
                vm.onEvent(AiEvent.UsernameChanged("bob"))
                vm.onEvent(AiEvent.PasswordChanged("secret"))
                vm.onEvent(AiEvent.StartLogin)
            }
            waitFor("账号 B 应登录成功") {
                (vm.uiState.value.session as? AiSessionState.Active)?.scope?.account == "bob"
            }
            val bobState = vm.uiState.value
            assertNull("账号 B 不得恢复 A 的任务", bobState.job.result)
            assertNull(bobState.job.jobId)
            assertFalse(bobState.screen == AiScreen.Results)
            assertNull(runBlocking { harness.repository.jobSnapshot("job_demo") })

            File(evidence, "workspace-offline.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "offlineRestored: screen=${restored.screen} title=${restored.job.result?.highlights?.single()?.title} " +
                    "chapters=${restored.job.result?.summary?.chapters?.size} offline=${restored.job.offline} " +
                    "gate.canAnalyze=${restored.gate.canAnalyze} syncError=${restored.job.syncError}\n" +
                    "chapterTarget=${chapterTarget.startMs}-${chapterTarget.endMs} highlightTarget=${highlightTarget.startMs}-${highlightTarget.endMs}\n" +
                    "foreground: statusBefore=$statusBefore statusAfter=${api.statusCalls} resultBefore=$resultBefore resultAfter=${api.resultCalls}\n" +
                    "accountBob: jobId=${bobState.job.jobId} result=${bobState.job.result} screen=${bobState.screen}\n" +
                    "paidCalls: create=${api.createCalls} retry=${api.retryCalls} reanalyze=${api.reanalyzeCalls}",
            )
        } finally {
            harness?.uploadScope?.cancel()
            root.deleteRecursively()
        }
    }

    @Test
    fun interruptedUploadRestoresAndResumesWithoutDuplicateCreation() {
        val root = File(context.filesDir, "ai02-upload-${UUID.randomUUID()}")
        val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/upload-recovery").apply { mkdirs() }
        val fakeRepo = FakeAiRepository(
            examples = examples,
            credentials = mapOf("demo" to "example"),
            clock = { now },
        )
        val uploadStore = FakeAiUploadStore()
        val runtime = AiRuntimeConfig(
            fakeMode = true,
            productionEnabled = false,
            danmakuSnapshot = null,
            fakeCloudStageDelayMs = 0,
            newOperationId = { UUID.randomUUID().toString() },
        )
        val video = asset().copy(fingerprint = "demo-fingerprint")
        val reviews = FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)
        val scopes = mutableListOf<CoroutineScope>()
        fun newVm(uploads: FakeAiAudioUploads, savedState: SavedStateHandle): AiWorkspaceViewModel {
            lateinit var vm: AiWorkspaceViewModel
            onMain {
                vm = AiWorkspaceViewModel(
                    repository = fakeRepo,
                    uploads = uploads,
                    assets = StaticVideoAssets(listOf(video)),
                    replayDownloads = StubReplayDownloads(),
                    runtime = runtime,
                    savedState = savedState,
                    reanalysisGuards = InMemoryAiReanalysisGuardStore(),
                    reviews = reviews,
                    clipExports = StubClipExports(),
                )
            }
            return vm
        }
        try {
            val saved = SavedStateHandle()
            val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
            val uploads1 = FakeAiAudioUploads(fakeRepo, scope1, stepDelayMs = 80, store = uploadStore)
            val first = newVm(uploads1, saved)
            onMain {
                first.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
                first.onEvent(AiEvent.ServerAddressChanged(server.baseUrl))
                first.onEvent(AiEvent.UsernameChanged("demo"))
                first.onEvent(AiEvent.PasswordChanged("example"))
                first.onEvent(AiEvent.StartLogin)
            }
            waitFor("Fake 账号应登录成功") {
                (first.uiState.value.session as? AiSessionState.Active)?.scope?.account == "demo"
            }
            waitFor("素材确认页应就绪") { first.uiState.value.source.readyForConsent }
            onMain {
                first.onEvent(AiEvent.SourceConfirmed)
                first.onEvent(AiEvent.ToggleAgreement)
                first.onEvent(AiEvent.ConfirmAnalysis)
            }
            waitFor("上传任务应进入执行中") {
                first.uiState.value.job.uploadTask is AiUploadTaskState.Working
            }
            val taskId = requireNotNull(first.uiState.value.job.uploadTaskId)
            val stageAtExit = (first.uiState.value.job.uploadTask as AiUploadTaskState.Working).stage
            // Worker 执行期间应用被终止：中止上传协程，仅保留持久任务记录。
            runBlocking { uploads1.abortWorkForTest() }
            SystemClock.sleep(150)
            scope1.cancel()

            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
            val uploads2 = FakeAiAudioUploads(fakeRepo, scope2, stepDelayMs = 80, store = uploadStore)
            val second = newVm(uploads2, saved)
            waitFor("重建后应恢复中断的上传任务") {
                val state = second.uiState.value
                state.job.uploadTask is AiUploadTaskState.Interrupted
            }
            val restored = second.uiState.value
            assertEquals(AiScreen.Transfer, restored.screen)
            assertEquals(taskId, restored.job.uploadTaskId)
            assertNull("中断时尚未创建 job，不得出现伪造 jobId", restored.job.jobId)
            val interrupted = restored.job.uploadTask as AiUploadTaskState.Interrupted
            assertTrue("中断上传应可恢复", interrupted.recoverable)
            assertNotNull("中断上传应保留阶段", interrupted.stage)
            assertTrue("恢复阶段不得自动发起创建/重试", uploadStore.createKeysByTask[taskId].isNullOrEmpty())

            // 用户确认恢复：复用同一 taskId 与同一创建幂等键完成一次创建，不重复付费。
            onMain { second.onEvent(AiEvent.RetryLocalUpload) }
            waitFor("恢复上传应完成并创建唯一任务", timeoutMs = 15_000L) {
                val state = second.uiState.value
                state.screen == AiScreen.Partial && state.job.jobId == "job_demo" &&
                    state.job.uploadTask is AiUploadTaskState.Completed
            }
            val done = second.uiState.value
            assertEquals(AiScreen.Partial, done.screen)
            assertEquals(taskId, done.job.uploadTaskId)
            assertEquals("job_demo", done.job.jobId)
            assertEquals(setOf("job_demo"), uploadStore.createdJobs)
            val keys = uploadStore.createKeysByTask.getValue(taskId)
            assertEquals("同一上传任务恢复后仅使用一个创建幂等键", 1, keys.distinct().size)
            File(evidence, "upload-recovery.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "taskId=$taskId stageAtExit=$stageAtExit restoredState=Interrupted(recoverable=${interrupted.recoverable}) " +
                    "resumedScreen=${done.screen} jobId=${done.job.jobId} createdJobs=${uploadStore.createdJobs} " +
                    "createKeys=${keys.size}",
            )
        } finally {
            scopes.forEach { it.cancel() }
            root.deleteRecursively()
        }
    }

    @Test
    fun debugFakeRetryBindsSubmittedAssetMetadataAndAllowsBatchExport() {
        val root = File(context.filesDir, "ai02-fake-retry-${UUID.randomUUID()}")
        val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/fake-retry").apply { mkdirs() }
        val fakeSources = FakeAiSourceRegistry()
        val fakeRepo = FakeAiRepository(
            examples = examples,
            credentials = mapOf("demo" to "example"),
            clock = { now },
            sourceRegistry = fakeSources,
        )
        val uploadStore = FakeAiUploadStore()
        val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val video = asset()
        val uploads = FakeAiAudioUploads(
            repository = fakeRepo,
            scope = uploadScope,
            stepDelayMs = 0,
            store = uploadStore,
            sourceRegistry = fakeSources,
            sourceForAsset = { assetId ->
                if (assetId == video.id) {
                    AiSourceIdentity(video.id, video.fingerprint, video.metadata.durationUs / 1_000L)
                } else {
                    null
                }
            },
        )
        val reviews = FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)
        val clipExports = StubClipExports()
        val runtime = AiRuntimeConfig(
            fakeMode = true,
            productionEnabled = false,
            danmakuSnapshot = null,
            fakeCloudStageDelayMs = 0,
            newOperationId = { UUID.randomUUID().toString() },
        )
        lateinit var vm: AiWorkspaceViewModel
        onMain {
            vm = AiWorkspaceViewModel(
                repository = fakeRepo,
                uploads = uploads,
                assets = StaticVideoAssets(listOf(video)),
                replayDownloads = StubReplayDownloads(),
                runtime = runtime,
                savedState = SavedStateHandle(),
                reanalysisGuards = InMemoryAiReanalysisGuardStore(),
                reviews = reviews,
                clipExports = clipExports,
            )
        }
        try {
            onMain {
                vm.onEvent(AiEvent.VideoPicked("content://video/main", AiPickPurpose.Source))
                vm.onEvent(AiEvent.ServerAddressChanged(server.baseUrl))
                vm.onEvent(AiEvent.UsernameChanged("demo"))
                vm.onEvent(AiEvent.PasswordChanged("example"))
                vm.onEvent(AiEvent.StartLogin)
            }
            waitFor("Fake 登录成功") {
                (vm.uiState.value.session as? AiSessionState.Active)?.scope?.account == "demo"
            }
            waitFor("素材确认页就绪") { vm.uiState.value.source.readyForConsent }
            onMain {
                vm.onEvent(AiEvent.SourceConfirmed)
                vm.onEvent(AiEvent.ToggleAgreement)
                vm.onEvent(AiEvent.ConfirmAnalysis)
            }
            waitFor("首次分析应到达部分完成") {
                vm.uiState.value.screen == AiScreen.Partial && vm.uiState.value.job.result != null
            }
            onMain { vm.onEvent(AiEvent.RetryHighlights) }
            waitFor("重试高光应完成并返回结果页") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results && state.job.resultVersion == 2L
            }
            val result = requireNotNull(vm.uiState.value.job.result)
            val durationMs = video.metadata.durationUs / 1_000L
            assertEquals(video.id, result.sourceId)
            assertEquals(video.fingerprint, result.sourceFingerprint)
            assertEquals(durationMs, result.durationMs)
            val highlight = result.highlights.first()
            assertTrue(highlight.startMs >= 0L)
            assertTrue(highlight.endMs > highlight.startMs)
            assertTrue(highlight.endMs <= result.durationMs)

            onMain {
                vm.onEvent(AiEvent.OpenReview(highlight.id))
            }
            waitFor("进入高光审核") { vm.uiState.value.screen == AiScreen.Review }
            onMain { vm.onEvent(AiEvent.SaveReviewAdopt) }
            waitFor("保存审核后应回到结果页并保留片段") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results && !state.review.saving &&
                    state.review.reviews[highlight.id]?.status == AiReviewStatus.Adopted
            }
            onMain { vm.onEvent(AiEvent.ToggleClipSelection(highlight.id)) }
            waitFor("片段应可勾选") { highlight.id in vm.uiState.value.review.selectedIds }
            onMain { vm.onEvent(AiEvent.OpenBatchExport) }
            waitFor("重试后应能进入批量导出确认") {
                vm.uiState.value.screen == AiScreen.Batch && clipExports.prepared.isNotEmpty()
            }
            val clip = clipExports.prepared.last().single()
            assertEquals(video.id, clip.assetId)
            assertEquals(video.fingerprint, clip.source.sourceFingerprint)
            assertNull(vm.uiState.value.review.error)
            File(evidence, "device-fake-retry.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "resultVersion=${result.resultVersion} sourceId=${result.sourceId} " +
                    "fingerprintMatch=${result.sourceFingerprint == video.fingerprint} durationMs=${result.durationMs}\n" +
                    "highlightRange=${highlight.startMs}-${highlight.endMs} clipAssetId=${clip.assetId} " +
                    "clipSourceMatch=${clip.source.sourceFingerprint == video.fingerprint} screen=${vm.uiState.value.screen}",
            )
        } finally {
            uploadScope.cancel()
            root.deleteRecursively()
        }
    }

    @Test
    fun missingCacheOfflineShowsExplicitFailureWithoutFakeResult() {
        val root = File(context.filesDir, "ai02-missing-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/cache-missing").apply { mkdirs() }
        var harness: Harness? = null
        try {
            // 仅登录保存凭据，不写入任何任务快照。
            val apiOnline = DeviceScriptedAiMobileApi(examples, now = { now })
            runBlocking { files.repository(apiOnline, now = { now }).login(server, "alice", "secret").value() }
            val apiOffline = DeviceScriptedAiMobileApi(examples, now = { now }).apply { offline = true }
            val savedState = SavedStateHandle(
                mapOf(
                    "ai_server" to server.baseUrl,
                    "ai_account" to "alice",
                    "ai_job_id" to "job_absent",
                ),
            )
            harness = buildHarness(files, apiOffline, savedState, listOf(asset()))
            waitFor("冷启动应恢复账号与任务标识") {
                val state = harness.vm.uiState.value
                state.session is AiSessionState.Active && state.job.jobId == "job_absent"
            }
            val initial = harness.vm.uiState.value
            assertNull("缓存缺失时不得展示假结果", initial.job.result)
            assertNull(initial.job.status)
            assertFalse("缓存缺失时不得标记为可展示的离线缓存结果", initial.job.offline)
            assertFalse(initial.gate.canAnalyze)
            assertEquals("任务待恢复同步", AiHomePresentation.taskSummary(initial))

            // 用户主动同步（如重新进入任务）时断网失败，给出明确网络错误，不编造结果。
            onMain { harness.vm.onEvent(AiEvent.SyncJob) }
            waitFor("同步失败应给出明确错误") { harness.vm.uiState.value.job.actionMessage != null }
            val state = harness.vm.uiState.value
            assertNull(state.job.result)
            assertFalse(state.job.offline)
            assertTrue(state.job.actionMessage.orEmpty().isNotBlank())
            assertEquals(0, apiOffline.createCalls)
            assertEquals(0, apiOffline.reanalyzeCalls)
            File(evidence, "cache-missing.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "initial: jobId=${initial.job.jobId} syncError=${initial.job.syncError} screen=${initial.screen}\n" +
                    "afterSync: screen=${state.screen} result=${state.job.result} offline=${state.job.offline} " +
                    "actionMessage=${state.job.actionMessage} syncError=${state.job.syncError}",
            )
        } finally {
            harness?.uploadScope?.cancel()
            root.deleteRecursively()
        }
    }
}
