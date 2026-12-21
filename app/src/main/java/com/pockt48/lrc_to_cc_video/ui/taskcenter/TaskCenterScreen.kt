package com.pockt48.lrc_to_cc_video.ui.taskcenter

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal fun TaskKey.stableId(): String = "${owner}:${kind.name}:$sourceId"

@Composable
internal fun TaskCenterScreen(
    state: TaskCenterUiState,
    onEvent: (TaskCenterUiEvent) -> Unit,
    onBack: () -> Unit,
    onOpenTask: (TaskKey) -> Unit,
    navigation: @Composable () -> Unit = {},
) {
    WorkspaceScaffold(
        title = stringResource(R.string.d3_task_center_title),
        onBack = onBack,
        bottomBar = navigation,
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("taskcenter.list"),
                contentPadding = PaddingValues(horizontal = inset, vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                item(key = "scope-note") {
                    Text(
                        stringResource(R.string.d3_task_center_scope_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item(key = "filters") {
                    Choices(
                        R.string.d3_task_filter_label,
                        TaskCenterFilter.entries,
                        state.filter,
                        { taskFilterLabel(it) },
                        showLabel = false,
                    ) { onEvent(TaskCenterUiEvent.SelectFilter(it)) }
                }
                if (state.showInitialLoading) {
                    item(key = "loading") {
                        Column(
                            Modifier.fillMaxWidth().testTag("taskcenter.loading"),
                            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                        ) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            WorkspaceMessage(stringResource(R.string.d3_task_loading))
                        }
                    }
                }
                if (state.offline) {
                    item(key = "offline") {
                        WorkspaceMessage(
                            stringResource(R.string.d3_task_offline_notice),
                            Modifier.testTag("taskcenter.offline"),
                        )
                    }
                }
                when (state.account) {
                    TaskCenterAccountUi.Expired -> item(key = "account-expired") {
                        WorkspaceMessage(
                            stringResource(R.string.d3_task_account_expired),
                            Modifier.testTag("taskcenter.account.expired"),
                        )
                    }
                    TaskCenterAccountUi.LoggedOut -> item(key = "account-logged-out") {
                        WorkspaceMessage(
                            stringResource(R.string.d3_task_account_logged_out),
                            Modifier.testTag("taskcenter.account.loggedout"),
                        )
                    }
                    else -> Unit
                }
                if (state.sourceErrors.isNotEmpty()) {
                    item(key = "source-errors") {
                        Column(
                            Modifier.fillMaxWidth().testTag("taskcenter.source-errors"),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (state.allRows.isNotEmpty()) {
                                WorkspaceMessage(
                                    stringResource(R.string.d3_task_partial_corrupt),
                                    Modifier.testTag("taskcenter.partial"),
                                    error = true,
                                )
                            }
                            state.sourceErrors.forEach { failure ->
                                WorkspaceMessage(
                                    taskSourceFailureText(failure),
                                    Modifier.testTag("taskcenter.source-error.${failure.source.name}"),
                                    error = true,
                                )
                            }
                        }
                    }
                }
                if (state.showEmpty) {
                    item(key = "empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(top = WorkspaceSpacing.large)
                                .testTag("taskcenter.empty"),
                            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                stringResource(R.string.d3_task_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            WorkspaceMessage(stringResource(R.string.d3_task_empty_hint))
                        }
                    }
                } else if (state.showFilterEmpty) {
                    item(key = "filter-empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(top = WorkspaceSpacing.large)
                                .testTag("taskcenter.filter-empty"),
                            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                stringResource(R.string.d3_task_filter_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            WorkspaceMessage(stringResource(R.string.d3_task_filter_empty_hint))
                            TextButton(
                                onClick = {
                                    onEvent(TaskCenterUiEvent.SelectFilter(TaskCenterFilter.All))
                                },
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("taskcenter.view-all"),
                            ) { Text(stringResource(R.string.d3_task_view_all)) }
                        }
                    }
                }
                if (!state.showInitialLoading) {
                    items(state.rows, key = { it.key.stableId() }) { row ->
                        TaskCenterRow(row = row, onOpen = { onOpenTask(row.key) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskCenterRow(row: TaskRow, onOpen: () -> Unit) {
    val context = LocalContext.current
    val kindLabel = taskKindLabel(row.key.kind)
    val status = TaskCenterRules.statusOf(row)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = WorkspaceSpacing.touch)
            .testTag("taskcenter.row.${row.key.kind.name}.${row.key.sourceId}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    WorkspaceGlyph(
                        taskKindGlyph(row.key.kind),
                        kindLabel,
                        Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        taskDisplayTitle(row, kindLabel),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TaskStatusPill(status)
                }
                Text(
                    "$kindLabel · ${taskStageLabel(row.stage)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                taskProgressLabel(row.progress)?.let { progress ->
                    Text(
                        progress,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                taskReasonSummary(row)?.let { reason ->
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                taskFreshnessLabel(row.freshness)?.let { freshness ->
                    Text(
                        freshness,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                row.updatedAtMs?.let { updatedAt ->
                    Text(
                        stringResource(
                            R.string.d3_task_updated_at,
                            DateUtils.formatDateTime(
                                context,
                                updatedAt,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
                            ),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TaskStatusPill(status: TaskCenterRowStatus, modifier: Modifier = Modifier) {
    val (container, content) = when (status) {
        TaskCenterRowStatus.Verification,
        TaskCenterRowStatus.VerifyRequest ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        TaskCenterRowStatus.Active ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        TaskCenterRowStatus.Pending ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        TaskCenterRowStatus.Finished ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = container) {
        Text(
            text = when (status) {
                TaskCenterRowStatus.Verification -> stringResource(R.string.d3_task_status_verification)
                TaskCenterRowStatus.VerifyRequest -> stringResource(R.string.d3_task_status_verify_request)
                TaskCenterRowStatus.Active -> stringResource(R.string.d3_task_status_active)
                TaskCenterRowStatus.Pending -> stringResource(R.string.d3_task_status_pending)
                TaskCenterRowStatus.Finished -> stringResource(R.string.d3_task_status_finished)
            },
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            color = content,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun taskFilterLabel(filter: TaskCenterFilter): String = stringResource(
    when (filter) {
        TaskCenterFilter.All -> R.string.d3_task_filter_all
        TaskCenterFilter.Active -> R.string.d3_task_filter_active
        TaskCenterFilter.Pending -> R.string.d3_task_filter_pending
        TaskCenterFilter.Finished -> R.string.d3_task_filter_finished
    },
)

@Composable
internal fun taskKindLabel(kind: TaskKind): String = stringResource(
    when (kind) {
        TaskKind.ReplayDownload -> R.string.d3_task_kind_replay_download
        TaskKind.SingleExport -> R.string.d3_task_kind_single_export
        TaskKind.ProjectBatchExport -> R.string.d3_task_kind_project_batch
        TaskKind.AiAudioUpload -> R.string.d3_task_kind_ai_upload
        TaskKind.AiCloudAnalysis -> R.string.d3_task_kind_ai_cloud
        TaskKind.AiClipExport -> R.string.d3_task_kind_ai_clip
    },
)

internal fun taskKindGlyph(kind: TaskKind): Glyph = when (kind) {
    TaskKind.ReplayDownload -> Glyph.Download
    TaskKind.SingleExport -> Glyph.Export
    TaskKind.ProjectBatchExport -> Glyph.Video
    TaskKind.AiAudioUpload -> Glyph.Sound
    TaskKind.AiCloudAnalysis -> Glyph.Ai
    TaskKind.AiClipExport -> Glyph.Clip
}

@Composable
internal fun taskDisplayTitle(row: TaskRow, kindLabel: String = taskKindLabel(row.key.kind)): String =
    row.title?.takeIf { it.isNotBlank() } ?: kindLabel

@Composable
internal fun taskStageLabel(stage: TaskStage): String {
    val code = stage.code
    return when {
        code.startsWith("replay.") -> stringResource(
            when (code) {
                "replay.preparing" -> R.string.d3_task_stage_replay_preparing
                "replay.downloading" -> R.string.d3_task_stage_replay_downloading
                "replay.assembling" -> R.string.d3_task_stage_replay_assembling
                "replay.remuxing" -> R.string.d3_task_stage_replay_remuxing
                "replay.verifying" -> R.string.d3_task_stage_replay_verifying
                "replay.publishing" -> R.string.d3_task_stage_replay_publishing
                "replay.saved" -> R.string.d3_task_stage_replay_saved
                "replay.failed" -> R.string.d3_task_stage_replay_failed
                "replay.cancelled" -> R.string.d3_task_stage_replay_cancelled
                "replay.interrupted" -> R.string.d3_task_stage_replay_interrupted
                else -> R.string.d3_task_kind_replay_download
            },
        )
        code.startsWith("project.batch.") -> {
            val suffix = code.removePrefix("project.batch.")
            val res = when (suffix) {
                "concatenate" -> R.string.d3_task_stage_batch_concatenate
                "separate" -> R.string.d3_task_stage_batch_separate
                "pending" -> R.string.d3_task_stage_batch_pending
                "running" -> R.string.d3_task_stage_batch_running
                "succeeded" -> R.string.d3_task_stage_batch_succeeded
                "failed" -> R.string.d3_task_stage_batch_failed
                "cancelled" -> R.string.d3_task_stage_batch_cancelled
                "unknown" -> R.string.d3_task_stage_batch_unknown
                else -> R.string.d3_task_stage_batch_separate
            }
            stringResource(res)
        }
        code.startsWith("ai.upload.") -> stringResource(
            when (code) {
                "ai.upload.failed" -> R.string.d3_task_stage_ai_upload_failed
                "ai.upload.cancelled" -> R.string.d3_task_stage_ai_upload_cancelled
                "ai.upload.interrupted" -> R.string.d3_task_stage_ai_upload_interrupted
                "ai.upload.needs_verification" -> R.string.d3_task_stage_ai_upload_needs_verification
                else -> R.string.d3_task_stage_ai_upload_progress
            },
        )
        code == "ai.await_cloud_snapshot" -> stringResource(R.string.d3_task_stage_ai_await_cloud)
        code.startsWith("ai.cloud.") -> stringResource(
            when {
                code.endsWith("completed") -> R.string.d3_task_stage_ai_cloud_completed
                code.endsWith("failed") || code.endsWith("partial_failed") ->
                    R.string.d3_task_stage_ai_cloud_failed
                code.endsWith("cancelled") -> R.string.d3_task_stage_ai_cloud_cancelled
                else -> R.string.d3_task_stage_ai_cloud_active
            },
        )
        code.startsWith("ai.clips.") -> stringResource(
            if (code.endsWith("attention")) R.string.d3_task_stage_ai_clips_attention
            else R.string.d3_task_stage_ai_clips_stopped,
        )
        code.startsWith("ai.clip.") -> {
            val rest = code.removePrefix("ai.clip.")
            val status = rest.substringBefore('.')
            val stageName = rest.substringAfter('.', missingDelimiterValue = "")
            val base = stringResource(
                when (status) {
                    "pending" -> R.string.d3_task_stage_batch_pending
                    "running" -> R.string.d3_task_stage_batch_running
                    "succeeded" -> R.string.d3_task_stage_batch_succeeded
                    "failed" -> R.string.d3_task_stage_batch_failed
                    "cancelled" -> R.string.d3_task_stage_batch_cancelled
                    else -> R.string.d3_task_stage_ai_clips_stopped
                },
            )
            val stageDetail = exportStageName(stageName)
            if (stageDetail != null) "$base · $stageDetail" else base
        }
        code.startsWith("export.") -> stringResource(
            when (code) {
                "export.waiting" -> R.string.d3_task_stage_export_waiting
                "export.preparing" -> R.string.d3_task_stage_export_preparing
                "export.initializing" -> R.string.d3_task_stage_export_initializing
                "export.encoding" -> R.string.d3_task_stage_export_encoding
                "export.finalizing" -> R.string.d3_task_stage_export_finalizing
                "export.saving" -> R.string.d3_task_stage_export_saving
                "export.failed" -> R.string.d3_task_stage_export_failed
                "export.cancelled" -> R.string.d3_task_stage_export_cancelled
                "export.interrupted" -> R.string.d3_task_stage_export_interrupted
                "export.reconciling" -> R.string.d3_task_stage_export_reconciling
                else -> R.string.d3_task_stage_export_saved
            },
        )
        else -> code
    }
}

@Composable
private fun exportStageName(name: String): String? = when (name) {
    "Waiting" -> stringResource(R.string.d3_task_stage_export_waiting)
    "Preparing" -> stringResource(R.string.d3_task_stage_export_preparing)
    "Initializing" -> stringResource(R.string.d3_task_stage_export_initializing)
    "Encoding" -> stringResource(R.string.d3_task_stage_export_encoding)
    "Finalizing" -> stringResource(R.string.d3_task_stage_export_finalizing)
    "Saving" -> stringResource(R.string.d3_task_stage_export_saving)
    else -> null
}

@Composable
internal fun taskStatusLabel(row: TaskRow): String = stringResource(
    when (TaskCenterRules.statusOf(row)) {
        TaskCenterRowStatus.Verification -> R.string.d3_task_status_verification
        TaskCenterRowStatus.VerifyRequest -> R.string.d3_task_status_verify_request
        TaskCenterRowStatus.Active -> R.string.d3_task_status_active
        TaskCenterRowStatus.Pending -> R.string.d3_task_status_pending
        TaskCenterRowStatus.Finished -> R.string.d3_task_status_finished
    },
)

@Composable
internal fun taskProgressLabel(progress: TaskProgress?): String? = when (progress) {
    null -> null
    is TaskProgress.Determinate -> if (progress.estimated) {
        stringResource(R.string.d3_task_progress_estimated, progress.percent)
    } else {
        stringResource(R.string.d3_task_progress_percent, progress.percent)
    }
    is TaskProgress.Count -> stringResource(R.string.d3_task_progress_count, progress.current, progress.total)
    TaskProgress.Unknown -> stringResource(R.string.d3_task_progress_unknown)
}

@Composable
internal fun taskFreshnessLabel(freshness: TaskFreshness): String? = when (freshness) {
    TaskFreshness.Stale -> stringResource(R.string.d3_task_freshness_stale)
    TaskFreshness.Offline -> stringResource(R.string.d3_task_freshness_offline)
    TaskFreshness.Live, TaskFreshness.Cached -> null
}

@Composable
internal fun taskReasonHeadline(row: TaskRow): String? = taskReasonText(row.reason?.code, row.reason?.message)

@Composable
internal fun taskReasonText(code: String?, message: String?): String? {
    val headline = when (code) {
        "export_result_unknown" -> stringResource(R.string.d3_task_reason_unknown_export)
        "create_outcome_unknown" -> stringResource(R.string.d3_task_reason_ai_submit_unknown)
        "awaiting_cloud_snapshot" -> stringResource(R.string.d3_task_reason_awaiting_cloud)
        "export_interrupted", "replay_interrupted", "upload_interrupted" ->
            stringResource(R.string.d3_task_reason_interrupted)
        "result_sync_pending" -> stringResource(R.string.d3_task_reason_result_sync_pending)
        "batch_partial_failure" -> stringResource(R.string.d3_task_reason_batch_partial)
        "clip_export_partial" -> stringResource(R.string.d3_task_reason_clips_partial)
        else -> null
    }
    return headline ?: message?.takeIf { it.isNotBlank() }
}

@Composable
private fun taskReasonSummary(row: TaskRow): String? {
    val reason = row.reason ?: return null
    return taskReasonText(reason.code, reason.message) ?: stringResource(R.string.d3_task_reason_generic)
}

@Composable
internal fun taskSourceLabel(source: TaskSourceId): String = stringResource(
    when (source) {
        TaskSourceId.ReplayDownloads -> R.string.d3_task_source_replay_downloads
        TaskSourceId.SingleExport -> R.string.d3_task_source_single_export
        TaskSourceId.ProjectBatches -> R.string.d3_task_source_project_batches
        TaskSourceId.AiTasks -> R.string.d3_task_source_ai_tasks
        TaskSourceId.AiClipExports -> R.string.d3_task_source_ai_clip_exports
    },
)

internal fun TaskKind.sourceId(): TaskSourceId = when (this) {
    TaskKind.ReplayDownload -> TaskSourceId.ReplayDownloads
    TaskKind.SingleExport -> TaskSourceId.SingleExport
    TaskKind.ProjectBatchExport -> TaskSourceId.ProjectBatches
    TaskKind.AiAudioUpload, TaskKind.AiCloudAnalysis -> TaskSourceId.AiTasks
    TaskKind.AiClipExport -> TaskSourceId.AiClipExports
}

@Composable
internal fun taskOwnerLabel(owner: TaskOwner): String = when (owner) {
    TaskOwner.Device -> stringResource(R.string.d3_task_owner_device)
    is TaskOwner.Ai -> stringResource(R.string.d3_task_owner_ai, owner.scope.account)
}

@Composable
private fun taskSourceFailureText(failure: TaskSourceFailure): String {
    val source = taskSourceLabel(failure.source)
    val detail = failure.message?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.d3_task_source_unavailable)
    return stringResource(R.string.d3_task_source_failed, source, detail)
}
