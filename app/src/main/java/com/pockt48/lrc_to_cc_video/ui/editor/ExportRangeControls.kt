package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.parseExportTimeUs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import kotlin.math.roundToLong

private enum class RangeEdge { Start, End }

private val endpointPadding = 10.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExportRangeControls(
    state: EditorUiState,
    playback: EditorPlayback,
    onChange: (ExportRange) -> Unit,
) {
    val range = state.exportRange
    val durationUs = state.durationUs
    val frameRateFps = state.effectiveFrameRateFps
    val clip = state.clip
    val editable = state.ready && !state.preparingTimeline && !state.loading
    var edge by rememberSaveable(state.importRevision) { mutableStateOf<RangeEdge?>(null) }
    var invalidPosition by rememberSaveable(range.startUs, range.endUs, durationUs) { mutableStateOf(false) }
    val replace: (ExportRange) -> Unit = {
        invalidPosition = it.resolve(durationUs, frameRateFps) == null
        if (!invalidPosition) onChange(it)
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.range_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = {
            playback.updateClip(null)
            replace(ExportRange(keepContext = range.keepContext))
        }, enabled = editable,
            modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.range_all))
        }
    }
    WorkspaceMessage(stringResource(R.string.range_project_duration, timestamp(durationUs / 1_000)))
    val timeStyle = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace)
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val timeWidth = with(LocalDensity.current) { textMeasurer.measure("00:00:00.000", timeStyle).size.width.toDp() }
        val gap = 8.dp
        val fitSideBySide = maxWidth >= (timeWidth + endpointPadding * 2) * 2 + gap
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = if (fitSideBySide) 2 else 1,
        ) {
            EndpointButton(R.string.export_range_start, range.startUs, editable, { edge = RangeEdge.Start }, Modifier.weight(1f))
            EndpointButton(R.string.export_range_end, range.endUs ?: durationUs, editable, { edge = RangeEdge.End }, Modifier.weight(1f))
        }
    }
    RangeTrack(state, playback, editable, replace)
    if (clip == null) {
        WorkspaceMessage(stringResource(R.string.range_needs_repair), error = true)
        if (range.copy(endUs = null).resolve(durationUs, frameRateFps) != null) {
            TextButton(onClick = { replace(range.copy(endUs = null)) }, enabled = editable) {
                Text(stringResource(R.string.range_project_end))
            }
        }
    }
    RangePlaybackPosition(playback)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { replace(range.copy(startUs = playback.timeUs() / 1_000 * 1_000)) },
            enabled = editable, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.range_set_start))
        }
        OutlinedButton(onClick = { replace(range.copy(endUs = playback.timeUs() / 1_000 * 1_000)) },
            enabled = editable, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.range_set_end))
        }
    }
    if (invalidPosition) WorkspaceMessage(stringResource(R.string.range_boundary_error), error = true)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.range_output_duration), style = MaterialTheme.typography.labelMedium)
            Text(clip?.let { timestamp(it.durationUs / 1_000) } ?: "—", style = MaterialTheme.typography.titleMedium)
        }
        Button(onClick = {
            if (playback.clip != null) playback.updateClip(null) else clip?.let(playback::startClip)
        }, enabled = clip != null && editable, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(if (playback.clip == null) R.string.range_preview else R.string.range_exit_preview))
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
        value = range.keepContext, enabled = editable && clip != null, role = Role.Switch,
        onValueChange = { replace(range.copy(keepContext = it)) },
    ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.range_keep_context))
            WorkspaceMessage(stringResource(R.string.range_context_hint))
        }
        Switch(checked = range.keepContext, onCheckedChange = null, enabled = editable && clip != null)
    }

    edge?.let { selected ->
        val current = if (selected == RangeEdge.Start) range.startUs else range.endUs ?: durationUs
        EndpointDialog(selected, current, range, durationUs, frameRateFps, { edge = null }) {
            replace(it)
            edge = null
        }
    }
}

@Composable
private fun RangePlaybackPosition(playback: EditorPlayback) {
    WorkspaceMessage(stringResource(R.string.range_playhead, timestamp(playback.timeUs() / 1_000)))
}

@Composable
private fun EndpointButton(label: Int, timeUs: Long, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp),
        contentPadding = PaddingValues(horizontal = endpointPadding, vertical = 8.dp),
    ) {
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            Text(timestamp(timeUs / 1_000), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangeTrack(
    state: EditorUiState,
    playback: EditorPlayback,
    enabled: Boolean,
    onChange: (ExportRange) -> Unit,
) {
    val range = state.exportRange
    val totalUs = state.durationUs.coerceAtLeast(1)
    val full = state.clip
    var pending by remember(range, totalUs) { mutableStateOf<ExportRange?>(null) }
    val shown = pending ?: range
    val start = (shown.startUs.toDouble() / totalUs).coerceIn(0.0, 1.0).toFloat()
    val end = ((shown.endUs ?: totalUs).toDouble() / totalUs).coerceIn(start.toDouble(), 1.0).toFloat()
    val minimumUs = (ExportRange.minimumDurationUs(state.effectiveFrameRateFps) + 999) / 1_000 * 1_000
    val tint = MaterialTheme.colorScheme.primary
    val outside = MaterialTheme.colorScheme.surface
    val pointer = MaterialTheme.colorScheme.onSurface
    val label = stringResource(R.string.range_density)
    Text(label, style = MaterialTheme.typography.labelMedium)
    Box(Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        Canvas(Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 5.dp)) {
            val density = state.timelineDensity
            if (density.isNotEmpty()) {
                val top = density.maxOrNull()?.coerceAtLeast(1) ?: 1
                val bin = size.width / density.size
                density.forEachIndexed { index, count ->
                    val height = size.height * count / top
                    drawRect(tint.copy(alpha = .72f), Offset(index * bin, (size.height - height) / 2),
                        Size(bin * .64f, height))
                }
            }
            drawRect(outside.copy(alpha = .65f), size = Size(size.width * start, size.height))
            drawRect(outside.copy(alpha = .65f), Offset(size.width * end, 0f), Size(size.width * (1 - end), size.height))
            val x = size.width * (playback.timeUs().toDouble() / totalUs).coerceIn(0.0, 1.0).toFloat()
            drawLine(pointer, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
        val sliderLabel = stringResource(R.string.range_slider)
        RangeSlider(
            value = start..end,
            onValueChange = { bounds ->
                val left = (bounds.start.toDouble() * totalUs / 1_000).roundToLong() * 1_000
                val right = (bounds.endInclusive.toDouble() * totalUs / 1_000).roundToLong() * 1_000
                val previousEnd = shown.endUs ?: totalUs
                pending = if (kotlin.math.abs(left - shown.startUs) >= kotlin.math.abs(right - previousEnd)) {
                    shown.copy(startUs = left.coerceIn(0L, (previousEnd - minimumUs).coerceAtLeast(0L)))
                } else {
                    shown.copy(endUs = right.coerceIn((shown.startUs + minimumUs).coerceAtMost(totalUs), totalUs))
                }
            },
            onValueChangeFinished = { pending?.let(onChange); pending = null },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("export-range-slider")
                .semantics { contentDescription = sliderLabel },
            enabled = enabled && full != null && totalUs >= minimumUs,
            colors = SliderDefaults.colors(activeTrackColor = tint.copy(alpha = .60f),
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)),
        )
    }
    WorkspaceMessage(stringResource(R.string.range_track_hint))
}

@Composable
private fun EndpointDialog(
    edge: RangeEdge,
    currentUs: Long,
    range: ExportRange,
    durationUs: Long,
    frameRateFps: Int,
    onClose: () -> Unit,
    onApply: (ExportRange) -> Unit,
) {
    var input by rememberSaveable(edge, currentUs) { mutableStateOf(timestamp(currentUs / 1_000)) }
    var focused by remember { mutableStateOf(false) }
    val bringIntoView = rememberImeAwareBringIntoView(focused)
    val parsed = parseExportTimeUs(input)
    val candidate = parsed?.let { if (edge == RangeEdge.Start) range.copy(startUs = it) else range.copy(endUs = it) }
    val error = when {
        parsed == null -> R.string.range_format_error
        candidate?.resolve(durationUs, frameRateFps) == null -> R.string.range_boundary_error
        else -> null
    }
    val title = if (edge == RangeEdge.Start) R.string.range_edit_start else R.string.range_edit_end
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceMessage(stringResource(R.string.range_project_duration, timestamp(durationUs / 1_000)))
                OutlinedTextField(input, { input = it },
                    Modifier.fillMaxWidth()
                        .bringIntoViewRequester(bringIntoView)
                        .onFocusChanged { focused = it.isFocused },
                    singleLine = true, isError = error != null,
                    label = { Text(stringResource(R.string.range_time_format)) },
                    supportingText = { if (error != null) Text(stringResource(error)) })
                if (edge == RangeEdge.End) {
                    val followEnd = range.copy(endUs = null)
                    TextButton(enabled = followEnd.resolve(durationUs, frameRateFps) != null, onClick = { onApply(followEnd) }) {
                        Text(stringResource(R.string.range_project_end))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = { candidate?.let(onApply) }) {
                Text(stringResource(R.string.studio_apply))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) } },
    )
}
