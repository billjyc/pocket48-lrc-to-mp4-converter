package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.TimelineViewport
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerError
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerTrack
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.filterNotNull

internal val WorkspaceTimelineHeight = 70.dp

private enum class TimelineGesture { Pending, Seek, Pan, Transform }

/**
 * 统一工作台项目时间轴（约 70dp）：真实留言密度、项目选区、可见窗口与播放头。
 *
 * - 时间换算统一走 [TimelineViewport]：x = (timeUs - visibleStartUs) * width / visibleDurationUs；
 * - 点击跳转精确 seek；拖动播放头按帧合并 seek，松手精确定位；单指在其他区域平移视口；
 *   双指缩放固定焦点；定位跳转后自动确保目标在可见窗口内；
 * - 播放头读取 `playback.timeUs()` 留在 Canvas 绘制阶段，不触发整页重组，也不写回 ViewModel。
 */
@Composable
internal fun WorkspaceTimeline(
    state: EditorUiState,
    playback: EditorPlayback,
    modifier: Modifier = Modifier,
    height: Dp = WorkspaceTimelineHeight,
) {
    val totalUs = state.playbackDurationUs.coerceAtLeast(1L)
    val outputUs = state.durationUs.coerceAtLeast(1L)
    val rangeStart = state.exportRange.startUs.coerceIn(0L, outputUs)
    val rangeEnd = (state.exportRange.endUs ?: outputUs).coerceIn(rangeStart, outputUs)
    val density = state.timelineDensity
    val fps = state.effectiveFrameRateFps
    val frameUs = (1_000_000L / fps).coerceAtLeast(1L)
    val viewportState = rememberSaveable(
        state.projectId, totalUs,
        stateSaver = Saver<TimelineViewport, LongArray>(
            save = { longArrayOf(it.visibleStartUs, it.visibleDurationUs) },
            restore = { TimelineViewport(totalUs, it[0], it[1]).normalized() },
        ),
    ) { mutableStateOf(TimelineViewport.full(totalUs)) }
    var lastReveal by rememberSaveable(state.projectId) { mutableStateOf(0) }
    LaunchedEffect(playback.revealVersion) {
        if (lastReveal != playback.revealVersion) {
            viewportState.value = viewportState.value.normalized().reveal(playback.revealTimeUs)
            lastReveal = playback.revealVersion
        }
    }
    val scrubTarget = remember(playback) { mutableStateOf<Long?>(null) }
    LaunchedEffect(playback) {
        // 拖动期间每帧最多向播放器提交一次 seek，避免高频 seek 互相覆盖或卡顿。
        snapshotFlow { scrubTarget.value }.filterNotNull().collect { target ->
            withFrameNanos { }
            val latest = scrubTarget.value ?: return@collect
            playback.seek(latest)
            if (scrubTarget.value == latest) scrubTarget.value = null
        }
    }
    val description = stringResource(R.string.workspace_timeline)
    val forwardLabel = stringResource(R.string.workspace_timeline_forward)
    val backwardLabel = stringResource(R.string.workspace_timeline_backward)
    val nextFrameLabel = stringResource(R.string.workspace_timeline_next_frame)
    val previousFrameLabel = stringResource(R.string.workspace_timeline_previous_frame)
    val measure = rememberTextMeasurer()
    val labelStyle = TextStyle(color = ViewerSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    val labelSize = remember(measure, totalUs) { measure.measure(formatTimelineTime(totalUs), labelStyle).size }
    val tickCache = remember(measure, labelStyle) { TimelineTickCache(measure, labelStyle) }
    val viewport = viewportState.value.normalized()
    val windowDescription = stringResource(
        R.string.workspace_timeline_window,
        formatTimelineTime(viewport.visibleStartUs),
        formatTimelineTime(viewport.visibleEndUs.coerceAtMost(totalUs)),
    )
    val seekAndReveal = { targetUs: Long ->
        val target = targetUs.coerceIn(0L, totalUs)
        playback.seek(target)
        playback.revealAt(target)
    }

    Box(
        modifier.fillMaxWidth().height(height).background(ViewerMatte)
            .testTag("workspace.timeline"),
    ) {
        Canvas(
            Modifier.matchParentSize()
                .testTag("timeline.seek")
                .semantics {
                    contentDescription = description
                    stateDescription = windowDescription
                    customActions = listOf(
                        CustomAccessibilityAction(backwardLabel) {
                            seekAndReveal(playback.timeUs().coerceIn(0L, totalUs) - 1_000_000L); true
                        },
                        CustomAccessibilityAction(forwardLabel) {
                            seekAndReveal(playback.timeUs().coerceIn(0L, totalUs) + 1_000_000L); true
                        },
                        CustomAccessibilityAction(previousFrameLabel) {
                            seekAndReveal(playback.timeUs().coerceIn(0L, totalUs) - frameUs); true
                        },
                        CustomAccessibilityAction(nextFrameLabel) {
                            seekAndReveal(playback.timeUs().coerceIn(0L, totalUs) + frameUs); true
                        },
                    )
                }
                .pointerInput(playback, totalUs) {
                    val handleSlop = 24.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val startX = down.position.x
                        val playheadX = viewportState.value.normalized()
                            .xForTime(playback.timeUs().coerceIn(0L, totalUs), width)
                        val nearPlayhead = abs(startX - playheadX) <= handleSlop
                        var mode = TimelineGesture.Pending
                        var moved = false
                        var lastX = startX
                        var lastCentroid = Offset.Unspecified
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed == 0) {
                                val upX = event.changes.firstOrNull { it.id == down.id }?.position?.x
                                    ?: event.changes.firstOrNull()?.position?.x
                                    ?: lastX
                                if (!moved || mode == TimelineGesture.Seek) {
                                    val target = viewportState.value.normalized().timeAtX(upX, width)
                                    scrubTarget.value = null
                                    playback.seek(target)
                                }
                                break
                            }
                            if (pressed >= 2) {
                                moved = true
                                if (mode != TimelineGesture.Transform) {
                                    mode = TimelineGesture.Transform
                                    lastCentroid = event.calculateCentroid(useCurrent = false)
                                }
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (centroid != Offset.Unspecified) {
                                    if (lastCentroid == Offset.Unspecified || lastCentroid == Offset.Zero) {
                                        lastCentroid = centroid
                                    }
                                    var next = viewportState.value.normalized()
                                    val focusTime = next.timeAtX(lastCentroid.x, width)
                                    next = next.zoomed(event.calculateZoom(), focusTime)
                                    val panDelta = centroid.x - lastCentroid.x
                                    if (panDelta != 0f) next = next.panByPixels(panDelta, width)
                                    viewportState.value = next
                                    lastCentroid = centroid
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull() ?: break
                            if (mode == TimelineGesture.Transform) {
                                // 双指抬起后剩下的手指继续平移。
                                mode = if (change.pressed) TimelineGesture.Pan else TimelineGesture.Pending
                                lastX = change.position.x
                            }
                            if (mode == TimelineGesture.Pending) {
                                val dx = change.position.x - startX
                                if (abs(dx) >= viewConfiguration.touchSlop) {
                                    moved = true
                                    mode = if (nearPlayhead) TimelineGesture.Seek else TimelineGesture.Pan
                                    lastX = startX
                                }
                            }
                            when (mode) {
                                TimelineGesture.Seek -> {
                                    scrubTarget.value = viewportState.value.normalized()
                                        .timeAtX(change.position.x, width)
                                    change.consume()
                                }
                                TimelineGesture.Pan -> {
                                    val dx = change.position.x - lastX
                                    if (dx != 0f) {
                                        viewportState.value = viewportState.value.normalized()
                                            .panByPixels(dx, width)
                                    }
                                    lastX = change.position.x
                                    change.consume()
                                }
                                TimelineGesture.Transform -> change.consume()
                                TimelineGesture.Pending -> Unit
                            }
                        }
                    }
                },
        ) {
            // 在绘制阶段读取当前视口与播放位置：视口/播放头变化只重绘，不重组整页。
            val activeViewport = viewportState.value.normalized()
            val currentUs = playback.timeUs().coerceIn(0L, totalUs)
            val width = size.width.coerceAtLeast(1f)
            val height = size.height
            val rulerBottom = maxOf(22.dp.toPx(), labelSize.height + 3.dp.toPx()).coerceAtMost(height * 0.6f)
            val barTop = rulerBottom + 6.dp.toPx()
            val barBottom = height - 8.dp.toPx()
            val barCenter = (barTop + barBottom) / 2f
            val barArea = (barBottom - barTop).coerceAtLeast(1f)

            // 刻度与时间标签：随可见窗口更新，布局按标签缓存复用，播放期间不重复测量文字。
            val labelPitch = labelSize.width + 12.dp.toPx()
            val divisions = ((width - 12.dp.toPx()) / labelPitch).toInt().minus(1).coerceIn(1, 4)
            val ticks = activeViewport.tickTimes(divisions)
            val tickLayouts = tickCache.layoutsFor(ticks)
            var lastLabelRight = Float.NEGATIVE_INFINITY
            ticks.forEachIndexed { index, timeUs ->
                val x = activeViewport.xForTime(timeUs, width)
                if (x in -1f..(width + 1f)) {
                    drawLine(ViewerTrack, Offset(x, rulerBottom), Offset(x, rulerBottom + 3.dp.toPx()), 1.dp.toPx())
                }
                val layout = tickLayouts.getOrNull(index) ?: return@forEachIndexed
                val labelX = when (index) {
                    0 -> if (activeViewport.visibleStartUs == 0L) 8.dp.toPx() else (x + 2.dp.toPx())
                        .coerceIn(0f, (width - layout.size.width).coerceAtLeast(0f))
                    ticks.lastIndex -> (x - layout.size.width - 4.dp.toPx())
                        .coerceIn(0f, (width - layout.size.width).coerceAtLeast(0f))
                    else -> (x - layout.size.width / 2f)
                        .coerceIn(0f, (width - layout.size.width).coerceAtLeast(0f))
                }
                // 窄分屏仍绘制两端刻度并保留完整窗口语义，仅省去与前一标签重叠的文字。
                if (labelX >= lastLabelRight + 4.dp.toPx()) {
                    drawText(layout, topLeft = Offset(labelX, 2.dp.toPx()))
                    lastLabelRight = labelX + layout.size.width
                }
            }

            // 留言密度（没有数据时保持空白，不绘制虚构波形），按项目时间映射到可见窗口。
            val peak = density.maxOrNull()?.coerceAtLeast(1) ?: 1
            val binDurationUs = totalUs.toDouble() / density.size.coerceAtLeast(1)
            if (density.isNotEmpty()) {
                density.forEachIndexed { index, count ->
                    if (count <= 0) return@forEachIndexed
                    val centerTimeUs = (index * binDurationUs + binDurationUs / 2.0).toLong()
                    val x = activeViewport.xForTime(centerTimeUs, width)
                    if (x < -2.dp.toPx() || x > width + 2.dp.toPx()) return@forEachIndexed
                    val binWidthPx = (binDurationUs / activeViewport.visibleDurationUs * width).toFloat()
                    val barWidth = (binWidthPx * 0.56f).coerceAtLeast(1.5f)
                    val h = (barArea * count / peak).coerceAtLeast(3.dp.toPx())
                    drawLine(
                        color = ViewerTrack,
                        start = Offset(x, barCenter - h / 2f),
                        end = Offset(x, barCenter + h / 2f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 选区与外部遮罩：导出区间按输出时长口径绘制，超出导出范围的区域保持遮罩。
            val startX = activeViewport.xForTime(rangeStart, width)
            val endX = activeViewport.xForTime(rangeEnd, width)
            val selectionLeft = startX.coerceIn(0f, width)
            val selectionRight = endX.coerceIn(0f, width)
            val selectionWidth = (selectionRight - selectionLeft).coerceAtLeast(2.dp.toPx())
            if (rangeStart > 0L || rangeEnd < outputUs || outputUs < totalUs) {
                drawRect(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(0f, rulerBottom),
                    Size(selectionLeft, height - rulerBottom),
                )
                val maskStart = if (rangeEnd < totalUs) selectionRight else width
                drawRect(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(maskStart, rulerBottom),
                    Size((width - maskStart).coerceAtLeast(0f), height - rulerBottom),
                )
            }
            drawRoundRect(
                color = ViewerAccent.copy(alpha = 0.14f),
                topLeft = Offset(selectionLeft, barTop),
                size = Size(selectionWidth, barBottom - barTop),
                cornerRadius = CornerRadius(6.dp.toPx()),
            )
            drawRoundRect(
                color = ViewerAccent,
                topLeft = Offset(selectionLeft, barTop),
                size = Size(selectionWidth, barBottom - barTop),
                cornerRadius = CornerRadius(6.dp.toPx()),
                style = Stroke(width = 2.dp.toPx()),
            )

            // 密度柱在选区内的部分叠加一层品牌绿，帮助识别当前导出范围。
            if (density.isNotEmpty()) {
                density.forEachIndexed { index, count ->
                    if (count <= 0) return@forEachIndexed
                    val centerTimeUs = (index * binDurationUs + binDurationUs / 2.0).toLong()
                    if (centerTimeUs < rangeStart || centerTimeUs > rangeEnd) return@forEachIndexed
                    val x = activeViewport.xForTime(centerTimeUs, width)
                    if (x < -2.dp.toPx() || x > width + 2.dp.toPx()) return@forEachIndexed
                    val binWidthPx = (binDurationUs / activeViewport.visibleDurationUs * width).toFloat()
                    val barWidth = (binWidthPx * 0.56f).coerceAtLeast(1.5f)
                    val h = (barArea * count / peak).coerceAtLeast(3.dp.toPx())
                    drawLine(
                        color = ViewerAccent.copy(alpha = 0.82f),
                        start = Offset(x, barCenter - h / 2f),
                        end = Offset(x, barCenter + h / 2f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 播放头：白色竖线 + 顶部圆点，与选区颜色区分。
            val playheadX = activeViewport.xForTime(currentUs, width)
            if (playheadX in -8.dp.toPx()..(width + 8.dp.toPx())) {
                drawLine(
                    color = ViewerForeground,
                    start = Offset(playheadX, rulerBottom),
                    end = Offset(playheadX, height - 4.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(ViewerForeground, radius = 3.dp.toPx(), center = Offset(playheadX, rulerBottom))
            }
        }
    }
}

/**
 * 临时预览横幅：显示当前定位/预览目标、定位错误与播放器失败提示，
 * 并提供显式「退出预览」恢复首次锚点及失败重试入口。
 */
@Composable
internal fun PlaybackPreviewBanner(
    playback: EditorPlayback,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    showClipControls: Boolean = true,
) {
    val label = playback.previewLabel
    val error = playback.locateError.takeIf { showClipControls }
    val playbackError = playback.playbackError
    val clipActive = showClipControls && playback.clip != null
    if (!clipActive && error == null && playbackError == null) return
    Column(
        modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (playbackError != null) {
            Row(
                Modifier.fillMaxWidth().testTag("playback.playbackError"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = playbackError,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = ViewerError,
                )
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("playback.retry"),
                    ) { Text(stringResource(R.string.playback_retry), color = ViewerAccent) }
                }
            }
        }
        if (clipActive) {
            Row(
                Modifier.fillMaxWidth().testTag("playback.previewBanner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (label != null) stringResource(R.string.playback_preview_label, label)
                    else stringResource(R.string.range_preview_mode),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = ViewerSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = { playback.exitPreview() },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("playback.exitPreview"),
                ) { Text(stringResource(R.string.playback_exit_preview), color = ViewerAccent) }
            }
        }
        if (error != null) {
            Text(
                text = error,
                modifier = Modifier.testTag("playback.locateError"),
                style = MaterialTheme.typography.labelSmall,
                color = ViewerError,
            )
        }
    }
}

private const val MAX_CACHED_TICK_LABELS = 64

/** 时间尺刻度文字布局缓存：同一组刻度（播放推进期间不变）直接复用，避免逐帧测量文字。 */
private class TimelineTickCache(
    private val measure: TextMeasurer,
    private val style: TextStyle,
) {
    private var lastTicks: List<Long> = emptyList()
    private var lastLayouts: List<TextLayoutResult> = emptyList()
    private val byLabel = HashMap<String, TextLayoutResult>()

    fun layoutsFor(ticks: List<Long>): List<TextLayoutResult> {
        if (ticks == lastTicks) return lastLayouts
        lastTicks = ticks
        if (byLabel.size > MAX_CACHED_TICK_LABELS) byLabel.clear()
        lastLayouts = ticks.map { tick ->
            val label = formatTimelineTime(tick)
            byLabel.getOrPut(label) { measure.measure(label, style) }
        }
        return lastLayouts
    }
}

internal fun formatTimelineTime(timeUs: Long): String {
    val totalSeconds = (timeUs.coerceAtLeast(0L) / 1_000_000L)
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds % 3_600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
