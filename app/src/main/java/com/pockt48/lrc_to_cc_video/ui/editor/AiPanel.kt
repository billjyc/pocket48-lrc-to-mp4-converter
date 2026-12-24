package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.ui.ai.AiCloudRecoveryPhase
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiNotice
import com.pockt48.lrc_to_cc_video.ui.ai.AiNoticeTone
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal data class AiPanelCallbacks(
    val onOpenWorkspace: () -> Unit,
    val onOpenLogin: () -> Unit,
    val onOpenVideoPanel: () -> Unit,
    val onContinueEditing: () -> Unit,
    val onStartAnalysis: (() -> Unit)?,
    val onOpenSettings: (() -> Unit)? = null,
    /** 面板内授权、进度、取消、重试与结果同步事件；全部转发到既有 AI ViewModel，不在此实现业务。 */
    val onAiEvent: ((AiEvent) -> Unit)? = null,
    /** 高光/章节点击定位到共享播放器；仅宿主执行，面板本身不触发网络或付费。 */
    val onLocateHighlight: ((AiHighlight) -> Unit)? = null,
    val onLocateChapter: ((Int, AiSummaryChapter) -> Unit)? = null,
    /**
     * UE-06 独立回调：把已绑定的 AI 高光加入统一片段列表；返回值用于面板即时反馈
     * （成功/重复/无效原因）。为 null 时不显示加入按钮，保持旧面板行为兼容。
     */
    val onAddHighlight: ((AiHighlight) -> String?)? = null,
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
    if (boundAsset == null) {
        val liveId = editor.aiProjectLiveId()
        return if (liveId != null && ai.cloud.liveId == liveId) {
            AiPanelTaskScope.CurrentProject
        } else {
            AiPanelTaskScope.Unbound
        }
    }
    val currentVideo = editor.video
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
 * #103 AI 面板：在统一编辑工作台内展示素材准备、分析授权、后台进度与结果定位；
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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium)) {
        if (bound && aiState != null && aiState.cloud.phase == AiCloudRecoveryPhase.Failed &&
            aiState.cloud.liveId != null && aiState.job.result != null
        ) {
            AiNotice(
                text = aiState.cloud.message ?: "暂时无法确认云端状态，当前显示上次缓存结果",
                tone = AiNoticeTone.Warning,
                modifier = Modifier.testTag("ai-panel-cloud-cache"),
            ) {
                TextButton(
                    onClick = { callbacks.onAiEvent?.invoke(AiEvent.RetryCloudHistory) },
                    enabled = callbacks.onAiEvent != null,
                    modifier = Modifier.testTag("ai-panel-cloud-retry"),
                ) { Text("重新查询云端") }
            }
        }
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
                val canOpenWorkspace = aiState?.hasJobState == true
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
                AiPanelSourceConfirmContent(state = state, ai = it, callbacks = callbacks)
            }
            AiPanelStage.Consent -> aiState?.let {
                AiPanelConsentContent(state = state, ai = it, callbacks = callbacks)
            }
            AiPanelStage.Uploading, AiPanelStage.Running -> aiState?.let {
                AiPanelTaskContent(state = state, ai = it, callbacks = callbacks)
            }
            AiPanelStage.UploadRecovery -> aiState?.let {
                AiPanelUploadRecoveryContent(ai = it, callbacks = callbacks)
            }
            AiPanelStage.Failed -> aiState?.let {
                AiPanelFailedContent(ai = it, errorMessage = errorMessage, callbacks = callbacks)
            }
            AiPanelStage.Cancelled -> aiState?.let {
                AiPanelCancelledContent(ai = it, errorMessage = errorMessage, callbacks = callbacks)
            }
            AiPanelStage.SyncPending -> aiState?.let {
                AiPanelSyncPendingContent(ai = it, callbacks = callbacks)
            }
            AiPanelStage.Result,
            AiPanelStage.Partial,
            AiPanelStage.Offline,
            AiPanelStage.FailedResult,
            AiPanelStage.NoRecommendation,
            -> aiState?.let {
                AiPanelResultContent(state = state, ai = it, callbacks = callbacks)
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

@Composable
internal fun AiPanelLocateSection(
    result: AiAnalysisResult,
    sourceAvailable: Boolean,
    callbacks: AiPanelCallbacks,
    reviews: Map<String, AiHighlightReview> = emptyMap(),
) {
    val located = resolveAiPanelLocateHighlights(result, reviews)
    val highlights = located.highlights
    val chapters = result.summary.chapters.mapIndexedNotNull { index, chapter ->
        chapter.takeIf { AiHighlightRules.isPlayable(chapter, result.durationMs) }?.let { index to it }
    }
    val hasInvalidRange = located.hasInvalidRange ||
        chapters.size != result.summary.chapters.size
    var addFeedback by remember(result.jobId, result.resultVersion, callbacks.onAddHighlight != null) {
        mutableStateOf<String?>(null)
    }
    Column(
        Modifier.fillMaxWidth().testTag("ai-panel-locate"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
    ) {
        Text(stringResource(R.string.ai_panel_locate_title), style = MaterialTheme.typography.titleMedium)
        if (!sourceAvailable) {
            Text(
                stringResource(R.string.ai_panel_locate_source_unavailable),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (hasInvalidRange) {
            Text(
                stringResource(R.string.ai_panel_locate_range_invalid),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (highlights.isNotEmpty() && (callbacks.onLocateHighlight != null || callbacks.onAddHighlight != null)) {
            Text(
                stringResource(R.string.ai_panel_locate_highlights),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            highlights.forEach { highlight ->
                val add = callbacks.onAddHighlight?.let { callback ->
                    {
                        addFeedback = callback(highlight)
                    }
                }
                AiLocateRow(
                    tag = "ai-panel-locate-highlight-${highlight.id}",
                    title = highlight.title,
                    rangeText = formatLocateRange(highlight.startMs, highlight.endMs),
                    description = stringResource(R.string.ai_panel_locate_highlight, highlight.title),
                    enabled = sourceAvailable,
                    onClick = { callbacks.onLocateHighlight?.invoke(highlight) },
                    onAdd = add,
                    addEnabled = sourceAvailable && callbacks.onAddHighlight != null,
                    addTag = "ai-panel-add-highlight-${highlight.id}",
                )
            }
            addFeedback?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("ai-panel-add-feedback"),
                )
            }
        }
        if (chapters.isNotEmpty() && callbacks.onLocateChapter != null) {
            Text(
                stringResource(R.string.ai_panel_locate_chapters),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            chapters.forEach { (index, chapter) ->
                AiLocateRow(
                    tag = "ai-panel-locate-chapter-$index",
                    title = chapter.title,
                    rangeText = formatLocateRange(chapter.startMs, chapter.endMs),
                    description = stringResource(R.string.ai_panel_locate_chapter, chapter.title),
                    enabled = sourceAvailable,
                    onClick = { callbacks.onLocateChapter?.invoke(index, chapter) },
                )
            }
        }
    }
}

@Composable
private fun AiLocateRow(
    tag: String,
    title: String,
    rangeText: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onAdd: (() -> Unit)? = null,
    addEnabled: Boolean = false,
    addTag: String? = null,
) {
    val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch)
            .testTag(tag)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WorkspaceGlyph(Glyph.Play, null, Modifier.size(18.dp), tint)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                rangeText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onAdd != null) {
            val addDescription = stringResource(R.string.ai_panel_add_clip_desc, title)
            TextButton(
                onClick = onAdd,
                enabled = addEnabled,
                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                    .then(if (addTag != null) Modifier.testTag(addTag) else Modifier)
                    .semantics { contentDescription = addDescription },
            ) { Text(stringResource(R.string.ai_panel_add_clip)) }
        }
    }
}

private fun formatLocateRange(startMs: Long, endMs: Long): String {
    val maxMs = Long.MAX_VALUE / 1_000L
    val startUs = startMs.coerceIn(0L, maxMs) * 1_000L
    return formatTimelineTime(startUs) +
        if (endMs > startMs) " – " + formatTimelineTime(endMs.coerceIn(0L, maxMs) * 1_000L) else ""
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
