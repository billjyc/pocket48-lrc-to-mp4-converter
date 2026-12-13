package com.pockt48.lrc_to_cc_video.data.settings

import android.content.ContentValues
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomTemplateStoreTest {
    @Test
    fun importsOrientedPhotoAndKeepsSavedCopiesAfterDeletingOriginal() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val privateDir = File(target.cacheDir, "template-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = privateDir
        }
        val files = BackgroundImageFiles(context)
        val store = CustomTemplateStore(context, files)
        val resolver = context.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "template-test-${UUID.randomUUID()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        var originalPresent = true
        try {
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(byteArrayOf(1, 2, 3)) }
            try {
                store.importImage(uri.toString())
                fail("Expected corrupt image to be rejected")
            } catch (error: IOException) {
                assertTrue(error.message.orEmpty().contains("无法解码"))
            }
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(orientedJpeg(6)) }
            val image = store.importImage(uri.toString())
            assertEquals(20, image.width)
            assertEquals(40, image.height)
            val preview = files.preview(image, 512)
            try {
                assertEquals(20, preview.width)
                assertEquals(40, preview.height)
                assertTrue(Color.red(preview.getPixel(10, 5)) > 200)
                assertTrue(Color.blue(preview.getPixel(10, 35)) > 200)
            } finally {
                preview.recycle()
            }
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(orientedJpeg(2)) }
            val mirrored = store.importImage(uri.toString())
            val mirroredPreview = files.preview(mirrored, 512)
            try {
                assertEquals(40, mirrored.width)
                assertEquals(20, mirrored.height)
                assertTrue(Color.blue(mirroredPreview.getPixel(5, 10)) > 200)
                assertTrue(Color.red(mirroredPreview.getPixel(35, 10)) > 200)
            } finally {
                mirroredPreview.recycle()
                store.discardDraft(mirrored)
            }
            val text = DanmuTextStyle(messageFormat = TextFormat(bold = true, italic = true, underline = true))
            // 视频区域允许局部越界，模板重载后必须原样保留。
            val videoRegion = NormalizedRect(.05f, .1f, .95f, .6f).pan(-1f, 0f)
            assertTrue(videoRegion.left < 0f)
            val style = VideoStyle(size = VideoSize.PORTRAIT_MEDIUM, offsetMs = 125, text = text,
                customBackground = CustomBackground(image), videoRegion = videoRegion,
                videoFitMode = VideoFitMode.Crop, videoKeepAudio = false)
            val saved = store.save(null, "样例", style)
            assertFalse(image.id == saved.background.image.id)
            assertEquals(1, resolver.delete(uri, null, null))
            originalPresent = false
            assertTrue(files.exists(saved.background.image))
            val loaded = store.open(saved.id, true)
            assertEquals(125, loaded.offsetMs)
            assertEquals(style.size, loaded.size)
            assertEquals(text, loaded.text)
            assertEquals(videoRegion, loaded.videoRegion)
            assertEquals(VideoFitMode.Crop, loaded.videoFitMode)
            assertFalse(loaded.videoKeepAudio)
            assertTrue(store.list().single().lastUsedAt != null)
            val updated = store.save(saved.id, "更新", loaded.copy(row = 72))
            assertEquals(saved.createdAt, updated.createdAt)
            assertEquals(72, store.list().single().style.row)
            assertFalse(files.exists(saved.background.image))
            store.duplicate(saved.id, "副本")
            store.rename(saved.id, "改名")
            assertTrue(store.list().any { it.name == "改名" })
            store.delete(saved.id)
            assertFalse(files.exists(updated.background.image))
            assertTrue(files.exists(checkNotNull(loaded.customBackground).image))
            val copy = store.list().single()
            assertEquals("副本", copy.name)
            assertEquals(text, copy.style.text)
            assertTrue(files.exists(copy.background.image))
            files.delete(copy.background.image.id)
            assertTrue(store.list().single().missingImage)
        } finally {
            if (originalPresent) resolver.delete(uri, null, null)
            privateDir.deleteRecursively()
        }
    }

    private fun orientedJpeg(orientation: Byte): ByteArray {
        val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        val jpeg = try {
            for (x in 0 until bitmap.width) for (y in 0 until bitmap.height) {
                bitmap.setPixel(x, y, if (x < 20) Color.RED else Color.BLUE)
            }
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
        // EXIF orientation 6 rotates the left half to the top. Orientation 2 mirrors horizontally.
        val exif = byteArrayOf(
            0xff.toByte(), 0xe1.toByte(), 0, 34, 69, 120, 105, 102, 0, 0,
            73, 73, 42, 0, 8, 0, 0, 0, 1, 0, 18, 1, 3, 0,
            1, 0, 0, 0, orientation, 0, 0, 0, 0, 0, 0, 0,
        )
        return jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size)
    }
}
