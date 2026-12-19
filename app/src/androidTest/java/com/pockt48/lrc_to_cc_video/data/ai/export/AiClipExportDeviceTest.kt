package com.pockt48.lrc_to_cc_video.data.ai.export

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-03 真机端到端验收：编辑后的独立高光快照 → 真实授权/警告令牌 → ExportRepository →
 * ExportService/Media3 合成（含原声与弹幕偏移）→ 产物校验 → 相册发布 → 读取时长/音轨。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class AiClipExportDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }

    @Test
    fun exportsEditedHighlightClipEndToEndOnDevice() = runBlocking {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val assets = entry.videoAssets()
        val exports = entry.aiClipExports()
        val temp = File(context.cacheDir, "ai03-source-${UUID.randomUUID()}.mp4")
        var adoptedId: String? = null
        var published: Uri? = null
        var exportStarted = false
        val jobId = "ai03-device-${UUID.randomUUID()}"
        try {
            instrumentation.context.assets.open("video/drift_30s.mp4").use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            val asset = assets.adopt(temp, "ai03-device-source.mp4", "ai03-device-source")
            adoptedId = asset.id
            val durationMs = asset.metadata.durationUs / 1_000
            assertTrue("fixture duration too short: $durationMs", durationMs >= 15_000)
            val range = AiTimeRange(5_000L, 12_000L)
            val original = AiTimeRange(4_000L, 11_000L)
            val style = AiClipStyleRules.clipsStyle(asset.metadata, 500L, durationMs)
            val clip = AiClipSnapshot(
                clipId = "$jobId:h1",
                jobId = jobId,
                highlightId = "h1",
                title = "AI03真机导出验收",
                category = "emotion",
                score = 85,
                reason = "设备端到端验证",
                evidenceExcerpt = null,
                source = AiSourceIdentity(asset.sourceId ?: "ai03-device", asset.fingerprint, durationMs),
                assetId = asset.id,
                sourceName = "ai03-device-source.mp4",
                range = range,
                original = original,
                edited = true,
                sourceResultVersion = 2L,
                danmaku = AiClipDanmaku(
                    offsetMs = 500L,
                    items = listOf(
                        AiDanmakuItem("d1", 4_400L, "观众", "起点前上下文弹幕"),
                        AiDanmakuItem("d2", 5_500L, "观众", "片段内弹幕"),
                    ),
                ),
                style = style,
                frameRateFps = 30,
                mode = ExportMode.Composition,
                outputFolder = OutputPreferences.DefaultFolder,
                createdAtMs = System.currentTimeMillis(),
            )
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://device.test")), "device")
            exports.restore(scope, jobId)
            val preparation = exports.prepare(scope, jobId, listOf(clip))
            assertTrue("preparation not exportable: $preparation", preparation.hasExportable)
            exportStarted = true
            exports.start(scope, jobId, listOf(clip), acceptWarning = preparation.requiresWarning)
            val queue: AiClipExportQueue = withTimeout(180_000) {
                exports.state.filter { queue ->
                    queue != null && queue.jobId == jobId && queue.items.isNotEmpty() && queue.items.all { item ->
                        item.status == AiClipExportStatus.Succeeded ||
                            item.status == AiClipExportStatus.Failed ||
                            item.status == AiClipExportStatus.Cancelled
                    }
                }.first()!!
            }
            val item = queue.items.single()
            published = item.outputUri?.let(Uri::parse)
            assertEquals("AI-03 导出失败：${item.message}", AiClipExportStatus.Succeeded, item.status)
            val outputUri = requireNotNull(published) { "AI-03 导出成功但缺少相册 URI" }
            assertTrue(item.filename.orEmpty().startsWith("ai03-device-source_AI03真机导出验收_"))
            assertTrue(item.filename.orEmpty().endsWith("-00h00m12s.mp4"))
            val readable = context.contentResolver.openInputStream(outputUri)?.use { input ->
                input.read() != -1
            } ?: false
            assertTrue("相册发布产物不可读：$outputUri", readable)

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, outputUri)
                val outputDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                assertTrue("unexpected output duration: $outputDurationMs", outputDurationMs in 6_500L..8_000L)
                assertEquals(
                    "导出的合成片段应保留原片音轨",
                    "yes",
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO),
                )
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
                assertEquals(style.size.width, width)
                assertEquals(style.size.height, height)
            } finally {
                retriever.release()
            }
        } catch (failure: Throwable) {
            if (exportStarted) runCatching { exports.cancel() }
            throw failure
        } finally {
            published?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            adoptedId?.let { id -> runCatching { assets.remove(id) } }
            runCatching { temp.delete() }
        }
    }
}
