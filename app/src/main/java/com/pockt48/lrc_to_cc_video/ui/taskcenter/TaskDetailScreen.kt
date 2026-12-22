package com.pockt48.lrc_to_cc_video.ui.taskcenter

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.data.task.TaskVideoAccess
import com.pockt48.lrc_to_cc_video.data.task.checkTaskVideo
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskChild
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.gallery.openVideo
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/**
 * D3-04 任务详情：只展示真实任务字段、结果引用与下一步说明。
 * 仅提供真实可用的“打开成片”与返回操作，不提供无实现的导出控制/重试按钮。
 */
@Composable
internal fun TaskDetailScreen(
    state: TaskCenterUiState,
    onBack: () -> Unit,
    onOpenResult: ((TaskRow, TaskResultRef, TaskChild?) -> Boolean)? = null,
    onAction: ((TaskActionRequest) -> Unit)? = null,
    actionError: String? = null,
) {
    val context = LocalContext.current
    val row = state.selectedTask
    val openFailedMessage = stringResource(R.string.d3_task_open_failed)
    var openError by remember(row?.key) { mutableStateOf<String?>(null) }
    val openResultAction: (TaskRow, TaskResultRef, TaskChild?) -> Unit = { current, ref, child ->
        openError = if (onOpenResult?.invoke(current, ref, child) == true) {
            null
        } else if (onOpenResult == null && openResult(context, ref, child?.title ?: current.title, child?.updatedAtMs ?: current.updatedAtMs)) {
            null
        } else {
            openFailedMessage
        }
    }
    WorkspaceScaffold(
        title = stringResource(R.string.d3_task_center_detail_title),
        onBack = onBack,
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("taskcenter.detail"),
                contentPadding = PaddingValues(horizontal = inset, vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                if (row == null) {
                    item(key = "invalid") {
                        Column(
                            Modifier.fillMaxWidth().testTag("taskcenter.detail.invalid"),
                            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                        ) {
                            Text(
                                stringResource(R.string.d3_task_invalid_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            WorkspaceMessage(stringResource(R.string.d3_task_invalid_message))
                            WorkspacePrimaryButton(
                                stringResource(R.string.d3_task_back_to_center),
                                onBack,
                                Modifier.fillMaxWidth().testTag("taskcenter.detail.back"),
                            )
                        }
                    }
                } else {
                    item(key = "header") { DetailHeader(row) }
                    item(key = "fields") { DetailFields(row) }
                    if (row.reason != null) {
                        item(key = "reason") { DetailReason(row) }
                    }
                    item(key = "next") { DetailNextStep(row) }
                    if (onAction != null) {
                        val actions = detailActions(row)
                        if (actions.isNotEmpty()) {
                            item(key = "actions") {
                                DetailActions(row = row, actions = actions, onAction = onAction)
                            }
                        }
                    }
                    actionError?.takeIf { it.isNotBlank() }?.let { message ->
                        item(key = "action-error") {
                            WorkspaceMessage(message, Modifier.testTag("taskcenter.action-error"), error = true)
                        }
                    }
                    row.target?.let { target ->
                        item(key = "result") {
                            DetailResult(
                                title = stringResource(R.string.d3_task_result_title),
                                target = target,
                                testTag = "taskcenter.result",
                                openLabel = if (target.kind == TaskResultKind.AiResult) {
                                    R.string.d3_task_action_open_ai_result
                                } else {
                                    R.string.d3_task_open_result
                                },
                                canOpen = target.kind == TaskResultKind.AiResult ||
                                    TaskAction.OpenResult in row.actions,
                                onOpen = { openResultAction(row, it, null) },
                            )
                        }
                    }
                    if (row.children.isNotEmpty()) {
                        item(key = "children-header") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    stringResource(R.string.d3_task_children_title, row.children.size),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                WorkspaceMessage(stringResource(R.string.d3_task_children_hint))
                            }
                        }
                        items(row.children, key = { it.itemId }) { child ->
                            ChildCard(
                                child = child,
                                onOpen = { ref -> openResultAction(row, ref, child) },
                                onAction = if (onAction != null) {
                                    { action ->
                                        onAction(
                                            TaskActionRequest(row.key, action, row.version, child.target, child.itemId),
                                        )
                                    }
                                } else null,
                            )
                        }
                    }
                    openError?.let { message ->
                        item(key = "open-error") {
                            WorkspaceMessage(message, Modifier.testTag("taskcenter.open-error"), error = true)
                        }
                    }
                    item(key = "back") {
                        WorkspacePrimaryButton(
                            stringResource(R.string.d3_task_back_to_center),
                            onBack,
                            Modifier.fillMaxWidth().testTag("taskcenter.detail.back"),
                        )
                    }
                }
            }
        }
    }
}

private fun detailActions(row: TaskRow): List<TaskDetailAction> {
    val order = listOf(
        TaskAction.VerifyRequest to TaskDetailAction.VerifyRequest,
        TaskAction.OpenResult to TaskDetailAction.OpenResult,
        TaskAction.OpenProject to TaskDetailAction.OpenProject,
        TaskAction.OpenSource to TaskDetailAction.OpenSource,
        TaskAction.Resume to TaskDetailAction.ResumeDownload,
        TaskAction.Recheck to TaskDetailAction.Recheck,
        TaskAction.Retry to TaskDetailAction.Retry,
    )
    return order.mapNotNull { (action, detail) ->
        if (action in row.actions) detail else null
    }
}

private fun detailActionLabel(row: TaskRow, action: TaskDetailAction): Int = when (action) {
    TaskDetailAction.VerifyRequest -> R.string.d3_task_action_verify
    TaskDetailAction.OpenResult -> R.string.d3_task_action_open_ai_result
    TaskDetailAction.OpenProject, TaskDetailAction.Retry, TaskDetailAction.Recheck ->
        R.string.d3_task_action_open_project
    TaskDetailAction.OpenSource, TaskDetailAction.ResumeDownload -> when (row.key.kind) {
        com.pockt48.lrc_to_cc_video.domain.task.TaskKind.ReplayDownload -> R.string.d3_task_action_replay_source
        com.pockt48.lrc_to_cc_video.domain.task.TaskKind.AiAudioUpload,
        com.pockt48.lrc_to_cc_video.domain.task.TaskKind.AiCloudAnalysis,
        com.pockt48.lrc_to_cc_video.domain.task.TaskKind.AiClipExport -> R.string.d3_task_action_ai_source
        else -> R.string.d3_task_action_open_source
    }
}

private fun childActionLabel(action: TaskDetailAction): Int = when (action) {
    TaskDetailAction.Recheck -> R.string.d3_task_action_recheck
    TaskDetailAction.Retry -> R.string.d3_task_action_retry
    else -> R.string.d3_task_action_open_source
}

@Composable
private fun DetailActions(
    row: TaskRow,
    actions: List<TaskDetailAction>,
    onAction: (TaskActionRequest) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().testTag("taskcenter.detail.actions"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (action in actions) {
            val enabled = when (action) {
                TaskDetailAction.OpenProject, TaskDetailAction.Retry, TaskDetailAction.Recheck ->
                    !row.projectId.isNullOrBlank()
                TaskDetailAction.OpenResult ->
                    TaskAction.OpenResult in row.actions && row.target?.kind == TaskResultKind.AiResult
                else -> true
            }
            TextButton(
                onClick = { onAction(TaskActionRequest(row.key, action, row.version, row.target)) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch)
                    .testTag("taskcenter.action.${action.name}"),
            ) { Text(stringResource(detailActionLabel(row, action))) }
        }
    }
}

@Composable
private fun DetailHeader(row: TaskRow) {
    val kindLabel = taskKindLabel(row.key.kind)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        WorkspaceGlyph(
                            taskKindGlyph(row.key.kind),
                            kindLabel,
                            Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        taskDisplayTitle(row, kindLabel),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        kindLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TaskStatusPill(TaskCenterRules.statusOf(row))
            }
        }
    }
}

@Composable
private fun DetailFields(row: TaskRow) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DetailField(R.string.d3_task_field_source, taskSourceLabel(row.key.kind.sourceId()))
        DetailField(R.string.d3_task_field_owner, taskOwnerLabel(row.key.owner))
        DetailField(R.string.d3_task_field_stage, taskStageLabel(row.stage))
        DetailField(R.string.d3_task_field_status, taskStatusLabel(row))
        taskProgressLabel(row.progress)?.let { DetailField(R.string.d3_task_field_progress, it) }
        row.updatedAtMs?.let { updatedAt ->
            DetailField(
                R.string.d3_task_field_updated,
                DateUtils.formatDateTime(
                    context,
                    updatedAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
                ),
            )
        }
        taskFreshnessLabel(row.freshness)?.let { freshness ->
            WorkspaceMessage(freshness, Modifier.testTag("taskcenter.detail.freshness"))
        }
    }
}

@Composable
private fun DetailField(label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
        Text(
            stringResource(label),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            Modifier.weight(1.4f),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun DetailReason(row: TaskRow) {
    val reason = row.reason ?: return
    val headline = taskReasonHeadline(row)
    val hint = when (reason.code) {
        "export_result_unknown" -> stringResource(R.string.d3_task_reason_unknown_export_hint)
        "create_outcome_unknown" -> stringResource(R.string.d3_task_reason_ai_submit_unknown_hint)
        "export_interrupted", "replay_interrupted", "upload_interrupted" ->
            stringResource(R.string.d3_task_reason_interrupted)
        "awaiting_cloud_snapshot" -> stringResource(R.string.d3_task_reason_awaiting_cloud)
        "result_sync_pending" -> stringResource(R.string.d3_task_reason_result_sync_pending)
        else -> null
    }
    Column(
        Modifier.fillMaxWidth().testTag("taskcenter.detail.reason"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.d3_task_failure_reason),
            style = MaterialTheme.typography.titleMedium,
        )
        headline?.let {
            WorkspaceMessage(it, Modifier.testTag("taskcenter.detail.reason.headline"), error = true)
        }
        reason.message?.takeIf { it.isNotBlank() && it != headline }?.let {
            WorkspaceMessage(it, Modifier.testTag("taskcenter.detail.reason.message"))
        }
        hint?.takeIf { it != headline && it != reason.message }?.let {
            WorkspaceMessage(it, Modifier.testTag("taskcenter.detail.reason.hint"))
        }
    }
}

@Composable
private fun DetailNextStep(row: TaskRow) {
    val status = TaskCenterRules.statusOf(row)
    val next = when {
        status == TaskCenterRowStatus.Verification || status == TaskCenterRowStatus.VerifyRequest ->
            stringResource(R.string.d3_task_next_verify)
        TaskAction.Retry in row.actions || row.reason?.retryable == true ->
            stringResource(R.string.d3_task_next_retry)
        row.bucket == TaskBucket.Finished -> stringResource(R.string.d3_task_next_finished)
        TaskAction.OpenSource in row.actions || TaskAction.OpenProject in row.actions ->
            stringResource(R.string.d3_task_next_source)
        else -> stringResource(R.string.d3_task_next_none)
    }
    Column(
        Modifier.fillMaxWidth().testTag("taskcenter.detail.next"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.d3_task_next_step_title),
            style = MaterialTheme.typography.titleMedium,
        )
        WorkspaceMessage(next)
    }
}

@Composable
private fun DetailResult(
    title: String,
    target: TaskResultRef,
    testTag: String,
    onOpen: (TaskResultRef) -> Unit,
    openLabel: Int = R.string.d3_task_open_result,
    canOpen: Boolean = true,
) {
    val video = target.kind == TaskResultKind.VideoFile || target.kind == TaskResultKind.ClipFile
    val uri = target.uri
    val resolver = LocalContext.current.contentResolver
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var access by remember(target) { mutableStateOf<TaskVideoAccess?>(null) }
    var opening by remember(target) { mutableStateOf(false) }
    if (video && !uri.isNullOrBlank() && target.available != false) {
        LaunchedEffect(target, lifecycle) {
            if (target.available == null) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    access = checkTaskVideo(resolver, uri)
                }
            }
        }
        LaunchedEffect(target, opening) {
            if (opening) {
                access = checkTaskVideo(resolver, uri)
                opening = false
                if (access == TaskVideoAccess.Readable && lifecycle.currentState == Lifecycle.State.RESUMED) {
                    onOpen(target)
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            taskResultKindLabel(target.kind),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            access == TaskVideoAccess.Denied -> WorkspaceMessage(
                stringResource(R.string.d3_video_denied), error = true,
            )
            access == TaskVideoAccess.Unknown -> WorkspaceMessage(
                stringResource(R.string.d3_video_unknown), error = true,
            )
            target.available == false || access == TaskVideoAccess.Missing -> WorkspaceMessage(
                stringResource(R.string.d3_task_result_missing_file),
                Modifier.testTag("$testTag.missing"),
                error = true,
            )
            video && target.uri.isNullOrBlank() -> WorkspaceMessage(
                stringResource(R.string.d3_task_result_no_uri),
                Modifier.testTag("$testTag.nouri"),
            )
            else -> {
                target.uri?.takeIf { it.isNotBlank() }?.let { ref ->
                    Text(
                        stringResource(R.string.d3_task_result_ref, ref),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (video) {
                    TextButton(
                        onClick = { opening = true },
                        enabled = canOpen && !opening && (target.available == true || access == TaskVideoAccess.Readable),
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                            .testTag("$testTag.open"),
                    ) { Text(stringResource(openLabel)) }
                } else if (canOpen) {
                    TextButton(
                        onClick = { onOpen(target) },
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                            .testTag("$testTag.open"),
                    ) { Text(stringResource(openLabel)) }
                }
            }
        }
    }
}

@Composable
private fun ChildCard(
    child: TaskChild,
    onOpen: (TaskResultRef) -> Unit,
    onAction: ((TaskDetailAction) -> Unit)? = null,
) {
    Surface(
        Modifier.fillMaxWidth().testTag("taskcenter.child.${child.itemId}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    child.title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TaskStatusPill(childStatus(child))
            }
            Text(
                taskStageLabel(child.stage),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            taskProgressLabel(child.progress)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
            }
            taskReasonText(child.reason?.code, child.reason?.message)?.let {
                WorkspaceMessage(it, error = child.reason?.code != "awaiting_cloud_snapshot")
            }
            child.target?.let { target ->
                DetailResult(
                    title = stringResource(R.string.d3_task_result_title),
                    target = target,
                    testTag = "taskcenter.child.${child.itemId}.result",
                    onOpen = onOpen,
                    canOpen = TaskAction.OpenResult in child.actions,
                    openLabel = if (target.kind == TaskResultKind.AiResult) {
                        R.string.d3_task_action_open_ai_result
                    } else {
                        R.string.d3_task_open_result
                    },
                )
            }
            if (onAction != null) {
                val actions = buildList {
                    if (TaskAction.Recheck in child.actions) add(TaskDetailAction.Recheck)
                    if (TaskAction.Retry in child.actions && child.reason?.code !in
                        setOf("export_result_unknown", "create_outcome_unknown")
                    ) add(TaskDetailAction.Retry)
                }
                if (actions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (action in actions) {
                            TextButton(
                                onClick = { onAction(action) },
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("taskcenter.child.${child.itemId}.action.${action.name}"),
                            ) { Text(stringResource(childActionLabel(action))) }
                        }
                    }
                }
            }
        }
    }
}

private fun childStatus(child: TaskChild): TaskCenterRowStatus = when {
    child.bucket == TaskBucket.Active -> TaskCenterRowStatus.Active
    child.bucket == TaskBucket.Finished -> TaskCenterRowStatus.Finished
    TaskAction.VerifyRequest in child.actions || child.reason?.code == "create_outcome_unknown" ->
        TaskCenterRowStatus.VerifyRequest
    TaskAction.Recheck in child.actions || child.reason?.code == "export_result_unknown" ||
        child.reason?.code?.contains("verif", ignoreCase = true) == true ->
        TaskCenterRowStatus.Verification
    else -> TaskCenterRowStatus.Pending
}

@Composable
private fun taskResultKindLabel(kind: TaskResultKind): String = stringResource(
    when (kind) {
        TaskResultKind.VideoFile -> R.string.d3_task_result_video
        TaskResultKind.ClipFile -> R.string.d3_task_result_clip
        TaskResultKind.ReplayAsset -> R.string.d3_task_result_replay
        TaskResultKind.AiResult -> R.string.d3_task_result_ai
    },
)

private fun openResult(
    context: Context,
    target: TaskResultRef,
    title: String?,
    updatedAtMs: Long?,
): Boolean {
    val uri = target.uri?.takeIf { it.isNotBlank() } ?: return false
    if (target.available == false) return false
    val fallback = title?.takeIf { it.isNotBlank() } ?: "video"
    val rawName = uri.substringAfterLast('/').substringBefore('?').ifBlank { fallback }
    val name = if (rawName.endsWith(".mp4", ignoreCase = true)) rawName else "$rawName.mp4"
    val video = GalleryVideo(
        uri = uri,
        name = name,
        durationMs = 0L,
        sizeBytes = 0L,
        width = 0,
        height = 0,
        folder = "",
        createdAtMs = updatedAtMs ?: 0L,
    )
    return openVideo(context, video, share = false)
}
