package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceTabBody

internal enum class ClipTab(@param:StringRes val label: Int) {
    Clips(R.string.media_clips),
    Range(R.string.media_range),
    Sync(R.string.workbench_time_sync),
}

@Composable
internal fun ClipsPanelContent(
    state: EditorUiState,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
    onViewAi: () -> Unit,
    onPreviewClip: (ProjectClip) -> Unit = {},
    onExportRequest: ((ProjectExportChoice) -> Unit)? = null,
) {
    var tab by rememberSaveable(state.projectId) { mutableStateOf(ClipTab.Clips) }
    LaunchedEffect(state.projectId, state.clipRangeRequest) {
        val request = state.clipRangeRequest
        if (request == 0L) return@LaunchedEffect
        tab = if (request > 0L) ClipTab.Range else ClipTab.Clips
        onEvent(EditorUiEvent.ConsumeClipTarget(request))
    }
    Column {
        WorkspaceSecondaryTabs(ClipTab.entries, tab, { stringResource(it.label) }, { tab = it })
        key(tab) {
            when (tab) {
                ClipTab.Clips -> ClipsEditorSection(
                    state, playback, onEvent, onViewAi, onPreviewClip, onExportRequest,
                )
                ClipTab.Range -> ExportRangeControls(state, playback) { onEvent(EditorUiEvent.ExportRangeChanged(it)) }
                ClipTab.Sync -> WorkspaceTabBody(Modifier.padding(horizontal = 12.dp)) {
                    TimeSyncControls(state, onEvent, playback)
                }
            }
        }
    }
}

@Composable
internal fun ClipControlGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

private enum class TimeField { Offset, Duration }

@Composable
internal fun TimeSyncControls(state: EditorUiState, onEvent: (EditorUiEvent) -> Unit, playback: EditorPlayback) {
    var editing by rememberSaveable(state.projectId) { mutableStateOf<TimeField?>(null) }
    val offset = state.style.offsetMs
    ClipControlGroup {
        MediaInfoRow {
            MediaAction(stringResource(R.string.media_offset, secondsInput(offset)), "clip.offset.open", primary = true) {
                editing = TimeField.Offset
            }
            MediaAction(stringResource(R.string.workbench_offset_reset), "offset-reset", offset != 0 || state.offsetError) {
                onEvent(EditorUiEvent.OffsetChanged("0"))
            }
        }
        MediaInfoRow {
            for (step in listOf(-1000, -100, 100, 1000)) {
                val label = if (step < 0) R.string.workbench_offset_step_back else R.string.workbench_offset_step_forward
                val next = offset.toLong() + step
                MediaAction(
                    stringResource(label, if (kotlin.math.abs(step) == 100) "0.1s" else "1s"),
                    "clip.offset.step.$step",
                    next in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong(),
                ) { onEvent(EditorUiEvent.OffsetChanged(secondsInput(next.toInt()))) }
            }
        }
    }
    ClipControlGroup {
        MediaInfoRow {
            MediaAction(stringResource(R.string.clips_total_duration, timestamp(state.durationMs)), "clip.duration.open") {
                editing = TimeField.Duration
            }
            MediaAction(stringResource(R.string.workbench_time_auto), "clip.duration.auto", state.durationInput.isNotBlank()) {
                onEvent(EditorUiEvent.DurationChanged(""))
            }
            MediaAction(stringResource(R.string.workbench_sync), "clip.sync.replay") {
                playback.updateClip(null)
                playback.replay()
            }
            if (state.hasCommentsBeyondDuration) MediaLabel(stringResource(R.string.editor_beyond_duration), error = true)
        }
    }
    editing?.let { field ->
        val isOffset = field == TimeField.Offset
        val tag = if (isOffset) "clip.offset" else "clip.duration"
        var draft by rememberSaveable(field) {
            mutableStateOf(if (isOffset) state.offsetInput else state.durationInput.ifBlank { secondsInput(state.durationMs.toInt()) })
        }
        val valid = if (isOffset) parseSeconds(draft, allowNegative = true) != null
        else draft.isBlank() || parseSeconds(draft)?.let { it in 1..PrepareExportUseCase.MAX_DURATION_MS } == true
        AlertDialog(
            onDismissRequest = { editing = null },
            text = {
                OutlinedTextField(
                    draft, { draft = it }, Modifier.testTag("$tag.input"),
                    label = { Text(stringResource(if (isOffset) R.string.editor_offset else R.string.editor_duration)) },
                    singleLine = true,
                    isError = !valid,
                    supportingText = {
                        Text(stringResource(when {
                            !valid -> R.string.media_invalid_time
                            isOffset -> R.string.workbench_offset_help
                            else -> R.string.editor_duration_hint
                        }))
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEvent(if (isOffset) EditorUiEvent.OffsetChanged(draft) else EditorUiEvent.DurationChanged(draft))
                        editing = null
                    },
                    modifier = Modifier.testTag("$tag.apply"), enabled = valid,
                ) { Text(stringResource(R.string.studio_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}
