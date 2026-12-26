package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiFormat
import com.pockt48.lrc_to_cc_video.ui.ai.AiLabels
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceLoad
import com.pockt48.lrc_to_cc_video.ui.ai.AiVerifyOriginalDialog
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingDetail
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingProgress
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingTitle

private fun AiPanelCallbacks.emit(event: AiEvent) {
    onAiEvent?.invoke(event)
}

@Composable
internal fun AiPanelSourceLoadingContent(ai: AiWorkspaceUiState, callbacks: AiPanelCallbacks) {
    val source = ai.source
    val loading = source.loading
    Column(Modifier.testTag("ai-panel-source-loading"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaInfoRow {
            MediaLabel(loading?.let(::sourceLoadingTitle) ?: stringResource(R.string.ai_panel_need_replay_title), true)
        }
        if (loading != null) {
            MediaProgress(sourceLoadingProgress(loading))
            sourceLoadingDetail(loading)?.let { detail -> MediaInfoRow { MediaLabel(detail) } }
        }
        source.error?.let { message ->
            MediaInfoRow(Modifier.testTag("ai-panel-source-error")) { MediaLabel(message, error = true) }
        }
        MediaInfoRow {
            if (source.canRetryLink) {
                MediaAction(stringResource(R.string.ai_panel_source_retry), "ai-panel-source-retry", callbacks.onAiEvent != null) {
                    callbacks.emit(AiEvent.RetryLinkDownload)
                }
            }
            TaskDetails(callbacks)
            if (loading is AiSourceLoad.ResolvingLink || loading is AiSourceLoad.Downloading) {
                val cancelling = (loading as? AiSourceLoad.Downloading)?.cancelling == true
                MediaAction(
                    stringResource(if (cancelling) R.string.ai_panel_cancelling else R.string.ai_panel_cancel_download),
                    "ai-panel-source-cancel", !cancelling && callbacks.onAiEvent != null,
                ) { callbacks.emit(AiEvent.CancelSourceLoad) }
            }
        }
    }
}

@Composable
private fun TaskDetails(callbacks: AiPanelCallbacks) {
    MediaAction(
        stringResource(R.string.ai_panel_view_task), "ai-panel-view-task", primary = true,
        onClick = callbacks.onOpenWorkspace,
    )
}

@Composable
private fun SyncAction(callbacks: AiPanelCallbacks, now: Boolean = false) {
    MediaAction(
        stringResource(R.string.ai_panel_resync), if (now) "ai-panel-sync-now" else "ai-panel-sync-retry",
        callbacks.onAiEvent != null,
    ) { callbacks.emit(AiEvent.SyncJob) }
}

@Composable
internal fun AiPanelTaskContent(state: EditorUiState, ai: AiWorkspaceUiState, callbacks: AiPanelCallbacks) {
    val job = ai.job
    val working = job.uploadTask as? AiUploadTaskState.Working
    val status = job.status
    val cloud = job.jobId != null
    val progress = if (cloud) status?.progress?.coerceIn(0, 100)?.div(100f)
    else working?.totalBytes?.takeIf { it > 0 }?.let { (working.processedBytes.toFloat() / it).coerceIn(0f, 1f) }
    Column(Modifier.testTag("ai-panel-task"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaInfoRow {
            val title = when {
                status != null -> AiLabels.jobState(status.status)
                working != null -> AiLabels.uploadStage(working.stage)
                else -> stringResource(R.string.ai_panel_progress_waiting)
            }
            MediaLabel(title, true)
            MediaLabel(ai.source.asset?.metadata?.displayName ?: state.sourceName)
        }
        MediaProgress(progress)
        MediaInfoRow(Modifier.testTag("ai-panel-progress")) {
            MediaLabel(when {
                cloud && status?.progress != null -> stringResource(R.string.ai_panel_progress_percent, status.progress)
                progress != null -> stringResource(R.string.ai_panel_upload_progress, "${(progress * 100).toInt()}%")
                else -> stringResource(R.string.ai_panel_progress_waiting)
            })
        }
        val feedback = job.taskFeedback
        MediaInfoRow { MediaLabel(feedback ?: stringResource(R.string.media_task_hint)) }
        MediaInfoRow {
            TaskDetails(callbacks)
            if (working != null || cloud && status?.status?.isTerminal != true) {
                val cancelling = job.cancelling || working?.cancelling == true
                MediaAction(
                    stringResource(when {
                        cancelling -> R.string.ai_panel_cancelling
                        cloud -> R.string.ai_panel_cancel_analysis
                        else -> R.string.ai_panel_cancel_upload
                    }),
                    if (cloud) "ai-panel-cancel-analysis" else "ai-panel-cancel-upload",
                    !cancelling && callbacks.onAiEvent != null,
                ) { callbacks.emit(if (cloud) AiEvent.RequestCancelJob else AiEvent.CancelLocalUpload) }
            }
            if (feedback != null) SyncAction(callbacks)
        }
    }
    if (job.showCancelDialog) {
        AlertDialog(
            onDismissRequest = { callbacks.emit(AiEvent.DismissCancelDialog) },
            title = { Text(stringResource(R.string.ai_panel_cancel_dialog_title)) },
            text = { Text(stringResource(R.string.ai_panel_cancel_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.ConfirmCancelJob) },
                    modifier = Modifier.testTag("ai-panel-confirm-cancel"),
                ) { Text(stringResource(R.string.ai_panel_cancel_dialog_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.DismissCancelDialog) },
                    modifier = Modifier.testTag("ai-panel-dismiss-cancel"),
                ) { Text(stringResource(R.string.ai_panel_cancel_dialog_keep)) }
            },
        )
    }
}

@Composable
internal fun AiPanelUploadRecoveryContent(
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    val task = job.uploadTask
    val decision = com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryRules.classify(
        task,
        job.request != null,
    )
    val createUnknown = decision.kind == com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryKind.CreateOutcomeUnknown
    val pendingCreate = decision.kind == com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryKind.PendingCreate
    val title = when (task) {
        is AiUploadTaskState.Failed -> stringResource(
            when {
                createUnknown -> R.string.d3_ai_verify_title
                pendingCreate -> R.string.d3_ai_pending_create_title
                else -> R.string.ai_panel_upload_failed_title
            },
        )
        is AiUploadTaskState.Interrupted -> stringResource(
            when {
                createUnknown -> R.string.d3_ai_verify_title
                pendingCreate -> R.string.d3_ai_pending_create_title
                else -> R.string.ai_panel_upload_interrupted_title
            },
        )
        is AiUploadTaskState.Cancelled -> stringResource(R.string.ai_panel_upload_cancelled_title)
        else -> stringResource(R.string.ai_panel_upload_failed_title)
    }
    val message = when {
        createUnknown -> stringResource(R.string.d3_ai_verify_unknown_body)
        pendingCreate -> stringResource(R.string.d3_ai_pending_create_body)
        task is AiUploadTaskState.Failed -> task.error.message
        task is AiUploadTaskState.Interrupted ->
            if (task.recoverable) stringResource(R.string.ai_panel_upload_interrupted_body)
            else stringResource(R.string.media_recovery_unavailable)
        task is AiUploadTaskState.Cancelled -> if (job.request != null) {
            stringResource(R.string.media_upload_cancelled)
        } else stringResource(R.string.media_recovery_unavailable)
        else -> null
    }
    val retryLabel = when {
        createUnknown -> if (job.verifyingOriginal) {
            stringResource(R.string.d3_ai_verify_in_progress)
        } else {
            stringResource(R.string.d3_ai_verify_action)
        }
        pendingCreate -> if (job.verifyingOriginal) {
            stringResource(R.string.d3_ai_pending_create_progress)
        } else {
            stringResource(R.string.d3_ai_pending_create_action)
        }
        task is AiUploadTaskState.Cancelled -> stringResource(R.string.ai_panel_resubmit)
        task is AiUploadTaskState.Interrupted -> stringResource(R.string.ai_panel_resume_upload)
        else -> stringResource(R.string.ai_panel_retry_upload)
    }
    val retryable = decision.hasRecoveryAction
    val eventEnabled = callbacks.onAiEvent != null && !job.verifyingOriginal
    Column(Modifier.testTag("ai-panel-upload-recovery"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaInfoRow { MediaLabel(title, true) }
        MediaInfoRow(Modifier.testTag("ai-panel-upload-error")) {
            MediaLabel(job.actionMessage ?: message ?: stringResource(R.string.ai_panel_error_body), error = true)
        }
        MediaInfoRow {
            if (retryable) {
                MediaAction(
                    retryLabel,
                    when {
                        createUnknown -> "ai-panel-verify-original"
                        pendingCreate -> "ai-panel-pending-create"
                        else -> "ai-panel-retry-upload"
                    },
                    eventEnabled,
                ) { callbacks.emit(AiEvent.RetryLocalUpload) }
            }
            TaskDetails(callbacks)
        }
    }
    AiVerifyOriginalDialog(
        visible = job.showVerifyOriginalDialog,
        verifying = job.verifyingOriginal,
        title = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_title else R.string.d3_ai_verify_title,
        ),
        message = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_message else R.string.d3_ai_verify_message,
        ),
        confirmLabel = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_confirm else R.string.d3_ai_verify_confirm,
        ),
        cancelLabel = stringResource(R.string.d3_ai_verify_cancel),
        onConfirm = { callbacks.emit(AiEvent.ConfirmVerifyOriginalRequest) },
        onDismiss = { callbacks.emit(AiEvent.DismissVerifyOriginalDialog) },
    )
}

@Composable
private fun RetryFailedModules(ai: AiWorkspaceUiState, callbacks: AiPanelCallbacks) {
    if (ai.job.status?.error?.retryable == true && ai.gate.canAnalyze) {
        MediaAction(
            stringResource(if (ai.job.retrying) R.string.ai_panel_retrying else R.string.ai_panel_retry_failed_modules),
            "ai-panel-retry-highlights", !ai.job.retrying && callbacks.onAiEvent != null,
        ) { callbacks.emit(AiEvent.RetryHighlights) }
    }
}

@Composable
internal fun AiPanelRecoveryContent(
    stage: AiPanelStage,
    ai: AiWorkspaceUiState,
    errorMessage: String?,
    callbacks: AiPanelCallbacks,
) {
    val (tag, title) = when (stage) {
        AiPanelStage.Cancelled -> "ai-panel-cancelled" to R.string.ai_panel_cancelled_title
        AiPanelStage.SyncPending -> "ai-panel-sync-pending" to R.string.ai_panel_sync_pending_title
        else -> "ai-panel-error" to R.string.ai_panel_failed_title
    }
    Column(Modifier.testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaInfoRow { MediaLabel(stringResource(title), true) }
        val message = ai.job.actionMessage ?: errorMessage
        if (message != null) {
            MediaInfoRow(Modifier.testTag("ai-panel-error-message")) { MediaLabel(message, error = true) }
        }
        MediaInfoRow {
            if (stage == AiPanelStage.Failed) RetryFailedModules(ai, callbacks)
            if (stage == AiPanelStage.SyncPending || ai.job.syncError != null || ai.job.actionMessage != null) {
                SyncAction(callbacks, now = stage == AiPanelStage.SyncPending)
            }
            TaskDetails(callbacks)
        }
    }
}

@Composable
internal fun AiPanelResultContent(
    state: EditorUiState,
    tab: AiResultTab,
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val identity = ai.resultIdentity() ?: return
    val result = ai.job.result ?: return
    val stage = resolveAiPanelStage(state, ai)
    val count = readableHighlightCount(ai)
    val (tag, label) = when (stage) {
        AiPanelStage.Offline -> "ai-panel-offline" to R.string.ai_panel_status_offline
        AiPanelStage.Partial -> "ai-panel-partial" to R.string.ai_panel_status_partial
        AiPanelStage.FailedResult -> "ai-panel-failed-result" to R.string.ai_panel_failed_title
        else -> "ai-panel-completed" to R.string.ai_panel_status_completed
    }
    val original = state.video
    val previewAllowed = original?.available == true && ai.source.asset?.available == true &&
        (result.sourceFingerprint.isBlank() || original.fingerprint == result.sourceFingerprint)
    fun open(tab: AiResultTab) {
        callbacks.emit(AiEvent.OpenProjectResult(identity, tab, previewAllowed))
        callbacks.onOpenWorkspace()
    }
    Column(Modifier.testTag("ai-panel-result"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaInfoRow(Modifier.testTag("ai-panel-result-status")) {
            Text(stringResource(label), Modifier.testTag(tag), style = MaterialTheme.typography.titleSmall)
            val problem = ai.job.actionMessage ?: ai.job.syncError ?: ai.job.status?.error?.message
            MediaLabel(problem ?: stringResource(R.string.ai_panel_result_source_line, AiFormat.time(result.durationMs), identity.version))
        }
        val binding = state.captionBinding(ai)
        if (binding != null && callbacks.onCaptions != null) {
            val captions = state.captions?.takeIf { it.binding == binding }
            val active = captions?.track != null
            MediaInfoRow(Modifier.testTag("ai-panel-captions")) {
                val labelId = when {
                    captions?.loading == true -> R.string.caption_loading
                    active -> R.string.caption_disable
                    captions?.failed == true -> R.string.caption_retry
                    else -> R.string.caption_enable
                }
                MediaAction(
                    stringResource(labelId), "ai-panel-toggle-captions",
                    enabled = captions?.loading != true && !state.exportInProgress,
                ) { callbacks.onCaptions(if (active) null else binding) }
                MediaLabel(stringResource(if (captions?.failed == true) R.string.caption_error else R.string.caption_scope))
            }
        }
        if (tab == AiResultTab.Summary) {
            ResultPreview("ai-panel-result-overview") {
                val summary = result.summary
                Text(
                    summary.overview.ifBlank { summary.chapters.firstOrNull()?.title ?: stringResource(R.string.media_empty_summary) },
                    style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                MediaInfoRow {
                    MediaAction(stringResource(R.string.media_view_summary), "ai-panel-open-summary", primary = true) {
                        open(AiResultTab.Summary)
                    }
                    if (summary.chapters.isNotEmpty()) {
                        MediaLabel(stringResource(R.string.media_summary_count, summary.chapters.size))
                    }
                }
            }
        } else if (ai.review.loading) {
            MediaInfoRow(Modifier.testTag("ai-panel-review-loading")) {
                MediaLabel(stringResource(R.string.media_review_progress))
            }
        } else {
            ResultPreview("ai-panel-highlight-preview") {
                val first = resolveAiPanelHighlightCandidates(state, ai).firstOrNull()
                if (count == 0) {
                    Text(stringResource(R.string.ai_panel_no_recommendation_title),
                        Modifier.testTag("ai-panel-no-recommendation"), style = MaterialTheme.typography.bodySmall)
                } else if (first != null) {
                    Text("${AiFormat.time(first.startMs)}  ·  ${first.title}",
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                MediaInfoRow {
                    MediaAction(stringResource(R.string.media_view_highlights), "ai-panel-open-highlights", primary = true) {
                        open(AiResultTab.Highlights)
                    }
                    MediaLabel(stringResource(R.string.media_highlight_count, count))
                }
            }
        }
        MediaInfoRow {
            if (stage == AiPanelStage.Partial || stage == AiPanelStage.FailedResult) RetryFailedModules(ai, callbacks)
            if (ai.job.offline || ai.job.syncError != null) SyncAction(callbacks)
            if (!previewAllowed) {
                MediaAction(stringResource(R.string.ai_panel_result_preview_relink), "ai-panel-result-relink",
                    onClick = callbacks.onOpenVideoPanel)
            }
        }
    }
}

@Composable
private fun ResultPreview(tag: String, content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().testTag(tag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
