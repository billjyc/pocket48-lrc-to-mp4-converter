package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs

internal data class AiPanelCallbacks(
    val onOpenWorkspace: () -> Unit,
    val onOpenLogin: () -> Unit,
    val onOpenVideoPanel: () -> Unit,
    val onContinueEditing: () -> Unit,
    val onStartAnalysis: (() -> Unit)?,
    val onOpenSettings: (() -> Unit)? = null,
    /** 面板内授权、进度、取消、重试与结果同步事件；全部转发到既有 AI ViewModel，不在此实现业务。 */
    val onAiEvent: ((AiEvent) -> Unit)? = null,
    val onCaptions: ((CaptionBinding?) -> Unit)? = null,
)

/** AI 面板任务归属：只有账号、项目与素材绑定均匹配时才展示任务、结果和错误。 */
internal enum class AiPanelTaskScope {
    None,
    CurrentProject,
    /** 存在 AI 任务但缺少完整归属信息，需引导用户重新关联。 */
    Unbound,
    /** 任务属于其他项目/账号或当前素材不一致，不得在当前面板展示其内容。 */
    Other,
}

internal fun resolveAiPanelTaskScope(editor: EditorUiState, ai: AiWorkspaceUiState): AiPanelTaskScope {
    val hasTask = ai.hasJobState || ai.job.status != null || ai.job.syncError != null ||
        ai.job.uploadTask != null ||
        (ai.screen != null && ai.screen != AiScreen.Blocked && ai.screen != AiScreen.Login)
    if (!hasTask) return AiPanelTaskScope.None
    val projectId = ai.projectId ?: return AiPanelTaskScope.Unbound
    val bindingScope = ai.projectScope ?: return AiPanelTaskScope.Unbound
    val activeScope = ai.activeScope
    if (activeScope == null || bindingScope != activeScope) return AiPanelTaskScope.Other
    if (editor.projectId == null || editor.projectId != projectId) return AiPanelTaskScope.Other
    val boundAsset = ai.source.asset
    val currentVideo = editor.video
    // 不可读的旧素材仍有 ID。重关联会创建新的预览 ID，只允许同指纹的预览延续只读访问。
    val relinkedPreview = currentVideo != null && !currentVideo.available &&
        boundAsset?.available == true && currentVideo.fingerprint.isNotBlank() &&
        currentVideo.fingerprint == boundAsset.fingerprint
    if (boundAsset == null || currentVideo == null || relinkedPreview) {
        val liveId = editor.aiProjectLiveId()
        val matchingCloudJob = liveId != null && ai.cloud.liveId == liveId &&
            ai.cloud.jobId == ai.job.jobId && !ai.job.jobId.isNullOrBlank() &&
            (ai.cloud.projectId ?: projectId) == projectId && (ai.cloud.scope ?: bindingScope) == activeScope
        if (matchingCloudJob && (boundAsset == null || ai.resultIdentity() != null)) {
            return AiPanelTaskScope.CurrentProject
        }
    }
    if (boundAsset == null) return AiPanelTaskScope.Unbound
    if (currentVideo == null) {
        // 可下载回放链接项目仅允许与当前链接 liveId 对应的回放素材任务绑定；
        // 普通项目缺失原片或不匹配当前链接的旧素材任务仍按 Other 隔离。
        val link = editor.currentSource as? CommentSource.Link
        val expectedSourceId = link?.let { SharedLink.liveIdInUrl(it.address) }
            ?.let { "replay:$it" }
        return if (editor.replayDownloadable && link != null && expectedSourceId != null &&
            boundAsset.sourceId == expectedSourceId
        ) {
            AiPanelTaskScope.CurrentProject
        } else {
            AiPanelTaskScope.Other
        }
    }
    if (currentVideo.id != boundAsset.id || currentVideo.fingerprint != boundAsset.fingerprint) {
        return AiPanelTaskScope.Other
    }
    return AiPanelTaskScope.CurrentProject
}

/**
 * AI 面板展示素材准备、授权入口、后台进度与结果入口。
 * 打开面板本身不会登录、上传、创建任务或调用付费服务，所有操作由显式用户事件触发。
 */
@Composable
internal fun AiPanelContent(
    state: EditorUiState,
    aiState: AiWorkspaceUiState?,
    callbacks: AiPanelCallbacks,
    modifier: Modifier = Modifier,
) {
    val stage = resolveAiPanelStage(state, aiState)
    val taskScope = aiState?.let { resolveAiPanelTaskScope(state, it) } ?: AiPanelTaskScope.None
    val bound = taskScope == AiPanelTaskScope.CurrentProject
    val errorMessage = if (bound) aiState?.let { ai ->
        ai.job.status?.error?.message?.takeIf { it.isNotBlank() }
            ?: ai.job.syncError?.takeIf { it.isNotBlank() }
            ?: ai.consent.error?.takeIf { it.isNotBlank() }
            ?: ai.source.error?.takeIf { it.isNotBlank() }
    } else null
    val consentAction: (@Composable () -> Unit)? = if (stage == AiPanelStage.Consent) {
        {
            MediaAction(
                stringResource(R.string.media_confirm_scope), "ai-panel-open-consent",
                primary = true, onClick = callbacks.onOpenWorkspace,
            )
        }
    } else null
    val result = when (stage) {
        AiPanelStage.Result, AiPanelStage.Partial, AiPanelStage.Offline,
        AiPanelStage.FailedResult, AiPanelStage.NoRecommendation -> aiState?.resultIdentity()
        else -> null
    }
    var tab by rememberSaveable(result) { mutableStateOf(AiResultTab.Summary) }
    Column(modifier.fillMaxWidth()) {
        if (result != null) {
            WorkspaceSecondaryTabs(
                listOf(AiResultTab.Summary, AiResultTab.Highlights), tab,
                { stringResource(if (it == AiResultTab.Summary) R.string.media_summary else R.string.media_highlights) },
                { tab = it },
            )
        }
        MediaPanelBody(stage to tab, fixedAction = consentAction) {
            when (stage) {
                AiPanelStage.Disabled -> AiPanelMessage(
                    tag = "ai-panel-disabled",
                    title = stringResource(R.string.ai_panel_disabled_title),
                    body = stringResource(R.string.ai_panel_disabled_body),
                    primary = stringResource(R.string.ai_panel_go_clips),
                    onPrimary = callbacks.onContinueEditing,
                )
                AiPanelStage.Expired -> AiPanelMessage(
                    tag = "ai-panel-expired",
                    title = stringResource(R.string.ai_panel_expired_title),
                    body = stringResource(R.string.ai_panel_expired_body),
                    primary = stringResource(R.string.ai_panel_relogin),
                    onPrimary = callbacks.onOpenLogin,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                )
                AiPanelStage.SignedOut -> AiPanelMessage(
                    tag = "ai-panel-signed-out",
                    title = stringResource(R.string.ai_panel_signed_out_title),
                    body = stringResource(R.string.ai_panel_signed_out_body),
                    primary = stringResource(R.string.ai_panel_login),
                    onPrimary = callbacks.onOpenLogin,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                )
                AiPanelStage.Unlinked -> AiPanelMessage(
                    tag = "ai-panel-unlinked",
                    title = stringResource(R.string.ai_panel_unlinked_title),
                    body = stringResource(R.string.ai_panel_unlinked_body),
                    primary = stringResource(R.string.ai_panel_open_workspace),
                    onPrimary = callbacks.onOpenWorkspace,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                )
                AiPanelStage.OtherActiveTask -> AiPanelMessage(
                    tag = "ai-panel-other-active",
                    title = stringResource(R.string.ai_panel_other_active_title),
                    body = stringResource(R.string.ai_panel_other_active_body),
                    primary = stringResource(R.string.ai_panel_view_task),
                    onPrimary = callbacks.onOpenWorkspace,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                    footer = stringResource(R.string.ai_panel_other_active_footer),
                )
                AiPanelStage.Unavailable -> {
                    val settings = callbacks.onOpenSettings
                    val canOpenWorkspace = bound && aiState?.hasJobState == true
                    val primary = when {
                        canOpenWorkspace -> stringResource(R.string.ai_panel_open_workspace)
                        settings != null -> stringResource(R.string.ai_panel_service_settings)
                        else -> stringResource(R.string.ai_panel_back_to_editor)
                    }
                    val action = when {
                        canOpenWorkspace -> callbacks.onOpenWorkspace
                        settings != null -> settings
                        else -> callbacks.onContinueEditing
                    }
                    val secondary = if (canOpenWorkspace || settings != null) {
                        stringResource(R.string.ai_panel_back_to_editor)
                    } else null
                    AiPanelMessage(
                        tag = "ai-panel-unavailable",
                        title = stringResource(R.string.ai_panel_unavailable_title),
                        body = errorMessage ?: stringResource(R.string.ai_panel_unavailable_body),
                        primary = primary,
                        onPrimary = action,
                        secondary = secondary,
                        onSecondary = if (secondary != null) callbacks.onContinueEditing else null,
                    )
                }
                AiPanelStage.SourceMissing -> {
                    val replayLinkAvailable = state.replayDownloadable && state.currentSource is CommentSource.Link
                    if (replayLinkAvailable) {
                        AiPanelMessage(
                            tag = "ai-panel-need-video",
                            title = stringResource(R.string.ai_panel_need_replay_title),
                            body = stringResource(R.string.ai_panel_need_replay_body),
                            primary = stringResource(R.string.ai_panel_download_and_analyze),
                            onPrimary = callbacks.onStartAnalysis,
                            secondary = stringResource(R.string.ai_panel_go_video),
                            onSecondary = callbacks.onOpenVideoPanel,
                            footer = stringResource(R.string.ai_panel_footer),
                        )
                    } else {
                        AiPanelMessage(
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
                AiPanelStage.SourceUnavailable -> AiPanelMessage(
                    tag = "ai-panel-source-unavailable",
                    title = stringResource(R.string.ai_panel_source_unavailable_title),
                    body = stringResource(R.string.ai_panel_source_unavailable_body),
                    primary = stringResource(R.string.ai_panel_source_unavailable_action),
                    onPrimary = callbacks.onOpenVideoPanel,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                    footer = stringResource(R.string.ai_panel_footer),
                )
                AiPanelStage.SourceUnsupported -> AiPanelMessage(
                    tag = "ai-panel-unsupported",
                    title = stringResource(R.string.ai_panel_unsupported_title),
                    body = stringResource(R.string.ai_panel_unsupported_body),
                    primary = stringResource(R.string.ai_panel_go_video),
                    onPrimary = callbacks.onOpenVideoPanel,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                    footer = stringResource(R.string.ai_panel_footer),
                )
                AiPanelStage.SourceLoading -> aiState?.let {
                    AiPanelSourceLoadingContent(ai = it, callbacks = callbacks)
                }
                AiPanelStage.CloudChecking -> AiPanelMessage(
                    tag = "ai-panel-cloud-checking",
                    title = stringResource(R.string.ai_panel_cloud_checking_title),
                    body = aiState?.cloud?.message ?: stringResource(R.string.ai_panel_cloud_checking_body),
                    primary = stringResource(R.string.ai_panel_cloud_checking_retry),
                    onPrimary = if (callbacks.onAiEvent != null) {
                        { callbacks.onAiEvent.invoke(AiEvent.RetryCloudHistory) }
                    } else null,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                )
                AiPanelStage.CloudFailed -> AiPanelMessage(
                    tag = "ai-panel-cloud-failed",
                    title = stringResource(R.string.ai_panel_cloud_failed_title),
                    body = aiState?.cloud?.message ?: stringResource(R.string.ai_panel_cloud_failed_body),
                    primary = stringResource(R.string.ai_panel_cloud_failed_retry),
                    onPrimary = if (callbacks.onAiEvent != null) {
                        { callbacks.onAiEvent.invoke(AiEvent.RetryCloudHistory) }
                    } else null,
                    secondary = stringResource(R.string.ai_panel_back_to_editor),
                    onSecondary = callbacks.onContinueEditing,
                )
                AiPanelStage.SourceConfirm -> aiState?.let {
                    AiPanelMessage(
                        "ai-panel-source-confirm", stringResource(R.string.ai_panel_source_confirm_title),
                        it.source.asset?.metadata?.displayName ?: state.sourceName,
                        stringResource(R.string.ai_panel_source_confirm_primary),
                        if (it.source.readyForConsent && callbacks.onAiEvent != null) {
                            { callbacks.onAiEvent.invoke(AiEvent.SourceConfirmed) }
                        } else null,
                        footer = stringResource(R.string.ai_panel_source_confirm_body),
                    )
                }
                AiPanelStage.Consent -> aiState?.let {
                    Column(Modifier.testTag("ai-panel-consent"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MediaInfoRow { MediaLabel(stringResource(R.string.ai_panel_consent_title), true) }
                        MediaInfoRow { MediaLabel(it.source.asset?.metadata?.displayName ?: state.sourceName) }
                        MediaInfoRow(Modifier.testTag("ai-panel-consent-fee")) {
                            MediaLabel(it.consent.error ?: stringResource(R.string.ai_panel_consent_fee_body))
                        }
                    }
                }
                AiPanelStage.Uploading, AiPanelStage.Running -> aiState?.let {
                    AiPanelTaskContent(state = state, ai = it, callbacks = callbacks)
                }
                AiPanelStage.UploadRecovery -> aiState?.let {
                    AiPanelUploadRecoveryContent(ai = it, callbacks = callbacks)
                }
                AiPanelStage.Failed, AiPanelStage.Cancelled, AiPanelStage.SyncPending -> aiState?.let {
                    AiPanelRecoveryContent(stage, it, errorMessage, callbacks)
                }
                AiPanelStage.Result,
                AiPanelStage.Partial,
                AiPanelStage.Offline,
                AiPanelStage.FailedResult,
                AiPanelStage.NoRecommendation,
                -> aiState?.let {
                    AiPanelResultContent(state = state, ai = it, tab = tab, callbacks = callbacks)
                }
                AiPanelStage.Ready -> AiPanelMessage(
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
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaLabel(title, title = true)
        MediaLabel(body)
        if (detail != null) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                MediaInfoRow(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    detailLabel?.let { MediaLabel(it) }
                    MediaLabel(detail, title = true)
                }
            }
        }
        MediaInfoRow {
            MediaAction(primary, "ai-panel-primary", onPrimary != null, primary = true) { onPrimary?.invoke() }
            if (secondary != null && onSecondary != null) {
                MediaAction(secondary, "ai-panel-secondary", onClick = onSecondary)
            }
        }
        footer?.let { MediaLabel(it) }
    }
}
