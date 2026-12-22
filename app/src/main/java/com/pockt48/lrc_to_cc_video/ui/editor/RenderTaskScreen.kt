package com.pockt48.lrc_to_cc_video.ui.editor

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.delay

@Composable
internal fun RenderTaskScreen(
    state: EditorUiState,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onRetry: () -> Unit,
    onCancel: (String) -> Unit,
) {
    val task = state.export
    val working = task as? ExportState.Working
    val running = working != null || state.submitting || state.awaitingPermission
    KeepScreenOn(running)
    val taskKey = working?.id ?: "preparing"
    var confirmCancel by rememberSaveable(taskKey) { mutableStateOf(false) }
    var cancelRequested by rememberSaveable(taskKey) { mutableStateOf(false) }
    LaunchedEffect(task) {
        if (task !is ExportState.Working) cancelRequested = false
    }
    val retryable = (task as? ExportState.Failed)?.kind?.retryable ?: true
    val stopping = task is ExportState.Working && (task.cancelling || cancelRequested)
    // D3-03：导出运行中拦截系统返回，转为取消确认；准备阶段同样禁止离开。
    BackHandler(enabled = running) {
        if (task is ExportState.Working && !stopping) confirmCancel = true
    }
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_render_title),
        onBack = {
            if (running) {
                if (task is ExportState.Working && !stopping) confirmCancel = true
            } else {
                onBack()
            }
        },
        bottomBar = {
            WorkspaceFooter {
                when {
                    task is ExportState.Working -> OutlinedButton(
                        enabled = !stopping && !confirmCancel,
                        onClick = { confirmCancel = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action)
                            .testTag("export.cancel"),
                    ) {
                        Text(
                            stringResource(
                                if (stopping) R.string.d3_export_cancelling
                                else R.string.d3_export_cancel_action,
                            ),
                            color = if (stopping) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error,
                        )
                    }
                    state.canExport && retryable -> WorkspacePrimaryButton(
                        stringResource(R.string.phase8_retry_current), onRetry, Modifier.fillMaxWidth(),
                    )
                    task is ExportState.Failed -> WorkspacePrimaryButton(
                        stringResource(R.string.workspace_failure_return_edit), onBack, Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                    .padding(vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                when {
                    task is ExportState.Working -> ActiveTask(task)
                    state.submitting || state.awaitingPermission -> {
                        ExportForegroundNotice()
                        Text(stringResource(R.string.workspace_waiting), style = MaterialTheme.typography.headlineSmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    else -> when (task) {
                        is ExportState.Failed -> {
                            val presentation = presentationOf(task.kind)
                            Text(stringResource(presentation.title), style = MaterialTheme.typography.headlineSmall)
                            WorkspaceMessage(stringResource(presentation.detail), error = true)
                            WorkspaceMessage(task.message)
                        }
                        is ExportState.Cancelled -> Text(stringResource(R.string.editor_cancelled), style = MaterialTheme.typography.headlineSmall)
                        is ExportState.Interrupted -> WorkspaceMessage(
                            stringResource(R.string.d3_export_interrupted),
                            error = true,
                        )
                        else -> Unit
                    }
                }
                state.exportError?.let { WorkspaceMessage(it, Modifier.testTag("render.export.error"), error = true) }
                state.projectExportError?.let {
                    WorkspaceMessage(it, Modifier.testTag("render.project-export-error"), error = true)
                }
                if (task !is ExportState.Working && task !is ExportState.Saved && !state.canExport &&
                    !state.submitting && !state.awaitingPermission
                ) {
                    TextButton(onClick = onHome) { Text(stringResource(R.string.workspace_home)) }
                }
            }
        }
    }
    if (task is ExportState.Working && confirmCancel) {
        ExportCancelDialog(
            title = stringResource(R.string.d3_export_cancel_title),
            message = stringResource(R.string.d3_export_cancel_message),
            confirmEnabled = !stopping,
            onConfirm = {
                confirmCancel = false
                cancelRequested = true
                onCancel(task.id)
            },
            onContinue = { confirmCancel = false },
            tagPrefix = "export.cancel",
        )
    }
}

@Composable
private fun ActiveTask(task: ExportState.Working) {
    Text(
        stringResource(taskStageLabel(task)),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.testTag("export.stage"),
    )
    task.projectName?.let { WorkspaceMessage(it) }
    ExportForegroundNotice()
    if (com.pockt48.lrc_to_cc_video.domain.model.BackgroundExportAdvisory.shouldShow(
            android.os.Build.MANUFACTURER,
            android.os.Build.BRAND,
        )
    ) {
        WorkspaceMessage(
            stringResource(R.string.workspace_background_oem_advisory),
            Modifier.testTag("background-oem-advisory"),
        )
    }
    when (progressModeOf(task.stage, task.progress)) {
        ExportProgressMode.Determinate -> {
            Text(stringResource(R.string.workspace_progress_value, task.progress), style = MaterialTheme.typography.displayLarge, fontFamily = FontFamily.Monospace)
            LinearProgressIndicator(progress = { task.progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
        ExportProgressMode.Indeterminate -> LinearProgressIndicator(Modifier.fillMaxWidth())
        ExportProgressMode.Unavailable -> {
            WorkspaceMessage(stringResource(R.string.workspace_progress_unavailable))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    ProgressNotices(task)
    HorizontalDivider()
    task.size?.let {
        WorkspaceMessage(stringResource(R.string.workspace_preview_format, it.toString(), task.frameRateFps))
        task.templateName?.let { name -> WorkspaceMessage(name) }
    }
    task.clip?.let { clip ->
        WorkspaceMessage(stringResource(R.string.range_summary, timestamp(clip.startUs / 1_000), timestamp(clip.endUs / 1_000)))
    }
    if (task.durationMs > 0) {
        WorkspaceMessage(stringResource(R.string.workspace_video_duration, if (task.clip == null) timestamp(task.durationMs).substringBefore('.') else timestamp(task.durationMs)))
    }
    TaskElapsed(task)
    WorkspaceMessage(stringResource(R.string.studio_progress_size_hint))
}

internal fun taskStageLabel(task: ExportState.Working): Int = when {
    task.cancelling -> R.string.editor_cancelling
    else -> when (task.stage) {
        ExportStage.Waiting -> R.string.workspace_waiting
        ExportStage.Preparing -> R.string.workspace_stage_preparing_assets
        ExportStage.Initializing -> R.string.workspace_stage_initializing_engine
        ExportStage.Encoding -> R.string.workspace_encoding_muxing
        ExportStage.Finalizing -> R.string.workspace_finalizing_mp4
        ExportStage.Saving -> R.string.editor_saving
    }
}

/**
 * 长任务的两条兜底提示：进度长时间不动，以及取消迟迟没有落地。
 *
 * 计时从「阶段+进度」最后一次变化算起，因此只要编码仍在推进就不会出现。
 */
@Composable
private fun ProgressNotices(task: ExportState.Working) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val idleMs by produceState(0L, task.id, task.stage, task.progress, lifecycle) {
        val since = SystemClock.elapsedRealtime()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = SystemClock.elapsedRealtime() - since
                delay(1_000)
            }
        }
    }
    if (idleMs >= STALL_NOTICE_MS) {
        WorkspaceMessage(stringResource(R.string.workspace_progress_stalled, (idleMs / 1_000).toInt()))
    }
    val cancellingMs by produceState(0L, task.id, task.cancelling, lifecycle) {
        if (!task.cancelling) return@produceState
        val since = SystemClock.elapsedRealtime()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = SystemClock.elapsedRealtime() - since
                delay(1_000)
            }
        }
    }
    if (task.cancelling && cancellingMs >= CANCEL_NOTICE_MS) {
        WorkspaceMessage(stringResource(R.string.workspace_cancel_timeout))
    }
}

/** 进度停滞多久才提示「没有新进展」。 */
private const val STALL_NOTICE_MS = 60_000L

/** 取消后多久提示清理会转到后台。 */
private const val CANCEL_NOTICE_MS = 10_000L

@Composable
internal fun TaskElapsed(task: ExportState.Working) {
    val startedAt = task.startedAtMs ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elapsed by produceState(SystemClock.elapsedRealtime() - startedAt, task.id, startedAt, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = SystemClock.elapsedRealtime() - startedAt
                delay(1_000)
            }
        }
    }
    WorkspaceMessage(stringResource(R.string.workspace_elapsed, timestamp(elapsed.coerceAtLeast(0)).substringBefore('.')))
}
