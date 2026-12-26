package com.pockt48.lrc_to_cc_video.data.export.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.SpeechRenderer
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UX-02 真实导出验证：用带方位标记的竖屏夹具跑生产引擎，核对视频图层的位置与裁剪边界。
 *
 * 夹具 `assets/video/region_marks.mp4`（540×960、2 s）：左半红、右半绿、顶部黄条、底部青条，
 * 背景使用纯蓝。抽帧后按 [videoContentBounds] 推导预览侧的理论内容矩形，
 * 断言内容矩形内不出现背景、矩形外必须是背景 —— 即「预览几何 == 导出几何」。
 */
@UnstableApi
class VideoRegionExportTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "ux02-export")

    private val metadata = VideoMetadata(
        displayName = "region_marks.mp4",
        durationUs = 2_000_000L,
        rotationDegrees = 0,
        displayWidth = 540,
        displayHeight = 960,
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

    private val rotatedMetadata = metadata.copy(
        displayName = "region_marks_rotated.mp4",
        rotationDegrees = 90,
        displayWidth = 960,
        displayHeight = 540,
    )

    private val landscapeMetadata = metadata.copy(
        displayName = "region_marks_landscape.mp4",
        rotationDegrees = 0,
        displayWidth = 960,
        displayHeight = 540,
    )

    @Test
    fun fullRegionFitLeavesBackgroundOnBothSides() =
        export("fit-full", NormalizedRect.Full, VideoFitMode.Fit)

    @Test
    fun fullRegionCropFillsTheWholeCanvas() =
        export("crop-full", NormalizedRect.Full, VideoFitMode.Crop)

    @Test
    fun leftHalfCropFillsTheLeftHalfRegion() = export(
        "crop-left-half",
        NormalizedRect(0f, 0.125f, 0.5f, 0.875f),
        VideoFitMode.Crop,
    )

    @Test
    fun lowerCenterFitKeepsTheContentInsideTheRegion() = export(
        "fit-lower-center",
        NormalizedRect(0.25f, 0.5f, 0.75f, 1f),
        VideoFitMode.Fit,
    )

    /** 轻微越界（锚点仍在 Media3 的 [-1,1] 内）必须保持可见条带位置不变。 */
    @Test
    fun slightlyOverflowingRegionStillExports() = export(
        "crop-slight-overflow",
        NormalizedRect(-0.05f, 0.125f, 0.5f, 0.875f),
        VideoFitMode.Crop,
    )

    /**
     * 严重越界（区域只剩 8% 落在画布内，锚点原始位置 < -1）：必须导出成功，
     * 且只输出画布内的窄条带。此前 Media3 的 `setBackgroundFrameAnchor` 直接抛
     * `IllegalArgumentException` 导致整次导出失败，现由 [CompositionPlan] 裁到画布内。
     */
    @Test
    fun overflowingRegionExportsOnlyTheVisibleStrip() = export(
        "crop-overflow-strip",
        NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f),
        VideoFitMode.Crop,
    )

    /**
     * 带旋转元数据的源（编码 540×960 + rotation=90，显示 960×540）：区域几何必须按
     * 显示尺寸计算，导出画面方向与预览一致，而不是按编码尺寸铺成竖屏。
     */
    @Test
    fun rotatedSourceUsesItsDisplayedOrientation() = export(
        name = "fit-rotated-source",
        region = NormalizedRect(0.25f, 0.1f, 0.75f, 0.9f),
        mode = VideoFitMode.Fit,
        source = rotatedMetadata,
    )

    /**
     * Fit 模式下区域保留 8% 可触达边缘，但等比内容整体左移出画布（只剩右侧 74.5px 可见）：
     * 导出必须成功，且只输出画布内的窄条带。此前若只校验 videoRegion 会漏掉该情况。
     */
    @Test
    fun fitContentPartiallyOffCanvasExportsOnlyTheVisibleStrip() = export(
        "fit-overflow-strip",
        NormalizedRect(-0.5f, 0f, 0.3f, 1f),
        VideoFitMode.Fit,
    )

    /** 原生横屏源（960×540 编码，无旋转元数据）：区域几何必须按横屏尺寸计算。 */
    @Test
    fun nativeLandscapeSourceFitsInsideTheRegion() = export(
        name = "fit-landscape-source",
        region = NormalizedRect(0.25f, 0.125f, 0.75f, 0.875f),
        mode = VideoFitMode.Fit,
        source = landscapeMetadata,
    )

    @Test
    fun speechPreviewAndClippedMp4ShareTimeAndPosition() {
        dir.mkdirs()
        val input = File(dir, metadata.displayName)
        instrumentation.context.assets.open("video/${metadata.displayName}").use { stream ->
            input.outputStream().use { stream.copyTo(it) }
        }
        val output = File(dir, "captions.mp4")
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLUE, videoKeepAudio = false,
            speech = SpeechTrack(listOf(SpeechCue(600, 1250, "同步中文字幕"))),
        )
        val plan = ExportPlan(emptyList(), style, ExportClip(500_000, 2_000_000, keepContext = false))
        runBlocking {
            Media3ExportEngine(context).encodeComposition(
                file = output, plan = plan, video = CompositionVideo(Uri.fromFile(input), metadata), images = null,
            ) {}
        }
        val preview = SpeechRenderer(style)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.path)
            assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
            assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
            val reference = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            requireNotNull(preview.prepare(800_000)).draw(Canvas(reference))
            assertTrue(preview.prepare(1_500_000) == null)
            val pixels = mutableListOf<Pair<Int, Int>>()
            for (y in 500 until 720) for (x in 380 until 900) {
                if (reference.getPixel(x, y) == Color.WHITE) pixels.add(x to y)
            }
            assertTrue(pixels.size > 100)
            fun matching(timeUs: Long): Int {
                val frame = requireNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
                return pixels.count { (x, y) ->
                    val px = frame.getPixel(x, y)
                    minOf(Color.red(px), Color.green(px), Color.blue(px)) > 165
                }.also { frame.recycle() }
            }
            assertTrue("字幕应随裁剪起点前移", matching(300_000) > pixels.size / 2)
            assertTrue("字幕结束后不应残留", matching(1_000_000) < pixels.size / 10)
            reference.recycle()
        } finally {
            retriever.release()
        }
    }

    private fun export(
        name: String,
        region: NormalizedRect,
        mode: VideoFitMode,
        source: VideoMetadata = metadata,
    ) {
        dir.mkdirs()
        val input = File(dir, source.displayName)
        instrumentation.context.assets.open("video/${source.displayName}").use { stream ->
            input.outputStream().use { stream.copyTo(it) }
        }
        val output = File(dir, "$name.mp4")
        output.delete()
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = VideoStyle.BLUE,
            videoRegion = region,
            videoFitMode = mode,
            videoKeepAudio = false,
        )
        val plan = ExportPlan(
            timeline = emptyList(),
            style = style,
            clip = ExportClip(0, 2_000_000, keepContext = false),
        )
        val failure = runCatching {
            runBlocking {
                Media3ExportEngine(context).encodeComposition(
                    file = output,
                    plan = plan,
                    video = CompositionVideo(Uri.fromFile(input), source),
                    images = null,
                ) { }
            }
        }.exceptionOrNull()

        check(failure == null) { "导出失败：$failure" }
        assertTrue("产物为空：${output.path}", output.isFile && output.length() > 0)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.path)
            val frame = requireNotNull(
                retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC),
            ) { "无法解码 ${output.path}" }
            assertEquals(1280, frame.width)
            assertEquals(720, frame.height)
            if (name == "crop-left-half" || name == "fit-lower-center" ||
                name == "crop-overflow-strip" || name == "fit-rotated-source" ||
                name == "fit-overflow-strip" || name == "fit-landscape-source"
            ) {
                File(dir, "$name.png").outputStream().use {
                    frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }

            val regionPx = videoRegionBounds(region, frame.width, frame.height)
            val content = videoContentBounds(regionPx, source.displayWidth, source.displayHeight, mode)
            // Crop 会把内容裁到区域，可见部分就是区域本身；Fit 不铺满区域，可见部分是内容矩形。
            val visible = when (mode) {
                VideoFitMode.Crop -> regionPx.toPicture().intersect(0f, 0f, frame.width.toFloat(), frame.height.toFloat())
                VideoFitMode.Fit -> content.intersect(0f, 0f, frame.width.toFloat(), frame.height.toFloat())
            }
            require(visible.width >= 48f && visible.height >= 48f) { "可见内容过小：$visible" }

            val inside = samplePoints(visible, inset = 16)
            val outside = outsidePoints(visible, frame.width, frame.height)
            val insideBackground = inside.count { isBackground(frame.getPixel(it.first, it.second)) }
            val outsideOnBackground = outside.count { isBackground(frame.getPixel(it.first, it.second)) }
            File(dir, "$name.txt").writeText(
                "region=$regionPx\n" +
                    "content=$content visible=$visible\n" +
                    "insideBackground=$insideBackground/${inside.size} " +
                    "outsideOnBackground=$outsideOnBackground/${outside.size}\n",
            )
            assertEquals("内容矩形内出现背景色，导出几何与预览不一致：$inside", 0, insideBackground)
            if (outside.isNotEmpty()) {
                assertEquals("内容矩形外未露出背景色：$outside", outside.size, outsideOnBackground)
            }
        } finally {
            retriever.release()
            output.delete()
        }
    }

    private fun PixelBounds.toPicture() = PictureBounds(
        left = left.toFloat(),
        top = top.toFloat(),
        width = width.toFloat(),
        height = height.toFloat(),
    )

    private fun PictureBounds.intersect(left: Float, top: Float, right: Float, bottom: Float) =
        PictureBounds(
            left = maxOf(this.left, left),
            top = maxOf(this.top, top),
            width = minOf(this.left + width, right) - maxOf(this.left, left),
            height = minOf(this.top + height, bottom) - maxOf(this.top, top),
        )

    private fun isBackground(pixel: Int): Boolean {
        val distance = abs((pixel shr 16 and 0xFF) - 0) +
            abs((pixel shr 8 and 0xFF) - 0) +
            abs((pixel and 0xFF) - 255)
        return distance <= 72
    }

    private fun samplePoints(bounds: PictureBounds, inset: Int): List<Pair<Int, Int>> {
        val left = bounds.left.toInt()
        val top = bounds.top.toInt()
        val right = (bounds.left + bounds.width).toInt()
        val bottom = (bounds.top + bounds.height).toInt()
        val xs = listOf(left + inset, (left + right) / 2, right - inset)
        val ys = listOf(top + inset, (top + bottom) / 2, bottom - inset)
        return xs.flatMap { x -> ys.map { y -> x to y } }
    }

    private fun outsidePoints(bounds: PictureBounds, width: Int, height: Int): List<Pair<Int, Int>> {
        val candidates = listOf(
            8 to 8,
            width - 8 to 8,
            8 to height - 8,
            width - 8 to height - 8,
            width / 2 to 8,
            width / 2 to height - 8,
            8 to height / 2,
            width - 8 to height / 2,
        )
        return candidates.filter { (x, y) -> !bounds.contains(x.toFloat(), y.toFloat()) }
    }
}
