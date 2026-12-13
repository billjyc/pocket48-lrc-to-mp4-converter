package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.SurfaceHolder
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
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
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
    region: NormalizedRect = style.videoRegion,
) {
    val metadata = asset.metadata
    if (metadata.displayWidth <= 0 || metadata.displayHeight <= 0) return
    val regionPx = videoRegionBounds(region, style.size.width, style.size.height)
    val content = videoContentBounds(regionPx, metadata.displayWidth, metadata.displayHeight, style.videoFitMode)
    // dp 与输出像素的换算只依赖画布宽度，避免依赖父布局实测像素。
    val dpPerOutputPx = canvasWidth.value / style.size.width

    Box(
        Modifier.offset(x = (regionPx.left * dpPerOutputPx).dp, y = (regionPx.top * dpPerOutputPx).dp)
            .size(width = (regionPx.width * dpPerOutputPx).dp, height = (regionPx.height * dpPerOutputPx).dp)
            .clipToBounds(),
    ) {
        AndroidView(
            factory = { context ->
                SurfaceView(context).also { view ->
                    // 前后台切换、分辨率变化与 Activity 重建都会重建底层 Surface。
                    // 只在组合更新时绑定会留下失效 Surface，返回前台后画面全黑。
                    view.holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = player.attachSurface(view)

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

                        override fun surfaceDestroyed(holder: SurfaceHolder) = player.detachSurface()
                    })
                }
            },
            update = { player.attachSurface(it) },
            modifier = Modifier
                .offset(
                    x = ((content.left - regionPx.left) * dpPerOutputPx).dp,
                    y = ((content.top - regionPx.top) * dpPerOutputPx).dp,
                )
                .size(width = (content.width * dpPerOutputPx).dp, height = (content.height * dpPerOutputPx).dp),
        )
    }
    DisposableEffect(player) { onDispose { player.detachSurface() } }
}
