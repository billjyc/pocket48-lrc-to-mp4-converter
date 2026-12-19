package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.RegionHandle
import com.pockt48.lrc_to_cc_video.domain.model.RegionSnap
import com.pockt48.lrc_to_cc_video.domain.model.RegionSnapper
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.applySelectionChange
import com.pockt48.lrc_to_cc_video.domain.model.videoSelectionBounds

/** 视频图层选中与变换覆盖层：选中蓝框、四角手柄、吸附辅助线；手势只改临时区域，松手提交一次。 */
@Composable
internal fun VideoRegionEditorOverlay(
    region: NormalizedRect,
    selected: Boolean,
    canvasWidth: Dp,
    outputSize: VideoFrameSize,
    onSelectionChange: (Boolean) -> Unit,
    onRegionPreview: (NormalizedRect) -> Unit,
    onRegionCommit: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier,
    metadata: VideoMetadata? = null,
    fitMode: VideoFitMode = VideoFitMode.Fit,
) {
    val selection = videoSelectionBounds(region, outputSize, metadata, fitMode)
    val currentSelection by rememberUpdatedState(selection)
    val currentRegion by rememberUpdatedState(region)
    val currentSelected by rememberUpdatedState(selected)
    val selectionChange by rememberUpdatedState(onSelectionChange)
    val previewChange by rememberUpdatedState(onRegionPreview)
    val commitChange by rememberUpdatedState(onRegionCommit)
    var snap by remember { mutableStateOf<RegionSnap?>(null) }
    val density = LocalDensity.current
    val handleRadius = with(density) { HANDLE_RADIUS_DP.toPx() }

    Box(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (size.width <= 0f || size.height <= 0f) return@awaitEachGesture
                // 手势基准区域：按下瞬间快照一次。生产环境里预览会回写 region，若每个 MOVE 都读
                // 最新 region，位移会随手势事件数反复叠加，真机上表现为拖动距离被成倍放大。
                val layoutRegion = currentRegion
                val baseRegion = currentSelection
                val start = down.position
                val startX = start.x / size.width
                val startY = start.y / size.height
                val inside = startX in baseRegion.left..baseRegion.right &&
                    startY in baseRegion.top..baseRegion.bottom
                val hitHandle = if (currentSelected) {
                    closestHandle(baseRegion, start, size.width.toFloat(), size.height.toFloat(), handleRadius)
                } else null
                var transformed = false
                var moved = false
                var preview: NormalizedRect? = null

                do {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.count { it.pressed }
                    if (pressed >= 2 && (inside || hitHandle != null)) {
                        transformed = true
                        val centroid = event.calculateCentroid(useCurrent = false)
                        if (centroid != Offset.Unspecified) {
                            val focusX = centroid.x / size.width
                            val focusY = centroid.y / size.height
                            val base = preview ?: baseRegion
                            snap = RegionSnapper.snap(base.scaleUniform(event.calculateZoom(), focusX, focusY))
                            preview = snap!!.region
                            previewChange(layoutRegion.applySelectionChange(baseRegion, snap!!.region))
                        }
                        event.changes.forEach { it.consume() }
                    } else if (!transformed) {
                        val pointer = event.changes.firstOrNull { it.id == down.id && (it.pressed || it.previousPressed) }
                        if (pointer != null && !pointer.isConsumed) {
                            val position = pointer.position
                            if ((position - start).getDistance() >= viewConfiguration.touchSlop) moved = true
                            if (moved && hitHandle == null && inside) selectionChange(true)
                            if (moved) {
                                val next = when {
                                    hitHandle != null -> baseRegion.scaleFromCorner(
                                        hitHandle, position.x / size.width, position.y / size.height,
                                    )
                                    inside -> baseRegion.pan(
                                        (position.x - start.x) / size.width,
                                        (position.y - start.y) / size.height,
                                    )
                                    else -> null
                                }
                                if (next != null) {
                                    snap = RegionSnapper.snap(next)
                                    preview = snap!!.region
                                    previewChange(layoutRegion.applySelectionChange(baseRegion, snap!!.region))
                                }
                            }
                            pointer.consume()
                        }
                    } else {
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })

                if (!moved && !transformed) selectionChange(inside)
                preview?.let { commitChange(layoutRegion.applySelectionChange(baseRegion, it)) }
                snap = null
            }
        },
    ) {
        if (selected) {
            Canvas(Modifier.matchParentSize()) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val left = selection.left * size.width
                val top = selection.top * size.height
                val right = selection.right * size.width
                val bottom = selection.bottom * size.height
                drawRect(Color.Black, Offset(left, top), Size(right - left, bottom - top), style = Stroke(3.dp.toPx()))
                drawRect(videoRegionAccent, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
                RegionHandle.entries.forEach { handle ->
                    val center = handlePosition(selection, handle, size.width, size.height)
                    drawCircle(Color.Black, 7.dp.toPx(), center)
                    drawCircle(videoRegionAccent, 5.dp.toPx(), center)
                }
                snap?.let { result ->
                    for (x in result.verticalGuides) {
                        drawLine(guideColor, Offset(x * size.width, 0f), Offset(x * size.width, size.height), strokeWidth = 1.5.dp.toPx())
                    }
                    for (y in result.horizontalGuides) {
                        drawLine(guideColor, Offset(0f, y * size.height), Offset(size.width, y * size.height), strokeWidth = 1.5.dp.toPx())
                    }
                }
            }
        }
    }
}

private fun handlePosition(region: NormalizedRect, handle: RegionHandle, width: Float, height: Float) = Offset(
    (region.left + region.width * handle.x / 2f) * width,
    (region.top + region.height * handle.y / 2f) * height,
)

private fun closestHandle(region: NormalizedRect, point: Offset, width: Float, height: Float, radius: Float): RegionHandle? =
    RegionHandle.entries
        .map { it to (point - handlePosition(region, it, width, height)).getDistance() }
        .filter { it.second <= radius }
        .minWithOrNull(compareBy<Pair<RegionHandle, Float>> { it.second }
            .thenBy { it.first.x == 1 || it.first.y == 1 })?.first

private val HANDLE_RADIUS_DP = 24.dp
