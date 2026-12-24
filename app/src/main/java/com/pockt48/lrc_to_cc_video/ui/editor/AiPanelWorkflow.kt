package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.ui.ai.AiCard
import com.pockt48.lrc_to_cc_video.ui.ai.AiCheckboxRow
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiFailureText
import com.pockt48.lrc_to_cc_video.ui.ai.AiFakeBadge
import com.pockt48.lrc_to_cc_video.ui.ai.AiFormat
import com.pockt48.lrc_to_cc_video.ui.ai.AiNotice
import com.pockt48.lrc_to_cc_video.ui.ai.AiNoticeTone
import com.pockt48.lrc_to_cc_video.ui.ai.AiPill
import com.pockt48.lrc_to_cc_video.ui.ai.AiPrimaryButton
import com.pockt48.lrc_to_cc_video.ui.ai.AiSecondaryButton
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceLoad
import com.pockt48.lrc_to_cc_video.ui.ai.AiStepList
import com.pockt48.lrc_to_cc_video.ui.ai.AiStepProgressBar
import com.pockt48.lrc_to_cc_video.ui.ai.AiSteps
import com.pockt48.lrc_to_cc_video.ui.ai.AiVerifyOriginalDialog
import com.pockt48.lrc_to_cc_video.ui.ai.AiWarningText
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.canUploadDanmakuOnConsent
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingDetail
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingProgress
import com.pockt48.lrc_to_cc_video.ui.ai.sourceLoadingTitle
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.util.Locale

private fun AiPanelCallbacks.emit(event: AiEvent) {
    onAiEvent?.invoke(event)
}

@Composable
internal fun AiPanelSourceLoadingContent(
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val source = ai.source
    val loading = source.loading
    val canCancel = loading is AiSourceLoad.ResolvingLink || loading is AiSourceLoad.Downloading
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-source-loading"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = loading?.let(::sourceLoadingTitle) ?: stringResource(R.string.ai_panel_need_replay_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        if (loading != null) {
            AiCard {
                val detail = sourceLoadingDetail(loading)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val progress = sourceLoadingProgress(loading)
                if (progress == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                } else {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
        source.error?.let { message ->
            AiNotice(
                text = message,
                tone = AiNoticeTone.Error,
                modifier = Modifier.testTag("ai-panel-source-error"),
            ) {
                if (source.canRetryLink) {
                    TextButton(
                        onClick = { callbacks.emit(AiEvent.RetryLinkDownload) },
                        enabled = callbacks.onAiEvent != null,
                        modifier = Modifier.testTag("ai-panel-source-retry"),
                    ) { Text(stringResource(R.string.ai_panel_source_retry)) }
                }
            }
        }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        if (canCancel) {
            val cancelling = (loading as? AiSourceLoad.Downloading)?.cancelling == true
            AiSecondaryButton(
                label = if (cancelling) stringResource(R.string.ai_panel_cancelling)
                else stringResource(R.string.ai_panel_cancel_download),
                onClick = { callbacks.emit(AiEvent.CancelSourceLoad) },
                modifier = Modifier.fillMaxWidth().testTag("ai-panel-source-cancel"),
                enabled = !cancelling && callbacks.onAiEvent != null,
            )
        }
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.ai_panel_source_loading_background),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AiPanelSourceConfirmContent(
    state: EditorUiState,
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val source = ai.source
    val asset = source.asset
    val ready = source.readyForConsent
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-source-confirm"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ai_panel_source_confirm_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        AiCard {
            Text(asset?.metadata?.displayName ?: state.sourceName, style = MaterialTheme.typography.titleMedium)
            asset?.metadata?.let { metadata ->
                Text(
                    "${AiFormat.time(metadata.durationUs / 1_000)} · ${metadata.displayWidth}×${metadata.displayHeight}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_source_confirm_primary),
            onClick = { callbacks.emit(AiEvent.SourceConfirmed) },
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-source-confirm-next"),
            enabled = ready && callbacks.onAiEvent != null,
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.ai_panel_source_confirm_body),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AiPanelConsentContent(
    state: EditorUiState,
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val consent = ai.consent
    val asset = ai.source.asset
    val durationMs = asset?.metadata?.durationUs?.div(1_000) ?: 0L
    val danmakuEnabled = canUploadDanmakuOnConsent(ai)
    val eventEnabled = callbacks.onAiEvent != null && !consent.submitting
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-consent"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ai_panel_consent_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        AiCard {
            Text(
                asset?.metadata?.displayName ?: state.sourceName,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(
                    R.string.ai_panel_consent_audio_time,
                    AiFormat.time(durationMs),
                    AiFormat.time(durationMs),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.ai_panel_consent_audio_size), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(R.string.ai_panel_consent_audio_size_pending),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        AiCard {
            Text(stringResource(R.string.ai_panel_consent_scope_title), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ai_panel_consent_audio_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.ai_panel_consent_audio_body),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AiCheckboxRow(
                checked = consent.uploadDanmaku && danmakuEnabled,
                onCheckedChange = { callbacks.emit(AiEvent.ToggleDanmakuUpload) },
                title = stringResource(R.string.ai_panel_consent_danmaku_title),
                subtitle = when {
                    danmakuEnabled && ai.fakeMode ->
                        stringResource(R.string.ai_panel_consent_danmaku_fake, ai.danmakuSnapshot?.label.orEmpty())
                    danmakuEnabled -> stringResource(R.string.ai_panel_consent_danmaku_optional)
                    ai.danmakuSnapshot == null || ai.danmakuSnapshot.danmaku.items.isEmpty() ->
                        stringResource(R.string.ai_panel_consent_danmaku_none)
                    !ai.gate.canSubmitInlineDanmaku ->
                        stringResource(R.string.ai_panel_consent_danmaku_unsupported)
                    else -> stringResource(R.string.ai_panel_consent_danmaku_empty)
                },
                enabled = danmakuEnabled && eventEnabled,
                testTag = "ai-consent-danmaku",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.ai_panel_consent_video_kept_title),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(R.string.ai_panel_consent_video_kept_body),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        AiNotice(
            title = stringResource(R.string.ai_panel_consent_fee_title),
            text = stringResource(R.string.ai_panel_consent_fee_body),
            tone = AiNoticeTone.Warning,
            modifier = Modifier.testTag("ai-panel-consent-fee"),
        )
        AiCard {
            AiCheckboxRow(
                checked = consent.agreed,
                onCheckedChange = { callbacks.emit(AiEvent.ToggleAgreement) },
                title = stringResource(R.string.ai_panel_consent_agree_title),
                subtitle = stringResource(R.string.ai_panel_consent_agree_body),
                enabled = eventEnabled,
                testTag = "ai-consent-agree",
            )
        }
        consent.error?.let { AiNotice(it, tone = AiNoticeTone.Error) }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_consent_primary),
            onClick = { callbacks.emit(AiEvent.ConfirmAnalysis) },
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-confirm-analysis"),
            enabled = consent.agreed && !consent.submitting && ai.gate.canAnalyze && callbacks.onAiEvent != null,
            loading = consent.submitting,
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
            enabled = !consent.submitting,
        )
        Text(
            stringResource(R.string.ai_panel_task_body),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (consent.showNewAnalysisDialog) {
        AlertDialog(
            onDismissRequest = { callbacks.emit(AiEvent.DismissNewAnalysisDialog) },
            title = { Text(stringResource(R.string.ai_panel_new_analysis_title)) },
            text = { Text(stringResource(R.string.ai_panel_new_analysis_body)) },
            confirmButton = {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.ConfirmNewAnalysis) },
                    modifier = Modifier.testTag("ai-panel-new-analysis-confirm"),
                ) { Text(stringResource(R.string.ai_panel_new_analysis_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.ReuseExistingAnalysis) },
                    modifier = Modifier.testTag("ai-panel-new-analysis-reuse"),
                ) { Text(stringResource(R.string.ai_panel_new_analysis_reuse)) }
            },
        )
    }
}

@Composable
internal fun AiPanelTaskContent(
    state: EditorUiState,
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    val upload = job.uploadTask
    val working = upload as? AiUploadTaskState.Working
    val simulation = job.fakeSimulation
    val status = job.status
    val statusState = status?.status
    val isCloudTask = job.jobId != null
    val steps = when {
        simulation != null -> AiSteps.fakeCloud(simulation)
        isCloudTask && status != null -> AiSteps.job(status)
        else -> AiSteps.upload(upload)
    }
    val uploadProgress = working?.let { current ->
        if (current.stage == com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading) {
            current.totalBytes?.takeIf { it > 0 }?.let { (current.processedBytes.toFloat() / it).coerceIn(0f, 1f) }
        } else null
    }
    val sourceName = ai.source.asset?.metadata?.displayName
        ?: state.video?.metadata?.displayName
        ?: state.sourceName.ifBlank { "直播回放" }
    val durationMs = job.result?.durationMs
        ?: ai.source.asset?.metadata?.durationUs?.div(1_000)
        ?: state.video?.metadata?.durationUs?.div(1_000)
        ?: 0L
    val title = when {
        simulation != null || job.jobId != null -> when (statusState) {
            AiJobState.Queued -> "任务排队中"
            AiJobState.Transcribing, AiJobState.Normalizing -> "正在识别语音"
            AiJobState.Summarizing -> "正在生成直播总结"
            AiJobState.Cancelling -> "正在取消分析"
            null -> if (job.jobId != null) "等待服务端进度" else stringResource(R.string.ai_panel_running_title)
            else -> stringResource(R.string.ai_panel_running_title)
        }
        else -> when (upload) {
            is AiUploadTaskState.Completed -> stringResource(R.string.ai_panel_requesting_job)
            else -> stringResource(R.string.ai_panel_uploading_title)
        }
    }
    val canCancelUpload = upload is AiUploadTaskState.Working
    val canCancelCloud = isCloudTask && statusState?.isTerminal != true
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-task"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        Text(
            text = "$sourceName · ${AiFormat.time(durationMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 保持主操作在首屏可达；步骤与进度在下方滚动查看。
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        if (canCancelUpload || canCancelCloud) {
            val cancelling = when {
                upload is AiUploadTaskState.Working -> upload.cancelling
                job.cancelling -> true
                else -> false
            }
            AiSecondaryButton(
                label = when {
                    cancelling -> stringResource(R.string.ai_panel_cancelling)
                    canCancelUpload -> stringResource(R.string.ai_panel_cancel_upload)
                    else -> stringResource(R.string.ai_panel_cancel_analysis)
                },
                onClick = {
                    if (canCancelUpload) callbacks.emit(AiEvent.CancelLocalUpload)
                    else callbacks.emit(AiEvent.RequestCancelJob)
                },
                modifier = Modifier.fillMaxWidth().testTag(
                    if (canCancelUpload) "ai-panel-cancel-upload" else "ai-panel-cancel-analysis",
                ),
                enabled = !cancelling && callbacks.onAiEvent != null,
            )
        }
        AiCard(Modifier.testTag("ai-panel-progress")) {
            AiStepList(steps)
            if (isCloudTask) {
                val percent = status?.progress
                AiStepProgressBar(
                    progress = percent?.let { (it.coerceIn(0, 100) / 100f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text(
                    if (percent != null) stringResource(R.string.ai_panel_progress_percent, percent)
                    else stringResource(R.string.ai_panel_progress_waiting),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (working?.stage == com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading) {
                AiStepProgressBar(uploadProgress, Modifier.fillMaxWidth().padding(top = 8.dp))
                uploadProgress?.let { progress ->
                    Text(
                        stringResource(
                            R.string.ai_panel_upload_progress,
                            String.format(Locale.US, "%.0f%%", progress * 100),
                        ),
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        simulation?.let {
            AiNotice(
                title = "Fake 模拟阶段",
                text = "当前阶段由本地模拟推进，不代表真实服务端状态；完成后读取离线样例结果。",
                tone = AiNoticeTone.Warning,
            ) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.FakeFinishPartial) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-fake-finish"),
                ) { Text("模拟服务端返回部分失败") }
            }
        }
        job.actionMessage?.let { message ->
            AiNotice(message, tone = AiNoticeTone.Error) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        if (job.syncError != null && job.actionMessage == null) {
            AiNotice(job.syncError, tone = AiNoticeTone.Error) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        Text(
            stringResource(R.string.ai_panel_task_background),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        if (ai.fakeMode) {
            AiNotice("当前为 Fake 分析任务，界面状态由本地模拟与离线样例驱动，不调用真实云端模型。")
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
    val needsConfirmation = decision.requiresExplicitConfirmation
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
            else "任务已中断且当前素材不可用，请返回重新选择素材发起分析。"
        task is AiUploadTaskState.Cancelled -> if (job.request != null) {
            "源视频没有被修改。可重新提交本次分析，或返回创作页。"
        } else "原任务已取消且参数未恢复，请返回重新选择素材发起分析。"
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
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-upload-recovery"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (ai.fakeMode) AiFakeBadge()
        }
        AiNotice(
            title = title,
            text = message ?: stringResource(R.string.ai_panel_error_body),
            tone = if (task is AiUploadTaskState.Cancelled) AiNoticeTone.Warning else AiNoticeTone.Error,
            modifier = Modifier.testTag("ai-panel-upload-error"),
        )
        if (task is AiUploadTaskState.Failed && !needsConfirmation) {
            Text(
                stringResource(
                    if (task.retryable) R.string.ai_panel_upload_failed_retryable
                    else R.string.ai_panel_upload_failed_terminal,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (retryable) {
            AiPrimaryButton(
                label = retryLabel,
                onClick = { callbacks.emit(AiEvent.RetryLocalUpload) },
                modifier = Modifier.fillMaxWidth().testTag(
                    when {
                        createUnknown -> "ai-panel-verify-original"
                        pendingCreate -> "ai-panel-pending-create"
                        else -> "ai-panel-retry-upload"
                    },
                ),
                enabled = eventEnabled,
                loading = needsConfirmation && job.verifyingOriginal,
            )
        }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        job.actionMessage?.let { AiNotice(it, tone = AiNoticeTone.Error) }
        AiCard { AiStepList(AiSteps.upload(task)) }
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
internal fun AiPanelFailedContent(
    ai: AiWorkspaceUiState,
    errorMessage: String?,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    val status = job.status
    val serverRetryable = status?.error?.retryable == true
    val canRetry = serverRetryable && ai.gate.canAnalyze
    val completedSummary = status?.modules?.summary == AiModuleState.Completed
    val isPartial = status?.status == AiJobState.PartialFailed
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-error"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (isPartial) R.string.ai_panel_partial_title else R.string.ai_panel_failed_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        Text(
            text = if (isPartial) {
                AiFailureText.partialNotice(errorMessage, completedSummary, serverRetryable)
            } else {
                errorMessage ?: stringResource(R.string.ai_panel_error_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("ai-panel-error-message"),
        )
        if (canRetry) {
            AiPrimaryButton(
                label = if (job.retrying) stringResource(R.string.ai_panel_retrying)
                else stringResource(R.string.ai_panel_retry_failed_modules),
                onClick = { callbacks.emit(AiEvent.RetryHighlights) },
                modifier = Modifier.fillMaxWidth().testTag("ai-panel-retry-highlights"),
                enabled = !job.retrying && callbacks.onAiEvent != null,
                loading = job.retrying,
            )
        }
        if (job.syncError != null || job.actionMessage != null) {
            AiNotice(
                text = job.actionMessage ?: job.syncError.orEmpty(),
                tone = AiNoticeTone.Error,
            ) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        status?.let { AiCard { AiStepList(AiSteps.job(it)) } }
    }
}

@Composable
internal fun AiPanelCancelledContent(
    ai: AiWorkspaceUiState,
    errorMessage: String?,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-cancelled"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ai_panel_cancelled_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        AiNotice(
            text = errorMessage ?: stringResource(R.string.ai_panel_cancelled_body),
            tone = AiNoticeTone.Warning,
        )
        if (job.syncError != null || job.actionMessage != null) {
            AiNotice(job.actionMessage ?: job.syncError.orEmpty(), tone = AiNoticeTone.Error) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun AiPanelSyncPendingContent(
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    val eventEnabled = callbacks.onAiEvent != null
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-sync-pending"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ai_panel_sync_pending_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ai.fakeMode) AiFakeBadge()
        }
        if (job.syncError != null || job.actionMessage != null) {
            AiNotice(
                text = job.actionMessage ?: job.syncError.orEmpty(),
                tone = AiNoticeTone.Error,
            ) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = eventEnabled,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        Text(
            stringResource(R.string.ai_panel_sync_pending_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_resync),
            onClick = { callbacks.emit(AiEvent.SyncJob) },
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-sync-now"),
            enabled = eventEnabled,
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_view_task),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-view-task"),
        )
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun AiPanelResultContent(
    state: EditorUiState,
    ai: AiWorkspaceUiState,
    callbacks: AiPanelCallbacks,
) {
    val job = ai.job
    val result = job.result ?: return
    val status = job.status
    val sourceAvailable = state.video?.available == true
    val durationMs = result.durationMs
    val playableHighlights = result.highlights.filter { AiHighlightRules.isPlayable(it, durationMs) }
    val failed = status?.status == AiJobState.Failed
    val partial = !failed && (
        status?.status == AiJobState.PartialFailed ||
            result.modules.highlights == AiModuleState.Failed
        )
    val serverRetryable = status?.error?.retryable == true
    val errorMessage = status?.error?.message?.takeIf { it.isNotBlank() }
    val eventEnabled = callbacks.onAiEvent != null
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-result"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ai_panel_result_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(
                        R.string.ai_panel_result_source_line,
                        AiFormat.time(durationMs),
                        job.resultVersion,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val (label, tone) = when {
                job.offline -> stringResource(R.string.ai_panel_status_offline) to AiNoticeTone.Warning
                failed -> stringResource(R.string.ai_panel_failed_title) to AiNoticeTone.Error
                partial -> stringResource(R.string.ai_panel_status_partial) to AiNoticeTone.Warning
                else -> stringResource(R.string.ai_panel_status_completed) to AiNoticeTone.Accent
            }
            AiPill(label, Modifier.testTag("ai-panel-result-status"), tone)
        }
        if (job.offline) {
            AiNotice(
                title = stringResource(R.string.ai_panel_offline_title),
                text = job.syncError ?: stringResource(R.string.ai_panel_offline_body),
                tone = AiNoticeTone.Warning,
                modifier = Modifier.testTag("ai-panel-offline"),
            ) {
                TextButton(
                    onClick = {
                        if (ai.fakeMode) callbacks.emit(AiEvent.ToggleSimulatedOffline)
                        else callbacks.emit(AiEvent.SyncJob)
                    },
                    enabled = eventEnabled,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) {
                    Text(
                        stringResource(
                            if (ai.fakeMode) R.string.ai_panel_restore_online else R.string.ai_panel_resync,
                        ),
                    )
                }
            }
        } else if (job.syncError != null) {
            AiNotice(job.syncError, tone = AiNoticeTone.Error) {
                TextButton(
                    onClick = { callbacks.emit(AiEvent.SyncJob) },
                    enabled = eventEnabled,
                    modifier = Modifier.testTag("ai-panel-sync-retry"),
                ) { Text(stringResource(R.string.ai_panel_resync)) }
            }
        }
        job.actionMessage?.let { AiNotice(it, tone = AiNoticeTone.Error) }
        if (ai.review.loading) {
            AiNotice(
                "正在加载云端审核状态…",
                modifier = Modifier.testTag("ai-panel-review-loading"),
            )
        }
        // 保持结果主操作在首屏可达；概览与定位区在下方滚动查看。
        AiPrimaryButton(
            label = stringResource(R.string.ai_panel_view_result),
            onClick = callbacks.onOpenWorkspace,
            modifier = Modifier.fillMaxWidth().testTag("ai-panel-open-result"),
        )
        if (failed) {
            AiNotice(
                title = stringResource(R.string.ai_panel_failed_title),
                text = errorMessage ?: stringResource(R.string.ai_panel_failed_with_result_body),
                tone = AiNoticeTone.Error,
                modifier = Modifier.testTag("ai-panel-failed-result"),
            ) {
                if (serverRetryable && ai.gate.canAnalyze) {
                    TextButton(
                        onClick = { callbacks.emit(AiEvent.RetryHighlights) },
                        enabled = !job.retrying && eventEnabled,
                        modifier = Modifier.testTag("ai-panel-retry-highlights"),
                    ) {
                        Text(
                            if (job.retrying) stringResource(R.string.ai_panel_retrying)
                            else stringResource(R.string.ai_panel_retry_failed_modules),
                        )
                    }
                }
            }
        } else if (partial) {
            val completedSummary = status?.modules?.summary == AiModuleState.Completed ||
                result.modules.summary == AiModuleState.Completed
            AiNotice(
                title = stringResource(
                    if (result.modules.highlights == AiModuleState.Failed) R.string.ai_panel_highlights_failed_title
                    else R.string.ai_panel_partial_title,
                ),
                text = if (result.modules.highlights == AiModuleState.Failed) {
                    AiFailureText.highlightsUnavailable(serverRetryable, errorMessage)
                } else {
                    AiFailureText.partialNotice(errorMessage, completedSummary, serverRetryable)
                },
                tone = AiNoticeTone.Warning,
                modifier = Modifier.testTag("ai-panel-partial"),
            ) {
                if (serverRetryable && ai.gate.canAnalyze) {
                    TextButton(
                        onClick = { callbacks.emit(AiEvent.RetryHighlights) },
                        enabled = !job.retrying && eventEnabled,
                        modifier = Modifier.testTag("ai-panel-retry-highlights"),
                    ) {
                        Text(
                            if (job.retrying) stringResource(R.string.ai_panel_retrying)
                            else stringResource(R.string.ai_panel_retry_failed_modules),
                        )
                    }
                }
            }
        } else if (playableHighlights.isEmpty()) {
            val reason = when {
                "no_semantic_events" in result.warnings ->
                    stringResource(R.string.ai_panel_no_recommendation_reason_events)
                "below_threshold" in result.warnings ->
                    stringResource(R.string.ai_panel_no_recommendation_reason_threshold)
                "review_budget_too_small" in result.warnings ->
                    stringResource(R.string.ai_panel_no_recommendation_reason_budget)
                result.modules.highlights != AiModuleState.Completed ->
                    stringResource(R.string.ai_panel_no_recommendation_reason_highlights_failed)
                else -> stringResource(R.string.ai_panel_no_recommendation_body)
            }
            AiNotice(
                title = stringResource(R.string.ai_panel_no_recommendation_title),
                text = reason,
                tone = AiNoticeTone.Warning,
                modifier = Modifier.testTag("ai-panel-no-recommendation"),
            )
        }
        AiSecondaryButton(
            label = stringResource(R.string.ai_panel_back_to_editor),
            onClick = callbacks.onContinueEditing,
            modifier = Modifier.fillMaxWidth(),
        )
        if (AiWarningText.summary(result.warnings) != null) {
            AiNotice("服务提示：${AiWarningText.summary(result.warnings)}")
        }
        result.summary.overview.takeIf { it.isNotBlank() }?.let { overview ->
            AiCard(Modifier.testTag("ai-panel-result-overview")) {
                Text(stringResource(R.string.ai_panel_result_overview), style = MaterialTheme.typography.titleMedium)
                Text(overview, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!ai.review.loading && (
                callbacks.onLocateHighlight != null || callbacks.onLocateChapter != null ||
                    callbacks.onAddHighlight != null
                )
        ) {
            AiPanelLocateSection(
                result = result,
                sourceAvailable = sourceAvailable,
                callbacks = callbacks,
                reviews = ai.review.reviews,
            )
        }
        if (!sourceAvailable) {
            AiSecondaryButton(
                label = stringResource(R.string.ai_panel_result_preview_relink),
                onClick = callbacks.onOpenVideoPanel,
                modifier = Modifier.fillMaxWidth().testTag("ai-panel-result-relink"),
            )
        }
        if (ai.fakeMode) {
            AiNotice("当前为 Fake 离线样例：结果来自离线样例，不代表真实直播分析。")
        }
    }
}
