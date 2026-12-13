package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds

/**
 * 预览中的视频图层：固定视口 + Matrix 变换。
 *
 * 几何口径与导出 [com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPlan] 一致：
 * C = 画布，R = 视频区域，D = 内容矩形（按 Fit/Crop 计算），V = D∩R∩C（可见矩形）。
 * TextureView 只占 V（视口恒在画布合法范围内），[Matrix] 把视频纹理映射到 D，由视图边界
 * 裁掉 V 之外的内容。视口缩小是裁剪，不是重新拉伸整帧视频。
 *
 * 已知限制：SurfaceTexture 的 buffer 尺寸被绑到视图尺寸，解码器按视图比例缩放视频，
 * 当 V 的宽高比偏离视频宽高比时（Crop/严重越界）会出现缩放误差，详见
 * `UX-02-texture-transform-report.md`。
 */
@Composable
internal fun VideoSurfaceLayer(
    player: VideoPlayer,
    asset: VideoAsset,
    style: VideoStyle,
    canvasWidth: Dp,
    region: NormalizedRect = style.videoRegion,
) {
    val metadata = asset.metadata
    if (metadata.displayWidth <= 0 || metadata.displayHeight <= 0) return
    val density = LocalDensity.current
    val dpPerOutputPx = canvasWidth.value / style.size.width
    val physicalPerOutputPx = with(density) { canvasWidth.toPx() } / style.size.width.toFloat()

    val regionPx = videoRegionBounds(region, style.size.width, style.size.height)
    val content = videoContentBounds(regionPx, metadata.displayWidth, metadata.displayHeight, style.videoFitMode)
    // 实际显示矩形：Crop 由区域裁掉超出部分，Fit 只显示等比内容（居中于区域）。
    val displayed = when (style.videoFitMode) {
        VideoFitMode.Crop -> PictureBounds(
            regionPx.left.toFloat(), regionPx.top.toFloat(), regionPx.width.toFloat(), regionPx.height.toFloat(),
        )
        VideoFitMode.Fit -> content
    }
    // 可见矩形 V = 显示矩形 ∩ 画布。
    val visibleLeft = displayed.left.coerceAtLeast(0f)
    val visibleTop = displayed.top.coerceAtLeast(0f)
    val visibleRight = (displayed.left + displayed.width).coerceAtMost(style.size.width.toFloat())
    val visibleBottom = (displayed.top + displayed.height).coerceAtMost(style.size.height.toFloat())
    val visibleWidth = visibleRight - visibleLeft
    val visibleHeight = visibleBottom - visibleTop
    if (visibleWidth <= 0f || visibleHeight <= 0f) return

    // Matrix：把视频纹理（displayWidth×displayHeight）映射到内容矩形 D，视口 V 显示其子矩形。
    val matrix = remember(content, visibleLeft, visibleTop, physicalPerOutputPx, metadata.displayWidth, metadata.displayHeight) {
        Matrix().apply {
            setScale(
                content.width * physicalPerOutputPx / metadata.displayWidth,
                content.height * physicalPerOutputPx / metadata.displayHeight,
            )
            postTranslate(
                (content.left - visibleLeft) * physicalPerOutputPx,
                (content.top - visibleTop) * physicalPerOutputPx,
            )
        }
    }

    AndroidView(
        factory = { context ->
            TextureView(context).also { view -> player.attachSurface(view) }
        },
        update = { view ->
            player.attachSurface(view)
            view.setTransform(matrix)
        },
        modifier = Modifier
            .offset(x = (visibleLeft * dpPerOutputPx).dp, y = (visibleTop * dpPerOutputPx).dp)
            .size(width = (visibleWidth * dpPerOutputPx).dp, height = (visibleHeight * dpPerOutputPx).dp),
    )
    DisposableEffect(player) { onDispose { player.detachSurface() } }
}
