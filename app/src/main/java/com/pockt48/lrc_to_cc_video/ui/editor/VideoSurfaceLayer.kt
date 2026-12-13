package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
 * 预览中的视频图层：按 [VideoStyle.videoRegion] 与 [VideoStyle.videoFitMode] 定位，
 * 几何算法与 Phase 10.4 导出共用 [videoContentBounds]，不在预览侧另算一套。
 *
 * 与导出 [com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPlan] 同口径：先算
 * 「实际显示矩形」（Crop 取区域、Fit 取等比内容），再与画布求交得到可见矩形 V。视频用
 * TextureView 按 content（与视频同比例，buffer 不失真）铺开，再由单一 `clipToBounds`
 * 裁到可见矩形 V，从而同时支持 Crop 的非对称裁剪与区域越界。SurfaceView 的独立输出面
 * 无法被裁剪，已弃用。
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
    val dpPerOutputPx = canvasWidth.value / style.size.width

    val regionPx = videoRegionBounds(region, style.size.width, style.size.height)
    val content = videoContentBounds(regionPx, metadata.displayWidth, metadata.displayHeight, style.videoFitMode)
    // 实际显示矩形：Crop 由区域裁掉超出部分，Fit 只显示等比内容（居中于区域）。
    val displayed = when (style.videoFitMode) {
        VideoFitMode.Crop -> PictureBounds(
            regionPx.left.toFloat(), regionPx.top.toFloat(), regionPx.width.toFloat(), regionPx.height.toFloat(),
        )
        VideoFitMode.Fit -> content
    }
    // 可见矩形 = 显示矩形 ∩ 画布；画布外像素不进输出。
    val visibleLeft = displayed.left.coerceAtLeast(0f)
    val visibleTop = displayed.top.coerceAtLeast(0f)
    val visibleRight = (displayed.left + displayed.width).coerceAtMost(style.size.width.toFloat())
    val visibleBottom = (displayed.top + displayed.height).coerceAtMost(style.size.height.toFloat())
    val visibleWidth = visibleRight - visibleLeft
    val visibleHeight = visibleBottom - visibleTop
    // 内容整体出画布时预览不绘制视频图层（与导出的「内容与画布无交集」拒绝保持一致）。
    if (visibleWidth <= 0f || visibleHeight <= 0f) return

    Box(
        Modifier
            .offset(x = (visibleLeft * dpPerOutputPx).dp, y = (visibleTop * dpPerOutputPx).dp)
            .size(width = (visibleWidth * dpPerOutputPx).dp, height = (visibleHeight * dpPerOutputPx).dp)
            .clipToBounds(),
    ) {
        AndroidView(
            factory = { context ->
                TextureView(context).also { view ->
                    player.attachSurface(view)
                }
            },
            update = { view -> player.attachSurface(view) },
            modifier = Modifier
                .offset(
                    x = ((content.left - visibleLeft) * dpPerOutputPx).dp,
                    y = ((content.top - visibleTop) * dpPerOutputPx).dp,
                )
                .requiredSize(width = (content.width * dpPerOutputPx).dp, height = (content.height * dpPerOutputPx).dp),
        )
    }
    DisposableEffect(player) { onDispose { player.detachSurface() } }
}
