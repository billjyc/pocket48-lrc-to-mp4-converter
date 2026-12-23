package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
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
import com.pockt48.lrc_to_cc_video.domain.model.ClipEdge
import com.pockt48.lrc_to_cc_video.domain.model.ClipIssue
import com.pockt48.lrc_to_cc_video.domain.model.ClipRangeCheck
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LocateResolution
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.parseExportTimeUs
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClipsEditorSection(
    state: EditorUiState,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
    onViewAi: () -> Unit,
    onPreviewClip: (ProjectClip) -> Unit,
) {
    val clips = state.clips
    val contract = remember(state.clips, state.video, state.playbackDurationUs, state.effectiveFrameRateFps, state.projectId) {
        state.clipExportContract()
    }
    val issueByClip = remember(contract) { contract.invalidClips.associateBy { it.clipId } }
    val projectId = state.projectId
    val clipLimitUs = ProjectClipRules.rangeDurationUs(state.video, state.playbackDurationUs)
    val canCreateClip = state.ready && state.video?.available != false && state.relink == null
    val feedback = state.clipFeedback?.takeIf { it.projectId == projectId }
    val undo = state.clipUndo?.takeIf { it.projectId == projectId }

    var previewingClipId by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    var appliedPreviewClip by remember(projectId) { mutableStateOf<ProjectClip?>(null) }
    var previewInitialized by remember(projectId) { mutableStateOf(false) }
    val previewClip = clips.firstOrNull { it.id == previewingClipId }
    LaunchedEffect(previewClip, playback.previewActive) {
        if (previewingClipId == null) {
            appliedPreviewClip = null
            previewInitialized = true
            return@LaunchedEffect
        }
        if (!previewInitialized) {
            // 切面板返回时，只有播放器当前仍在预览同一片段才保持高亮；不得覆盖面板切换期间的新定位目标。
            previewInitialized = true
            if (previewClip == null || !playback.previewActive || !clipPreviewMatches(playback, previewClip)) {
                previewingClipId = null
                appliedPreviewClip = null
            } else {
                appliedPreviewClip = previewClip
            }
            return@LaunchedEffect
        }
        if (previewClip == null) {
            if (playback.previewActive) playback.exitPreview()
            previewingClipId = null
            appliedPreviewClip = null
            return@LaunchedEffect
        }
        if (!playback.previewActive) {
            previewingClipId = null
            appliedPreviewClip = null
            return@LaunchedEffect
        }
        if (appliedPreviewClip != previewClip) {
            appliedPreviewClip = previewClip
            onPreviewClip(previewClip)
        }
    }

    // 编辑弹层输入保存在 SaveableStateHolder 中，切面板/旋转后仍保留未提交输入。
    var editOpen by rememberSaveable(projectId) { mutableStateOf(false) }
    var editClipId by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    var editTitle by rememberSaveable(projectId) { mutableStateOf("") }
    var editStartInput by rememberSaveable(projectId) { mutableStateOf("") }
    var editEndInput by rememberSaveable(projectId) { mutableStateOf("") }
    var editStartUs by rememberSaveable(projectId) { mutableLongStateOf(0L) }
    var editEndUs by rememberSaveable(projectId) { mutableLongStateOf(0L) }
    var editStartDirty by rememberSaveable(projectId) { mutableStateOf(false) }
    var editEndDirty by rememberSaveable(projectId) { mutableStateOf(false) }
    // 在途保存状态不跨进程重建持久化，避免恢复出一个永远不会返回结果的“正在保存…”弹层。
    var editRequestId by remember(projectId) { mutableStateOf("") }
    var editSaving by remember(projectId) { mutableStateOf(false) }
    var editSaveError by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    var editOriginalStartUs by rememberSaveable(projectId) { mutableLongStateOf(-1L) }
    var editOriginalEndUs by rememberSaveable(projectId) { mutableLongStateOf(-1L) }
    var editIsAi by rememberSaveable(projectId) { mutableStateOf(false) }

    fun openNew() {
        val range = ProjectClipRules.defaultNewRange(
            playheadUs = playback.timeUs(),
            durationUs = clipLimitUs,
            frameRateFps = state.effectiveFrameRateFps,
        )
        editOpen = true
        editClipId = null
        editTitle = ProjectClipRules.nextDefaultTitle(clips)
        editStartUs = range.startUs
        editEndUs = range.endUs
        editStartInput = clipTimeInput(range.startUs)
        editEndInput = clipTimeInput(range.endUs)
        editStartDirty = false
        editEndDirty = false
        editRequestId = ""
        editSaving = false
        editSaveError = null
        editOriginalStartUs = -1L
        editOriginalEndUs = -1L
        editIsAi = false
    }

    fun openEdit(clip: ProjectClip) {
        editOpen = true
        editClipId = clip.id
        editTitle = clip.title
        editStartUs = clip.range.startUs
        editEndUs = clip.range.endUs ?: clip.range.startUs
        editStartInput = clipTimeInput(clip.range.startUs)
        editEndInput = clipTimeInput(clip.range.endUs ?: clip.range.startUs)
        editStartDirty = false
        editEndDirty = false
        editRequestId = ""
        editSaving = false
        editSaveError = null
        editOriginalStartUs = clip.originalRange?.startUs ?: -1L
        editOriginalEndUs = clip.originalRange?.endUs ?: -1L
        editIsAi = clip.isAiHighlight
    }

    fun closeEdit() {
        editRequestId.takeIf { it.isNotBlank() }?.let { onEvent(EditorUiEvent.AckClipOperation(it)) }
        editOpen = false
        editSaving = false
        editRequestId = ""
        editSaveError = null
    }

    val activeEditResult = state.clipOperationResult?.takeIf {
        it.projectId == projectId && editRequestId.isNotBlank() && it.requestId == editRequestId
    }
    LaunchedEffect(activeEditResult) {
        val result = activeEditResult ?: return@LaunchedEffect
        onEvent(EditorUiEvent.AckClipOperation(result.requestId))
        editRequestId = ""
        editSaving = false
        if (result.success) {
            editOpen = false
            editSaveError = null
        } else {
            editSaveError = result.message ?: "保存片段失败，请重试"
        }
    }

    Column(Modifier.fillMaxWidth().testTag("clips-list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (clips.isEmpty()) stringResource(R.string.clips_title)
                else stringResource(R.string.clips_count, clips.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (clips.isNotEmpty()) {
                Text(
                    stringResource(R.string.clips_selected_count, clips.count { it.selected }),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (clips.isNotEmpty()) {
            val largeFont = LocalDensity.current.fontScale >= 1.5f
            val totalDuration: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    stringResource(R.string.clips_total_duration, clipTimeInput(contract.totalSelectedDurationUs)),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = modifier.testTag("clips-total-duration"),
                )
            }
            val selectAll: @Composable () -> Unit = {
                TextButton(
                    onClick = { onEvent(EditorUiEvent.SelectAllClips) },
                    enabled = clips.any { !it.selected },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("clips-select-all"),
                ) { Text(stringResource(R.string.clips_select_all)) }
            }
            val clearSelection: @Composable () -> Unit = {
                TextButton(
                    onClick = { onEvent(EditorUiEvent.ClearClipSelection) },
                    enabled = clips.any { it.selected },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("clips-clear-selection"),
                ) { Text(stringResource(R.string.clips_clear_selection)) }
            }
            // 大字体下总时长单独成行，避免等宽时间被按钮挤压后在数字中间换行。
            if (largeFont) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    totalDuration(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        selectAll()
                        clearSelection()
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    totalDuration(Modifier.weight(1f))
                    selectAll()
                    clearSelection()
                }
            }
            if (contract.invalidSelected.isNotEmpty()) {
                Text(
                    stringResource(R.string.clips_selected_invalid, contract.invalidSelected.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("clips-selected-invalid"),
                )
            }
        }
        OutlinedButton(
            onClick = { openNew() },
            enabled = canCreateClip,
            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch).testTag("clips-new"),
            shape = MaterialTheme.shapes.medium,
        ) { Text(stringResource(R.string.clips_new)) }
        if (!canCreateClip && state.ready) {
            Text(
                stringResource(R.string.clips_new_blocked),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("clips-new-blocked"),
            )
        }
        feedback?.error?.let { error ->
            FeedbackRow(
                text = error,
                tag = "clips-error",
                error = true,
                onDismiss = { onEvent(EditorUiEvent.ClearClipFeedback) },
            )
        }
        feedback?.notice?.let { notice ->
            FeedbackRow(
                text = notice,
                tag = "clips-notice",
                error = false,
                onDismiss = { onEvent(EditorUiEvent.ClearClipFeedback) },
            )
        }
        undo?.let { undoState ->
            Row(
                Modifier.fillMaxWidth().testTag("clips-undo-row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.clips_undo_deleted, undoState.clip.title),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { onEvent(EditorUiEvent.UndoRemoveClip) },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("clips-undo"),
                ) { Text(stringResource(R.string.clips_undo)) }
            }
        }
        if (clips.isEmpty()) {
            Surface(
                Modifier.fillMaxWidth().testTag("clips-empty"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.clips_empty_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.clips_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedButton(
                onClick = onViewAi,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.clips_view_ai)) }
        } else {
            clips.forEachIndexed { index, clip ->
                ClipRow(
                    clip = clip,
                    index = index,
                    lastIndex = clips.lastIndex,
                    issue = issueByClip[clip.id],
                    enabled = state.ready,
                    isPreviewing = previewingClipId == clip.id && playback.previewActive,
                    onToggleSelected = { selected ->
                        onEvent(EditorUiEvent.SetClipSelected(clip.id, selected))
                    },
                    onEdit = { openEdit(clip) },
                    onPreview = {
                        // 只有校验通过的片段才更新当前预览高亮；失效片段只报错，不覆盖已有有效预览。
                        val issue = issueByClip[clip.id]
                        if (issue != null) {
                            playback.reportLocateError(issue.message)
                        } else {
                            if (state.resolveClipLocate(clip) is LocateResolution.Valid) {
                                previewingClipId = clip.id
                                appliedPreviewClip = clip
                            }
                            onPreviewClip(clip)
                        }
                    },
                    onMoveUp = {
                        if (index > 0) {
                            onEvent(
                                EditorUiEvent.MoveClip(
                                    clipId = clip.id,
                                    anchorClipId = clips[index - 1].id,
                                    placeAfter = false,
                                ),
                            )
                        }
                    },
                    onMoveDown = {
                        if (index < clips.lastIndex) {
                            onEvent(
                                EditorUiEvent.MoveClip(
                                    clipId = clip.id,
                                    anchorClipId = clips[index + 1].id,
                                    placeAfter = true,
                                ),
                            )
                        }
                    },
                    onRestoreRecommendation = { onEvent(EditorUiEvent.RestoreRecommendation(clip.id)) },
                    onDelete = { onEvent(EditorUiEvent.RemoveClip(clip.id)) },
                )
            }
        }
    }

    if (editOpen) {
        ClipEditDialog(
            clipId = editClipId,
            title = editTitle,
            onTitleChange = {
                editTitle = it
                editSaveError = null
            },
            startInput = editStartInput,
            endInput = editEndInput,
            onStartInputChange = {
                editStartInput = it
                editStartDirty = true
                editSaveError = null
                parseExportTimeUs(it)?.let { parsed -> editStartUs = parsed }
            },
            onEndInputChange = {
                editEndInput = it
                editEndDirty = true
                editSaveError = null
                parseExportTimeUs(it)?.let { parsed -> editEndUs = parsed }
            },
            startUs = editStartUs,
            endUs = editEndUs,
            startDirty = editStartDirty,
            endDirty = editEndDirty,
            isAi = editIsAi,
            originalStartUs = editOriginalStartUs,
            originalEndUs = editOriginalEndUs,
            playbackPositionUs = playback.timeUs(),
            durationUs = clipLimitUs,
            frameRateFps = state.effectiveFrameRateFps,
            saving = editSaving,
            serverError = editSaveError,
            onUsePlayheadForStart = {
                val pos = playback.timeUs().coerceIn(0L, clipLimitUs.coerceAtLeast(0L))
                editStartUs = pos
                editStartInput = clipTimeInput(pos)
                editStartDirty = false
                editSaveError = null
            },
            onUsePlayheadForEnd = {
                val pos = playback.timeUs().coerceIn(0L, clipLimitUs.coerceAtLeast(0L))
                editEndUs = pos
                editEndInput = clipTimeInput(pos)
                editEndDirty = false
                editSaveError = null
            },
            onNudgeEdge = { edge, delta ->
                val check = ClipRangeCheck(editStartUs, editEndUs, valid = true)
                val next = ProjectClipRules.nudgeEdge(
                    current = check,
                    edge = edge,
                    deltaFrames = delta,
                    durationUs = clipLimitUs,
                    frameRateFps = state.effectiveFrameRateFps,
                )
                editStartUs = next.startUs
                editEndUs = next.endUs
                editStartInput = clipTimeInput(next.startUs)
                editEndInput = clipTimeInput(next.endUs)
                editStartDirty = false
                editEndDirty = false
                editSaveError = null
            },
            onSave = { startUs, endUs, titleValue ->
                if (!editSaving) {
                    val expectedId = editClipId
                    val existing = expectedId?.let { id -> clips.firstOrNull { it.id == id } }
                    if (expectedId != null && existing == null) {
                        editSaveError = "片段不存在，可能已被删除"
                    } else {
                        val range = ExportRange(
                            startUs = startUs,
                            endUs = endUs,
                            keepContext = existing?.range?.keepContext ?: true,
                        )
                        val clip = if (existing != null) {
                            ProjectClipRules.editedClip(existing, titleValue, range)
                        } else {
                            ProjectClipRules.manualClip(
                                id = "",
                                title = titleValue,
                                range = range,
                                assetId = null,
                                fingerprint = null,
                            )
                        }
                        val requestId = UUID.randomUUID().toString()
                        editRequestId = requestId
                        editSaving = true
                        editSaveError = null
                        onEvent(EditorUiEvent.SaveClip(clip, requestId))
                    }
                }
            },
            onCancel = { closeEdit() },
        )
    }
}

@Composable
private fun FeedbackRow(
    text: String,
    tag: String,
    error: Boolean,
    onDismiss: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().testTag(tag),
        shape = MaterialTheme.shapes.medium,
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("clips-feedback-dismiss"),
            ) { Text(stringResource(R.string.clips_dismiss)) }
        }
    }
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
    val selectDescription = stringResource(R.string.clips_select_desc, clip.title)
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
                Checkbox(
                    checked = clip.selected,
                    onCheckedChange = onToggleSelected,
                    enabled = enabled,
                    modifier = Modifier.testTag("clip.${clip.id}.select")
                        .semantics { contentDescription = selectDescription },
                )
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

@Composable
private fun ClipEditDialog(
    clipId: String?,
    title: String,
    onTitleChange: (String) -> Unit,
    startInput: String,
    endInput: String,
    onStartInputChange: (String) -> Unit,
    onEndInputChange: (String) -> Unit,
    startUs: Long,
    endUs: Long,
    startDirty: Boolean,
    endDirty: Boolean,
    isAi: Boolean,
    originalStartUs: Long,
    originalEndUs: Long,
    playbackPositionUs: Long,
    durationUs: Long,
    frameRateFps: Int,
    saving: Boolean,
    serverError: String?,
    onUsePlayheadForStart: () -> Unit,
    onUsePlayheadForEnd: () -> Unit,
    onNudgeEdge: (ClipEdge, Int) -> Unit,
    onSave: (Long, Long, String) -> Unit,
    onCancel: () -> Unit,
) {
    val parsedStart = parseExportTimeUs(startInput)
    val parsedEnd = parseExportTimeUs(endInput)
    val effectiveStart = if (startDirty) parsedStart else startUs
    val effectiveEnd = if (endDirty) parsedEnd else endUs
    val timeError = if (effectiveStart == null || effectiveEnd == null) {
        stringResource(R.string.clip_edit_error_time)
    } else null
    val rangeCheck = if (effectiveStart != null && effectiveEnd != null) {
        ProjectClipRules.validateRange(effectiveStart, effectiveEnd, durationUs, frameRateFps)
    } else null
    val localError = timeError ?: rangeCheck?.takeIf { !it.valid }?.error?.message
    val error = localError ?: serverError
    val canSave = !saving && rangeCheck?.valid == true && localError == null
    var titleFocused by remember { mutableStateOf(false) }
    var startFocused by remember { mutableStateOf(false) }
    var endFocused by remember { mutableStateOf(false) }
    val titleBringIntoView = rememberImeAwareBringIntoView(titleFocused)
    val startBringIntoView = rememberImeAwareBringIntoView(startFocused)
    val endBringIntoView = rememberImeAwareBringIntoView(endFocused)
    // 全屏 Dialog + safeDrawing inset：IME 弹出时按可用高度收缩，内容区滚动，操作按钮固定在键盘上方。
    Dialog(
        onDismissRequest = { if (!saving) onCancel() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .testTag("clip-edit-dialog"),
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(
                            if (clipId == null) R.string.clip_edit_title_new else R.string.clip_edit_title_edit,
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        color = AlertDialogDefaults.titleContentColor,
                    )
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = onTitleChange,
                            label = { Text(stringResource(R.string.clip_edit_title_label)) },
                            singleLine = true,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().testTag("clip-edit-title")
                                .bringIntoViewRequester(titleBringIntoView)
                                .onFocusChanged { titleFocused = it.isFocused },
                        )
                        OutlinedTextField(
                            value = startInput,
                            onValueChange = onStartInputChange,
                            label = { Text(stringResource(R.string.clip_edit_start_label)) },
                            singleLine = true,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().testTag("clip-edit-start")
                                .bringIntoViewRequester(startBringIntoView)
                                .onFocusChanged { startFocused = it.isFocused },
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            TextButton(
                                onClick = { onNudgeEdge(ClipEdge.Start, -1) },
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-start-prev"),
                            ) { Text(stringResource(R.string.clip_edit_prev_frame)) }
                            TextButton(
                                onClick = { onNudgeEdge(ClipEdge.Start, 1) },
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-start-next"),
                            ) { Text(stringResource(R.string.clip_edit_next_frame)) }
                            TextButton(
                                onClick = onUsePlayheadForStart,
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-start-playhead"),
                            ) { Text(stringResource(R.string.clip_edit_use_playhead)) }
                        }
                        OutlinedTextField(
                            value = endInput,
                            onValueChange = onEndInputChange,
                            label = { Text(stringResource(R.string.clip_edit_end_label)) },
                            singleLine = true,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().testTag("clip-edit-end")
                                .bringIntoViewRequester(endBringIntoView)
                                .onFocusChanged { endFocused = it.isFocused },
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            TextButton(
                                onClick = { onNudgeEdge(ClipEdge.End, -1) },
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-end-prev"),
                            ) { Text(stringResource(R.string.clip_edit_prev_frame)) }
                            TextButton(
                                onClick = { onNudgeEdge(ClipEdge.End, 1) },
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-end-next"),
                            ) { Text(stringResource(R.string.clip_edit_next_frame)) }
                            TextButton(
                                onClick = onUsePlayheadForEnd,
                                enabled = !saving,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("clip-edit-end-playhead"),
                            ) { Text(stringResource(R.string.clip_edit_use_playhead)) }
                        }
                        if (rangeCheck?.valid == true) {
                            Text(
                                stringResource(R.string.clip_edit_duration, clipTimeInput(rangeCheck.durationUs)),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("clip-edit-duration"),
                            )
                        }
                        if (isAi && originalStartUs >= 0L && originalEndUs > originalStartUs) {
                            Text(
                                stringResource(
                                    R.string.clip_edit_ai_original,
                                    "${clipTimeInput(originalStartUs)} – ${clipTimeInput(originalEndUs)}",
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        error?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("clip-edit-error"),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onCancel,
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                .testTag("clip-edit-cancel"),
                        ) { Text(stringResource(R.string.clip_edit_cancel)) }
                        Button(
                            onClick = {
                                val start = if (startDirty) parseExportTimeUs(startInput) else startUs
                                val end = if (endDirty) parseExportTimeUs(endInput) else endUs
                                if (start != null && end != null) onSave(start, end, title)
                            },
                            enabled = canSave,
                            modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                .testTag("clip-edit-save"),
                        ) {
                            Text(
                                stringResource(if (saving) R.string.clip_edit_saving else R.string.clip_edit_save),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 毫秒精度显示（存储仍为微秒）；仅当用户主动修改文本时才用输入值覆盖精确微秒。 */
private fun clipTimeInput(timeUs: Long): String = timestamp(timeUs.coerceAtLeast(0L) / 1_000L)

private fun clipPreviewMatches(playback: EditorPlayback, clip: ProjectClip): Boolean =
    playback.previewActive &&
        playback.clip?.startUs == clip.range.startUs &&
        playback.clip?.endUs == clip.range.endUs &&
        playback.previewLabel == clip.title
