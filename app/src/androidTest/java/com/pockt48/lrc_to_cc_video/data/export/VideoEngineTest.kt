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
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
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
    fun decodedMp4PreservesTheFormattedNicknameAndMessageFromPreview() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("text-format-test-", ".mp4", context.cacheDir)
        val comments = listOf(Comment(0, "Nick", "MUKE 文字 👩🏽‍💻 和混排"))
        val text = DanmuTextStyle(
            fontSizePx = 40,
            nicknameColor = Color.rgb(240, 63, 74),
            messageColor = Color.WHITE,
            nicknameFormat = TextFormat(italic = true),
            messageFormat = TextFormat(bold = true, underline = true),
        )
        val style = VideoStyle(size = VideoSize.SMALL, background = Color.rgb(22, 23, 24), text = text)
        val plan = ExportPlan(comments, style, 800)
        val timeUs = plan.presentationTimeUs(15)
        val preview = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        val withoutFormats = Bitmap.createBitmap(preview.width, preview.height, Bitmap.Config.ARGB_8888)
        val retriever = MediaMetadataRetriever()
        try {
            val renderer = CommentRenderer(comments, style.copy(text = text.copy(
                nicknameFormat = TextFormat.NicknameDefault, messageFormat = TextFormat(),
            )))
            val previousRows = renderer.prepare(timeUs)
            assertTrue(renderer.updateText(text))
            renderer.drawPrepared(Canvas(preview), renderer.prepare(timeUs), style.background)
            renderer.drawPrepared(Canvas(withoutFormats), previousRows, style.background)
            assertTrue("Expected changed pixels when formatting the same text", !preview.sameAs(withoutFormats))

            Mp4Exporter.encode(file, plan) {}
            retriever.setDataSource(file.path)
            val decoded = checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
            try {
                assertVisibleMaskMatches(preview, decoded) { color ->
                    Color.red(color) >= 150 && Color.red(color) > Color.green(color) + 60
                }
                assertVisibleMaskMatches(preview, decoded) { color ->
                    Color.red(color) >= 160 && Color.green(color) >= 160 && Color.blue(color) >= 160
                }
            } finally {
                decoded.recycle()
            }
        } finally {
            retriever.release()
            preview.recycle()
            withoutFormats.recycle()
            file.delete()
        }
    }

    private fun assertVisibleMaskMatches(expected: Bitmap, actual: Bitmap, visible: (Int) -> Boolean) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        val previewPixels = IntArray(expected.width * expected.height)
        val decodedPixels = IntArray(previewPixels.size)
        expected.getPixels(previewPixels, 0, expected.width, 0, 0, expected.width, expected.height)
        actual.getPixels(decodedPixels, 0, actual.width, 0, 0, actual.width, actual.height)
        val previewMask = BooleanArray(previewPixels.size) { visible(previewPixels[it]) }
        val decodedMask = BooleanArray(decodedPixels.size) { visible(decodedPixels[it]) }
        val previewCount = previewMask.count { it }
        val decodedCount = decodedMask.count { it }
        assertTrue("Expected two substantial masks, preview=$previewCount decoded=$decodedCount",
            previewCount > 60 && decodedCount > 60 && decodedCount.toFloat() / previewCount in .72f..1.28f)
        val recall = matchingPixels(previewMask, decodedMask, expected.width, expected.height).toFloat() / previewCount
        val precision = matchingPixels(decodedMask, previewMask, expected.width, expected.height).toFloat() / decodedCount
        assertTrue("Expected the decoded glyphs within one pixel of the preview, recall=$recall precision=$precision",
            recall >= .90f && precision >= .90f)
    }

    private fun matchingPixels(source: BooleanArray, other: BooleanArray, width: Int, height: Int): Int =
        source.indices.count { index ->
            if (!source[index]) return@count false
            val x = index % width
            val y = index / width
            ((y - 1).coerceAtLeast(0)..(y + 1).coerceAtMost(height - 1)).any { nearY ->
                ((x - 1).coerceAtLeast(0)..(x + 1).coerceAtMost(width - 1)).any { nearX ->
                    other[nearY * width + nearX]
                }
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
