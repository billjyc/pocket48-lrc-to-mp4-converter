package com.pockt48.lrc_to_cc_video.ui.editor

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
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
    onHome: () -> Unit,
    onRetry: () -> Unit,
    onCancel: (String) -> Unit,
    result: @Composable () -> Unit,
) {
    val task = state.export
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_render_title),
        onBack = onHome,
        bottomBar = {
            WorkspaceFooter {
                when {
                    task is ExportState.Working -> OutlinedButton(
                        enabled = !task.cancelling,
                        onClick = { onCancel(task.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.editor_cancel)) }
                    state.canExport && task !is ExportState.Saved -> WorkspacePrimaryButton(
                        stringResource(R.string.workspace_retry), onRetry, Modifier.fillMaxWidth(),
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
                        is ExportState.Saved -> result()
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
}

@Composable
private fun ActiveTask(task: ExportState.Working, onHome: () -> Unit) {
    val status = when {
        task.cancelling -> R.string.editor_cancelling
        task.saving -> R.string.editor_saving
        task.startedAtMs == null -> R.string.workspace_waiting
        task.progress == 0 -> R.string.workspace_preparing_encoder
        else -> R.string.workspace_encoding_muxing
    }
    Text(stringResource(status), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.workspace_progress_value, task.progress), style = MaterialTheme.typography.displaySmall)
    LinearProgressIndicator(progress = { task.progress / 100f }, modifier = Modifier.fillMaxWidth())
    task.size?.let {
        WorkspaceMessage(stringResource(R.string.workspace_preview_format, it.toString(), task.frameRateFps))
    }
    if (task.durationMs > 0) {
        WorkspaceMessage(stringResource(R.string.workspace_video_duration, timestamp(task.durationMs).substringBefore('.')))
    }
    val startedAt = task.startedAtMs
    if (startedAt != null) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val elapsed by produceState(SystemClock.elapsedRealtime() - startedAt, task.id, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = SystemClock.elapsedRealtime() - startedAt
                    delay(1_000)
                }
            }
        }
        WorkspaceMessage(stringResource(R.string.workspace_elapsed, timestamp(elapsed).substringBefore('.')))
    }
    WorkspaceMessage(stringResource(R.string.workspace_background_task))
    TextButton(onClick = onHome) { Text(stringResource(R.string.workspace_home)) }
}
