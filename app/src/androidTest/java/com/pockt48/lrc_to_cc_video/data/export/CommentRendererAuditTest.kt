package com.pockt48.lrc_to_cc_video.data.export

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-03-02.1-A 阶段证据：直接用生产渲染器 [CommentRenderer] 验证纯色背景与留言
 * 都能真实绘制，排除“预览为空 / 绿色背景不显示”是渲染管线缺陷的可能。
 */
@RunWith(AndroidJUnit4::class)
class CommentRendererAuditTest {
    private val timeline = listOf(Comment(300, "甲", "开场"))

    private fun render(style: VideoStyle, timeUs: Long): Bitmap {
        val bitmap = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        CommentRenderer(timeline, style, style.size.width, style.size.height).draw(canvas, timeUs)
        return bitmap
    }

    private fun cornerPixels(bitmap: Bitmap): List<Int> = listOf(
        bitmap.getPixel(0, 0),
        bitmap.getPixel(bitmap.width - 1, 0),
        bitmap.getPixel(0, bitmap.height - 1),
        bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
    )

    @Test
    fun maximumTextWithMinimumLineHeightKeepsFourRowsSeparateAndMatchesPreparedPreview() {
        val base = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, row = 34, visible = 4)
        val style = base.copy(text = base.text.copy(fontSizePx = 40))
        val comments = List(4) { Comment(it * 500L, "观众", "字幕测试 $it") }
        val renderer = CommentRenderer(comments, style)
        val rows = renderer.prepare(2_000_000L).sortedBy { it.top }
        assertEquals(4, rows.size)
        assertTrue(rows.first().top >= 0 && rows.last().bottom <= style.size.height)
        assertTrue(rows.all { it.layout.height <= it.bottom - it.top })
        assertTrue(rows.zipWithNext().all { (a, b) -> a.bottom <= b.top })
        val preview = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        val direct = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        try {
            renderer.drawPrepared(Canvas(preview), rows, style.background)
            renderer.draw(Canvas(direct), 2_000_000L)
            assertTrue(countNonBackground(preview, style.background) > 0)
            assertTrue(preview.sameAs(direct))
        } finally {
            preview.recycle()
            direct.recycle()
        }
    }

    @Test
    fun blackBackgroundPaintsSolidBlackCorners() {
        val style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLACK)
        val bitmap = render(style, 1_000_000L)
        assertEquals(0xff000000.toInt(), style.background)
        cornerPixels(bitmap).forEach { assertEquals(style.background, it) }
        bitmap.recycle()
    }

    @Test
    fun greenBackgroundPaintsSolidGreenCorners() {
        val style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.GREEN)
        val bitmap = render(style, 1_000_000L)
        cornerPixels(bitmap).forEach { assertEquals(style.background, it) }
        bitmap.recycle()
    }

    @Test
    fun commentsAreDrawnOverTheBackground() {
        val style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLACK)
        val withComment = render(style, 1_000_000L)
        val noComment = render(style, 0L)
        // 1s 时留言已进入窗口，画布内应出现非背景色像素；0s 时首条留言尚未进入，为纯背景。
        assertTrue(countNonBackground(withComment, style.background) > 0)
        assertEquals(0, countNonBackground(noComment, style.background))
        withComment.recycle()
        noComment.recycle()
    }

    private fun countNonBackground(bitmap: Bitmap, background: Int): Int {
        var count = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                if (bitmap.getPixel(x, y) != background) count++
            }
        }
        return count
    }

    @Test
    fun captureEvidenceFrames() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun save(name: String, bitmap: Bitmap) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/WorkspaceAudit")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            context.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val black = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLACK)
        save("render-black-comments.png", render(black, 1_000_000L))
        save("render-green-comments.png", render(black.copy(background = VideoStyle.GREEN), 1_000_000L))
    }
}
