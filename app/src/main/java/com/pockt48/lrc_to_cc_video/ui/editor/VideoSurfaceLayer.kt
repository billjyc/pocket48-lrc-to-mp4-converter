package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Matrix
import android.graphics.Outline
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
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
 * C = 画布，R = 视频区域，D = 内容矩形（按 Fit/Crop 计算），V = 显示矩形 ∩ 画布（可见矩形）。
 * TextureView 只占 V（视口恒在画布合法范围内），[Matrix] 把视图内容映射到 D；Crop 下 D 比 V 大，
 * 超出视口的部分必须由视图裁剪掉。TextureView 的纹理默认会画到视图边界之外，因此显式设置
 * 轮廓裁剪（[viewportOutline] + [TextureView.setClipToOutline]），否则视频会溢出到区域之外。
 * 视口缩小是裁剪，不是重新拉伸整帧视频。
 *
 * 矩阵以「视图物理尺寸」为源矩形、D（相对 V 的视图坐标）为目标矩形做 FILL 映射：identity
 * 下解码帧按视图尺寸填满 TextureView，FILL 的非等比缩放还原视频正确宽高比。矩阵参数见
 * [videoPreviewMatrix]，纯数值、可 JVM 单测。
 */
private class SurfaceAttachment {
    var view: TextureView? = null
}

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

    // Matrix：以视图物理尺寸为源、内容矩形 D 为目标做 FILL 映射，视口 V 显示其子矩形。
    val matrix = remember(content, visibleLeft, visibleTop, visibleWidth, visibleHeight, physicalPerOutputPx) {
        videoPreviewMatrix(content, visibleLeft, visibleTop, visibleWidth, visibleHeight, physicalPerOutputPx)
    }
    val attachment = remember(player) { SurfaceAttachment() }

    AndroidView(
        factory = { context ->
            TextureView(context).also { view ->
                attachment.view = view
                view.outlineProvider = viewportOutline
                view.clipToOutline = true
                player.attachSurface(view)
            }
        },
        update = { view ->
            attachment.view = view
            player.attachSurface(view)
            // 视口尺寸随视频区域变化，轮廓要重算，否则裁剪边界会停留在旧尺寸。
            view.invalidateOutline()
            view.setTransform(matrix.toMatrix())
        },
        modifier = Modifier
            .offset(x = (visibleLeft * dpPerOutputPx).dp, y = (visibleTop * dpPerOutputPx).dp)
            .size(width = (visibleWidth * dpPerOutputPx).dp, height = (visibleHeight * dpPerOutputPx).dp),
    )
    DisposableEffect(player, attachment) {
        onDispose {
            // 仅解绑本图层持有的输出面，避免旧工作台/全屏销毁时误清理新页面刚绑定的画面。
            attachment.view?.let(player::detachSurface) ?: player.detachSurface()
            attachment.view = null
        }
    }
}

/** 视口轮廓 = 视图自身矩形，配合 [View.setClipToOutline] 把纹理裁到视口边界。 */
private val viewportOutline = object : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        outline.setRect(0, 0, view.width, view.height)
    }
}

/** 等价于 `Matrix.setRectToRect((0,0,srcW,srcH), target, FILL)`，源矩形原点为 0、轴对齐。 */
private fun VideoPreviewMatrix.toMatrix(): Matrix = Matrix().apply {
    setScale(scaleX, scaleY)
    postTranslate(translateX, translateY)
}
