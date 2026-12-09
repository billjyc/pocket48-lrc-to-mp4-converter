package com.pockt48.lrc_to_cc_video.data.export

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.junit.Test

@RunWith(AndroidJUnit4::class)
class CustomBackgroundExportTest {
    @Test
    fun exports720pWithFitAndRegionClipping() = export(VideoSize.LANDSCAPE_MEDIUM)

    @Test
    fun exports1080pWithFitAndRegionClipping() = export(VideoSize.LANDSCAPE_LARGE)

    private fun export(size: VideoFrameSize) = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val working = File(target.cacheDir, "custom-export-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = working
        }
        val files = BackgroundImageFiles(context)
        val source = BackgroundImage("task-${UUID.randomUUID()}", 640, 480)
        val directory = File(working, "background-images").apply { mkdirs() }
        val picture = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val color = Color.rgb(36, 85, 120)
        try {
            picture.eraseColor(color)
            File(directory, source.id).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            picture.recycle()
        }
        val region = NormalizedRect(.22f, .30f, .72f, .70f)
        val style = VideoStyle(size = size, customBackground = CustomBackground(source, region))
        val comments = listOf(Comment(100, "昵称🍋", "中文与 Emoji 👩🏽‍💻 ".repeat(24)),
            Comment(250, "末条", "时间同步"))
        val plan = ExportPlan(comments, style, 800)
        val file = File(working, "custom-background.mp4")
        try {
            Mp4Exporter.encode(file, plan, files) {}
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                assertEquals(1, extractor.trackCount)
                val track = extractor.getTrackFormat(0)
                assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, track.getString(MediaFormat.KEY_MIME))
                assertEquals(size.width, track.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(size.height, track.getInteger(MediaFormat.KEY_HEIGHT))
                assertEquals(plan.presentationEndUs, track.getLong(MediaFormat.KEY_DURATION))
            } finally {
                extractor.release()
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                val frame = checkNotNull(retriever.getFrameAtTime(666_667L, MediaMetadataRetriever.OPTION_CLOSEST))
                val first = checkNotNull(retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    val bounds = source.fit(size).project(region)
                    assertDark(frame.getPixel(10, size.height / 2))
                    assertBackground(frame.getPixel(size.width / 2, bounds.top - 16), color)
                    assertBackground(first.getPixel(size.width / 2, bounds.bottom - 40), color)
                    var lightPixels = 0
                    for (y in bounds.top until bounds.bottom step 2) for (x in bounds.left until bounds.right step 2) {
                        if (Color.red(frame.getPixel(x, y)) > 170) lightPixels++
                    }
                    assertTrue("Expected visible comments inside the region", lightPixels > 30)
                } finally {
                    frame.recycle()
                    first.recycle()
                }
            } finally {
                retriever.release()
            }
        } finally {
            working.deleteRecursively()
        }
    }

    private fun assertDark(color: Int) {
        assertTrue(Color.red(color) < 12 && Color.green(color) < 12 && Color.blue(color) < 12)
    }

    private fun assertBackground(actual: Int, expected: Int) {
        assertTrue("Decoded background: ${Color.red(actual)},${Color.green(actual)},${Color.blue(actual)}",
            abs(Color.red(actual) - Color.red(expected)) < 14 &&
            abs(Color.green(actual) - Color.green(expected)) < 14 &&
            abs(Color.blue(actual) - Color.blue(expected)) < 14)
    }
}
