package com.pockt48.lrc_to_cc_video.data.export.engine

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.media3.common.MimeTypes
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * G11：带视频素材显式选纯弹幕。
 *
 * 素材故意给一个无法打开的内容 URI —— 纯弹幕路径不应读取素材，若读到了必然失败或
 * 把视频/音轨带进成片。因此该用例同时验证「模式切换不夹带视频图层与原声」与
 * 「纯弹幕路径不依赖素材可用性」。
 */
@RunWith(AndroidJUnit4::class)
class PureDanmuWithVideoTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val asset = VideoAsset(
        id = "g11-video",
        fingerprint = "g11",
        access = VideoAssetAccess.Uri("content://com.pockt48.absent/video/g11"),
        metadata = VideoMetadata(
            displayName = "replay.mp4", durationUs = 100_000_000, rotationDegrees = 0,
            displayWidth = 1_920, displayHeight = 1_080, frameRate = 30f,
            containerMime = "video/mp4", videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC, hasAudio = true,
            sizeBytes = 150_125_644, hdr = false, seekable = true, modifiedMs = 0,
        ),
    )

    @Test
    fun pureDanmuWithAVideoKeepsNoVideoLayerAndNoAudio() = runBlocking {
        val output = File(context.cacheDir, "g11-pure-danmu.mp4")
        output.delete()
        val plan = ExportPlan(
            timeline = listOf(Comment(0, "观众", "你好"), Comment(900, "观众", "再见")),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLUE, videoKeepAudio = true),
            clip = ExportClip(0, 2_000_000, keepContext = true),
            video = asset,
            mode = ExportMode.PureDanmu,
        )
        assertTrue(plan.video != null && !plan.composition)

        try {
            val progresses = mutableListOf<Int>()
            Media3ExportEngine(context).encode(output, plan, images = null) { progresses.add(it) }

            assertTrue("成片必须非空", output.length() > 0)
            assertEquals("进度必须单调", progresses.sorted(), progresses)

            val tracks = tracks(output)
            assertEquals("带视频选纯弹幕不得夹带音轨", 1, tracks.size)
            assertEquals(MimeTypes.VIDEO_H264, tracks.single())

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(output.path)
                assertEquals(
                    "1280×720",
                    "1280×720",
                    "${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)}×" +
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                )
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                assertNotNull("成片必须可读出时长", durationMs)
                assertTrue("时长约 2000ms，实际 $durationMs", durationMs!! in 1_880..2_200)
            } finally {
                retriever.release()
            }
        } finally {
            output.delete()
        }
    }

    /** 逐轨读取 MIME；无音轨时返回单元素列表。 */
    private fun tracks(file: File): List<String> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            List(extractor.trackCount) { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) ?: ""
            }
        } finally {
            extractor.release()
        }
    }
}
