package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal fun interface PreviewPainter {
    fun prepare(timeUs: Long): PreviewFrame
}

internal fun interface PreviewFrame {
    fun draw(canvas: AndroidCanvas, mock: Boolean)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoPreview(
    timeline: List<Comment>,
    style: VideoStyle,
    durationMs: Long,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    modifier: Modifier = Modifier,
) {
    val renderer = remember(timeline, style, createPreview) { createPreview(timeline, style) }
    val position = remember(timeline, durationMs) {
        mutableFloatStateOf((timeline.first().timeMs - 350).coerceIn(0L, durationMs).toFloat())
    }
    var playing by remember(position) { mutableStateOf(false) }
    var simulateKey by rememberSaveable { mutableStateOf(false) }
    val duration = durationMs.toFloat()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val preview = remember(renderer) { mutableStateOf<PreviewFrame?>(null) }
    LaunchedEffect(lifecycle, renderer, position) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { (position.floatValue * 1_000).roundToLong() }
                .conflate()
                .collect { timeUs ->
                    preview.value = withContext(Dispatchers.Default) { renderer.prepare(timeUs) }
                }
        }
    }

    LaunchedEffect(lifecycle, position, playing) {
        if (!playing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val startFrameNs = withFrameNanos { it }
            val startPositionMs = position.floatValue
            while (playing) {
                withFrameNanos { frameNs ->
                    if (playing) {
                        val now = (startPositionMs + (frameNs - startFrameNs) / 1_000_000f).coerceAtMost(duration)
                        position.floatValue = now
                        if (now >= duration) playing = false
                    }
                }
            }
        }
    }

    val width = style.size.width
    val height = style.size.height
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height).clipToBounds()) {
            drawContext.canvas.nativeCanvas.withSave {
                scale(size.width / width, size.height / height)
                preview.value?.draw(this, simulateKey)
            }
        }
        PreviewPosition(position, duration, onSeek = { value ->
            playing = false
            position.floatValue = value
        })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (!playing && position.floatValue >= duration) position.floatValue = 0f
                playing = !playing
            }) { Text(stringResource(if (playing) R.string.editor_pause else R.string.editor_play)) }
            FilterChip(
                selected = simulateKey,
                onClick = { simulateKey = !simulateKey },
                label = { Text(stringResource(R.string.editor_simulate_key)) },
            )
        }
    }
}

@Composable
private fun PreviewPosition(
    position: FloatState,
    durationMs: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val now = position.floatValue
        Text(timestamp(now.roundToLong()))
        Slider(value = now, onValueChange = onSeek, valueRange = 0f..durationMs)
    }
}

internal fun timestamp(ms: Long): String = buildString(12) {
    append((ms / 3_600_000).toString().padStart(2, '0'))
    append(':')
    append((ms / 60_000 % 60).toString().padStart(2, '0'))
    append(':')
    append((ms / 1000 % 60).toString().padStart(2, '0'))
    append('.')
    append((ms % 1000).toString().padStart(3, '0'))
}
