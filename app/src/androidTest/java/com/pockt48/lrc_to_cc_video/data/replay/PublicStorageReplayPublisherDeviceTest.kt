package com.pockt48.lrc_to_cc_video.data.replay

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
