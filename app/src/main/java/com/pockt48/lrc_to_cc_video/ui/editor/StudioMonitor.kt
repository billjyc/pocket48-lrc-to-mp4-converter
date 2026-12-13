package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

@Composable
internal fun rememberMonitorFrame(
    timeline: List<Comment>,
    style: VideoStyle,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    timeUs: () -> Long,
): State<PreviewFrame?> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val geometry = remember(style) { style.copy(text = DanmuTextStyle()) }
    val renderer = remember(timeline, geometry, createPreview) { createPreview(timeline, style) }
    val frame = remember(createPreview, style.size, style.customBackground?.image) { mutableStateOf<PreviewFrame?>(null) }
    val readTime = androidx.compose.runtime.rememberUpdatedState(timeUs)
    val readText = androidx.compose.runtime.rememberUpdatedState(style.text)
    LaunchedEffect(lifecycle, renderer) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { readTime.value() to readText.value }.conflate().collect { (timestamp, text) ->
                frame.value = withContext(Dispatchers.Default) { renderer.prepare(timestamp, text) }
            }
        }
    }
    return frame
}

@Composable
internal fun rememberProjectMonitorFrame(
    timeline: List<Comment>,
    style: VideoStyle,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
): State<PreviewFrame?> {
    val clip = playback.clip
    val renderTimeline = remember(clip, timeline) { clip?.comments(timeline) ?: timeline }
    return rememberMonitorFrame(renderTimeline, style, createPreview, playback::previewTimeUs)
}

/** 视频图层插槽：由调用方按画布宽度计算位置与尺寸，画在背景之上、弹幕之下。 */
internal typealias MonitorVideoLayer = @Composable (BoxScope, Dp) -> Unit

@Composable
internal fun StudioMonitor(
    title: String,
    status: String,
    outputSize: VideoFrameSize,
    frame: State<PreviewFrame?>,
    simulate: Boolean,
    heightLimit: Dp,
    modifier: Modifier = Modifier,
    specs: String = outputSize.toString(),
    video: MonitorVideoLayer? = null,
) {
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant).padding(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(specs, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MonitorCanvas(outputSize, frame, simulate, heightLimit, video = video)
        Text(status, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun MonitorCanvas(
    outputSize: VideoFrameSize,
    frame: State<PreviewFrame?>,
    simulate: Boolean,
    heightLimit: Dp,
    modifier: Modifier = Modifier,
    matte: Color = ViewerMatte,
    video: MonitorVideoLayer? = null,
    overlay: MonitorVideoLayer? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth().background(matte), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, heightLimit * outputSize.ratio)
        val description = stringResource(R.string.workspace_preview_canvas)
        Box(Modifier.size(width, width / outputSize.ratio).clipToBounds().semantics { contentDescription = description }) {
            if (video == null) {
                Canvas(Modifier.matchParentSize()) {
                    if (size.width > 0 && size.height > 0) {
                        drawContext.canvas.nativeCanvas.withSave {
                            scale(this@Canvas.size.width / outputSize.width, this@Canvas.size.height / outputSize.height)
                            frame.value?.draw(this, simulate)
                        }
                    }
                }
            } else {
                // 三段合成：背景 → 视频 → 弹幕，视频才能压在背景之上、弹幕之下。
                Canvas(Modifier.matchParentSize()) {
                    if (size.width > 0 && size.height > 0) {
                        drawContext.canvas.nativeCanvas.withSave {
                            scale(this@Canvas.size.width / outputSize.width, this@Canvas.size.height / outputSize.height)
                            frame.value?.drawBackground(this, simulate)
                        }
                    }
                }
                video.invoke(this, width)
                Canvas(Modifier.matchParentSize()) {
                    if (size.width > 0 && size.height > 0) {
                        drawContext.canvas.nativeCanvas.withSave {
                            scale(this@Canvas.size.width / outputSize.width, this@Canvas.size.height / outputSize.height)
                            frame.value?.drawComments(this)
                        }
                    }
                }
                overlay?.invoke(this, width)
            }
        }
    }
}

@Composable
internal fun DraftMonitor(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    title: String,
    modifier: Modifier = Modifier,
    simulate: Boolean = true,
    positionMs: () -> Float = { Float.NaN },
) {
    val style = state.style
    val firstVisible = (state.timeline.firstOrNull()?.timeMs ?: 0) + style.animationMs
    val frame = rememberMonitorFrame(state.timeline, style, createPreview) {
        (positionMs().takeUnless(Float::isNaN)?.toLong() ?: firstVisible).coerceIn(0, state.durationMs) * 1_000
    }
    val actualSimulation = simulate && style.customBackground == null
    val mode = style.customBackground?.let { it.name ?: stringResource(R.string.template_background) }
        ?: if (actualSimulation) stringResource(R.string.editor_simulate_key) else backgroundLabel(style.background)
    StudioMonitor(title, mode, style.size, frame, actualSimulation, 170.dp, modifier)
}
