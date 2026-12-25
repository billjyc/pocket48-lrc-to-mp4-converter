package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ClipEdge
import com.pockt48.lrc_to_cc_video.domain.model.ClipIssue
import com.pockt48.lrc_to_cc_video.domain.model.ClipRangeCheck
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.parseExportTimeUs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceTabBody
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
    onExportRequest: ((ProjectExportChoice) -> Unit)? = null,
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

    val previewingClipId = playback.previewingClipId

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
    // 只恢复请求标识。配置重建后等待同一请求，进程重启后没有在途请求，允许重试。
    var editRequestId by rememberSaveable(projectId) { mutableStateOf("") }
    var editSaving by remember(projectId) {
        mutableStateOf(editRequestId.isNotBlank() && state.pendingClipSaveRequestId == editRequestId)
    }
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

    var managing by rememberSaveable(projectId) { mutableStateOf(false) }
    fun preview(clip: ProjectClip) {
        val issue = issueByClip[clip.id]
        if (issue != null) {
            playback.reportLocateError(issue.message)
            return
        }
        onPreviewClip(clip)
    }
    if (managing) {
        ClipManagerScreen(
            state, onEvent, onBack = { managing = false },
            onEdit = ::openEdit,
            onPreview = { managing = false; preview(it) },
            previewingClipId = previewingClipId,
            onExportRequest = onExportRequest?.let { export ->
                { choice -> managing = false; export(choice) }
            },
        )
    } else {
        val editActions: @Composable () -> Unit = {
            MediaAction(
                stringResource(if (clips.isEmpty()) R.string.clips_new else R.string.media_new),
                "clips-new", canCreateClip, primary = clips.isEmpty(), onClick = ::openNew,
            )
            if (clips.isEmpty()) {
                MediaAction(stringResource(R.string.clips_view_ai), "clips-ai", onClick = onViewAi)
            } else {
                MediaAction(stringResource(R.string.media_manage), "clips-manage") { managing = true }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("clips-list")) {
            // 列表会自动滚到活跃片段。导出入口始终留在列表外，窄窗下给它独占一行。
            val pinEditActions = clips.isNotEmpty() && onExportRequest != null &&
                maxWidth >= 288.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column {
                if (clips.isNotEmpty() && onExportRequest != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (pinEditActions) editActions()
                        SelectedClipsExportButton(state, contract, onExportRequest, Modifier.weight(1f))
                    }
                }
                WorkspaceTabBody {
                    MediaInfoRow {
                        if (!pinEditActions) editActions()
                        if (undo != null) {
                            Row(Modifier.testTag("clips-undo-row")) {
                                MediaAction(stringResource(R.string.clips_undo), "clips-undo", primary = true) {
                                    onEvent(EditorUiEvent.UndoRemoveClip)
                                }
                            }
                        }
                        if (clips.isNotEmpty()) {
                            if (onExportRequest == null) {
                                MediaLabel(stringResource(R.string.clips_selected_count, contract.selectedCount))
                            }
                            Text(
                                stringResource(R.string.clips_total_duration, clipTimeInput(contract.totalSelectedDurationUs)),
                                Modifier.testTag("clips-total-duration"), style = MaterialTheme.typography.labelMedium,
                            )
                            if (contract.hasInvalidSelected) {
                                Text(
                                    stringResource(R.string.clips_selected_invalid, contract.invalidSelected.size),
                                    Modifier.testTag("clips-selected-invalid"), color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (!canCreateClip && state.ready) {
                            Text(stringResource(R.string.clips_new_blocked), Modifier.testTag("clips-new-blocked"))
                        }
                    }
                    if (clips.isEmpty()) {
                        ClipControlGroup(Modifier.testTag("clips-empty")) {
                            MediaLabel(stringResource(R.string.clips_empty_title), title = true)
                            MediaLabel(stringResource(R.string.clips_empty_hint))
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().testTag("clips-strip"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            clips.forEach { clip ->
                                key(clip.id) {
                                    val reveal = remember { BringIntoViewRequester() }
                                    LaunchedEffect(state.activeClipId) {
                                        if (state.activeClipId == clip.id) reveal.bringIntoView()
                                    }
                                    val active = previewingClipId == clip.id && playback.previewActive
                                    ClipCard(
                                        clip, issueByClip[clip.id], active, state.ready,
                                        onSeek = {
                                            val issue = issueByClip[clip.id]
                                            if (issue != null) playback.reportLocateError(issue.message)
                                            else {
                                                playback.seek(clip.range.startUs)
                                                playback.revealAt(clip.range.startUs)
                                            }
                                        },
                                        onToggleSelected = { onEvent(EditorUiEvent.SetClipSelected(clip.id, it)) },
                                        onPreview = { preview(clip) },
                                        onEdit = { openEdit(clip) },
                                        onDelete = { onEvent(EditorUiEvent.RemoveClip(clip.id)) },
                                        onRestore = { onEvent(EditorUiEvent.RestoreRecommendation(clip.id)) },
                                        modifier = Modifier.bringIntoViewRequester(reveal),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(feedback) {
            val message = feedback?.error ?: feedback?.notice ?: return@LaunchedEffect
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            onEvent(EditorUiEvent.ClearClipFeedback)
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
private fun ClipCard(
    clip: ProjectClip,
    issue: ClipIssue?,
    active: Boolean,
    enabled: Boolean,
    onSeek: () -> Unit,
    onToggleSelected: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tag = "clip.${clip.id}"
    Surface(
        modifier.fillMaxWidth().testTag("$tag.row"),
        shape = MaterialTheme.shapes.medium,
        color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ClipSelectionCheckbox(clip, enabled, onToggleSelected)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(if (clip.isAiHighlight) R.string.clips_source_ai else R.string.clips_source_manual),
                            Modifier.testTag("$tag.source"), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(clip.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (issue != null) {
                        Text(stringResource(R.string.clips_invalid_badge, issue.message),
                            Modifier.testTag("$tag.invalid"), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall)
                    } else {
                        BasicText(
                            text = clipTimeInput(clip.range.startUs) + " – " + clipTimeInput(clip.range.endUs ?: 0L),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
            MediaInfoRow {
                MediaAction(stringResource(R.string.media_locate), "$tag.seek", enabled, onClick = onSeek)
                MediaAction(stringResource(R.string.media_preview), "$tag.locate", enabled, primary = true, onClick = onPreview)
                MediaAction(
                    stringResource(R.string.media_edit), "$tag.edit", enabled,
                    description = stringResource(R.string.clips_edit_desc, clip.title), onClick = onEdit,
                )
                MediaAction(
                    stringResource(R.string.clips_action_delete), "$tag.delete", enabled,
                    description = stringResource(R.string.clips_delete_desc, clip.title), onClick = onDelete,
                )
                if (clip.isAiHighlight && clip.originalRange?.let {
                        it.startUs != clip.range.startUs || it.endUs != clip.range.endUs
                    } == true
                ) {
                    MediaAction(stringResource(R.string.clips_action_restore_ai), "$tag.restore", enabled, onClick = onRestore)
                }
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
