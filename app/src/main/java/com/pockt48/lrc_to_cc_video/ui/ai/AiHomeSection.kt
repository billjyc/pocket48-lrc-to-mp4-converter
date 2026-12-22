package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun AiHomeTasksSection(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAiWorkspace: (() -> Unit)? = null,
    suppressTaskCard: Boolean = false,
) {
    val session = state.session
    val summary = AiHomePresentation.taskSummary(state)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
        AiSectionTitle("分析任务")
        when {
            !state.serviceEnabled -> {
                AiCard(Modifier.testTag("ai-home-service-disabled")) {
                    Text(
                        "正式 AI 服务尚未启用",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "AI 分析入口已停用，不会发起真实网络或付费请求。普通弹幕创作不受影响。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            session is AiSessionState.Active && summary != null && suppressTaskCard -> Unit
            session is AiSessionState.Active && summary != null -> {
                AiCard(
                    modifier = Modifier.testTag("ai-home-task"),
                    onClick = {
                        onEvent(AiEvent.ResumeTask)
                        onOpenAiWorkspace?.invoke()
                    },
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                AiHomePresentation.taskTitle(state),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            onEvent(AiEvent.ResumeTask)
                            onOpenAiWorkspace?.invoke()
                        }) { Text("查看") }
                    }
                }
            }
            session is AiSessionState.Expired && state.hasJobState -> {
                AiCard(Modifier.testTag("ai-home-task-expired")) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                AiHomePresentation.taskTitle(state),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "登录已失效 · 待恢复同步",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            onEvent(AiEvent.OpenLogin)
                            onOpenAiWorkspace?.invoke()
                        }) { Text("重新登录") }
                    }
                }
            }
            session is AiSessionState.Active -> {
                AiCard {
                    Text(
                        "暂无分析任务",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "开始 AI 直播创作后，任务与结果会保存在这里。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                AiCard(Modifier.testTag("ai-home-login-card")) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "登录后查看本账号任务",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = {
                            onEvent(AiEvent.OpenLogin)
                            onOpenAiWorkspace?.invoke()
                        }) { Text("登录") }
                    }
                }
            }
        }
    }
}
