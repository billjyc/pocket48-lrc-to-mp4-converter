package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.export.MediaStoreVideos
import kotlinx.coroutines.Job
import java.util.UUID
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.GalleryPublisher
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证回放下载产物发布到 MediaStore 公共相册目录（Movies/<folder>）并可被后续读取。 */
class PublicStorageReplayPublisherDeviceTest {
    @Test
    fun nestedAlbumSupportsExportRecoveryAndGalleryLookup() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val gallery = GalleryPublisher(context)
        val works = MediaStoreVideos(context)
        val file = File.createTempFile("album", ".mp4", context.cacheDir)
        try {
            instrumentation.context.assets.open("video/sample_h264_aac.mp4").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            for (folder in listOf("DCIM/幕刻测试/剪辑", "Movies/幕刻测试/合成")) {
                val record = ExportJournal.Record("20261225-103000-111-${UUID.randomUUID()}", bytes = file.length(), folder = folder)
                val saved = gallery.publish(file, record, Job()) {}
                try {
                    assertTrue(gallery.recover(record.copy(uri = saved.uri)) is ExportState.Saved)
                    assertTrue(gallery.checkPublished(record.copy(uri = saved.uri)) is ExportState.Saved)
                    assertTrue(works.find(saved.uri)?.folder?.endsWith(folder) == true)
                    assertTrue(works.list().any { it.uri == saved.uri && it.available })
                    assertTrue(gallery.resolveUniqueName(record.filename, folder) != record.filename)
                } finally {
                    gallery.deletePublished(android.net.Uri.parse(saved.uri))
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun publishFileWritesVideoIntoConfiguredMoviesFolderAndReturnsReadableUri() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val gallery = GalleryPublisher(context)
        val folder = "幕刻回放测试"
        val filename = "回放发布测试_${System.currentTimeMillis()}.mp4"
        val file = File(context.cacheDir, "replay-publish-fixture.mp4")
        instrumentation.context.assets.open("video/sample_h264_aac.mp4").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        val uri = gallery.publishFile(file, filename, folder)
        try {
            val projection = if (Build.VERSION.SDK_INT >= 29) {
                arrayOf(
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.RELATIVE_PATH,
                    MediaStore.Video.Media.IS_PENDING,
                )
            } else {
                arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATA)
            }
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                assertTrue("发布后应能查询到相册记录", cursor.moveToFirst())
                assertEquals(filename, cursor.getString(0))
                if (Build.VERSION.SDK_INT >= 29) {
                    assertEquals("${Environment.DIRECTORY_MOVIES}/$folder/", cursor.getString(1))
                    assertEquals(0, cursor.getInt(2))
                } else {
                    assertEquals(
                        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "$folder/$filename").absolutePath,
                        cursor.getString(1),
                    )
                }
            } ?: error("无法查询已发布的相册记录")
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                assertEquals(file.length(), descriptor.length)
            } ?: error("发布后的相册视频不可读取")
        } finally {
            context.contentResolver.delete(uri, null, null)
            file.delete()
        }
    }
}
