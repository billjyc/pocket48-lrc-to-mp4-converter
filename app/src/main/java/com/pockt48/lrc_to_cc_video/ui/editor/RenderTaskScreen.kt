package com.pockt48.lrc_to_cc_video.ui.editor

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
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
    val view = LocalView.current
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    val task = state.export
    var confirmCancel by rememberSaveable((task as? ExportState.Working)?.id) { mutableStateOf(false) }
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_render_title),
        onBack = onBack,
        bottomBar = {
            WorkspaceFooter {
                when {
                    task is ExportState.Working -> OutlinedButton(
                        enabled = !task.cancelling,
                        onClick = { confirmCancel = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(stringResource(R.string.editor_cancel), color = if (task.cancelling) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) }
                    state.canExport -> WorkspacePrimaryButton(
                        stringResource(R.string.phase8_retry_current), onRetry, Modifier.fillMaxWidth(),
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
                    task is ExportState.Working -> ActiveTask(task, onHome)
                    state.submitting || state.awaitingPermission -> {
                        Text(stringResource(R.string.workspace_waiting), style = MaterialTheme.typography.headlineSmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    else -> when (task) {
                        is ExportState.Failed -> {
                            Text(stringResource(R.string.workspace_render_failed), style = MaterialTheme.typography.headlineSmall)
                            WorkspaceMessage(task.message, error = true)
                        }
                        is ExportState.Cancelled -> Text(stringResource(R.string.editor_cancelled), style = MaterialTheme.typography.headlineSmall)
                        is ExportState.Interrupted -> WorkspaceMessage(stringResource(R.string.editor_interrupted), error = true)
                        else -> Unit
                    }
                }
                state.exportError?.let { WorkspaceMessage(it, error = true) }
                if (task !is ExportState.Working && task !is ExportState.Saved && !state.canExport &&
                    !state.submitting && !state.awaitingPermission
                ) {
                    TextButton(onClick = onHome) { Text(stringResource(R.string.workspace_home)) }
                }
            }
        }
    }
    if (task is ExportState.Working && confirmCancel && !task.cancelling) AlertDialog(
        onDismissRequest = { confirmCancel = false },
        title = { Text(stringResource(R.string.phase8_confirm_cancel_task)) },
        text = { Text(stringResource(R.string.phase8_confirm_cancel_task_message)) },
        confirmButton = { TextButton(onClick = { confirmCancel = false; onCancel(task.id) }) {
            Text(stringResource(R.string.editor_cancel), color = MaterialTheme.colorScheme.error)
        } },
        dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(android.R.string.cancel)) } },
    )

}

@Composable
private fun ActiveTask(task: ExportState.Working, onHome: () -> Unit) {
    Text(stringResource(taskStageLabel(task)), style = MaterialTheme.typography.headlineMedium)
    task.projectName?.let { WorkspaceMessage(it) }
    WorkspaceMessage(stringResource(R.string.phase8_background_task))
    Text(stringResource(R.string.workspace_progress_value, task.progress), style = MaterialTheme.typography.displayLarge, fontFamily = FontFamily.Monospace)
    LinearProgressIndicator(progress = { task.progress / 100f }, modifier = Modifier.fillMaxWidth())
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
    TextButton(onClick = onHome) { Text(stringResource(R.string.workspace_home)) }
}

internal fun taskStageLabel(task: ExportState.Working): Int = when {
    task.cancelling -> R.string.editor_cancelling
    else -> when (task.stage) {
        ExportStage.Waiting -> R.string.workspace_waiting
        ExportStage.Preparing, ExportStage.Initializing -> R.string.workspace_preparing_encoder
        ExportStage.Encoding -> R.string.workspace_encoding_muxing
        ExportStage.Finalizing -> R.string.workspace_finalizing_mp4
        ExportStage.Saving -> R.string.editor_saving
    }
}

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
