package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Phase 10.5 规格补充：生产 Media3 引擎的竖屏 720×1280 @30fps 产物取证。 */
@LargeTest
@UnstableApi
@RunWith(AndroidJUnit4::class)
class Phase105MediaSpecsDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun exportsPortrait720x1280At30FpsWithMedia3() = runBlocking {
        val evidence = File(context.getExternalFilesDir(null), "phase105-acceptance").apply { mkdirs() }
        val output = File(evidence, "portrait-720x1280.mp4")
        output.delete()
        val timeline = List(2) { index ->
            Comment(index * 1_000L + 200, "观众", "竖屏规格验收 $index")
        }
        val style = VideoStyle(
            size = VideoSize.PORTRAIT_MEDIUM,
            background = Color.rgb(22, 23, 24),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xffffffff.toInt()),
            durationMs = 2_000,
        )
        val plan = ExportPlan(timeline, style, ExportClip(0, 2_000_000, true, VideoStyle.FPS))
        val engine = Media3ExportEngine(context)
        val progress = mutableListOf<Int>()
        engine.encode(output, plan, null) { progress += it }
        assertTrue("竖屏产物为空", output.isFile && output.length() > 0)
        assertTrue("未上报进度", progress.isNotEmpty())
        assertTrue("进度越界：$progress", progress.all { it in 0..100 })
        assertTrue("进度非单调：$progress", progress.zipWithNext().all { (a, b) -> b >= a })

        val extractor = MediaExtractor()
        var frames = 0
        var firstUs = -1L
        var lastUs = -1L
        var codedWidth = 0
        var codedHeight = 0
        var rotation = 0
        try {
            extractor.setDataSource(output.path)
            assertEquals(1, extractor.trackCount)
            val format = extractor.getTrackFormat(0)
            assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, format.getString(MediaFormat.KEY_MIME))
            codedWidth = format.getInteger(MediaFormat.KEY_WIDTH)
            codedHeight = format.getInteger(MediaFormat.KEY_HEIGHT)
            rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            // 竖屏可由编码尺寸 720×1280 表达，也可由横编码 + 90/270 旋转元数据表达；显示尺寸必须为 720×1280。
            val displayWidth = if (rotation % 180 == 0) codedWidth else codedHeight
            val displayHeight = if (rotation % 180 == 0) codedHeight else codedWidth
            assertEquals("竖屏显示宽度不符（coded=${codedWidth}x$codedHeight rotation=$rotation）", 720, displayWidth)
            assertEquals("竖屏显示高度不符（coded=${codedWidth}x$codedHeight rotation=$rotation）", 1280, displayHeight)
            extractor.selectTrack(0)
            while (extractor.sampleTime >= 0) {
                if (firstUs < 0) firstUs = extractor.sampleTime
                lastUs = extractor.sampleTime
                frames++
                if (!extractor.advance()) break
            }
        } finally {
            extractor.release()
        }
        assertEquals("2 秒 30fps 应为 60 帧", 60, frames)
        assertTrue("首帧 PTS 应从 0 开始：$firstUs", abs(firstUs) <= 12)
        assertTrue("末帧 PTS 应接近 1.967s：$lastUs", abs(lastUs - 1_966_667L) <= 40_000L)

        val retriever = MediaMetadataRetriever()
        val durationMs: Long
        try {
            retriever.setDataSource(output.path)
            val retrieverWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val retrieverHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val retrieverRotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)!!.toInt()
            val displayWidth = if (retrieverRotation % 180 == 0) retrieverWidth else retrieverHeight
            val displayHeight = if (retrieverRotation % 180 == 0) retrieverHeight else retrieverWidth
            assertEquals("竖屏显示宽度", 720, displayWidth)
            assertEquals("竖屏显示高度", 1280, displayHeight)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        } finally {
            retriever.release()
        }
        assertTrue("竖屏时长异常：$durationMs", abs(durationMs - 2_000L) <= 150L)
        val sha = MessageDigest.getInstance("SHA-256").digest(output.readBytes())
            .joinToString("") { "%02x".format(it) }
        File(evidence, "portrait-720x1280.txt").writeText(
            "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                "coded=${codedWidth}x$codedHeight rotation=$rotation display=720x1280 frames=$frames " +
                "firstPtsUs=$firstUs lastPtsUs=$lastUs durationMs=$durationMs bytes=${output.length()} " +
                "sha256=$sha progress=${progress.size} progressMax=${progress.max()}",
        )
    }
}
