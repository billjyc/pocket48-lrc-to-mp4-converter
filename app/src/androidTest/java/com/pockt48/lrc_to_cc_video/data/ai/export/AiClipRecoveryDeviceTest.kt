package com.pockt48.lrc_to_cc_video.data.ai.export

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-03 场景 C：进程强杀后批量导出队列恢复（真实进程终止）。
 *
 * 需通过 adb 分两阶段执行，普通 connectedDebugAndroidTest 会因未传参数而跳过：
 * 1) `-e ai03RecoveryPhase 1`：启动 3 片段批量导出，等到第 1 段成功、第 2 段 Running 后杀死本应用进程；
 * 2) `-e ai03RecoveryPhase 2`：全新进程恢复队列，校验 Success/Failed(retryable)/Pending 对账，
 *    仅重试未完成片段，已成功片段不重复导出。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class AiClipRecoveryDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val support = AiClipBatchDeviceSupport
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val args get() = InstrumentationRegistry.getArguments()
    private val handoffFile get() = File(context.filesDir, "ai03-recovery-handoff.json")

    private fun scopeFrom(account: String): AiAccountScope =
        AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://device.test")), account)

    private fun grantNotificationPermission() {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
    }

    @Test
    fun phase1StartBatchAndKillProcess(): Unit = runBlocking {
        Assume.assumeTrue("仅在显式指定 ai03RecoveryPhase=1 时执行", args.getString("ai03RecoveryPhase") == "1")
        grantNotificationPermission()
        val assets = entry.videoAssets()
        val exports = entry.aiClipExports()
        val runTag = args.getString("ai03RecoveryTag") ?: UUID.randomUUID().toString().take(6)
        val jobId = "ai03-recovery-$runTag"
        val account = "recovery-$runTag"
        val sourceName = "ai03-rec-$runTag.mp4"
        val (asset, temp) = support.adoptDriftFixture(assets, sourceName)
        try {
            val danmaku = AiClipDanmaku(
                0L,
                listOf(
                    AiDanmakuItem("r1", 9_500L, "观众", "恢复第一段弹幕"),
                    AiDanmakuItem("r2", 15_500L, "观众", "恢复第二段弹幕"),
                    AiDanmakuItem("r3", 21_500L, "观众", "恢复第三段弹幕"),
                ),
            )
            val clips = listOf(
                support.clip(jobId, "h1", "恢复第一段", 9_000L, 12_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h2", "恢复第二段", 15_000L, 20_000L, asset, sourceName, danmaku),
                support.clip(jobId, "h3", "恢复第三段", 21_000L, 24_000L, asset, sourceName, danmaku),
            )
            val jobScope = scopeFrom(account)
            exports.restore(jobScope, jobId)
            val preparation = exports.prepare(jobScope, jobId, clips)
            assertTrue("准备阶段应全部可导出", preparation.clips.all { it.allowed })
            handoffFile.writeText(
                JSONObject().apply {
                    put("jobId", jobId)
                    put("account", account)
                    put("assetId", asset.id)
                    put("sourceName", sourceName)
                    put("runTag", runTag)
                    put("clips", clips.size)
                }.toString(),
            )
            exports.start(jobScope, jobId, clips, acceptWarning = preparation.requiresWarning)
            val ready = withTimeout(120_000L) {
                exports.state.filter { queue ->
                    queue != null && queue.jobId == jobId && queue.items.size == 3 &&
                        queue.items[0].status == AiClipExportStatus.Succeeded &&
                        queue.items[1].status == AiClipExportStatus.Running &&
                        queue.items[1].exportTaskId != null
                }.first()!!
            }
            println("AI03_RECOVERY_PHASE1_READY jobId=$jobId queue=${support.describeItems(ready.items)}")
            // 强杀整个应用进程：ExportService/编码与测试进程同时终止。
            android.os.Process.killProcess(android.os.Process.myPid())
            Thread.sleep(5_000)
            error("进程未被杀死，无法完成强杀恢复测试")
        } finally {
            // 仅在未成功强杀（测试提前失败）时执行清理；正常强杀后不会走到这里。
            runCatching { assets.remove(asset.id) }
            runCatching { temp.delete() }
        }
    }

    @Test
    fun phase2RestoreAfterProcessKillAndOnlyRetryUnfinishedClips() = runBlocking {
        Assume.assumeTrue("仅在显式指定 ai03RecoveryPhase=2 时执行", args.getString("ai03RecoveryPhase") == "2")
        grantNotificationPermission()
        val evidence = support.evidenceDirectory("scene-c-process-kill-recovery")
        assertTrue("缺少阶段 1 交接文件，请先执行 ai03RecoveryPhase=1", handoffFile.isFile)
        val handoff = JSONObject(handoffFile.readText())
        val jobId = handoff.getString("jobId")
        val account = handoff.getString("account")
        val assetId = handoff.getString("assetId")
        val exports = entry.aiClipExports()
        val assets = entry.videoAssets()
        val jobScope = scopeFrom(account)
        val published = mutableListOf<String>()
        try {
            // 全新进程：仅恢复队列，不自动重新导出任何片段。
            exports.restore(jobScope, jobId)
            val restored = requireNotNull(exports.state.value) { "恢复后队列不应为空" }
            assertEquals(AiClipExportStatus.Succeeded, restored.items[0].status)
            assertEquals(AiClipExportStatus.Failed, restored.items[1].status)
            assertTrue("被中断片段应可重试", restored.items[1].retryable)
            assertEquals("上次导出被中断，可重试", restored.items[1].message)
            assertEquals(AiClipExportStatus.Pending, restored.items[2].status)
            val firstItem = restored.items[0]
            val firstUri = requireNotNull(firstItem.outputUri) { "强杀前已成功片段应保留相册 URI" }
            val firstName = requireNotNull(firstItem.filename)
            assertTrue("强杀前已成功片段应仍可读", runCatching {
                context.contentResolver.openInputStream(Uri.parse(firstUri))?.use { it.read() != -1 } ?: false
            }.getOrDefault(false))
            assertEquals("恢复阶段不得重复导出已成功片段", 1, support.publishedCount(firstName))

            val metadata = StringBuilder()
            metadata.appendLine("device=${support.deviceSummary()}")
            metadata.appendLine("jobId=$jobId account=$account assetId=$assetId")
            metadata.appendLine("afterRestore:\n${support.describeItems(restored.items)}")
            println("AI03_RECOVERY_PHASE2_RESTORED queue=${support.describeItems(restored.items)}")

            exports.retry(null)
            val finalQueue = support.awaitTerminal(exports.state, jobId, 300_000L)
            assertEquals("重试后三个片段都应成功", 3, finalQueue.succeededCount)
            assertEquals("重试后不应有失败片段", 0, finalQueue.failedCount)
            assertEquals("已成功片段 URI 不得变化", firstUri, finalQueue.items[0].outputUri)
            assertEquals("已成功片段不得重复生成相册文件", 1, support.publishedCount(firstName))
            val uris = finalQueue.items.map { requireNotNull(it.outputUri) }
            val names = finalQueue.items.map { requireNotNull(it.filename) }
            assertEquals("三个片段应生成三个独立文件", 3, uris.toSet().size)
            assertEquals("文件名应唯一", 3, names.toSet().size)
            published += uris
            metadata.appendLine("afterRetry:\n${support.describeItems(finalQueue.items)}")
            finalQueue.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri)
                assertEquals(1, support.publishedCount(requireNotNull(item.filename)))
                val local = support.copyToEvidence(uri, File(evidence, "${index + 1}.mp4"))
                support.withRetriever(uri) { retriever ->
                    val durationMs = support.videoDurationMs(retriever)
                    val expected = if (index == 1) 5_000L else 3_000L
                    assertTrue(
                        "片段 ${item.clip.title} 时长不符：$durationMs expected≈$expected",
                        durationMs in (expected - 200L)..(expected + 600L),
                    )
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    assertEquals("960", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                    assertEquals("540", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                    metadata.appendLine(
                        "clip${index + 1} title=${item.clip.title} filename=${item.filename} " +
                            "sha256=${support.sha256(local)} durationMs=$durationMs uri=$uri",
                    )
                }
            }
            File(evidence, "scene-c-recovery-metadata.txt").writeText(metadata.toString())
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(assetId) }
            runCatching { handoffFile.delete() }
        }
    }
}
