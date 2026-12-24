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
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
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
            assertFalse(image.id == checkNotNull(saved.background).image.id)
            assertEquals(1, resolver.delete(uri, null, null))
            originalPresent = false
            assertTrue(files.exists(checkNotNull(saved.background).image))
            val loaded = store.open(saved.id, true)
            assertEquals(0, loaded.offsetMs)
            assertEquals(style.size, loaded.size)
            assertEquals(text, loaded.text)
            assertEquals(videoRegion, loaded.videoRegion)
            assertEquals(VideoFitMode.Crop, loaded.videoFitMode)
            assertTrue(loaded.videoKeepAudio)
            assertEquals(null, store.list().single().lastUsedAt)
            store.markUsed(saved.id)
            assertTrue(store.list().single().lastUsedAt != null)
            val updated = store.save(saved.id, "更新", loaded.copy(row = 72))
            assertEquals(saved.createdAt, updated.createdAt)
            assertEquals(72, store.list().single().style.row)
            assertFalse(files.exists(checkNotNull(saved.background).image))
            store.duplicate(saved.id, "副本")
            store.rename(saved.id, "改名")
            assertTrue(store.list().any { it.name == "改名" })
            store.delete(saved.id)
            assertFalse(files.exists(checkNotNull(updated.background).image))
            assertTrue(files.exists(checkNotNull(loaded.customBackground).image))
            val copy = store.list().single()
            assertEquals("副本", copy.name)
            assertEquals(text, copy.style.text)
            assertTrue(files.exists(checkNotNull(copy.background).image))
            files.delete(checkNotNull(copy.background).image.id)
            assertTrue(store.list().single().missingImage)
            assertTrue(runCatching { store.open(copy.id, use = true) }.exceptionOrNull() is IOException)
            store.save(copy.id, "纯色", VideoStyle(background = VideoStyle.BLUE, solidRegion = videoRegion.move(0f, 0f)))
            val solid = store.open(copy.id, use = true)
            assertEquals(null, solid.customBackground)
            assertEquals(VideoStyle.BLUE, solid.background)
            assertEquals(videoRegion.move(0f, 0f), solid.solidRegion)
            assertFalse(store.list().single().missingImage)
        } finally {
            if (originalPresent) resolver.delete(uri, null, null)
            privateDir.deleteRecursively()
        }
    }

    @Test
    fun saveAndSaveAsTemplatesReloadWithTheirConfigurations() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val privateDir = File(target.cacheDir, "template-reopen-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = privateDir
        }
        try {
            val files = BackgroundImageFiles(context)
            val store = CustomTemplateStore(context, files)
            val imageDir = File(privateDir, "background-images").apply { mkdirs() }
            val sourceImage = BackgroundImage("task-${UUID.randomUUID()}", 40, 20)
            File(imageDir, sourceImage.id).writeBytes(orientedJpeg(1))
            val originalRegion = NormalizedRect(0.1f, 0.2f, 0.8f, 0.7f)
            val originalStyle = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                offsetMs = 500,
                durationMs = 9_000,
                customBackground = CustomBackground(sourceImage, originalRegion, "原模板"),
            )
            val saved = store.save(null, "原模板", originalStyle)
            val reopened = store.open(saved.id, use = false)
            assertEquals(originalRegion, reopened.customBackground?.region)
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, reopened.size)
            assertEquals(0, reopened.offsetMs)
            assertEquals(0, reopened.durationMs)

            val updatedRegion = NormalizedRect(0.2f, 0.25f, 0.7f, 0.75f)
            val updated = store.save(
                saved.id,
                "保存后",
                reopened.copy(
                    size = VideoSize.LANDSCAPE_LARGE,
                    offsetMs = 1_500,
                    durationMs = 12_000,
                    customBackground = reopened.customBackground?.copy(region = updatedRegion),
                ),
            )
            val updatedReopened = store.open(updated.id, use = false)
            assertEquals("保存后", updatedReopened.customBackground?.name)
            assertEquals(updatedRegion, updatedReopened.customBackground?.region)
            assertEquals(VideoSize.LANDSCAPE_LARGE.aspectLabel, updatedReopened.size.aspectLabel)
            assertEquals(0, updatedReopened.offsetMs)
            assertEquals(0, updatedReopened.durationMs)

            val copyRegion = NormalizedRect(0.05f, 0.05f, 0.45f, 0.45f)
            val copy = store.save(
                null,
                "保存后 副本",
                updatedReopened.copy(
                    offsetMs = 800,
                    customBackground = updatedReopened.customBackground?.copy(region = copyRegion),
                ),
            )
            assertTrue(copy.id != saved.id)
            val originalAfterCopy = store.open(saved.id, use = false)
            assertEquals("保存后", originalAfterCopy.customBackground?.name)
            assertEquals(updatedRegion, originalAfterCopy.customBackground?.region)
            assertEquals(VideoSize.LANDSCAPE_LARGE.aspectLabel, originalAfterCopy.size.aspectLabel)
            assertEquals(0, originalAfterCopy.offsetMs)
            assertEquals(0, originalAfterCopy.durationMs)

            val copyReopened = store.open(copy.id, use = false)
            assertEquals("保存后 副本", copyReopened.customBackground?.name)
            assertEquals(copyRegion, copyReopened.customBackground?.region)
            assertEquals(VideoSize.LANDSCAPE_LARGE.aspectLabel, copyReopened.size.aspectLabel)
            assertEquals(0, copyReopened.offsetMs)
            assertEquals(0, copyReopened.durationMs)
            assertEquals(setOf("保存后", "保存后 副本"), store.list().map { it.name }.toSet())
        } finally {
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
