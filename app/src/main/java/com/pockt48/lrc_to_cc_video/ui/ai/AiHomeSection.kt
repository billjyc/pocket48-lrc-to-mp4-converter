package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/**
 * 创作首页 AI 直播创作主入口（A01）。与普通弹幕创作并列，未登录时也可通过登录入口进入；
 * 服务不可用或未登录不影响首页下方的普通创作、最近项目与模板。
 */
@Composable
internal fun AiHomeHeroCard(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLink by rememberSaveable { mutableStateOf(false) }
    var linkText by rememberSaveable { mutableStateOf("") }
    Surface(
        modifier = modifier.fillMaxWidth().testTag("ai-home-hero"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
    ) {
        Column(
            Modifier.padding(WorkspaceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        ) {
            Text(
                "AI 直播创作",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "发现直播精彩片段",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                "分析直播内容，快速定位值得剪辑的时刻。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .82f),
            )
            Button(
                onClick = { showLink = true },
                enabled = state.serviceEnabled,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = WorkspaceSpacing.action),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) { Text("＋ 粘贴直播链接") }
            OutlinedButton(
                onClick = onPickVideo,
                enabled = state.serviceEnabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            ) { Text("导入本地视频", color = MaterialTheme.colorScheme.onPrimaryContainer) }
            if (!state.serviceEnabled) {
                Text(
                    "正式 AI 服务尚未获得启用授权，AI 分析入口已停用；未授权前不会发起真实 AI 网络请求。普通创作仍可使用。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .78f),
                )
            }
            if (state.fakeMode) {
                Text(
                    "当前为 Fake 调试环境，AI 分析流程使用离线样例；普通创作不受影响。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f),
                )
            }
        }
    }
    if (showLink) {
        AlertDialog(
            onDismissRequest = { showLink = false },
            title = { Text("粘贴直播回放链接") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "复用现有回放下载器获取本地原片；下载完成后再确认是否上传音频。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = linkText,
                        onValueChange = { linkText = it },
                        modifier = Modifier.fillMaxWidth().testTag("ai-home-link-input"),
                        singleLine = true,
                        label = { Text("直播分享链接") },
                        placeholder = { Text("https://h5.48.cn/…") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLink = false
                        onEvent(AiEvent.LinkSubmitted(linkText))
                    },
                    enabled = linkText.isNotBlank(),
                    modifier = Modifier.testTag("ai-home-link-submit"),
                ) { Text("继续") }
            },
            dismissButton = {
                TextButton(onClick = { showLink = false }) { Text("取消") }
            },
        )
    }
}

@Composable
internal fun AiHomeTasksSection(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    modifier: Modifier = Modifier,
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
            session is AiSessionState.Active && summary != null -> {
                AiCard(
                    modifier = Modifier.testTag("ai-home-task"),
                    onClick = { onEvent(AiEvent.ResumeTask) },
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
                        TextButton(onClick = { onEvent(AiEvent.ResumeTask) }) { Text("查看") }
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
                        TextButton(onClick = { onEvent(AiEvent.OpenLogin) }) { Text("重新登录") }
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
                        TextButton(onClick = { onEvent(AiEvent.OpenLogin) }) { Text("登录") }
                    }
                }
            }
        }
    }
}
