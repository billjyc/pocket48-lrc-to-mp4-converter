package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds

/**
 * 预览中的视频图层：按 [VideoStyle.videoRegion] 与 [VideoStyle.videoFitMode] 定位，
 * 几何算法与 Phase 10.4 导出共用 [videoContentBounds]，不在预览侧另算一套。
 */
@Composable
internal fun VideoSurfaceLayer(
    player: VideoPlayer,
    asset: VideoAsset,
    style: VideoStyle,
    canvasWidth: Dp,
) {
    val metadata = asset.metadata
    if (metadata.displayWidth <= 0 || metadata.displayHeight <= 0) return
    val region = videoRegionBounds(style.videoRegion, style.size.width, style.size.height)
    val content = videoContentBounds(region, metadata.displayWidth, metadata.displayHeight, style.videoFitMode)
    // dp 与输出像素的换算只依赖画布宽度，避免依赖父布局实测像素。
    val dpPerOutputPx = canvasWidth.value / style.size.width

    Box(
        Modifier.offset(x = (region.left * dpPerOutputPx).dp, y = (region.top * dpPerOutputPx).dp)
            .size(width = (region.width * dpPerOutputPx).dp, height = (region.height * dpPerOutputPx).dp)
            .clipToBounds(),
    ) {
        AndroidView(
            factory = { context -> SurfaceView(context) },
            update = { player.attachSurface(it) },
            modifier = Modifier
                .offset(
                    x = ((content.left - region.left) * dpPerOutputPx).dp,
                    y = ((content.top - region.top) * dpPerOutputPx).dp,
                )
                .size(width = (content.width * dpPerOutputPx).dp, height = (content.height * dpPerOutputPx).dp),
        )
    }
    DisposableEffect(player) { onDispose { player.detachSurface() } }
}
