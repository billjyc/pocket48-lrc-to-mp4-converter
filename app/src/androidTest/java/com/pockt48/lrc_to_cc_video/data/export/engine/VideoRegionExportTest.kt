package com.pockt48.lrc_to_cc_video.data.export.engine

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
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
import org.junit.Before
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
    private lateinit var fixture: File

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

    @Before
    fun copyFixture() {
        dir.mkdirs()
        fixture = File(dir, "region_marks.mp4")
        instrumentation.context.assets.open("video/region_marks.mp4").use { input ->
            fixture.outputStream().use { output -> input.copyTo(output) }
        }
    }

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
     * 局部越界到 anchorX < -1 时，Media3 的 `setBackgroundFrameAnchor` 只接受 [-1,1]，
     * 导出会失败。本用例固化该实测结论；引擎支持越界后的正确表达后需改为成功断言。
     */
    @Test
    fun overflowingRegionIsRejectedByTheCompositionEngine() = export(
        "crop-overflow-left",
        NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f),
        VideoFitMode.Crop,
        expectFailure = true,
    )

    private fun export(
        name: String,
        region: NormalizedRect,
        mode: VideoFitMode,
        expectFailure: Boolean = false,
    ) {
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
                    video = CompositionVideo(Uri.fromFile(fixture), metadata),
                    images = null,
                ) { }
            }
        }.exceptionOrNull()

        if (expectFailure) {
            val chain = generateSequence(failure) { it.cause }.toList()
            File(dir, "$name.txt").writeText(chain.joinToString("\n") { it.toString() })
            assertTrue("越界区域应被拒绝，但导出成功：${output.path}", failure != null)
            assertTrue(
                "失败必须源自锚点越界约束（setBackgroundFrameAnchor 的 [-1,1]）：$chain",
                chain.any { it is IllegalArgumentException },
            )
            output.delete()
            return
        }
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
            if (name == "crop-left-half" || name == "fit-lower-center") {
                File(dir, "$name.png").outputStream().use {
                    frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }

            val regionPx = videoRegionBounds(region, frame.width, frame.height)
            val content = videoContentBounds(regionPx, 540, 960, mode)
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
