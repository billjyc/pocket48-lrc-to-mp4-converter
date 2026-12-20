package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerTrack
import java.util.Locale
import kotlin.math.roundToLong

internal val WorkspaceTimelineHeight = 70.dp

/**
 * 统一工作台项目时间轴（约 70dp）：真实留言密度、项目选区与播放头。
 * 点击/拖动定位只会更新共享 EditorPlayback，不写回整个 EditorUiState。
 * 完整缩放窗口、多片段轨与高光定位由 #102/#104 在此基础上扩展。
 */
@Composable
internal fun WorkspaceTimeline(
    state: EditorUiState,
    playback: EditorPlayback,
    modifier: Modifier = Modifier,
) {
    val durationUs = state.durationUs.coerceAtLeast(1L)
    val rangeStart = state.exportRange.startUs.coerceIn(0L, durationUs)
    val rangeEnd = (state.exportRange.endUs ?: durationUs).coerceIn(rangeStart, durationUs)
    val density = state.timelineDensity
    val fps = state.effectiveFrameRateFps
    val frameUs = (1_000_000L / fps).coerceAtLeast(1L)
    val currentUs by remember(playback, durationUs) {
        derivedStateOf { playback.timeUs().coerceIn(0L, durationUs) }
    }
    val tickLabels = remember(durationUs) {
        List(5) { index ->
            val valueUs = if (index == 4) durationUs else durationUs * index / 4
            formatTimelineTime(valueUs)
        }
    }
    val description = stringResource(R.string.workspace_timeline)
    val forwardLabel = stringResource(R.string.workspace_timeline_forward)
    val backwardLabel = stringResource(R.string.workspace_timeline_backward)
    val nextFrameLabel = stringResource(R.string.workspace_timeline_next_frame)
    val previousFrameLabel = stringResource(R.string.workspace_timeline_previous_frame)
    val measure = rememberTextMeasurer()
    val labelStyle = TextStyle(
        color = ViewerSecondary,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
    )
    val seekTo = { targetUs: Long ->
        playback.seek(targetUs.coerceIn(0L, durationUs))
    }

    Box(
        modifier.fillMaxWidth().height(WorkspaceTimelineHeight).background(ViewerMatte)
            .testTag("workspace.timeline"),
    ) {
        Canvas(
            Modifier.matchParentSize()
                .testTag("timeline.seek")
                .semantics {
                    contentDescription = description
                    customActions = listOf(
                        CustomAccessibilityAction(backwardLabel) {
                            seekTo(currentUs - 1_000_000L); true
                        },
                        CustomAccessibilityAction(forwardLabel) {
                            seekTo(currentUs + 1_000_000L); true
                        },
                        CustomAccessibilityAction(previousFrameLabel) {
                            seekTo(currentUs - frameUs); true
                        },
                        CustomAccessibilityAction(nextFrameLabel) {
                            seekTo(currentUs + frameUs); true
                        },
                    )
                }
                .pointerInput(durationUs, playback) {
                    fun seekAt(x: Float) {
                        val fraction = (x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        playback.seek((fraction * durationUs).roundToLong().coerceIn(0L, durationUs))
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        seekAt(down.position.x)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            seekAt(change.position.x)
                            change.consume()
                        }
                    }
                },
        ) {
            val width = size.width
            val height = size.height
            val rulerBottom = 22.dp.toPx()
            val barTop = 28.dp.toPx()
            val barBottom = height - 8.dp.toPx()
            val barCenter = (barTop + barBottom) / 2f
            val barArea = (barBottom - barTop).coerceAtLeast(1f)

            // 刻度与时间标签：按真实项目时长等分。
            for (index in 0..4) {
                val x = width * index / 4f
                drawLine(ViewerTrack, Offset(x, rulerBottom), Offset(x, rulerBottom + 3.dp.toPx()), 1.dp.toPx())
                val layout = measure.measure(tickLabels[index], labelStyle)
                val labelX = when (index) {
                    0 -> 8.dp.toPx()
                    4 -> width - layout.size.width - 8.dp.toPx()
                    else -> (x - layout.size.width / 2f).coerceIn(0f, width - layout.size.width)
                }
                drawText(layout, topLeft = Offset(labelX, 2.dp.toPx()))
            }

            // 留言密度（没有数据时保持空白，不绘制虚构波形）。
            if (density.isNotEmpty()) {
                val peak = density.maxOrNull()?.coerceAtLeast(1) ?: 1
                val bin = width / density.size
                val barWidth = (bin * 0.56f).coerceAtLeast(1.5f)
                density.forEachIndexed { index, count ->
                    if (count <= 0) return@forEachIndexed
                    val h = (barArea * count / peak).coerceAtLeast(3.dp.toPx())
                    drawLine(
                        color = ViewerTrack,
                        start = Offset(index * bin + bin / 2f, barCenter - h / 2f),
                        end = Offset(index * bin + bin / 2f, barCenter + h / 2f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 选区与外部遮罩：选区使用品牌荧光绿 + 形状双编码。
            val startX = width * (rangeStart.toFloat() / durationUs)
            val endX = width * (rangeEnd.toFloat() / durationUs)
            val selectionWidth = (endX - startX).coerceAtLeast(2.dp.toPx())
            if (rangeStart > 0L || rangeEnd < durationUs) {
                drawRect(Color.Black.copy(alpha = 0.35f), Offset(0f, rulerBottom), Size(startX, height - rulerBottom))
                drawRect(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(endX, rulerBottom),
                    Size((width - endX).coerceAtLeast(0f), height - rulerBottom),
                )
            }
            drawRoundRect(
                color = ViewerAccent.copy(alpha = 0.14f),
                topLeft = Offset(startX, barTop),
                size = Size(selectionWidth, barBottom - barTop),
                cornerRadius = CornerRadius(6.dp.toPx()),
            )
            drawRoundRect(
                color = ViewerAccent,
                topLeft = Offset(startX, barTop),
                size = Size(selectionWidth, barBottom - barTop),
                cornerRadius = CornerRadius(6.dp.toPx()),
                style = Stroke(width = 2.dp.toPx()),
            )

            // 播放头：白色竖线 + 顶部圆点，与选区颜色区分。
            val playheadX = width * (currentUs.toFloat() / durationUs)
            drawLine(
                color = ViewerForeground,
                start = Offset(playheadX, rulerBottom),
                end = Offset(playheadX, height - 4.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(ViewerForeground, radius = 3.dp.toPx(), center = Offset(playheadX, rulerBottom))

            // 密度柱在选区内的部分叠加一层品牌绿，帮助识别当前导出范围。
            if (density.isNotEmpty()) {
                val peak = density.maxOrNull()?.coerceAtLeast(1) ?: 1
                val bin = width / density.size
                val barWidth = (bin * 0.56f).coerceAtLeast(1.5f)
                density.forEachIndexed { index, count ->
                    val x = index * bin + bin / 2f
                    if (count <= 0 || x < startX || x > endX) return@forEachIndexed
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
        }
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
