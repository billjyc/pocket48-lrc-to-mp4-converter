package com.pockt48.lrc_to_cc_video.data.export.engine

import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.ExportArtifactVerifier
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UX-04 遗留联合回归：非零导出起点 + 非零时间偏移，经生产 Media3 引擎真实导出纯弹幕与完整合成。
 *
 * 判别方式：原始留言 5.6s，偏移 +0.7s 后为 6.3s，导出起点 5.0s，成片中应在 1.3s 出现。
 * - 偏移未应用：成片 0.6s 出现，1.0s 帧就会有红字 → 失败。
 * - 偏移重复应用：成片 2.0s 出现，1.7s 帧没有红字 → 失败。
 * 产物保留在 filesDir/ux05-export，供 adb 取回后用 ffprobe 复核。不写入 VerifiedOutputRegistry。
 */
@UnstableApi
class Ux05OffsetClipExportTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "ux05-export").apply { mkdirs() }

    @Test
    fun pureDanmuAppliesOffsetOnceAtNonZeroStart() = exportAndCheck(ExportMode.PureDanmu)

    @Test
    fun compositionAppliesOffsetOnceAtNonZeroStart() = exportAndCheck(ExportMode.Composition)

    private fun exportAndCheck(mode: ExportMode) = runBlocking {
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            // 绿幕画布；夹具视频为蓝底，便于区分视频图层是否实际合成。
            background = VideoStyle.GREEN,
            text = DanmuTextStyle(nicknameColor = RED, messageColor = RED),
            offsetMs = 700,
            durationMs = 30_000,
            // 视频只占左上角，弹幕判别只统计右半边的蓝底区域。
            videoRegion = NormalizedRect(0f, 0f, 0.45f, 0.45f),
            videoFitMode = VideoFitMode.Fit,
            videoKeepAudio = true,
        )
        val raw = listOf(Comment(5_600, "UX05偏移校验观众", "UX05偏移校验UX05偏移校验UX05偏移校验UX05偏移校验"))
        // 生产路径：时间偏移只在构建时间线时应用一次，导出计划携带已偏移的时间线。
        val timeline = style.timeline(raw)
        assertEquals(6_300L, timeline.single().timeMs)
        val clip = ExportClip(5_000_000, 8_000_000, keepContext = false, frameRateFps = 30)
        val source = asset()
        val video = if (mode == ExportMode.Composition) {
            VideoAsset("ux05-drift", "ux05-drift", VideoAssetAccess.File(source.absolutePath), drift)
        } else null
        val plan = ExportPlan(timeline, style, clip, projectName = "UX-05 偏移回归", video = video, mode = mode)
        val output = File(dir, "ux05-${mode.name}.mp4").apply { delete() }
        Media3ExportEngine(context).encode(output, plan, null) {}
        assertTrue("产物为空", output.isFile && output.length() > 0)

        val spec = OutputSpec(style.size.width, style.size.height, 30)
        val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(output, plan, spec)
        File(dir, "ux05-${mode.name}-container.txt").writeText(container.toString())
        assertTrue("容器检查失败：${container.failures}", container.passed)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.path)
            val before = redPixels(retriever, 1_000_000)
            val after = redPixels(retriever, 1_700_000)
            val last = redPixels(retriever, 2_966_000)
            // 视频图层（左上 45%）中心：完整合成应为素材蓝底，纯弹幕应为绿幕。
            val layer = centerOfVideoLayer(retriever)
            File(dir, "ux05-${mode.name}-layer.txt").writeText("videoLayerCenterArgb=${Integer.toHexString(layer)}")
            if (mode == ExportMode.Composition) {
                assertTrue("完整合成应显示视频图层：${Integer.toHexString(layer)}", Color.blue(layer) > 180 && Color.green(layer) < 90)
            } else {
                assertTrue("纯弹幕不应合成视频：${Integer.toHexString(layer)}", Color.green(layer) > 180 && Color.blue(layer) < 90)
            }
            File(dir, "ux05-${mode.name}-pixels.txt").writeText("before1.0s=$before after1.7s=$after last2.966s=$last")
            assertEquals("偏移未应用：1.0s 不应出现留言", 0, before)
            assertTrue("偏移重复应用或未渲染：1.7s 应出现留言，实际红色像素=$after", after > 200)
            assertTrue("末帧应保留留言，实际红色像素=$last", last > 200)
        } finally {
            retriever.release()
        }
    }

    private fun redPixels(retriever: MediaMetadataRetriever, timeUs: Long): Int {
        val frame = checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)) {
            "无法解码 ${timeUs}us 帧"
        }
        try {
            val startX = frame.width / 2
            val pixels = IntArray(frame.width * frame.height)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            var count = 0
            for (y in 0 until frame.height) for (x in startX until frame.width) {
                val p = pixels[y * frame.width + x]
                if (Color.red(p) > 180 && Color.green(p) < 90 && Color.blue(p) < 110) count++
            }
            return count
        } finally {
            frame.recycle()
        }
    }

    private fun centerOfVideoLayer(retriever: MediaMetadataRetriever): Int {
        val frame = checkNotNull(retriever.getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST))
        try {
            return frame.getPixel((frame.width * 0.225f).toInt(), (frame.height * 0.225f).toInt())
        } finally {
            frame.recycle()
        }
    }

    private fun asset(): File {
        val file = File(dir, drift.displayName)
        if (!file.exists()) {
            instrumentation.context.assets.open("video/${drift.displayName}").use { stream ->
                file.outputStream().use { stream.copyTo(it) }
            }
        }
        return file
    }

    private val drift = VideoMetadata(
        displayName = "drift_30s.mp4",
        durationUs = 30_000_000L,
        rotationDegrees = 0,
        displayWidth = 640,
        displayHeight = 360,
        frameRate = 30f,
        containerMime = "video/mp4",
        videoMime = VideoMetadata.MIME_VIDEO_AVC,
        audioMime = VideoMetadata.MIME_AUDIO_AAC,
        hasAudio = true,
        sizeBytes = 0L,
        hdr = false,
        seekable = true,
        modifiedMs = 0L,
    )

    private companion object {
        val RED = 0xffff0000.toInt()
    }
}
