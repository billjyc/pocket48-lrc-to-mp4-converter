package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.RegionHandle
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.applySelectionChange
import com.pockt48.lrc_to_cc_video.domain.model.keepVideoVisible
import com.pockt48.lrc_to_cc_video.domain.model.videoSelectionBounds
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.withCommentRegion
import com.pockt48.lrc_to_cc_video.ui.components.ChoiceSurface
import com.pockt48.lrc_to_cc_video.ui.components.ColorSample
import com.pockt48.lrc_to_cc_video.ui.components.ColorWheel
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceColorDialog
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceTabBody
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
internal fun CanvasChoice(label: String, selected: Boolean? = null, enabled: Boolean = true, action: () -> Unit) {
    val modifier = Modifier.widthIn(min = 48.dp)
    val choice = if (selected == null) modifier.clickable(enabled, role = Role.Button, onClick = action)
    else modifier.selectable(selected, enabled, Role.RadioButton, onClick = action)
    ChoiceSurface(choice, selected == true, enabled) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun AspectChoices(current: String, enabled: Boolean = true, includeWide: Boolean = false, onSelect: (VideoAspect) -> Unit) {
    MediaInfoRow(Modifier.selectableGroup()) {
        val options = if (includeWide) RATIO_PANEL_ASPECTS + VideoAspect.WideComments else RATIO_PANEL_ASPECTS
        options.forEach { aspect ->
            CanvasChoice(aspect.label, current == aspect.label, enabled) { onSelect(aspect) }
        }
    }
}

@Composable
internal fun CanvasPanel(state: EditorUiState, pickImage: () -> Unit, event: (EditorUiEvent) -> Unit) {
    val tab = state.canvasTab
    val style = state.style
    val trial = state.trial
    Column(Modifier.fillMaxWidth().testTag("canvas_panel")) {
        WorkspaceSecondaryTabs(
            CanvasTab.entries, tab, { stringResource(it.label) },
            onSelect = { if (tab != it) event(EditorUiEvent.PickCanvasTab(it)) },
            enabled = trial?.committing != true,
        )
        key(tab, trial != null) {
            WorkspaceTabBody(Modifier.padding(horizontal = 12.dp)) {
                if (trial != null) {
                    MediaInfoRow {
                        Text(trial.error ?: if (trial.loading) stringResource(R.string.canvas_loading) else trial.description,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    MediaInfoRow {
                        if (trial.options.isNotEmpty()) {
                            trial.options.forEach { size ->
                                CanvasChoice(size.toString(), trial.style?.size == size, !trial.committing) {
                                    event(EditorUiEvent.SelectTrialSize(size))
                                }
                            }
                        } else {
                            Text(stringResource(if (tab == CanvasTab.Background) R.string.canvas_preview_note
                                else R.string.canvas_switch_warning), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    MediaInfoRow {
                        CanvasChoice(stringResource(android.R.string.cancel), enabled = !trial.committing) {
                            event(EditorUiEvent.CancelTrial)
                        }
                        MediaAction(
                            stringResource(R.string.canvas_apply), "canvas-apply",
                            enabled = trial.style != null && trial.error == null && !trial.committing,
                            primary = true,
                        ) { event(EditorUiEvent.ConfirmTrial) }
                    }
                } else when (tab) {
                    CanvasTab.Background -> BackgroundOptions(style, pickImage) {
                        event(EditorUiEvent.SolidBackgroundChanged(it))
                    }
                    CanvasTab.Ratio -> {
                        AspectChoices(style.size.visualAspect) { event(EditorUiEvent.PreviewRatio(it)) }
                        MediaLabel(style.size.toString() + " · " + style.size.visualAspect)
                    }
                    CanvasTab.Video, CanvasTab.Danmu -> {
                        val video = tab == CanvasTab.Video
                        if (video && !state.compositionAvailable) {
                            MediaInfoRow {
                                CanvasChoice(stringResource(R.string.canvas_choose_video)) {
                                    event(EditorUiEvent.PickPanel(Panel.Video))
                                }
                            }
                        } else {
                            LayoutOptions(style, video, state.video?.metadata) { event(EditorUiEvent.StyleChanged(it)) }
                            MediaInfoRow {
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
}

/** 等宽选项在放大字体或分屏时按整组折行，保留完整触控区域。 */
@Composable
private fun OptionGrid(count: Int, minWidth: Int, content: @Composable (Int, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / (minWidth.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)))
            .toInt().coerceIn(1, count)
        val perRow = if (count == 4 && columns == 3) 2 else columns
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (0 until count).chunked(perRow).forEach { indices ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indices.forEach { content(it, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun CanvasTile(
    label: String,
    modifier: Modifier,
    selected: Boolean?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val choice = if (selected == null) modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    else modifier.selectable(selected, enabled, role = Role.RadioButton, onClick = onClick)
    ChoiceSurface(choice, selected == true, enabled) {
        Row(Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            icon()
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun BackgroundOptions(
    style: VideoStyle,
    pickImage: (() -> Unit)? = null,
    enabled: Boolean = true,
    onColor: (Int) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val swatches = listOf(R.string.canvas_green to VideoStyle.GREEN, R.string.canvas_blue to VideoStyle.BLUE,
        R.string.canvas_black to VideoStyle.BLACK)
    val solid = style.customBackground == null
    OptionGrid(swatches.size, 88) { index, modifier ->
        val (label, color) = swatches[index]
        CanvasTile(stringResource(label), modifier, solid && style.background == color, { onColor(color) }, enabled) {
            ColorSample(color)
        }
    }
    OptionGrid(if (pickImage != null) 2 else 1, 122) { index, modifier ->
        if (index == 0 || pickImage == null) {
            CanvasTile(stringResource(R.string.studio_custom_color), modifier,
                solid && swatches.none { it.second == style.background }, { picking = true }, enabled) {
                ColorWheel(style.background)
            }
        } else {
            CanvasTile(stringResource(if (solid) R.string.canvas_image else R.string.canvas_replace),
                modifier, !solid, pickImage, enabled) { WorkspaceGlyph(Glyph.Picture, null) }
        }
    }
    if (picking) WorkspaceColorDialog(style.background, R.string.studio_custom_color,
        onDismiss = { picking = false }, onSelect = onColor)
}

private val positions = listOf(
    R.string.canvas_reset to NormalizedRect.Full,
    R.string.canvas_center to NormalizedRect.Default,
    R.string.canvas_top to NormalizedRect(0f, 0f, 1f, .5f),
    R.string.canvas_bottom to NormalizedRect(0f, .5f, 1f, 1f),
)

@Composable
private fun LayoutOptions(style: VideoStyle, video: Boolean, metadata: VideoMetadata?, change: (VideoStyle) -> Unit) {
    if (video) OptionGrid(VideoFitMode.entries.size, 96) { index, modifier ->
        val mode = VideoFitMode.entries[index]
        val fit = mode == VideoFitMode.Fit
        CanvasTile(stringResource(if (fit) R.string.canvas_fit else R.string.canvas_crop),
            modifier, mode == style.videoFitMode,
            { change(style.copy(videoFitMode = mode).keepVideoVisible(metadata)) }) {
            RegionIcon(if (fit) NormalizedRect(.25f, 0f, .75f, 1f) else NormalizedRect.Full)
        }
    }
    val current = if (video) style.videoRegion else style.commentRegion
    OptionGrid(positions.size, 72) { index, modifier ->
        val (label, region) = positions[index]
        val selected = current == region
        ChoiceSurface(modifier.selectable(selected, role = Role.RadioButton) {
            change(style.updateRegion(video, region))
        }, selected) {
            Column(Modifier.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RegionIcon(region)
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RegionIcon(region: NormalizedRect) {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(26.dp, 18.dp)) {
        drawRoundRect(tint.copy(alpha = .65f), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
        inset(3.dp.toPx()) {
            drawRoundRect(tint, Offset(region.left * size.width, region.top * size.height),
                Size(region.width * size.width, region.height * size.height), CornerRadius(1.dp.toPx()))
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
    showHandles: Boolean = true,
    onDrag: (VideoStyle?) -> Unit,
    commit: (VideoStyle) -> Unit,
) {
    val name = stringResource(if (video) R.string.canvas_video else R.string.canvas_comments)
    val latestDrag = rememberUpdatedState(onDrag)
    val latestCommit = rememberUpdatedState(commit)
    val interaction = if (showHandles) Modifier.testTag("canvas_region").semantics { contentDescription = name }
    else Modifier.testTag("video-pan")
    Canvas(Modifier.fillMaxSize().then(interaction)
        .pointerInput(base, video, metadata, showHandles) {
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
                    handle = corners.minBy(::distance).takeIf { showHandles && distance(it) <= target }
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
        if (!showHandles && preview == base) return@Canvas
        val box = base.regionBounds(video, size.width, size.height)
        val rect = preview.selectionBounds(video, metadata)
        val first = Offset(box.x(rect.left), box.y(rect.top))
        val bounds = Size(box.width * rect.width, box.height * rect.height)
        val accent = Color(0xff69E4CE)
        drawRect(Color.Black.copy(alpha = .5f), first, bounds, style = Stroke(4.dp.toPx()))
        drawRect(accent, first, bounds, style = Stroke(2.dp.toPx()))
        if (showHandles) corners.forEach { corner ->
            val point = first + Offset(bounds.width * corner.x / 2, bounds.height * corner.y / 2)
            drawCircle(Color.Black, 6.dp.toPx(), point)
            drawCircle(accent, 4.dp.toPx(), point)
        }
    }
}
