package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.padding
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.RegionHandle
import kotlin.math.roundToInt

private data class PictureView(val zoom: Float = 1f, val pan: Offset = Offset.Zero) {
    fun move(fit: PictureBounds, viewport: Size, centroid: Offset, delta: Offset, factor: Float): PictureView {
        val nextZoom = (zoom * factor).coerceIn(1f, 5f)
        val ratio = nextZoom / zoom
        val center = Offset(viewport.width / 2, viewport.height / 2)
        val nextPan = pan * ratio + (centroid - center) * (1 - ratio) + delta
        val maxX = ((fit.width * nextZoom - viewport.width) / 2).coerceAtLeast(0f)
        val maxY = ((fit.height * nextZoom - viewport.height) / 2).coerceAtLeast(0f)
        return PictureView(nextZoom, Offset(nextPan.x.coerceIn(-maxX, maxX), nextPan.y.coerceIn(-maxY, maxY)))
    }
}

@Composable
internal fun TemplateRegionCanvas(
    image: BackgroundImage,
    bitmap: Bitmap,
    region: NormalizedRect,
    browse: Boolean,
    resetZoom: Int,
    onRegion: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    RegionCanvas(image.width, image.height, bitmap, Color.Black, region,
        stringResource(R.string.template_region_canvas), onRegion, modifier, browse, resetZoom,
        accent = com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent)
}

@Composable
internal fun RegionCanvas(
    sourceWidth: Int,
    sourceHeight: Int,
    bitmap: Bitmap?,
    background: Color,
    region: NormalizedRect,
    description: String,
    onRegion: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier,
    browse: Boolean = false,
    resetZoom: Int = 0,
    accent: Color = Color.White,
    guide: NormalizedRect? = null,
) {
    var view by remember(bitmap, sourceWidth, sourceHeight, resetZoom) { mutableStateOf(PictureView()) }
    val currentRegion by rememberUpdatedState(region)
    val changeRegion by rememberUpdatedState(onRegion)
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    val sizeText = stringResource(R.string.template_region_size,
        (region.width * 100).roundToInt().toString(), (region.height * 100).roundToInt().toString())
    Canvas(modifier.clipToBounds().padding(8.dp).semantics { contentDescription = "$description，$sizeText" }
        .pointerInput(bitmap, sourceWidth, sourceHeight, browse, resetZoom) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (size.width <= 0 || size.height <= 0) return@awaitEachGesture
                val viewport = Size(size.width.toFloat(), size.height.toFloat())
                val fit = PictureBounds.fit(sourceWidth, sourceHeight, viewport.width, viewport.height)
                val start = down.position
                view = view.move(fit, viewport, start, Offset.Zero, 1f)
                val shown = fit.transform(view.zoom, view.pan.x, view.pan.y)
                val original = currentRegion
                val handle = if (browse) null else closestHandle(original, shown, start, 24.dp.toPx())
                val startX = shown.fractionX(start.x).coerceIn(0f, 1f)
                val startY = shown.fractionY(start.y).coerceIn(0f, 1f)
                val inside = startX in original.left..original.right && startY in original.top..original.bottom
                var transformed = false
                var dragged = false
                var changed = false
                do {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.count { it.pressed }
                    if (pressed >= 2) {
                        if (!transformed && changed) changeRegion(original)
                        transformed = true
                        val centroid = event.calculateCentroid(useCurrent = false)
                        if (centroid != Offset.Unspecified) {
                            view = view.move(fit, viewport, centroid, event.calculatePan(), event.calculateZoom())
                        }
                        event.changes.forEach { it.consume() }
                    } else if (!transformed) {
                        val pointer = event.changes.firstOrNull { it.id == down.id && (it.pressed || it.previousPressed) }
                        if (pointer != null && !pointer.isConsumed) {
                            val position = pointer.position
                            if ((position - start).getDistance() >= viewConfiguration.touchSlop) dragged = true
                            if (dragged && browse) {
                                view = view.move(fit, viewport, position, position - pointer.previousPosition, 1f)
                                pointer.consume()
                            } else if (dragged && (handle != null || shown.contains(start.x, start.y))) {
                                val x = shown.fractionX(position.x).coerceIn(0f, 1f)
                                val y = shown.fractionY(position.y).coerceIn(0f, 1f)
                                val next = when {
                                    handle != null -> {
                                        val dx = (position.x - start.x) / shown.width
                                        val dy = (position.y - start.y) / shown.height
                                        val edgeX = if (handle.x == 0) original.left else original.right
                                        val edgeY = if (handle.y == 0) original.top else original.bottom
                                        original.resize(handle, edgeX + dx, edgeY + dy)
                                    }
                                    inside && original != NormalizedRect.Full -> original.move(x - startX, y - startY)
                                    else -> NormalizedRect.fromEdges(minOf(x, startX), minOf(y, startY),
                                        maxOf(x, startX), maxOf(y, startY))
                                }
                                if (next != null) {
                                    changeRegion(next)
                                    changed = true
                                }
                                pointer.consume()
                            }
                        }
                    } else {
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }) {
        if (size.width <= 0 || size.height <= 0) return@Canvas
        val fit = PictureBounds.fit(sourceWidth, sourceHeight, size.width, size.height)
        val maxX = ((fit.width * view.zoom - size.width) / 2).coerceAtLeast(0f)
        val maxY = ((fit.height * view.zoom - size.height) / 2).coerceAtLeast(0f)
        val shown = fit.transform(view.zoom, view.pan.x.coerceIn(-maxX, maxX), view.pan.y.coerceIn(-maxY, maxY))
        drawRect(background, Offset(shown.left, shown.top), Size(shown.width, shown.height))
        if (imageBitmap != null) {
            drawImage(imageBitmap, dstOffset = IntOffset(shown.left.roundToInt(), shown.top.roundToInt()),
                dstSize = IntSize(shown.width.roundToInt().coerceAtLeast(1), shown.height.roundToInt().coerceAtLeast(1)))
        }
        val left = shown.x(region.left)
        val top = shown.y(region.top)
        val right = shown.x(region.right)
        val bottom = shown.y(region.bottom)
        val mask = Color.Black.copy(alpha = .58f)
        drawRect(mask, Offset(shown.left, shown.top), Size(shown.width, top - shown.top))
        drawRect(mask, Offset(shown.left, bottom), Size(shown.width, (shown.bottom - bottom).coerceAtLeast(0f)))
        drawRect(mask, Offset(shown.left, top), Size(left - shown.left, bottom - top))
        drawRect(mask, Offset(right, top), Size((shown.right - right).coerceAtLeast(0f), bottom - top))
        val origin = Offset(left, top)
        val rectangle = Size(right - left, bottom - top)
        drawRect(Color.Black, origin, rectangle, style = Stroke(4.dp.toPx()))
        drawRect(accent, origin, rectangle, style = Stroke(2.dp.toPx()))
        // 参考框只用于对齐，不参与交互，也不会出现在导出结果里。
        guide?.let { rect ->
            val guideOrigin = Offset(shown.x(rect.left), shown.y(rect.top))
            drawRect(guideColor, guideOrigin,
                Size((shown.x(rect.right) - guideOrigin.x).coerceAtLeast(0f),
                    (shown.y(rect.bottom) - guideOrigin.y).coerceAtLeast(0f)),
                style = Stroke(2.dp.toPx()))
        }
        if (!browse) RegionHandle.entries.forEach { handle ->
            val center = handlePosition(region, shown, handle)
            drawCircle(Color.Black, 6.dp.toPx(), center)
            drawCircle(Color.White, 4.dp.toPx(), center)
        }
    }
}

private fun handlePosition(rect: NormalizedRect, bounds: PictureBounds, handle: RegionHandle) = Offset(
    bounds.x(rect.left + rect.width * handle.x / 2),
    bounds.y(rect.top + rect.height * handle.y / 2),
)

/** 视频区域可编辑框用蓝色，弹幕参考框用绿色，便于在编辑页一眼区分两者。 */
internal val videoRegionAccent = Color(0xFF42A5F5)
internal val guideColor = Color(0xFF43A047)

private fun closestHandle(rect: NormalizedRect, bounds: PictureBounds, point: Offset, radius: Float): RegionHandle? =
    RegionHandle.entries
        .map { it to (point - handlePosition(rect, bounds, it)).getDistanceSquared() }
        .filter { it.second <= radius * radius }
        .minWithOrNull(compareBy<Pair<RegionHandle, Float>> { it.second }
            .thenBy { it.first.x == 1 || it.first.y == 1 })?.first
