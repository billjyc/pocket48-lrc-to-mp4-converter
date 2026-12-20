package com.pockt48.lrc_to_cc_video.data.ai.export

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiClipQueueStore
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-03 / Phase 11.7 多片段批量导出真机专项验收（HUAWEI NOH-AN00 / Android 12 / API 31）。
 *
 * 全部走真实链路：真实 `VideoAssets`、`PrepareExportUseCase`、`AiClipExportCoordinator`、
 * `ExportCoordinator`、`ExportService`、Media3 合成、产物校验与 MediaStore 发布。
 * 仅 Scene B 为了可重复地注入一个片段级失败，在队列编排器外层替换了 `AiClipExportAuthorizer`；
 * 其余片段与重试均走真实导出与相册发布。证据写入外部 filesDir/ai03-batch-evidence。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class AiClipBatchExportDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val support = AiClipBatchDeviceSupport
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }

    private fun scope(name: String): AiAccountScope =
        AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://device.test")), name)

    private fun grantNotificationPermission() {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
    }

    private fun deletePublished(uris: List<String>) {
        uris.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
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

    @Test
    fun exportsThreeClipsSeriallyVerifiesArtifactsDanmakuTimingAndEvidence() = runBlocking {
        grantNotificationPermission()
        val evidence = support.evidenceDirectory("scene-a-three-clips")
        val assets = entry.videoAssets()
        val exports = entry.aiClipExports()
        val runTag = UUID.randomUUID().toString().take(6)
        val jobId = "ai03-batch-a-$runTag"
        val sourceName = "ai03-batch-$runTag.mp4"
        var assetId: String? = null
        var tempFile: File? = null
        val published = mutableListOf<String>()
        var exportStarted = false
        try {
            val (asset, temp) = support.adoptDriftFixture(assets, sourceName)
            assetId = asset.id
            tempFile = temp
            val offsetMs = 500L
            val danmaku = AiClipDanmaku(
                offsetMs = offsetMs,
                items = listOf(
                    AiDanmakuItem("ctx", 8_200L, "观众", "起点前上下文弹幕"),
                    AiDanmakuItem("d1", 10_500L, "观众", "第一段弹幕时间同步验证"),
                    AiDanmakuItem("d2", 19_500L, "观众", "第二段弹幕时间同步验证"),
                    AiDanmakuItem("d3", 28_500L, "观众", "第三段弹幕时间同步验证"),
                ),
            )
            val jobScope = scope("batch-a-$runTag")
            val clips = listOf(
                support.clip(jobId, "h1", "批量第一段", 9_000L, 14_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h2", "批量第二段", 18_000L, 23_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h3", "批量第三段", 27_000L, 30_000L, asset, sourceName, danmaku),
            )
            exports.restore(jobScope, jobId)
            val preparation = exports.prepare(jobScope, jobId, clips)
            assertTrue("准备阶段应全部可导出：${preparation.clips.map { it.message }}", preparation.hasExportable)
            assertTrue("三个片段都应可导出", preparation.clips.all { it.allowed })
            assertFalse("默认 FPS 生产授权不应要求警告", preparation.requiresWarning)
            exportStarted = true
            exports.start(jobScope, jobId, clips, acceptWarning = preparation.requiresWarning)

            val runningOrder = mutableListOf<String>()
            var maxConcurrentRunning = 0
            val queue = support.awaitTerminal(exports.state, jobId, 300_000L) { snapshot ->
                val running = snapshot.items.filter { it.status == AiClipExportStatus.Running }
                maxConcurrentRunning = maxOf(maxConcurrentRunning, running.size)
                running.firstOrNull()?.let { item ->
                    if (runningOrder.lastOrNull() != item.clip.title) runningOrder += item.clip.title
                }
            }
            assertEquals("队列应串行执行，同一时刻最多一个 Running", 1, maxConcurrentRunning)
            assertEquals("三个片段应按顺序依次执行", clips.map { it.title }, runningOrder)
            assertEquals("三个片段都应成功", 3, queue.succeededCount)
            assertEquals("三个片段都应成功", AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals("三个片段都应成功", AiClipExportStatus.Succeeded, queue.items[1].status)
            assertEquals("三个片段都应成功", AiClipExportStatus.Succeeded, queue.items[2].status)
            val expectedNames = listOf(
                "ai03-batch-${runTag}_批量第一段_00h00m09s-00h00m14s.mp4",
                "ai03-batch-${runTag}_批量第二段_00h00m18s-00h00m23s.mp4",
                "ai03-batch-${runTag}_批量第三段_00h00m27s-00h00m30s.mp4",
            )
            assertEquals(expectedNames, queue.items.map { it.filename })
            assertEquals("导出任务 ID 应各不相同", 3, queue.items.map { it.exportTaskId }.toSet().size)

            val metadata = StringBuilder()
            metadata.appendLine("device=${support.deviceSummary()}")
            metadata.appendLine("jobId=$jobId source=$sourceName offsetMs=$offsetMs")
            metadata.appendLine("maxConcurrentRunning=$maxConcurrentRunning runningOrder=$runningOrder")
            metadata.appendLine("queue:\n${support.describeItems(queue.items)}")
            val expectedDurations = listOf(5_000L, 5_000L, 3_000L)
            // 片段 A 源 10.0s 红闪 → 输出 1.0s；B 源 20.0s → 输出 2.0s；C 源 29.5s → 输出 2.5s。
            val pulseTimesUs = listOf(1_033_000L, 2_033_000L, 2_533_000L)
            val textAppearUs = listOf(2_000_000L, 2_000_000L, 2_000_000L)
            queue.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri) { "片段 ${item.clip.title} 成功但缺少相册 URI" }
                published += uri
                assertEquals("文件名对应的相册记录应唯一", 1, support.publishedCount(requireNotNull(item.filename)))
                val local = support.copyToEvidence(
                    uri,
                    File(evidence, "${index + 1}-${item.clip.highlightId}.mp4"),
                )
                val sha = support.sha256(local)
                val tracks = support.extractTracks(uri)
                assertTrue("视频轨道应为 H.264 960x540：$tracks", tracks.any { it.startsWith("video/avc:960x540") })
                assertTrue("应保留原声 AAC 轨道：$tracks", tracks.any { it.startsWith("audio/mp4a-latm") })
                support.withRetriever(uri) { retriever ->
                    val durationMs = support.videoDurationMs(retriever)
                    val expectedMs = expectedDurations[index]
                    assertTrue(
                        "片段 ${item.clip.title} 时长不符：actual=$durationMs expected≈$expectedMs",
                        durationMs in (expectedMs - 200L)..(expectedMs + 600L),
                    )
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    assertEquals("960", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                    assertEquals("540", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))

                    // 非零起点 + 首帧上下文：源 0s 为红闪，但三个片段首帧都应对应源 9/18/27s 的蓝底。
                    val first = support.frameStats(retriever, 33_000L)
                    assertTrue("${item.clip.title} 首帧应为蓝底上下文：$first", first.red < first.pixels / 10 && first.blue > first.pixels * 8 / 10)
                    saveFrame(retriever, 33_000L, File(evidence, "${index + 1}-first-context.png"))

                    val pulseTimeUs = pulseTimesUs[index]
                    val beforePulse = support.frameStats(retriever, pulseTimeUs - 200_000L)
                    val pulse = support.frameStats(retriever, pulseTimeUs)
                    assertTrue("${item.clip.title} 闪光前应为蓝底：$beforePulse", beforePulse.blue > beforePulse.pixels * 6 / 10)
                    assertTrue("${item.clip.title} 源红闪应映射到输出 ${pulseTimeUs / 1000}ms：$pulse", pulse.red > pulse.pixels * 6 / 10)
                    saveFrame(retriever, pulseTimeUs, File(evidence, "${index + 1}-pulse-${pulseTimeUs / 1000}ms.png"))

                    // 弹幕原始时间 + offset(500ms) 仅应用一次：应在输出 2.0s 出现。
                    // 2.0s 前不得提前出现（未应用偏移），2.45s 必须已出现（重复应用偏移会在 2.5s 才出现）。
                    val appear = textAppearUs[index]
                    val baseline = support.frameStats(retriever, appear - 900_000L)
                    val beforeAppear = support.frameStats(retriever, appear - 250_000L)
                    val afterAppear = support.frameStats(retriever, appear + 450_000L)
                    val tolerance = maxOf(60, baseline.text / 10)
                    assertTrue(
                        "${item.clip.title} 弹幕不得提前出现（偏移未应用）：baseline=${baseline.text} before=${beforeAppear.text}",
                        beforeAppear.text <= baseline.text + tolerance,
                    )
                    assertTrue(
                        "${item.clip.title} 弹幕应在 2.0s 后显示（偏移仅应用一次）：baseline=${baseline.text} after=${afterAppear.text}",
                        afterAppear.text >= baseline.text + 150,
                    )
                    saveFrame(retriever, appear - 250_000L, File(evidence, "${index + 1}-before-danmaku.png"))
                    saveFrame(retriever, appear + 450_000L, File(evidence, "${index + 1}-after-danmaku.png"))
                    metadata.appendLine(
                        "clip${index + 1} title=${item.clip.title} filename=${item.clip.title.let { item.filename }} " +
                            "sha256=$sha bytes=${local.length()} durationMs=$durationMs tracks=$tracks " +
                            "first=[$first] pulse=[$pulse] danmaku[before=${beforeAppear.text} after=${afterAppear.text}]",
                    )
                    println(
                        "AI03_SCENE_A clip=${item.clip.title} sha256=$sha durationMs=$durationMs " +
                            "first=$first pulse=$pulse text=${baseline.text}/${beforeAppear.text}/${afterAppear.text}",
                    )
                }
            }
            File(evidence, "scene-a-metadata.txt").writeText(metadata.toString())
        } catch (failure: Throwable) {
            if (exportStarted) runCatching { exports.cancel() }
            throw failure
        } finally {
            deletePublished(published)
            assetId?.let { id -> runCatching { entry.videoAssets().remove(id) } }
            tempFile?.let { file -> runCatching { file.delete() } }
        }
    }

    @Test
    fun duplicateClipNamesReceiveUniqueFilenamesOnDevice() = runBlocking {
        grantNotificationPermission()
        val evidence = support.evidenceDirectory("unique-names")
        val assets = entry.videoAssets()
        val exports = entry.aiClipExports()
        val runTag = UUID.randomUUID().toString().take(6)
        val jobId = "ai03-batch-dup-$runTag"
        val sourceName = "ai03-dup-$runTag.mp4"
        var assetId: String? = null
        var tempFile: File? = null
        val published = mutableListOf<String>()
        var exportStarted = false
        try {
            val (asset, temp) = support.adoptDriftFixture(assets, sourceName)
            assetId = asset.id
            tempFile = temp
            val danmaku = AiClipDanmaku(0L, listOf(AiDanmakuItem("d1", 3_200L, "观众", "同名片段弹幕")))
            val jobScope = scope("batch-dup-$runTag")
            val clips = listOf(
                support.clip(jobId, "h1", "同名片段", 3_000L, 5_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h2", "同名片段", 3_000L, 5_000L, asset, sourceName, danmaku),
            )
            exports.restore(jobScope, jobId)
            val preparation = exports.prepare(jobScope, jobId, clips)
            assertTrue(preparation.clips.all { it.allowed })
            exportStarted = true
            exports.start(jobScope, jobId, clips, acceptWarning = preparation.requiresWarning)
            val queue = support.awaitTerminal(exports.state, jobId, 240_000L)
            assertEquals(2, queue.succeededCount)
            val base = "ai03-dup-${runTag}_同名片段_00h00m03s-00h00m05s.mp4"
            val second = "ai03-dup-${runTag}_同名片段_00h00m03s-00h00m05s_2.mp4"
            assertEquals(listOf(base, second), queue.items.map { it.filename })
            assertNotEquals("同名片段不得覆盖已有文件", queue.items[0].outputUri, queue.items[1].outputUri)
            val metadata = StringBuilder()
            metadata.appendLine("device=${support.deviceSummary()}")
            metadata.appendLine("jobId=$jobId queue:\n${support.describeItems(queue.items)}")
            queue.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri)
                published += uri
                assertEquals(1, support.publishedCount(requireNotNull(item.filename)))
                val local = support.copyToEvidence(uri, File(evidence, "${index + 1}.mp4"))
                support.withRetriever(uri) { retriever ->
                    val durationMs = support.videoDurationMs(retriever)
                    assertTrue("同名片段时长约 2s：$durationMs", durationMs in 1_800L..2_600L)
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    metadata.appendLine("file${index + 1} filename=${item.filename} sha256=${support.sha256(local)} durationMs=$durationMs uri=$uri")
                }
            }
            File(evidence, "unique-names-metadata.txt").writeText(metadata.toString())
        } catch (failure: Throwable) {
            if (exportStarted) runCatching { exports.cancel() }
            throw failure
        } finally {
            deletePublished(published)
            assetId?.let { id -> runCatching { entry.videoAssets().remove(id) } }
            tempFile?.let { file -> runCatching { file.delete() } }
        }
    }

    @Test
    fun partialFailureDoesNotBlockRemainingClipsAndRetryOnlyExportsFailedClip() = runBlocking {
        grantNotificationPermission()
        val evidence = support.evidenceDirectory("scene-b-partial-retry")
        val assets = entry.videoAssets()
        val exportsRepo = entry.exportRepository()
        val runTag = UUID.randomUUID().toString().take(6)
        val jobId = "ai03-batch-b-$runTag"
        val sourceName = "ai03-partial-$runTag.mp4"
        val storeDir = File(context.cacheDir, "ai03-queue-b-$runTag")
        val taskScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val failGate = AtomicBoolean(true)
        val failureMessage = "可控失败：第二个片段模拟授权警告未确认"
        val authorizer = object : AiClipExportAuthorizer {
            override suspend fun authorize(plan: ExportPlan, warningAccepted: Boolean): AiClipAuthorizeResult =
                if (failGate.get() && plan.projectName == "部分失败第二段") {
                    AiClipAuthorizeResult.RequiresWarning(failureMessage)
                } else {
                    AiClipAuthorizeResult.Allowed(null)
                }
        }
        val coordinator = AiClipExportCoordinator(
            exports = exportsRepo,
            assets = assets,
            prepare = PrepareExportUseCase(),
            authorizer = authorizer,
            store = FileAiClipQueueStore(storeDir, Dispatchers.IO),
            taskScope = taskScope,
        )
        var assetId: String? = null
        var tempFile: File? = null
        val published = mutableListOf<String>()
        var exportStarted = false
        val metadata = StringBuilder()
        try {
            val (asset, temp) = support.adoptDriftFixture(assets, sourceName)
            assetId = asset.id
            tempFile = temp
            val danmaku = AiClipDanmaku(
                0L,
                listOf(
                    AiDanmakuItem("b1", 9_500L, "观众", "第一段正常导出"),
                    AiDanmakuItem("b2", 15_500L, "观众", "第二段稍后重试"),
                    AiDanmakuItem("b3", 21_500L, "观众", "第三段不受影响"),
                ),
            )
            val jobScope = scope("batch-b-$runTag")
            val clips = listOf(
                support.clip(jobId, "h1", "部分失败第一段", 9_000L, 12_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h2", "部分失败第二段", 15_000L, 18_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h3", "部分失败第三段", 21_000L, 24_000L, asset, sourceName, danmaku),
            )
            coordinator.restore(jobScope, jobId)
            exportStarted = true
            coordinator.start(jobScope, jobId, clips, acceptWarning = false)

            val firstPass = support.awaitTerminal(coordinator.state, jobId, 300_000L)
            assertEquals(AiClipExportStatus.Succeeded, firstPass.items[0].status)
            assertEquals(AiClipExportStatus.Failed, firstPass.items[1].status)
            assertTrue("失败片段应可重试", firstPass.items[1].retryable)
            assertEquals(failureMessage, firstPass.items[1].message)
            assertEquals(AiClipExportStatus.Succeeded, firstPass.items[2].status)
            val succeededBefore = firstPass.items.filter { it.status == AiClipExportStatus.Succeeded }
            assertEquals(2, succeededBefore.size)
            succeededBefore.forEach { item -> published += requireNotNull(item.outputUri) }
            val firstItemUri = firstPass.items[0].outputUri
            val thirdItemUri = firstPass.items[2].outputUri
            val firstItemName = requireNotNull(firstPass.items[0].filename)
            assertEquals("已成功片段只产生一个相册文件", 1, support.publishedCount(firstItemName))
            metadata.appendLine("device=${support.deviceSummary()}")
            metadata.appendLine("jobId=$jobId")
            metadata.appendLine("firstPass:\n${support.describeItems(firstPass.items)}")

            // 恢复授权后仅重试失败片段，不重复提交已成功片段。
            failGate.set(false)
            coordinator.retry(clips[1].clipId)
            val retried = support.awaitTerminal(coordinator.state, jobId, 240_000L)
            assertEquals(3, retried.succeededCount)
            assertEquals(0, retried.failedCount)
            assertEquals(AiClipExportStatus.Succeeded, retried.items[1].status)
            assertEquals("已成功的第一段 URI 不得变化", firstItemUri, retried.items[0].outputUri)
            assertEquals("已成功的第三段 URI 不得变化", thirdItemUri, retried.items[2].outputUri)
            assertEquals("已成功片段不得重复生成相册文件", 1, support.publishedCount(firstItemName))
            retried.items.forEach { item -> published += requireNotNull(item.outputUri) }
            published += succeededBefore.mapNotNull { it.outputUri }
            metadata.appendLine("afterRetry:\n${support.describeItems(retried.items)}")
            val distinctUris = retried.items.map { requireNotNull(it.outputUri) }.toSet()
            val distinctNames = retried.items.map { requireNotNull(it.filename) }.toSet()
            assertEquals(3, distinctUris.size)
            assertEquals(3, distinctNames.size)
            retried.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri)
                val local = support.copyToEvidence(uri, File(evidence, "${index + 1}.mp4"))
                support.withRetriever(uri) { retriever ->
                    val durationMs = support.videoDurationMs(retriever)
                    assertTrue("片段时长约 3s：$durationMs", durationMs in 2_800L..3_600L)
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    assertEquals("960", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                    assertEquals("540", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                    metadata.appendLine(
                        "clip${index + 1} filename=${item.filename} sha256=${support.sha256(local)} durationMs=$durationMs uri=$uri",
                    )
                }
            }
            File(evidence, "scene-b-metadata.txt").writeText(metadata.toString())
        } catch (failure: Throwable) {
            if (exportStarted) runCatching { coordinator.cancel() }
            throw failure
        } finally {
            deletePublished(published.distinct())
            assetId?.let { id -> runCatching { assets.remove(id) } }
            tempFile?.let { file -> runCatching { file.delete() } }
            taskScope.cancel()
            storeDir.deleteRecursively()
        }
    }

    @Test
    fun cancelStopsCurrentClipAndMarksRemainingCancelledWithoutPublishing() = runBlocking {
        grantNotificationPermission()
        val evidence = support.evidenceDirectory("scene-c-cancel")
        val assets = entry.videoAssets()
        val exportsRepo = entry.exportRepository()
        val runTag = UUID.randomUUID().toString().take(6)
        val jobId = "ai03-batch-c-$runTag"
        val sourceName = "ai03-cancel-$runTag.mp4"
        val storeDir = File(context.cacheDir, "ai03-queue-c-$runTag")
        val taskScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val coordinator = AiClipExportCoordinator(
            exports = exportsRepo,
            assets = assets,
            prepare = PrepareExportUseCase(),
            authorizer = ExportAuthorizationClipAuthorizer(),
            store = FileAiClipQueueStore(storeDir, Dispatchers.IO),
            taskScope = taskScope,
        )
        var assetId: String? = null
        var tempFile: File? = null
        var exportStarted = false
        try {
            val (asset, temp) = support.adoptDriftFixture(assets, sourceName)
            assetId = asset.id
            tempFile = temp
            val danmaku = AiClipDanmaku(0L, listOf(AiDanmakuItem("c1", 4_000L, "观众", "取消测试弹幕")))
            val jobScope = scope("batch-c-$runTag")
            val clips = listOf(
                support.clip(jobId, "h1", "取消第一段", 3_000L, 15_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h2", "取消第二段", 16_000L, 28_000L, asset, sourceName, danmaku),
            )
            coordinator.restore(jobScope, jobId)
            exportStarted = true
            coordinator.start(jobScope, jobId, clips, acceptWarning = false)
            val running = withTimeout(90_000L) {
                coordinator.state.filter { queue ->
                    queue != null && queue.jobId == jobId && queue.items.any {
                        it.status == AiClipExportStatus.Running && it.progress > 0 && it.exportTaskId != null
                    }
                }.first()!!
            }
            val runningTitle = running.items.first { it.status == AiClipExportStatus.Running }.clip.title
            // 取消当前运行片段，并标记剩余 Pending 片段为已取消。
            coordinator.cancel()
            val cancelled = support.awaitTerminal(coordinator.state, jobId, 120_000L)
            assertTrue("应该取消到已运行的片段：$runningTitle", runningTitle.isNotBlank())
            assertEquals(AiClipExportStatus.Cancelled, cancelled.items[0].status)
            assertEquals(AiClipExportStatus.Cancelled, cancelled.items[1].status)
            assertTrue(cancelled.items.all { it.outputUri == null })
            val expectedNames = listOf(
                "ai03-cancel-${runTag}_取消第一段_00h00m03s-00h00m15s.mp4",
                "ai03-cancel-${runTag}_取消第二段_00h00m16s-00h00m28s.mp4",
            )
            expectedNames.forEach { name ->
                assertEquals("取消后不得发布相册文件：$name", 0, support.publishedCount(name))
            }
            assertNull(cancelled.items[0].filename)
            assertNull(cancelled.items[1].filename)
            File(evidence, "scene-c-metadata.txt").writeText(
                "device=${support.deviceSummary()}\n" +
                    "jobId=$jobId\nrunningTitle=$runningTitle\n" +
                    "queue:\n${support.describeItems(cancelled.items)}\n" +
                    "publishedCounts=${expectedNames.map { it to support.publishedCount(it) }}\n",
            )
            println("AI03_SCENE_C running=$runningTitle queue=${support.describeItems(cancelled.items)}")
        } finally {
            if (exportStarted) runCatching { coordinator.cancel() }
            assetId?.let { id -> runCatching { assets.remove(id) } }
            tempFile?.let { file -> runCatching { file.delete() } }
            taskScope.cancel()
            storeDir.deleteRecursively()
        }
    }
}
