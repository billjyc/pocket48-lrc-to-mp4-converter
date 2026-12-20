package com.pockt48.lrc_to_cc_video.ui.ai

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.Ai02RepositoryFiles
import com.pockt48.lrc_to_cc_video.data.ai.DeviceScriptedAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.export.AiClipBatchDeviceSupport
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiUploadStore
import com.pockt48.lrc_to_cc_video.data.ai.loadDeviceAiExamples
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipFileName
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-CLOSEOUT 工作包 B：AI-03 高光剪辑非付费设备闭环（本地测试夹具，非真实云端 AI 推荐结果）。
 *
 * 数据来源明确区分：
 * - 高光候选/理由/区间为本地构造的 3 条夹具结果，绑定真实 `drift_30s.mp4` 素材身份与真实弹幕时间；
 * - 真实设备执行生产 ViewModel 审核/编辑/多选/冷启动恢复、真实 VideoAssets、真实 AiClipExports、
 *   ExportService/Media3 合成编码、产物校验与 MediaStore 发布。
 * 不访问任何真实 AI 服务，不产生模型费用。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai03CloseoutDeviceTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(ComponentActivity::class.java)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val support = AiClipBatchDeviceSupport
    private val examples = loadDeviceAiExamples(context)
    private val server = requireNotNull(AiServiceAddress.parse("https://closeout.device.test"))
    private val now = 1_800_000_000_000L
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }

    private val h1 = highlight("h1", 3_000L, 7_000L, "开场互动", "interaction", 88, "开场弹幕密集互动，适合作为引入片段")
    private val h2 = highlight("h2", 10_000L, 15_000L, "红闪时刻", "emotion", 81, "标记点与弹幕峰值重合")
    private val h3 = highlight("h3", 20_000L, 24_000L, "结尾回顾", "singing", 76, "情绪递进与弹幕呼应")

    private fun highlight(
        id: String,
        startMs: Long,
        endMs: Long,
        title: String,
        category: String,
        score: Int,
        reason: String,
    ) = AiHighlight(
        id = id,
        startMs = startMs,
        endMs = endMs,
        title = title,
        category = category,
        score = score,
        reason = reason,
        evidenceSegmentIds = listOf("s-$id"),
        evidenceDanmakuIds = listOf("d-$id"),
        evidenceExcerpt = "夹具证据摘录 $id",
        needsReview = true,
    )

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(message: String, timeoutMs: Long = 20_000L, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            SystemClock.sleep(40)
        }
        throw AssertionError("$message（超时 ${timeoutMs}ms）")
    }

    private fun <T> AiCallResult<T>.value(): T = when (this) {
        is AiCallResult.Success -> value
        is AiCallResult.Failure -> error("期望成功，实际失败：$failure")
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

    private fun newViewModel(
        repository: com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository,
        uploads: FakeAiAudioUploads,
        assets: VideoAssets,
        runtime: AiRuntimeConfig,
        savedState: SavedStateHandle,
        reviews: FileAiHighlightReviewStore,
        clipExports: AiClipExports,
    ): AiWorkspaceViewModel {
        lateinit var vm: AiWorkspaceViewModel
        onMain {
            vm = AiWorkspaceViewModel(
                repository = repository,
                uploads = uploads,
                assets = assets,
                replayDownloads = StubReplayDownloads(),
                runtime = runtime,
                savedState = savedState,
                reanalysisGuards = InMemoryAiReanalysisGuardStore(),
                reviews = reviews,
                clipExports = clipExports,
            )
        }
        return vm
    }

    private fun savedStateFor(asset: VideoAsset, jobId: String) = SavedStateHandle(
        mapOf(
            "ai_server" to server.baseUrl,
            "ai_account" to "alice",
            "ai_job_id" to jobId,
            "ai_asset_id" to asset.id,
            "ai_asset_fp" to asset.fingerprint,
            "ai_result_fp" to asset.fingerprint,
        ),
    )

    private fun buildFixture(asset: VideoAsset, jobId: String): Pair<AiJobStatus, AiAnalysisResult> {
        val durationMs = asset.metadata.durationUs / 1_000L
        val result = AiAnalysisResult(
            schemaVersion = 1,
            jobId = jobId,
            resultVersion = 2L,
            sourceId = asset.sourceId ?: asset.id,
            sourceFingerprint = asset.fingerprint,
            durationMs = durationMs,
            timeBase = "source_video_ms",
            summary = AiSummary(
                overview = "本地测试夹具总结（非真实云端 AI 结果），用于 AI-03 非付费闭环验收。",
                chapters = listOf(
                    AiSummaryChapter(0L, 10_000L, "开场", "夹具章节一"),
                    AiSummaryChapter(10_000L, 24_000L, "互动", "夹具章节二"),
                ),
            ),
            highlights = listOf(h1, h2, h3),
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            provenance = AiProvenance("fixture/local", "fixture/local", "ai-closeout-fixture-v1"),
        )
        val status = AiJobStatus(
            schemaVersion = 1,
            jobId = jobId,
            status = AiJobState.Completed,
            revision = 10L,
            resultVersion = 2L,
            progress = null,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            error = null,
        )
        return status to result
    }

    private fun seedScriptedApi(
        jobId: String,
        status: AiJobStatus,
        result: AiAnalysisResult,
    ): DeviceScriptedAiMobileApi = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
        capabilities = examples.capabilities.copy(features = listOf("inline_danmaku", "highlights"))
        jobOwner[jobId] = "alice"
        statusByJob[jobId] = status
        resultByJob[jobId] = result
    }

    private fun saveFrame(retriever: MediaMetadataRetriever, timeUs: Long, file: File) {
        val bitmap = support.frameAt(retriever, timeUs)
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } finally {
            bitmap.recycle()
        }
    }

    private data class TrackTiming(val track: String, val firstUs: Long, val lastUs: Long)

    private fun scanTiming(uriString: String): List<TrackTiming> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(uriString), null)
            val result = mutableListOf<TrackTiming>()
            val buffer = ByteBuffer.allocateDirect(4 * 1024 * 1024)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                extractor.selectTrack(index)
                var first = -1L
                var last = -1L
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val pts = extractor.sampleTime
                    if (pts >= 0) {
                        if (first < 0) first = pts
                        last = pts
                    }
                    if (!extractor.advance()) break
                }
                extractor.unselectTrack(index)
                result += TrackTiming(mime, first, last)
            }
            return result
        } finally {
            extractor.release()
        }
    }

    @Test
    fun fixtureHighlightReviewEditColdStartAndBatchExportOnDevice() = runBlocking {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val evidence = File(context.getExternalFilesDir(null), "ai-closeout-evidence").apply { mkdirs() }
        val root = File(context.filesDir, "ai03-closeout-${UUID.randomUUID()}").apply { mkdirs() }
        val runTag = UUID.randomUUID().toString().take(6)
        val jobId = "job_ai03_closeout_$runTag"
        val sourceName = "ai03-closeout-$runTag.mp4"
        val assets = entry.videoAssets()
        val clipExports = entry.aiClipExports()
        val uploadScopes = mutableListOf<CoroutineScope>()
        var asset: VideoAsset? = null
        var tempFile: File? = null
        val publishedUris = mutableListOf<String>()
        val metadata = StringBuilder()
        try {
            val adopted = support.adoptDriftFixture(assets, sourceName)
            asset = adopted.first
            tempFile = adopted.second
            val video = adopted.first
            val durationMs = video.metadata.durationUs / 1_000L
            val (status, result) = buildFixture(video, jobId)
            val scope = AiAccountScope.of(server, "alice")
            val danmaku = AiDanmaku.Inline(
                offsetMs = 500L,
                items = listOf(
                    AiDanmakuItem("ctx", 2_000L, "观众A", "起点前上下文弹幕"),
                    AiDanmakuItem("d1", 4_000L, "观众B", "第一段弹幕时间同步验证"),
                    AiDanmakuItem("d2", 11_500L, "观众C", "第二段弹幕时间同步验证"),
                ),
            )
            val reviews = FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)
            // 预置空审核记录仅用于携带弹幕快照，模拟任务记录未携带 request 时的恢复路径。
            reviews.save(scope, jobId, AiSourceIdentity.from(result), emptyList(), danmaku)
            val files = Ai02RepositoryFiles.create(root)
            val seedApi = seedScriptedApi(jobId, status, result)
            val seedRepository = files.repository(seedApi, now = { now })
            seedRepository.login(server, "alice", "secret").value()
            seedRepository.syncJob(jobId).value()
            val api = seedScriptedApi(jobId, status, result)
            val repository = files.repository(api, now = { now })
            val runtime = AiRuntimeConfig(
                fakeMode = false,
                productionEnabled = true,
                danmakuSnapshot = AiDanmakuSnapshot("AI-CLOSEOUT 本地夹具弹幕快照", danmaku),
                newOperationId = { UUID.randomUUID().toString() },
            )
            val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { uploadScopes += it }
            val uploads = FakeAiAudioUploads(repository, uploadScope, stepDelayMs = 0, store = FakeAiUploadStore())
            val vm = newViewModel(repository, uploads, assets, runtime, savedStateFor(video, jobId), reviews, clipExports)

            waitFor("夹具分析结果与审核记录应恢复") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results &&
                    state.job.result?.highlights?.size == 3 &&
                    state.review.reviews.size == 3 &&
                    state.review.reviews.values.all { it.status == AiReviewStatus.Pending }
            }
            val restored = vm.uiState.value
            val restoredResult = requireNotNull(restored.job.result)
            assertEquals("fixture/local", restoredResult.provenance.llmModel)
            assertEquals(listOf("开场互动", "红闪时刻", "结尾回顾"), restoredResult.highlights.map { it.title })
            assertEquals(listOf(h1.reason, h2.reason, h3.reason), restoredResult.highlights.map { it.reason })
            assertEquals(listOf(3_000L, 10_000L, 20_000L), restoredResult.highlights.map { it.startMs })
            assertEquals(listOf(7_000L, 15_000L, 24_000L), restoredResult.highlights.map { it.endMs })
            assertEquals(durationMs, restoredResult.durationMs)
            assertNull(restored.review.loadError)
            metadata.appendLine("device=${support.deviceSummary()}")
            metadata.appendLine("dataSource=LOCAL_TEST_FIXTURE (not real cloud AI highlights)")
            metadata.appendLine("jobId=$jobId source=$sourceName assetId=${video.id} fingerprint=${video.fingerprint} durationMs=$durationMs")
            metadata.appendLine("highlights=${restoredResult.highlights.joinToString("; ") { "${it.id}:${it.title}:${it.startMs}-${it.endMs}:${it.reason}" }}")

            // 高光预览（原片绝对毫秒定位 + 真实素材校验）
            onMain { vm.onEvent(AiEvent.PreviewHighlight("h1")) }
            waitFor("高光预览应准备就绪") {
                val state = vm.uiState.value
                state.screen == AiScreen.Preview && state.preview.prepared && state.preview.target?.highlightId == "h1"
            }
            val previewState = vm.uiState.value
            assertEquals(3_000L, previewState.preview.target?.startMs)
            assertEquals(7_000L, previewState.preview.target?.endMs)
            assertFalse(previewState.preview.sourceMissing)
            metadata.appendLine("preview: prepared=${previewState.preview.prepared} target=${previewState.preview.target?.startMs}-${previewState.preview.target?.endMs} sourceMissing=${previewState.preview.sourceMissing}")
            onMain { vm.onEvent(AiEvent.Back) }
            waitFor("返回结果页") { vm.uiState.value.screen == AiScreen.Results }

            // 审核页 + 时间范围合法性 + 起止时间微调
            onMain { vm.onEvent(AiEvent.OpenReview("h1")) }
            waitFor("进入 h1 审核页") {
                val state = vm.uiState.value
                state.screen == AiScreen.Review && state.review.detailHighlightId == "h1" && state.preview.prepared
            }
            assertEquals("3.000", vm.uiState.value.review.startInput)
            assertEquals("7.000", vm.uiState.value.review.endInput)
            onMain {
                vm.onEvent(AiEvent.ReviewStartChanged("8.0"))
                vm.onEvent(AiEvent.ReviewEndChanged("7.0"))
                vm.onEvent(AiEvent.SaveReviewAdopt)
            }
            waitFor("逆序区间应被拒绝") { vm.uiState.value.review.inputError != null }
            assertEquals("片段需满足 0 ≤ 开始 < 结束 ≤ 原片时长", vm.uiState.value.review.inputError)
            assertEquals(AiScreen.Review, vm.uiState.value.screen)
            assertEquals(AiReviewStatus.Pending, vm.uiState.value.review.reviews["h1"]?.status)
            onMain {
                vm.onEvent(AiEvent.ReviewStartChanged("9.0"))
                vm.onEvent(AiEvent.ReviewEndChanged("30.5"))
                vm.onEvent(AiEvent.SaveReviewAdopt)
            }
            waitFor("越界区间应被拒绝") { vm.uiState.value.review.inputError != null }
            assertEquals(AiScreen.Review, vm.uiState.value.screen)
            onMain {
                vm.onEvent(AiEvent.ReviewStartChanged("3.5"))
                vm.onEvent(AiEvent.ReviewEndChanged("7.5"))
                vm.onEvent(AiEvent.SaveReviewAdopt)
            }
            waitFor("h1 应采用并保存调整区间") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results && !state.review.saving &&
                    state.review.reviews["h1"]?.status == AiReviewStatus.Adopted
            }
            val h1Review = requireNotNull(vm.uiState.value.review.reviews["h1"])
            assertEquals(AiTimeRange(3_500L, 7_500L), h1Review.edited)
            assertEquals(AiTimeRange(3_000L, 7_000L), h1Review.original)
            assertTrue(h1Review.modified)
            metadata.appendLine("h1Review: status=${h1Review.status} original=${h1Review.original} edited=${h1Review.edited} modified=${h1Review.modified}")

            onMain { vm.onEvent(AiEvent.OpenReview("h2")) }
            waitFor("进入 h2 审核页") { vm.uiState.value.screen == AiScreen.Review && vm.uiState.value.review.detailHighlightId == "h2" }
            onMain {
                vm.onEvent(AiEvent.ReviewStartChanged("9.8"))
                vm.onEvent(AiEvent.ReviewEndChanged("13.6"))
                vm.onEvent(AiEvent.SaveReviewAdopt)
            }
            waitFor("h2 应采用并保存调整区间") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results && !state.review.saving &&
                    state.review.reviews["h2"]?.edited == AiTimeRange(9_800L, 13_600L)
            }
            onMain { vm.onEvent(AiEvent.OpenReview("h3")) }
            waitFor("进入 h3 审核页") { vm.uiState.value.screen == AiScreen.Review && vm.uiState.value.review.detailHighlightId == "h3" }
            onMain { vm.onEvent(AiEvent.SaveReviewReject) }
            waitFor("h3 应被忽略") {
                val state = vm.uiState.value
                state.screen == AiScreen.Results && !state.review.saving &&
                    state.review.reviews["h3"]?.status == AiReviewStatus.Rejected
            }
            metadata.appendLine("h2Review: edited=${vm.uiState.value.review.reviews["h2"]?.edited} h3Review: status=${vm.uiState.value.review.reviews["h3"]?.status}")

            // 多选：仅已采用片段可勾选
            onMain {
                vm.onEvent(AiEvent.ToggleClipSelection("h1"))
                vm.onEvent(AiEvent.ToggleClipSelection("h2"))
                vm.onEvent(AiEvent.ToggleClipSelection("h3"))
            }
            waitFor("仅 h1/h2 可被勾选") { vm.uiState.value.review.selectedIds == setOf("h1", "h2") }
            metadata.appendLine("selectedBeforeRestart=${vm.uiState.value.review.selectedIds}")

            // 冷启动恢复：新仓库/新 ViewModel（同一持久文件）恢复结果、审核状态、编辑区间与弹幕快照
            val api2 = seedScriptedApi(jobId, status, result)
            val files2 = Ai02RepositoryFiles.create(root)
            val repository2 = files2.repository(api2, now = { now })
            val uploadScope2 = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { uploadScopes += it }
            val uploads2 = FakeAiAudioUploads(repository2, uploadScope2, stepDelayMs = 0, store = FakeAiUploadStore())
            val vm2 = newViewModel(repository2, uploads2, assets, runtime, savedStateFor(video, jobId), reviews, clipExports)
            waitFor("冷启动应恢复结果、审核记录与编辑区间") {
                val state = vm2.uiState.value
                state.screen == AiScreen.Results &&
                    state.job.result?.highlights?.size == 3 &&
                    state.review.reviews["h1"]?.status == AiReviewStatus.Adopted &&
                    state.review.reviews["h1"]?.edited == AiTimeRange(3_500L, 7_500L) &&
                    state.review.reviews["h2"]?.status == AiReviewStatus.Adopted &&
                    state.review.reviews["h2"]?.edited == AiTimeRange(9_800L, 13_600L) &&
                    state.review.reviews["h3"]?.status == AiReviewStatus.Rejected
            }
            val restored2 = vm2.uiState.value
            assertTrue(restored2.review.selectedIds.isEmpty())
            metadata.appendLine(
                "coldStartRestore: statuses=${restored2.review.reviews.mapValues { it.value.status }} " +
                    "edits=${restored2.review.reviews.mapValues { it.value.edited }}",
            )

            // 冷启动后重新多选并进入批量导出确认
            onMain {
                vm2.onEvent(AiEvent.ToggleClipSelection("h1"))
                vm2.onEvent(AiEvent.ToggleClipSelection("h2"))
                vm2.onEvent(AiEvent.ToggleClipSelection("h3"))
            }
            waitFor("冷启动后 h1/h2 应可勾选") { vm2.uiState.value.review.selectedIds == setOf("h1", "h2") }
            onMain { vm2.onEvent(AiEvent.OpenBatchExport) }
            waitFor("批量导出确认页应就绪") {
                val state = vm2.uiState.value
                state.screen == AiScreen.Batch && state.clipExport.confirming && !state.clipExport.preparing &&
                    state.clipExport.preparation != null
            }
            val preparation = requireNotNull(vm2.uiState.value.clipExport.preparation)
            assertEquals(2, preparation.clips.size)
            assertTrue("片段应全部允许导出：${preparation.clips.map { it.message }}", preparation.clips.all { it.allowed })
            assertFalse(preparation.requiresWarning)
            val clip1 = preparation.clips[0].clip
            val clip2 = preparation.clips[1].clip
            assertEquals(AiTimeRange(3_500L, 7_500L), clip1.range)
            assertEquals(AiTimeRange(3_000L, 7_000L), clip1.original)
            assertTrue(clip1.edited)
            assertEquals(AiTimeRange(9_800L, 13_600L), clip2.range)
            assertTrue(clip2.edited)
            listOf(clip1, clip2).forEach { clip ->
                assertEquals(video.id, clip.assetId)
                assertEquals(video.fingerprint, clip.source.sourceFingerprint)
                assertEquals(durationMs, clip.source.durationMs)
                assertEquals(500L, clip.danmaku.offsetMs)
                assertEquals(3, clip.danmaku.items.size)
                assertEquals(AiClipStyleRules.sizeFor(video.metadata.displayWidth, video.metadata.displayHeight), clip.style.size)
                assertEquals(500, clip.style.offsetMs)
                assertEquals(durationMs.toInt(), clip.style.durationMs)
                assertEquals(30, clip.frameRateFps)
            }
            metadata.appendLine(
                "prepared: ${preparation.clips.joinToString("; ") { "${it.clip.title} range=${it.clip.range} edited=${it.clip.edited} style=${it.clip.style.size.width}x${it.clip.style.size.height} offset=${it.clip.style.offsetMs} danmaku=${it.clip.danmaku.items.size}" }}",
            )

            // 真实批量导出（真实 ExportRepository/ExportService/Media3/产物校验/相册发布）
            onMain { vm2.onEvent(AiEvent.ConfirmBatchExport) }
            waitFor("批量导出队列应启动", timeoutMs = 30_000L) {
                val queue = vm2.uiState.value.clipExport.queue
                queue != null && queue.jobId == jobId && queue.items.size == 2
            }
            waitFor("批量导出应进入终态", timeoutMs = 300_000L) {
                val state = vm2.uiState.value
                val queue = state.clipExport.queue
                state.screen == AiScreen.Batch &&
                    queue != null && queue.jobId == jobId && queue.items.size == 2 &&
                    queue.items.all {
                        it.status == AiClipExportStatus.Succeeded ||
                            it.status == AiClipExportStatus.Failed ||
                            it.status == AiClipExportStatus.Cancelled
                    }
            }
            val finalQueue = requireNotNull(vm2.uiState.value.clipExport.queue)
            assertEquals("两个片段应全部导出成功：${finalQueue.items.map { it.message }}", 2, finalQueue.succeededCount)
            assertEquals(0, finalQueue.failedCount)
            assertEquals(0, finalQueue.cancelledCount)
            assertEquals(listOf(clip1.clipId, clip2.clipId), finalQueue.items.map { it.clip.clipId })
            val expectedNames = listOf(
                AiClipFileName.baseName(sourceName, h1.title, AiTimeRange(3_500L, 7_500L)),
                AiClipFileName.baseName(sourceName, h2.title, AiTimeRange(9_800L, 13_600L)),
            )
            assertEquals(expectedNames, finalQueue.items.map { it.filename })
            assertEquals(2, finalQueue.items.mapNotNull { it.outputUri }.toSet().size)
            finalQueue.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri) { "导出成功但缺少相册 URI" }
                publishedUris += uri
                assertEquals("文件名对应的相册记录应唯一", 1, support.publishedCount(requireNotNull(item.filename)))
                val local = support.copyToEvidence(uri, File(evidence, "clip-${index + 1}.mp4"))
                val sha = support.sha256(local)
                val tracks = support.extractTracks(uri)
                assertTrue("视频轨道应为 960x540 H.264：$tracks", tracks.any { it.startsWith("video/avc:960x540") })
                assertTrue("应保留原声 AAC 轨道：$tracks", tracks.any { it.startsWith("audio/mp4a-latm") })
                support.withRetriever(uri) { retriever ->
                    val actualDuration = support.videoDurationMs(retriever)
                    val expectedDuration = if (index == 0) 4_000L else 3_800L
                    assertTrue(
                        "片段 ${item.clip.title} 时长不符：actual=$actualDuration expected≈$expectedDuration",
                        actualDuration in (expectedDuration - 200L)..(expectedDuration + 700L),
                    )
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    assertEquals("960", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                    assertEquals("540", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                    val first = support.frameStats(retriever, 33_000L)
                    assertTrue("片段首帧应为原片区间内蓝底（非源 0s 红闪）：$first", first.red < first.pixels / 10 && first.blue > first.pixels * 8 / 10)
                    saveFrame(retriever, 33_000L, File(evidence, "clip-${index + 1}-first-33ms.png"))
                    if (index == 1) {
                        val beforePulse = support.frameStats(retriever, 100_000L)
                        val pulse = support.frameStats(retriever, 233_000L)
                        assertTrue("第二段红闪前(100ms)应为蓝底：$beforePulse", beforePulse.blue > beforePulse.pixels * 6 / 10)
                        assertTrue("源 10.0s 红闪应映射到编辑后片段的 200ms：$pulse", pulse.red > pulse.pixels * 6 / 10)
                        saveFrame(retriever, 233_000L, File(evidence, "clip-2-pulse-233ms.png"))
                    }
                    val appear = if (index == 0) 1_000L else 2_200L
                    val beforeAppear = support.frameStats(retriever, (appear - 250L) * 1_000L)
                    val afterAppear = support.frameStats(retriever, (appear + 450L) * 1_000L)
                    assertTrue(
                        "弹幕应在编辑后片段 ${appear}ms 后出现且偏移只应用一次：before=$beforeAppear after=$afterAppear",
                        afterAppear.text >= beforeAppear.text + 150,
                    )
                    saveFrame(retriever, (appear - 250L) * 1_000L, File(evidence, "clip-${index + 1}-before-danmaku.png"))
                    saveFrame(retriever, (appear + 450L) * 1_000L, File(evidence, "clip-${index + 1}-after-danmaku.png"))
                    metadata.appendLine(
                        "clip${index + 1}: title=${item.clip.title} filename=${item.filename} uri=$uri sha256=$sha " +
                            "bytes=${local.length()} durationMs=$actualDuration tracks=$tracks first=[$first] " +
                            "danmakuBefore=${beforeAppear.text} danmakuAfter=${afterAppear.text}",
                    )
                }
                val scan = scanTiming(uri)
                val videoTiming = scan.first { it.track.startsWith("video/") }
                val audioTiming = scan.first { it.track.startsWith("audio/") }
                assertTrue("视频首帧应接近 0：$videoTiming", videoTiming.firstUs in 0L..200_000L)
                assertTrue("音频首帧应接近 0：$audioTiming", audioTiming.firstUs in 0L..200_000L)
                assertTrue(
                    "音视频首帧偏差应 ≤150ms：video=$videoTiming audio=$audioTiming",
                    kotlin.math.abs(videoTiming.firstUs - audioTiming.firstUs) <= 150_000L,
                )
                assertTrue(
                    "音视频末帧偏差应 ≤200ms：video=$videoTiming audio=$audioTiming",
                    kotlin.math.abs(videoTiming.lastUs - audioTiming.lastUs) <= 200_000L,
                )
                metadata.appendLine("clip${index + 1}Timing: video=$videoTiming audio=$audioTiming")
            }
            metadata.appendLine("exportQueue: succeeded=${finalQueue.succeededCount}/${finalQueue.totalCount} expectedNames=$expectedNames")
            File(evidence, "closeout-metadata.txt").writeText(metadata.toString())
            println("AI03_CLOSEOUT_PASS jobId=$jobId queue=${support.describeItems(finalQueue.items)}")
        } catch (failure: Throwable) {
            runCatching { clipExports.cancel() }
            throw failure
        } finally {
            val remaining = runCatching { clipExports.state.value?.items?.mapNotNull { it.outputUri } }.getOrNull().orEmpty()
            (publishedUris + remaining).distinct().forEach { uri ->
                runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
            }
            runCatching { clipExports.cancel() }
            asset?.let { id -> runCatching { assets.remove(id.id) } }
            tempFile?.let { file -> runCatching { file.delete() } }
            uploadScopes.forEach { it.cancel() }
            root.deleteRecursively()
        }
    }
}
