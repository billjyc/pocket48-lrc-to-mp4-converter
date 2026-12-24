package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.RegionHandle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.applySelectionChange
import com.pockt48.lrc_to_cc_video.domain.model.videoSelectionBounds
import com.pockt48.lrc_to_cc_video.domain.model.keepVideoVisible
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.withCommentRegion
import com.pockt48.lrc_to_cc_video.ui.components.CustomColorButton
import kotlin.math.abs

@get:StringRes
private val CanvasTab.label: Int
    get() = when (this) {
        CanvasTab.Background -> R.string.canvas_background
        CanvasTab.Ratio -> R.string.canvas_ratio
        CanvasTab.Video -> R.string.canvas_video
        CanvasTab.Danmu -> R.string.canvas_comments
    }

@Composable
private fun CanvasRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun CanvasChoice(label: String, selected: Boolean = false, enabled: Boolean = true, action: () -> Unit) {
    TextButton(onClick = action, enabled = enabled, modifier = Modifier.height(48.dp)) {
        Text(
            label, maxLines = 1, style = MaterialTheme.typography.labelLarge,
            color = if (enabled && !selected) MaterialTheme.colorScheme.onSurface else Color.Unspecified,
        )
    }
}

@Composable
internal fun CanvasPanel(state: EditorUiState, pickImage: () -> Unit, event: (EditorUiEvent) -> Unit) {
    val tab = state.canvasTab
    val style = state.style
    val trial = state.trial
    Column(Modifier.fillMaxWidth().testTag("canvas_panel")) {
        CanvasRow {
            CanvasTab.entries.forEach { item ->
                key(item) {
                    CanvasChoice(stringResource(item.label), item == tab, trial?.committing != true) {
                        if (tab != item) event(EditorUiEvent.PickCanvasTab(item))
                    }
                }
            }
        }
        key(tab) {
            if (trial != null) {
                CanvasRow {
                    Text(trial.error ?: if (trial.loading) stringResource(R.string.canvas_loading) else trial.description,
                        maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
                CanvasRow {
                    if (trial.options.isNotEmpty()) {
                        trial.options.forEach { size ->
                            CanvasChoice(size.toString(), trial.style?.size == size, !trial.committing) {
                                event(EditorUiEvent.SelectTrialSize(size))
                            }
                        }
                    } else {
                        Text(stringResource(if (tab == CanvasTab.Background) R.string.canvas_preview_note
                            else R.string.canvas_switch_warning), maxLines = 1, style = MaterialTheme.typography.bodySmall)
                    }
                }
                CanvasRow {
                    CanvasChoice(stringResource(android.R.string.cancel), enabled = !trial.committing) {
                        event(EditorUiEvent.CancelTrial)
                    }
                    CanvasChoice(stringResource(R.string.canvas_apply), selected = true,
                        enabled = trial.style != null && trial.error == null && !trial.committing) {
                        event(EditorUiEvent.ConfirmTrial)
                    }
                }
            } else when (tab) {
                CanvasTab.Background -> {
                    CanvasRow {
                        listOf(R.string.canvas_green to VideoStyle.GREEN, R.string.canvas_blue to VideoStyle.BLUE,
                            R.string.canvas_black to VideoStyle.BLACK).forEach { (label, color) ->
                            CanvasChoice(stringResource(label), style.customBackground == null && style.background == color) {
                                event(EditorUiEvent.SolidBackgroundChanged(color))
                            }
                        }
                    }
                    CanvasRow {
                        CustomColorButton(style.background, enabled = true) {
                            event(EditorUiEvent.SolidBackgroundChanged(it))
                        }
                        CanvasChoice(stringResource(if (style.customBackground == null) R.string.canvas_image
                            else R.string.canvas_replace), action = pickImage)
                    }
                }
                CanvasTab.Ratio -> {
                    CanvasRow {
                        RATIO_PANEL_ASPECTS.forEach { aspect ->
                            CanvasChoice(aspect.label, style.size.visualAspect == aspect.label) {
                                event(EditorUiEvent.PreviewRatio(aspect))
                            }
                        }
                    }
                    CanvasRow { Text(style.size.toString() + " · " + style.size.visualAspect, maxLines = 1) }
                }
                CanvasTab.Video, CanvasTab.Danmu -> {
                    val video = tab == CanvasTab.Video
                    if (video && !state.compositionAvailable) {
                        CanvasRow {
                            CanvasChoice(stringResource(R.string.canvas_choose_video)) {
                                event(EditorUiEvent.PickPanel(Panel.Video))
                            }
                        }
                    } else {
                        if (video) CanvasRow {
                            VideoFitMode.entries.forEach { mode ->
                                CanvasChoice(stringResource(if (mode == VideoFitMode.Fit) R.string.canvas_fit
                                    else R.string.canvas_crop), mode == style.videoFitMode) {
                                    val updated = style.copy(videoFitMode = mode).keepVideoVisible(state.video?.metadata)
                                    event(EditorUiEvent.StyleChanged(updated))
                                }
                            }
                        }
                        CanvasRow {
                            listOf(
                                R.string.canvas_reset to NormalizedRect.Full,
                                R.string.canvas_center to NormalizedRect.Default,
                                R.string.canvas_top to NormalizedRect(0f, 0f, 1f, .5f),
                                R.string.canvas_bottom to NormalizedRect(0f, .5f, 1f, 1f),
                            ).forEach { (title, value) ->
                                CanvasChoice(stringResource(title)) {
                                    event(EditorUiEvent.StyleChanged(style.updateRegion(video, value)))
                                }
                            }
                        }
                        CanvasRow {
                            // 素材可能在应用模板之后才到达。Fit 留白与画布相交不代表视频本身可见。
                            val message = when {
                                !video -> R.string.canvas_region_help
                                style.keepVideoVisible(state.video?.metadata) != style -> R.string.canvas_video_outside
                                style.videoRegion.videoRegionLooksDegenerate -> R.string.video_region_degenerate_warning
                                else -> R.string.canvas_region_help
                            }
                            val warning = message != R.string.canvas_region_help
                            Text(
                                stringResource(message),
                                maxLines = 1,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun VideoStyle.updateRegion(video: Boolean, value: NormalizedRect) =
    if (video) copy(videoRegion = value) else withCommentRegion(value)

private fun VideoStyle.selectionBounds(video: Boolean, metadata: VideoMetadata?) =
    if (video) videoSelectionBounds(videoRegion, size, metadata, videoFitMode) else commentRegion

private fun VideoStyle.regionBounds(video: Boolean, width: Float, height: Float): PictureBounds {
    val image = customBackground?.image
    return if (video || image == null) PictureBounds(0f, 0f, width, height)
    else PictureBounds.fit(image.width, image.height, width, height)
}

private val corners = listOf(RegionHandle.TopLeft, RegionHandle.TopRight, RegionHandle.BottomRight, RegionHandle.BottomLeft)

internal fun moveCanvasRegion(
    region: NormalizedRect, dx: Float, dy: Float, video: Boolean, handle: RegionHandle?,
    uniformScale: Boolean = false,
): NormalizedRect {
    if (handle != null) {
        val left = handle.x == 0
        val top = handle.y == 0
        val x = (if (left) region.left else region.right) + dx
        val y = (if (top) region.top else region.bottom) + dy
        if (!video) return region.resize(handle, x, y)
        if (uniformScale) return region.scaleFromCorner(handle, x, y)
        return NormalizedRect.fromEdges(
            if (left) x else region.left, if (top) y else region.top,
            if (left) region.right else x, if (top) region.bottom else y, allowOverflow = true,
        ) ?: region
    }
    fun snap(first: Float, last: Float, delta: Float): Float {
        val correction = listOf(-first, .5f - (first + last) / 2f, 1f - last).minBy { abs(it - delta) }
        return if (abs(correction - delta) <= .012f) correction else delta
    }
    val x = snap(region.left, region.right, dx)
    val y = snap(region.top, region.bottom, dy)
    return if (video) region.pan(x, y) else region.move(x, y)
}

/** 只挂在工作台实际输出画布内，移动中只更新临时预览。 */
@Composable
internal fun CanvasRegionOverlay(
    base: VideoStyle,
    preview: VideoStyle,
    video: Boolean,
    metadata: VideoMetadata? = null,
    onDrag: (VideoStyle?) -> Unit,
    commit: (VideoStyle) -> Unit,
) {
    val name = stringResource(if (video) R.string.canvas_video else R.string.canvas_comments)
    val latestDrag = rememberUpdatedState(onDrag)
    val latestCommit = rememberUpdatedState(commit)
    Canvas(Modifier.fillMaxSize().testTag("canvas_region").semantics { contentDescription = name }
        .pointerInput(base, video, metadata) {
            var box = base.regionBounds(video, size.width.toFloat(), size.height.toFloat())
            val initial = base.selectionBounds(video, metadata)
            var handle: RegionHandle? = null
            var active = false
            var delta = Offset.Zero
            var result = base
            detectDragGestures(
                orientationLock = null,
                onDragStart = { down, trigger, overSlop ->
                    val point = down.position
                    box = base.regionBounds(video, size.width.toFloat(), size.height.toFloat())
                    val x = box.fractionX(point.x)
                    val y = box.fractionY(point.y)
                    fun distance(corner: RegionHandle) = Offset(
                        ((if (corner.x == 0) initial.left else initial.right) - x) * box.width,
                        ((if (corner.y == 0) initial.top else initial.bottom) - y) * box.height,
                    ).getDistance()
                    val target = minOf(22.dp.toPx(), minOf(initial.width * box.width, initial.height * box.height) * .45f)
                    handle = corners.minBy(::distance).takeIf { distance(it) <= target }
                    active = handle != null || (x in initial.left..initial.right && y in initial.top..initial.bottom)
                    delta = trigger.position - point - overSlop
                    result = base
                },
                onDrag = { change, movement ->
                    if (active) {
                        change.consume()
                        delta += movement
                        val moved = moveCanvasRegion(
                            initial, delta.x / box.width, delta.y / box.height, video, handle,
                            uniformScale = metadata != null && base.videoFitMode == VideoFitMode.Fit,
                        )
                        // 手势作用于可见画面，写回仍保留切换到 Crop 所需的完整布局。
                        val rect = when {
                            !video || initial == base.videoRegion -> moved
                            handle == null -> base.videoRegion.pan(moved.left - initial.left, moved.top - initial.top)
                            else -> base.videoRegion.applySelectionChange(initial, moved)
                        }
                        result = base.updateRegion(video, rect)
                        latestDrag.value(result)
                    }
                },
                onDragCancel = { latestDrag.value(null) },
                onDragEnd = {
                    latestDrag.value(null)
                    if (active && result != base) latestCommit.value(result)
                },
            )
        }) {
        val box = base.regionBounds(video, size.width, size.height)
        val rect = preview.selectionBounds(video, metadata)
        val first = Offset(box.x(rect.left), box.y(rect.top))
        val bounds = Size(box.width * rect.width, box.height * rect.height)
        val accent = Color(0xff69E4CE)
        drawRect(Color.Black.copy(alpha = .5f), first, bounds, style = Stroke(4.dp.toPx()))
        drawRect(accent, first, bounds, style = Stroke(2.dp.toPx()))
        corners.forEach { corner ->
            val point = first + Offset(bounds.width * corner.x / 2, bounds.height * corner.y / 2)
            drawCircle(Color.Black, 6.dp.toPx(), point)
            drawCircle(accent, 4.dp.toPx(), point)
        }
    }
}
