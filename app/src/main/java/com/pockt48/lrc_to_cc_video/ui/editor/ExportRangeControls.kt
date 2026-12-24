package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.parseExportTimeUs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage

private enum class RangeEdge { Start, End }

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

    val previewing = playback.previewActive && playback.previewLabel == null
    MediaPanelRow {
        MediaAction(stringResource(R.string.range_all), "clip.range.all", editable, primary = range.isFull) {
            playback.updateClip(null)
            replace(ExportRange(keepContext = range.keepContext))
        }
        MediaAction(
            stringResource(R.string.media_custom_range), "clip.range.custom", editable, primary = !range.isFull,
        ) { edge = RangeEdge.Start }
        if (clip == null || state.videoRangeConflict || invalidPosition) {
            MediaLabel(stringResource(if (invalidPosition) R.string.range_boundary_error else R.string.range_needs_repair),
                error = true)
            val toEnd = range.copy(endUs = null)
            if (toEnd.resolve(durationUs, frameRateFps) != null) {
                MediaAction(stringResource(R.string.range_project_end), "clip.range.repair", editable) { replace(toEnd) }
            }
        } else {
            MediaLabel(stringResource(R.string.clip_edit_duration, timestamp(clip.durationUs / 1_000)))
        }
    }
    MediaPanelRow {
        MediaAction(stringResource(R.string.export_range_start), "clip.range.start", editable) { edge = RangeEdge.Start }
        MediaLabel(timestamp(range.startUs / 1_000))
        MediaAction(stringResource(R.string.export_range_end), "clip.range.end", editable) { edge = RangeEdge.End }
        MediaLabel(timestamp((range.endUs ?: durationUs) / 1_000))
    }
    MediaPanelRow {
        MediaAction(
            stringResource(if (previewing) R.string.range_exit_preview else R.string.range_preview),
            "clip.range.preview", clip != null && editable, primary = true,
        ) {
            if (previewing) playback.exitPreview() else clip?.let(playback::startClip)
        }
        MediaAction(stringResource(R.string.range_set_start), "clip.range.set-start", editable) {
            replace(range.copy(startUs = playback.timeUs() / 1_000 * 1_000))
        }
        MediaAction(stringResource(R.string.range_set_end), "clip.range.set-end", editable) {
            replace(range.copy(endUs = playback.timeUs() / 1_000 * 1_000))
        }
        Row(
            Modifier.heightIn(min = 48.dp).toggleable(
                value = range.keepContext, enabled = editable && clip != null, role = Role.Switch,
                onValueChange = { replace(range.copy(keepContext = it)) },
            ),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MediaLabel(stringResource(R.string.range_keep_context))
            Switch(range.keepContext, onCheckedChange = null, enabled = editable && clip != null)
        }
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
