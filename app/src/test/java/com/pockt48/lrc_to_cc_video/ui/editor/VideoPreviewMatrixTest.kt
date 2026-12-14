package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 验证预览矩阵改为「视图物理尺寸为源、内容矩形 D 为目标」后的坐标计算。
 *
 * 与 `UX-02-matrix-coordinate-report.md` 的候选值一致：FILL 的非等比缩放用于还原
 * 解码帧被按视图比例拉伸后的正确宽高比。
 */
class VideoPreviewMatrixTest {
    private val canvasWidth = 1280
    private val canvasHeight = 720
    private val videoWidth = 540
    private val videoHeight = 960

    // 输出像素→物理像素换算只影响平移、不影响缩放；取非 1 值核对平移也随物理坐标缩放。
    private val p = 1247f / 1280f

    @Test
    fun `full fit is identity because the view equals the content`() {
        val m = matrix(NormalizedRect.Full, VideoFitMode.Fit)
        assertEquals(1f, m.scaleX, 0.001f)
        assertEquals(1f, m.scaleY, 0.001f)
        assertEquals(0f, m.translateX, 0.001f)
        assertEquals(0f, m.translateY, 0.001f)
    }

    @Test
    fun `crop keeps horizontal scale and stretches vertically to the full content`() {
        val m = matrix(NormalizedRect(0f, 0.125f, 0.5f, 0.875f), VideoFitMode.Crop)
        // 内容 640×1137.78，可见视口 640×540：横向 1:1，纵向放大到完整内容高。
        assertEquals(1f, m.scaleX, 0.001f)
        assertEquals(2.107f, m.scaleY, 0.001f)
        assertEquals(0f, m.translateX, 0.001f)
        assertEquals(-298.889f * p, m.translateY, 0.01f)
    }

    @Test
    fun `severe overflow crop zooms into the visible strip`() {
        val m = matrix(NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f), VideoFitMode.Crop)
        assertEquals(7.214f, m.scaleX, 0.01f)
        assertEquals(3.058f, m.scaleY, 0.01f)
        assertEquals(-640f * p, m.translateX, 0.01f)
        assertEquals(-444.444f * p, m.translateY, 0.01f)
    }

    @Test
    fun `partial overflow fit keeps vertical scale and shifts horizontally`() {
        val m = matrix(NormalizedRect(-0.5f, 0f, 0.3f, 1f), VideoFitMode.Fit)
        assertEquals(5.436f, m.scaleX, 0.01f)
        assertEquals(1f, m.scaleY, 0.001f)
        assertEquals(-330.5f * p, m.translateX, 0.01f)
        assertEquals(0f, m.translateY, 0.001f)
    }

    private fun matrix(region: NormalizedRect, mode: VideoFitMode): VideoPreviewMatrix {
        val regionPx = videoRegionBounds(region, canvasWidth, canvasHeight)
        val content = videoContentBounds(regionPx, videoWidth, videoHeight, mode)
        val displayed = when (mode) {
            VideoFitMode.Crop -> PictureBounds(
                regionPx.left.toFloat(),
                regionPx.top.toFloat(),
                regionPx.width.toFloat(),
                regionPx.height.toFloat(),
            )
            VideoFitMode.Fit -> content
        }
        val visibleLeft = displayed.left.coerceAtLeast(0f)
        val visibleTop = displayed.top.coerceAtLeast(0f)
        val visibleRight = (displayed.left + displayed.width).coerceAtMost(canvasWidth.toFloat())
        val visibleBottom = (displayed.top + displayed.height).coerceAtMost(canvasHeight.toFloat())
        return videoPreviewMatrix(
            content = content,
            visibleLeft = visibleLeft,
            visibleTop = visibleTop,
            visibleWidth = visibleRight - visibleLeft,
            visibleHeight = visibleBottom - visibleTop,
            physicalPerOutputPx = p,
        )
    }
}
