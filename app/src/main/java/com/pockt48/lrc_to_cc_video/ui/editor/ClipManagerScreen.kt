package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ClipIssue
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun ClipManagerScreen(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onBack: () -> Unit,
    onEdit: (ProjectClip) -> Unit,
    onPreview: (ProjectClip) -> Unit,
    previewingClipId: String?,
    onExportRequest: ((ProjectExportChoice) -> Unit)? = null,
) {
    val clips = state.clips
    val contract = remember(clips, state.video, state.playbackDurationUs, state.effectiveFrameRateFps) {
        state.clipExportContract()
    }
    val issues = remember(contract) { contract.invalidClips.associateBy { it.clipId } }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("clip-manager")) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MediaInfoRow {
                        MediaAction(stringResource(R.string.media_back), "clip-manager-back", onClick = onBack)
                        MediaLabel(stringResource(R.string.media_manage_title), title = true)
                        MediaLabel(stringResource(R.string.clips_selected_count, contract.selectedCount))
                    }
                    MediaInfoRow {
                        MediaAction(stringResource(R.string.clips_select_all), "clips-select-all", clips.any { !it.selected }) {
                            onEvent(EditorUiEvent.SelectAllClips)
                        }
                        MediaAction(stringResource(R.string.clips_clear_selection), "clips-clear-selection", clips.any { it.selected }) {
                            onEvent(EditorUiEvent.ClearClipSelection)
                        }
                        Text(
                            stringResource(R.string.clips_total_duration, timestamp(contract.totalSelectedDurationUs / 1_000)),
                            Modifier.testTag("clips-total-duration"), style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    state.clipUndo?.takeIf { it.projectId == state.projectId }?.let { undo ->
                        MediaInfoRow(Modifier.testTag("clips-undo-row")) {
                            MediaAction(stringResource(R.string.clips_undo), "clips-undo", primary = true) {
                                onEvent(EditorUiEvent.UndoRemoveClip)
                            }
                            MediaLabel(stringResource(R.string.clips_undo_deleted, undo.clip.title))
                        }
                    }
                    state.clipFeedback?.takeIf { it.projectId == state.projectId }?.error?.let {
                        MediaInfoRow { MediaLabel(it, error = true) }
                    }
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        clips.forEachIndexed { index, clip ->
                            key(clip.id) {
                                ClipRow(
                                    clip, index, clips.lastIndex, issues[clip.id], state.ready, clip.id == previewingClipId,
                                    onToggleSelected = { onEvent(EditorUiEvent.SetClipSelected(clip.id, it)) },
                                    onEdit = { onEdit(clip) },
                                    onPreview = { onPreview(clip) },
                                    onMoveUp = {
                                        clips.getOrNull(index - 1)?.let { onEvent(EditorUiEvent.MoveClip(clip.id, it.id, false)) }
                                    },
                                    onMoveDown = {
                                        clips.getOrNull(index + 1)?.let { onEvent(EditorUiEvent.MoveClip(clip.id, it.id, true)) }
                                    },
                                    onRestoreRecommendation = { onEvent(EditorUiEvent.RestoreRecommendation(clip.id)) },
                                    onDelete = { onEvent(EditorUiEvent.RemoveClip(clip.id)) },
                                )
                            }
                        }
                    }
                }
                if (onExportRequest != null && clips.isNotEmpty()) {
                    SelectedClipsExportButton(
                        state, contract, onExportRequest,
                        Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ClipSelectionCheckbox(clip: ProjectClip, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val label = stringResource(R.string.clips_select_desc, clip.title)
    Checkbox(
        checked = clip.selected,
        onCheckedChange = onToggle,
        enabled = enabled,
        modifier = Modifier.testTag("clip.${clip.id}.select").semantics { contentDescription = label },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipRow(
    clip: ProjectClip,
    index: Int,
    lastIndex: Int,
    issue: ClipIssue?,
    enabled: Boolean,
    isPreviewing: Boolean,
    onToggleSelected: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onPreview: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRestoreRecommendation: () -> Unit,
    onDelete: () -> Unit,
) {
    val locateDescription = stringResource(R.string.clips_locate, clip.title)
    val editDescription = stringResource(R.string.clips_edit_desc, clip.title)
    val deleteDescription = stringResource(R.string.clips_delete_desc, clip.title)
    val moveUpDescription = stringResource(R.string.clips_move_up_desc, clip.title)
    val moveDownDescription = stringResource(R.string.clips_move_down_desc, clip.title)
    val sourceLabel = stringResource(
        if (clip.isAiHighlight) R.string.clips_source_ai else R.string.clips_source_manual,
    )
    val restoreDescription = stringResource(R.string.clips_restore_desc, clip.title)
    val canRestore = clip.isAiHighlight && clip.originalRange?.let { original ->
        original.startUs != clip.range.startUs || original.endUs != clip.range.endUs
    } == true
    Surface(
        Modifier.fillMaxWidth().testTag("clip.${clip.id}.row"),
        shape = MaterialTheme.shapes.medium,
        color = if (isPreviewing) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ClipSelectionCheckbox(clip, enabled, onToggleSelected)
                TextButton(
                    onClick = onEdit,
                    enabled = enabled,
                    shape = MaterialTheme.shapes.extraSmall,
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = WorkspaceSpacing.touch)
                        .testTag("clip.${clip.id}.edit")
                        .semantics { contentDescription = editDescription },
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                clip.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            "${formatTimelineTime(clip.range.startUs)} – ${formatTimelineTime(clip.range.endUs ?: 0L)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                TextButton(
                    onClick = onPreview,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                        .testTag("clip.${clip.id}.locate")
                        .semantics { contentDescription = locateDescription },
                ) {
                    WorkspaceGlyph(
                        Glyph.Play,
                        null,
                        Modifier.size(20.dp),
                        MaterialTheme.colorScheme.primary,
                    )
                }
            }
            issue?.let { invalid ->
                Text(
                    stringResource(R.string.clips_invalid_badge, invalid.message),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("clip.${clip.id}.invalid"),
                )
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    sourceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (clip.isAiHighlight) {
                        MaterialTheme.colorScheme.primary
                    } else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("clip.${clip.id}.source"),
                )
                if (canRestore) {
                    TextButton(
                        onClick = onRestoreRecommendation,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                            .testTag("clip.${clip.id}.restore")
                            .semantics { contentDescription = restoreDescription },
                    ) { Text(stringResource(R.string.clips_action_restore_ai)) }
                }
                TextButton(
                    onClick = onMoveUp,
                    enabled = enabled && index > 0,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                        .testTag("clip.${clip.id}.move-up")
                        .semantics { contentDescription = moveUpDescription },
                ) { Text(stringResource(R.string.clips_action_move_up)) }
                TextButton(
                    onClick = onMoveDown,
                    enabled = enabled && index < lastIndex,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                        .testTag("clip.${clip.id}.move-down")
                        .semantics { contentDescription = moveDownDescription },
                ) { Text(stringResource(R.string.clips_action_move_down)) }
                TextButton(
                    onClick = onDelete,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                        .testTag("clip.${clip.id}.delete")
                        .semantics { contentDescription = deleteDescription },
                ) { Text(stringResource(R.string.clips_action_delete)) }
            }
        }
    }
}
