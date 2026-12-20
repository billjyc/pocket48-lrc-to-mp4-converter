package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.ui.ai.AiLabels
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal data class AiPanelCallbacks(
    val onOpenWorkspace: () -> Unit,
    val onOpenLogin: () -> Unit,
    val onOpenVideoPanel: () -> Unit,
    val onContinueEditing: () -> Unit,
    val onStartAnalysis: (() -> Unit)?,
    val onViewVideoAi: (() -> Unit)? = null,
    val onOpenSettings: (() -> Unit)? = null,
)

/**
 * #101 AI 面板基础状态：只展示当前 AI 服务/登录/素材/任务/结果状态并派发显式回调。
 * 打开面板本身不会登录、上传、创建任务或调用付费服务；完整内嵌流程由 #103 接入。
 */
@Composable
internal fun AiPanelContent(
    state: EditorUiState,
    aiState: AiWorkspaceUiState?,
    callbacks: AiPanelCallbacks,
    modifier: Modifier = Modifier,
) {
    val hasVideo = state.video?.available == true
    val replayLinkAvailable = state.replayDownloadable && state.currentSource is CommentSource.Link
    val session = aiState?.session
    val job = aiState?.job
    val errorMessage = aiState?.let { ai ->
        ai.job.status?.error?.message?.takeIf { it.isNotBlank() }
            ?: ai.job.syncError?.takeIf { it.isNotBlank() }
            ?: ai.consent.error?.takeIf { it.isNotBlank() }
            ?: ai.source.error?.takeIf { it.isNotBlank() }
    }
    val failed = job?.status?.status == AiJobState.Failed || job?.status?.status == AiJobState.PartialFailed
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium)) {
        when {
            aiState == null || !aiState.serviceEnabled -> AiPanelMessage(
                tag = "ai-panel-disabled",
                title = stringResource(R.string.ai_panel_disabled_title),
                body = stringResource(R.string.ai_panel_disabled_body),
                primary = stringResource(R.string.ai_panel_go_clips),
                onPrimary = callbacks.onContinueEditing,
            )
            session is AiSessionState.Expired -> AiPanelMessage(
                tag = "ai-panel-expired",
                title = stringResource(R.string.ai_panel_expired_title),
                body = stringResource(R.string.ai_panel_expired_body),
                primary = stringResource(R.string.ai_panel_relogin),
                onPrimary = callbacks.onOpenLogin,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            session !is AiSessionState.Active -> AiPanelMessage(
                tag = "ai-panel-signed-out",
                title = stringResource(R.string.ai_panel_signed_out_title),
                body = stringResource(R.string.ai_panel_signed_out_body),
                primary = stringResource(R.string.ai_panel_login),
                onPrimary = callbacks.onOpenLogin,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            job?.result != null -> AiPanelMessage(
                tag = "ai-panel-result",
                title = stringResource(R.string.ai_panel_result_title),
                body = stringResource(R.string.ai_panel_result_body),
                detail = stringResource(
                    R.string.ai_panel_result_detail,
                    job.result.highlights.size,
                    job.result.summary.chapters.size,
                ),
                primary = stringResource(R.string.ai_panel_view_result),
                onPrimary = callbacks.onOpenWorkspace,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            failed -> AiPanelMessage(
                tag = "ai-panel-error",
                title = stringResource(R.string.ai_panel_error_title),
                body = errorMessage ?: stringResource(R.string.ai_panel_error_body),
                primary = stringResource(R.string.ai_panel_view_task),
                onPrimary = callbacks.onOpenWorkspace,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            job?.jobId != null || job?.uploadTaskId != null -> AiPanelMessage(
                tag = "ai-panel-task",
                title = stringResource(R.string.ai_panel_task_title),
                body = errorMessage ?: stringResource(R.string.ai_panel_task_body),
                detail = job.status?.status?.let { AiLabels.jobState(it) }
                    ?: job.uploadTask?.let { stringResource(R.string.ai_panel_upload_preparing) }
                    ?: stringResource(R.string.ai_panel_task_linked),
                primary = stringResource(R.string.ai_panel_view_task),
                onPrimary = callbacks.onOpenWorkspace,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            aiState.screen != null && aiState.screen != AiScreen.Blocked -> AiPanelMessage(
                tag = "ai-panel-task",
                title = stringResource(R.string.ai_panel_task_title),
                body = errorMessage ?: stringResource(R.string.ai_panel_task_body),
                primary = stringResource(R.string.ai_panel_view_task),
                onPrimary = callbacks.onOpenWorkspace,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            session is AiSessionState.Active && !aiState.gate.canAnalyze -> AiPanelMessage(
                tag = "ai-panel-unavailable",
                title = stringResource(R.string.ai_panel_unavailable_title),
                body = errorMessage ?: stringResource(R.string.ai_panel_unavailable_body),
                primary = stringResource(R.string.ai_panel_open_workspace),
                onPrimary = callbacks.onOpenWorkspace,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
            )
            hasVideo -> {
                AiPanelMessage(
                    tag = "ai-panel-ready",
                    title = stringResource(R.string.ai_panel_start_title),
                    body = stringResource(R.string.ai_panel_start_body),
                    detail = state.video?.metadata?.let { metadata ->
                        "${metadata.displayName} · ${formatTimelineTime(metadata.durationUs)}"
                    },
                    detailLabel = stringResource(R.string.ai_panel_current_video),
                    primary = stringResource(R.string.ai_panel_start_with_video),
                    onPrimary = callbacks.onStartAnalysis,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                    footer = stringResource(R.string.ai_panel_footer),
                )
            }
            replayLinkAvailable -> AiPanelMessage(
                tag = "ai-panel-need-video",
                title = stringResource(R.string.ai_panel_need_replay_title),
                body = stringResource(R.string.ai_panel_need_replay_body),
                primary = stringResource(R.string.ai_panel_download_and_analyze),
                onPrimary = callbacks.onStartAnalysis,
                secondary = stringResource(R.string.ai_panel_go_video),
                onSecondary = callbacks.onOpenVideoPanel,
                footer = stringResource(R.string.ai_panel_footer),
            )
            else -> AiPanelMessage(
                tag = "ai-panel-need-video",
                title = stringResource(R.string.ai_panel_need_video_title),
                body = stringResource(R.string.ai_panel_need_video_body),
                primary = stringResource(R.string.ai_panel_go_video),
                onPrimary = callbacks.onOpenVideoPanel,
                secondary = stringResource(R.string.ai_panel_back_to_editor),
                onSecondary = callbacks.onContinueEditing,
                footer = stringResource(R.string.ai_panel_footer),
            )
        }
    }
}

@Composable
private fun AiPanelMessage(
    tag: String,
    title: String,
    body: String,
    primary: String,
    onPrimary: (() -> Unit)?,
    secondary: String? = null,
    onSecondary: (() -> Unit)? = null,
    detail: String? = null,
    detailLabel: String? = null,
    footer: String? = null,
) {
    Column(
        Modifier.fillMaxWidth().testTag(tag),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (detail != null) {
            Surface(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    detailLabel?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(detail, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Button(
            onClick = { onPrimary?.invoke() },
            enabled = onPrimary != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action).testTag("ai-panel-primary"),
            shape = MaterialTheme.shapes.medium,
        ) { Text(primary) }
        if (secondary != null && onSecondary != null) {
            OutlinedButton(
                onClick = onSecondary,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch),
                shape = MaterialTheme.shapes.medium,
            ) { Text(secondary) }
        }
        footer?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
