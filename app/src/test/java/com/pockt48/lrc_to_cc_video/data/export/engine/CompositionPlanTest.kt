package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 几何口径取自 Phase 10.4 联测夹具：竖屏 540×960 素材放入 1280×720 的左侧半区。
 * 期望值按 CompositionGateTest 实测结果（720p Crop 占 x=0…639、1080p Fit 中心行 x=252…709）换算。
 */
class CompositionPlanTest {
    private val leftHalf = NormalizedRect(0f, 0.125f, 0.5f, 0.875f)
    private val portrait = metadata()

    @Test
    fun cropsPortraitSourceToFillTheLeftHalfRegion() {
        val plan = CompositionPlan.of(
            clip = ExportClip(1_012_345, 4_012_345, keepContext = true),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = leftHalf,
                videoFitMode = VideoFitMode.Crop,
            ),
            metadata = portrait,
            videoStartUs = 512_345,
        )

        assertEquals(1280, plan.canvasWidthPx)
        assertEquals(720, plan.canvasHeightPx)
        // 区域宽 640、高 540，画布中心到区域中心位移 -320px / 0px。
        assertEquals(-0.5f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
        // Crop 只做居中裁剪：横向不裁，纵向裁到 540/1137.778。
        assertEquals(-1f, plan.cropLeft, 1e-6f)
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertEquals(540f / (960f * 640f / 540f), plan.cropTop, 1e-6f)
        assertEquals(-plan.cropTop, plan.cropBottom, 1e-6f)
        assertEquals(640f / 540f, plan.scaleX, 1e-6f)
        assertEquals(540f / 456f, plan.scaleY, 1e-6f)
    }

    @Test
    fun fitsPortraitSourceInsideTheRegionWithoutCropping() {
        val plan = CompositionPlan.of(
            clip = ExportClip(0, 3_000_000, keepContext = true),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_LARGE,
                videoRegion = leftHalf,
                videoFitMode = VideoFitMode.Fit,
            ),
            metadata = portrait,
            videoStartUs = 0,
        )

        assertEquals(-1f, plan.cropLeft, 1e-6f)
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertEquals(-1f, plan.cropBottom, 1e-6f)
        assertEquals(1f, plan.cropTop, 1e-6f)
        // Fit 比例 0.84375：内容 455.625×810，居中于 960×810 的区域。
        assertEquals(455.625f / 540f, plan.scaleX, 1e-6f)
        assertEquals(810f / 960f, plan.scaleY, 1e-6f)
        assertEquals(-0.5f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
    }

    @Test
    fun placesTheVideoAtTheRegionCenterForOffCenterRegions() {
        val plan = CompositionPlan.of(
            clip = ExportClip(0, 3_000_000, keepContext = true),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(0.5f, 0.5f, 1f, 1f),
                videoFitMode = VideoFitMode.Crop,
            ),
            metadata = portrait,
            videoStartUs = 0,
        )

        // 区域 (640,360)-(1280,720)，中心 (960,540)，画布中心 (640,360)：X 右移半画布、Y 下移半画布。
        // 锚点 Y 轴按 NDC 向上为正，故下方区域对应 -0.5（真机验证见 CompositionEngineTest）。
        assertEquals(0.5f, plan.overlayAnchorX, 1e-6f)
        assertEquals(-0.5f, plan.overlayAnchorY, 1e-6f)
    }

    @Test
    fun placesTheVideoAtTheTopOfTheCanvasForUpperRegions() {
        val plan = CompositionPlan.of(
            clip = ExportClip(0, 3_000_000, keepContext = true),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(0.25f, 0f, 0.75f, 0.25f),
                videoFitMode = VideoFitMode.Crop,
            ),
            metadata = portrait,
            videoStartUs = 0,
        )

        // 区域 (320,0)-(960,180)，中心 (640,90)：X 居中、Y 上移 270px 对应 +0.75。
        assertEquals(0f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0.75f, plan.overlayAnchorY, 1e-6f)
    }

    @Test
    fun subtractsThePreRollOnceFromTheVideoItemStart() {
        val plan = CompositionPlan.of(
            clip = ExportClip(1_012_345, 4_012_345, keepContext = true),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            metadata = portrait,
            videoStartUs = 512_345,
        )

        assertEquals(500_000L, plan.preRollUs)
        assertEquals(1_012_345L, plan.audioStartUs)
        assertEquals(4_012_345L, plan.videoEndUs)
        assertEquals(3_000_000L, plan.durationUs)
        assertEquals(3_000L, plan.durationMs)
    }

    @Test
    fun mediaClockDurationCoversAllPlannedFramesForNonIntegerTrim() {
        // 650ms→1651ms（1001ms）：计划 31 帧，末帧 PTS=1,000,000us < durationUs。
        // Media3 图片时钟按 round(durationMs*fps/1000) 生成帧，只用 1001ms 会得到 30 帧。
        val trimmed = CompositionPlan.of(
            clip = ExportClip(650_000, 1_651_000, keepContext = true, frameRateFps = 30),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            metadata = portrait,
            videoStartUs = 0,
        )
        assertEquals(1_001_000L, trimmed.durationUs)
        assertEquals(1_001L, trimmed.durationMs)
        assertEquals(31L, trimmed.frameCount)
        assertEquals(1_033_333L, trimmed.presentationEndUs)
        assertEquals(1_034L, trimmed.outputDurationMs)

        val exact = CompositionPlan.of(
            clip = ExportClip(0, 3_000_000, keepContext = true, frameRateFps = 30),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            metadata = portrait,
            videoStartUs = 0,
        )
        assertEquals(90L, exact.frameCount)
        assertEquals(3_000_000L, exact.presentationEndUs)
        assertEquals(3_000L, exact.outputDurationMs)
    }

    @Test
    fun keepsAudioOnlyForAacSourcesWhenTheStyleAllowsIt() {
        val clip = ExportClip(0, 3_000_000, keepContext = true)
        fun plan(style: VideoStyle, meta: VideoMetadata) =
            CompositionPlan.of(clip, style, meta, videoStartUs = 0)

        assertTrue(plan(VideoStyle(), portrait).keepAudio)
        assertFalse(plan(VideoStyle(videoKeepAudio = false), portrait).keepAudio)
        assertFalse(plan(VideoStyle(), metadata(hasAudio = false)).keepAudio)
    }

    @Test
    fun overflowRegionIsClippedToTheCanvasSoTheAnchorStaysInRange() {
        // 越界视频区域（向左越界到只剩 8% 可触达边缘）：画布外的像素不进输出，
        // 因此先把显示矩形裁到画布内，锚点必须留在 Media3 setBackgroundFrameAnchor 的 [-1,1]。
        val plan = CompositionPlan.of(
            clip = ExportClip(0, 3_000_000, keepContext = true),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f),
                videoFitMode = VideoFitMode.Crop,
            ),
            metadata = portrait,
            videoStartUs = 0,
        )

        // 可见条带 = 区域与画布的交集：x 0…103、y 144…576。
        assertEquals((103f / 1280f) - 1f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
        assertTrue(plan.overlayAnchorX in -1f..1f)
        // 裁掉左侧不可见部分：保留整帧的右端，左边界内收到 0.7227。
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertEquals(-1f + 1280f / 743f, plan.cropLeft, 1e-6f)
        // 裁剪像素 × 缩放 = 输出像素，条带宽度必须等于 103px。
        assertEquals(103f, plan.scaleX * (540f * 103f / 743f).roundToInt(), 1e-4f)
        assertEquals(432f, plan.scaleY * (960f * 432f / (960f * 743f / 540f)).roundToInt(), 1e-4f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRegionsThatFallCompletelyOutsideTheCanvas() {
        CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(-1.5f, 0.2f, -0.6f, 0.8f),
            ),
            portrait,
            videoStartUs = 0,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHdrSources() {
        CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(),
            metadata(hdr = true),
            videoStartUs = 0,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonAvcVideoSources() {
        CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(),
            metadata(videoMime = "video/hevc"),
            videoStartUs = 0,
        )
    }

    // --- Fit 越界专项（Final Gate）：只校验 videoRegion 合法不够，必须校验内容矩形与画布的交集 ---

    @Test(expected = IllegalArgumentException::class)
    fun fitsContentThatIsEntirelyOffCanvasIsRejected() {
        // 区域保留 8% 可触达边缘（right=0.08），但 Fit 后 243px 的内容矩形整体落在画布左外，
        // 与画布无交集。此前只校验 videoRegion 无法发现这一点，现按「内容∩画布为空」拒绝。
        CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(-0.92f, 0.2f, 0.08f, 0.8f),
                videoFitMode = VideoFitMode.Fit,
            ),
            portrait,
            videoStartUs = 0,
        )
    }

    @Test
    fun fitsContentPartiallyOffCanvasIsClippedToTheVisiblePortion() {
        val plan = CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(-0.5f, 0f, 0.3f, 1f),
                videoFitMode = VideoFitMode.Fit,
            ),
            portrait,
            videoStartUs = 0,
        )

        // Fit 内容 405×720，中心在 x=-256：内容矩形 (-330.5, 0, 405, 720)，与画布交得左侧 74.5px 条带。
        assertEquals(74.5f / 1280f - 1f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
        assertTrue(plan.overlayAnchorX in -1f..1f)
        assertEquals(-1f + 2f * 330.5f / 405f, plan.cropLeft, 1e-6f)
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertEquals(1f, plan.cropTop, 1e-6f)
        assertEquals(-1f, plan.cropBottom, 1e-6f)
        // 裁剪像素 × 缩放 = 输出像素：可见条带宽度必须等于 74.5px、高度等于 720px。
        assertEquals(74.5f / 99f, plan.scaleX, 1e-4f)
        assertEquals(720f / 960f, plan.scaleY, 1e-6f)
    }

    @Test
    fun cropRegionOverflowingVerticallyIsClippedToTheVisibleStrip() {
        val plan = CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(0.2f, 0.5f, 0.8f, 1.28f),
                videoFitMode = VideoFitMode.Crop,
            ),
            portrait,
            videoStartUs = 0,
        )

        // 区域向下越界，可见部分为顶部 (256,360)-(1024,720)。
        assertEquals(0f, plan.overlayAnchorX, 1e-6f)
        assertEquals(-0.5f, plan.overlayAnchorY, 1e-6f)
        assertEquals(-1f, plan.cropLeft, 1e-6f)
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertTrue(plan.cropTop in 0f..1f)
        assertTrue(plan.cropBottom in -1f..0f)
        // 可见条带高度必须等于 360px：cropHeight = round(960×(cropTop-cropBottom)/2)，scaleY×cropHeight=输出像素。
        val cropHeight = (960f * (plan.cropTop - plan.cropBottom) / 2f).roundToInt()
        assertEquals(360f, plan.scaleY * cropHeight, 1e-3f)
    }

    @Test
    fun extremeAspectRatioSourceStillComposesWithInRangeCrop() {
        val plan = CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, videoFitMode = VideoFitMode.Crop),
            metadata(width = 1920, height = 240),
            videoStartUs = 0,
        )

        assertEquals(0f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
        assertTrue(plan.cropLeft in -1f..1f && plan.cropRight in -1f..1f)
        assertTrue(plan.cropBottom in -1f..1f && plan.cropTop in -1f..1f)
        assertTrue(plan.scaleX > 0f && plan.scaleY > 0f)
        // 横向居中裁剪两侧等宽：cropLeft + cropRight == 0。
        assertEquals(0f, plan.cropLeft + plan.cropRight, 1e-6f)
    }

    @Test
    fun minimumSizeRegionStillComposes() {
        val plan = CompositionPlan.of(
            ExportClip(0, 3_000_000, keepContext = true),
            VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                videoRegion = NormalizedRect(0.49f, 0.49f, 0.51f, 0.51f),
                videoFitMode = VideoFitMode.Crop,
            ),
            portrait,
            videoStartUs = 0,
        )

        assertEquals(0f, plan.overlayAnchorX, 1e-6f)
        assertEquals(0f, plan.overlayAnchorY, 1e-6f)
        assertEquals(-1f, plan.cropLeft, 1e-6f)
        assertEquals(1f, plan.cropRight, 1e-6f)
        assertEquals(0f, plan.cropTop + plan.cropBottom, 1e-6f)
        assertTrue(plan.scaleX > 0f && plan.scaleY > 0f)
    }

    private fun metadata(
        width: Int = 540,
        height: Int = 960,
        hasAudio: Boolean = true,
        hdr: Boolean = false,
        videoMime: String = VideoMetadata.MIME_VIDEO_AVC,
    ) = VideoMetadata(
        displayName = "b.mp4",
        durationUs = 423_299_000L,
        rotationDegrees = 0,
        displayWidth = width,
        displayHeight = height,
        frameRate = 60f,
        containerMime = "video/mp4",
        videoMime = videoMime,
        audioMime = if (hasAudio) VideoMetadata.MIME_AUDIO_AAC else null,
        hasAudio = hasAudio,
        sizeBytes = 150_125_644L,
        hdr = hdr,
        seekable = true,
        modifiedMs = 0L,
    )
}
