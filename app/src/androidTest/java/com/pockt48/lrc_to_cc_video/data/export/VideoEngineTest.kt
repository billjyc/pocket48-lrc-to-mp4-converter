package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoEngineTest {
    @Test
    fun drawsBoundedChineseAndEmojiRowsAndKeepsBottomPadding() {
        val comments = List(10_000) { Comment(0, "中文🍋", "长留言和组合表情👩🏽‍💻".repeat(300)) }
        val style = VideoStyle()
        val renderer = CommentRenderer(comments, style)
        val width = style.size.width
        val height = style.size.height
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val rows = renderer.prepare(300_000)
            assertTrue(rows.size in 1..style.visible)
            assertTrue(rows.any { it.layout.lineCount > 1 })
            renderer.drawPrepared(Canvas(bitmap), rows, style.background)
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            assertTrue(pixels.any { it != style.background })
            assertTrue((width * (height - 18) until pixels.size).all { pixels[it] == style.background })
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun encodesAndMuxesOneH264TrackAtThePlannedTimestamps() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("encoder-test-", ".mp4", context.cacheDir)
        val plan = ExportPlan(
            timeline = listOf(Comment(150, "中文🍋", "长留言和 Emoji 👩🏽‍💻".repeat(20))),
            style = VideoStyle(size = VideoSize.SMALL),
            durationMs = 1_000,
        )
        try {
            val progress = mutableListOf<Int>()
            Mp4Exporter.encode(file, plan, progress::add)
            assertEquals(99, progress.last())
            assertTrue(progress.zipWithNext().all { (earlier, later) -> earlier < later })
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                assertEquals(1, extractor.trackCount)
                val track = extractor.getTrackFormat(0)
                assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, track.getString(MediaFormat.KEY_MIME))
                assertEquals(plan.presentationEndUs, track.getLong(MediaFormat.KEY_DURATION))
                extractor.selectTrack(0)
                var frame = 0L
                while (extractor.sampleTime >= 0) {
                    val planned = plan.presentationTimeUs(frame++)
                    assertTrue("Expected PTS $planned, got ${extractor.sampleTime}", abs(planned - extractor.sampleTime) <= 12)
                    extractor.advance()
                }
                assertEquals(plan.frameCount, frame)
            } finally {
                extractor.release()
            }
        } finally {
            file.delete()
        }
    }
    @Test
    fun exportsPortraitH264WithTheSelectedOpaqueBackground() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("portrait-test-", ".mp4", context.cacheDir)
        val style = VideoStyle(size = VideoSize.PORTRAIT_SMALL, background = Color.rgb(36, 64, 105))
        val plan = ExportPlan(listOf(Comment(150, "观众", "测试")), style, 500)
        try {
            Mp4Exporter.encode(file, plan) {}
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                val frame = checkNotNull(retriever.getFrameAtTime(0L))
                try {
                    assertEquals(540, frame.width)
                    assertEquals(960, frame.height)
                    val sampled = frame.getPixel(frame.width / 2, frame.height / 2)
                    assertTrue("Decoded background: ${Color.red(sampled)},${Color.green(sampled)},${Color.blue(sampled)}", abs(Color.red(sampled) - 36) <= 6)
                    assertTrue(abs(Color.green(sampled) - 64) <= 6)
                    assertTrue(abs(Color.blue(sampled) - 105) <= 6)
                } finally {
                    frame.recycle()
                }
            } finally {
                retriever.release()
            }
        } finally {
            file.delete()
        }
    }
    @Test
    fun exportsExactCustomDimensions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("custom-size-test-", ".mp4", context.cacheDir)
        val size = VideoFrameSize.Custom(800, 608)
        val plan = ExportPlan(listOf(Comment(150, "观众", "测试")), VideoStyle(size = size), 500)
        try {
            Mp4Exporter.encode(file, plan) {}
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                assertEquals(1, extractor.trackCount)
                val track = extractor.getTrackFormat(0)
                assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, track.getString(MediaFormat.KEY_MIME))
                assertEquals(size.width, track.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(size.height, track.getInteger(MediaFormat.KEY_HEIGHT))
            } finally {
                extractor.release()
            }
        } finally {
            file.delete()
        }
    }
}
