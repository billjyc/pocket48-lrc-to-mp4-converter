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
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

internal fun interface PreviewPainter {
    suspend fun prepare(timeUs: Long): PreviewFrame
    suspend fun prepare(timeUs: Long, text: DanmuTextStyle): PreviewFrame = prepare(timeUs)
}

/**
 * 一帧预览的绘制入口。
 *
 * 有视频图层时按「背景 → 视频 → 弹幕」三段合成，[drawBackground] 与 [drawComments] 必须可独立调用；
 * 没有视频图层时沿用 [draw] 一次性绘制，保持原有单次绘制开销。
 */
internal interface PreviewFrame {
    fun draw(canvas: AndroidCanvas, mock: Boolean)

    fun drawBackground(canvas: AndroidCanvas, mock: Boolean) = draw(canvas, mock)

    fun drawComments(canvas: AndroidCanvas) = Unit
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoPreview(
    timeline: List<Comment>,
    style: VideoStyle,
    durationMs: Long,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    position: MutableLongState,
    modifier: Modifier = Modifier,
    frameRateFps: Int = VideoStyle.FPS,
) {
    val playback = remember(position) { EditorPlayback(position) }
    val firstVisible = ((timeline.firstOrNull()?.timeMs ?: 0L) + style.animationMs).coerceIn(0L, durationMs) * 1_000
    RunEditorPlayback(playback, true, firstVisible, durationMs * 1_000)
    PreviewContent(timeline, style, durationMs, createPreview, playback, modifier, frameRateFps)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviewContent(
    timeline: List<Comment>,
    style: VideoStyle,
    durationMs: Long,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    modifier: Modifier = Modifier,
    frameRateFps: Int = VideoStyle.FPS,
    videoPlayer: VideoPlayer? = null,
    videoAsset: VideoAsset? = null,
) {
    val duration = durationMs * 1_000
    val simulateKey = playback.simulate && style.customBackground == null
    val preview = rememberProjectMonitorFrame(timeline, style, createPreview, playback)
    val player = videoPlayer
    val asset = videoAsset
    if (player != null && asset != null) {
        RunVideoPlayback(player, playback, active = true, initialUs = 0, durationUs = duration)
    }
    val videoLayer: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width -> VideoSurfaceLayer(player, asset, style, width) }
    } else {
        null
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioMonitor(
            stringResource(R.string.studio_output_canvas),
            style.customBackground?.let { it.name ?: stringResource(R.string.template_background) }
                ?: if (simulateKey) stringResource(R.string.editor_simulate_key) else backgroundLabel(style.background),
            style.size, preview, simulateKey, if (style.size.ratio < 1f) 245.dp else 330.dp,
            specs = stringResource(R.string.studio_monitor_specs, style.size.toString(), frameRateFps),
            video = videoLayer,
        )
        PreviewPosition(playback, duration)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { playback.toggle(duration) }) {
                Text(stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play))
            }
            OutlinedButton(onClick = playback::replay) { Text(stringResource(R.string.workspace_replay)) }
        }
        if (style.customBackground == null) Choices(R.string.studio_output_canvas, listOf(false, true), simulateKey, {
            stringResource(if (it) R.string.editor_simulate_key else R.string.studio_actual)
        }) { playback.simulate = it }

    }
}

@Composable
private fun PreviewPosition(
    playback: EditorPlayback,
    durationUs: Long,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val start = playback.startUs
        val length = playback.endUs(durationUs) - start
        val elapsed = (playback.timeUs() - start).coerceIn(0L, length)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(previewTimestamp(elapsed / 1_000), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.titleMedium)
            Text(previewTimestamp(length / 1_000), fontFamily = FontFamily.Monospace,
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
        WorkspaceSlider(value = (elapsed.toDouble() / length.coerceAtLeast(1)).toFloat(),
            onValueChange = { playback.seekFraction(it, durationUs) }, valueRange = 0f..1f,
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
