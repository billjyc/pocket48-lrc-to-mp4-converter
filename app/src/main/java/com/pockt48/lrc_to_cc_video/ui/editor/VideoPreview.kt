package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.roundToLong

internal fun interface PreviewPainter {
    suspend fun prepare(timeUs: Long): PreviewFrame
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
    position: MutableFloatState,
    modifier: Modifier = Modifier,
) {
    val firstVisible = ((timeline.firstOrNull()?.timeMs ?: 0L) + style.animationMs).coerceIn(0L, durationMs).toFloat()
    LaunchedEffect(durationMs, firstVisible) {
        val current = position.floatValue
        position.floatValue = if (current.isNaN()) firstVisible else current.coerceAtMost(durationMs.toFloat())
    }
    var playbackRun by remember { mutableIntStateOf(0) }
    var playing by remember(position) { mutableStateOf(false) }
    var simulateKey by rememberSaveable { mutableStateOf(false) }
    val duration = durationMs.toFloat()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val preview = rememberMonitorFrame(timeline, style, createPreview) {
        ((position.floatValue.takeUnless(Float::isNaN) ?: firstVisible).toDouble() * 1_000).roundToLong()
    }

    LaunchedEffect(lifecycle, position, playing, playbackRun, duration) {
        if (!playing) return@LaunchedEffect
        val run = playbackRun
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val startFrameNs = withFrameNanos { it }
            val startPositionMs = position.floatValue
            while (playing && playbackRun == run) {
                withFrameNanos { frameNs ->
                    if (playing && playbackRun == run) {
                        val now = (startPositionMs + (frameNs - startFrameNs) / 1_000_000f).coerceAtMost(duration)
                        position.floatValue = now
                        if (now >= duration) playing = false
                    }
                }
            }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioMonitor(
            stringResource(R.string.studio_output_canvas),
            style.customBackground?.let { it.name ?: stringResource(R.string.template_background) }
                ?: if (simulateKey) stringResource(R.string.editor_simulate_key) else backgroundLabel(style.background),
            style.size, preview, simulateKey, if (style.size.ratio < 1f) 245.dp else 330.dp,
            specs = stringResource(R.string.studio_monitor_specs, style.size.toString(), VideoStyle.FPS),
        )
        PreviewPosition(position, duration, onSeek = { value ->
            playing = false
            position.floatValue = value
        })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (!playing && position.floatValue >= duration) position.floatValue = 0f
                playing = !playing
            }) { Text(stringResource(if (playing) R.string.editor_pause else R.string.editor_play)) }
            OutlinedButton(onClick = {
                position.floatValue = 0f
                playbackRun++
                playing = true
            }) { Text(stringResource(R.string.workspace_replay)) }

        }
        if (style.customBackground == null) Choices(R.string.studio_output_canvas, listOf(false, true), simulateKey, {
            stringResource(if (it) R.string.editor_simulate_key else R.string.studio_actual)
        }) { simulateKey = it }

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
        val now = position.floatValue.takeUnless(Float::isNaN)?.coerceAtMost(durationMs) ?: 0f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(previewTimestamp(now.roundToLong()), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.titleMedium)
            Text(previewTimestamp(durationMs.roundToLong()), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium)
        }
        val marks = MaterialTheme.colorScheme.outline
        Canvas(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(8.dp)) {
            for (index in 0..24) {
                val x = size.width * index / 24
                drawLine(marks, Offset(x, size.height), Offset(x, if (index % 4 == 0) 0f else size.height / 2))
            }
        }
        val seekLabel = stringResource(R.string.workspace_seek)
        Slider(value = now, onValueChange = onSeek, valueRange = 0f..durationMs,
            modifier = Modifier.semantics { contentDescription = seekLabel })
    }
}

private fun previewTimestamp(ms: Long) = timestamp(ms).substringBefore('.')

internal fun timestamp(ms: Long): String = buildString(12) {
    append((ms / 3_600_000).toString().padStart(2, '0'))
    append(':')
    append((ms / 60_000 % 60).toString().padStart(2, '0'))
    append(':')
    append((ms / 1000 % 60).toString().padStart(2, '0'))
    append('.')
    append((ms % 1000).toString().padStart(3, '0'))
}
