package com.pockt48.lrc_to_cc_video.data.video

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * G3/G4 时长差异回归：含 edit list 的 MP4 在 `MediaMetadataRetriever` 中可能返回
 * 媒体时长（mdhd = 2.2s），而容器展示时长为 mvhd（1.7s）。元数据读取必须以展示时长
 * 作为可编辑/可导出边界，避免默认导出把超出可播放末尾的时间段作为时钟补帧。
 */
@RunWith(AndroidJUnit4::class)
class Mp4PresentationDurationDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val reader = VideoMetadataReader(context)
    private val dir = File(context.filesDir, "g104")

    @Test
    fun editListFixtureUsesPresentationDurationFromMovieHeader() = runBlocking {
        val file = fixture("editlist_trim.mp4")
        val metadata = reader.readFile(file)
        Log.i(TAG, "editlist durationUs=${metadata.durationUs} frameRate=${metadata.frameRate}")
        // 夹具 mvhd=1.700s，mdhd 视频=2.2s / 音频≈2.223s；必须读取展示时长。
        assertEquals(1_700_000L, metadata.durationUs)
        // 指纹时长保持旧读取结果，保证旧草稿「重新关联原片」的指纹校验兼容。
        assertTrue(
            "指纹时长应保留修正前读取值：${metadata.fingerprintDurationUs}",
            metadata.fingerprintDurationUs > metadata.durationUs,
        )
    }

    @Test
    fun normalFixtureWithoutEditListKeepsContainerDuration() = runBlocking {
        val file = fixture("drift_30s.mp4")
        val metadata = reader.readFile(file)
        Log.i(TAG, "normal durationUs=${metadata.durationUs} frameRate=${metadata.frameRate}")
        assertTrue("正常 MP4 展示时长不应异常缩小：${metadata.durationUs}", metadata.durationUs in 29_900_000..30_100_000)
    }

    private fun fixture(name: String): File {
        val file = File(dir, name)
        if (!file.isFile) {
            dir.mkdirs()
            testAssets.open(name).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        check(file.isFile) { "缺少夹具 ${file.absolutePath}" }
        return file
    }

    private companion object {
        const val TAG = "Mp4DurationDevice"
    }
}
