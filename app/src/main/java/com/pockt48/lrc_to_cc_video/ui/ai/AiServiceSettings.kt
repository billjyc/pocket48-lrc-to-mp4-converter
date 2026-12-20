package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilityGate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/**
 * 服务能力摘要：上传、分析、高光、重新推荐分别取实际门禁状态，避免设置页与结果页/操作门禁不一致。
 */
internal fun aiServiceCapabilitySummary(gate: AiCapabilityGate): String {
    val available = buildList {
        if (gate.canUpload) add("上传")
        if (gate.canAnalyze) add("分析")
        if (gate.canRequestHighlights) add("高光")
        if (gate.canReanalyzeHighlights) add("重新推荐")
    }
    if (available.isEmpty()) return "服务能力：上传或分析能力未开放，AI 入口不可用"
    val joined = if (available.size == 4) {
        available.dropLast(1).joinToString("、") + "与" + available.last()
    } else {
        available.joinToString("、")
    }
    val unavailable = buildList {
        if (!gate.canUpload) add("上传")
        if (!gate.canAnalyze) add("分析")
        if (!gate.canRequestHighlights) add("高光")
        if (!gate.canReanalyzeHighlights) add("重新推荐")
    }
    val suffix = if (unavailable.isEmpty()) "可用" else "可用（${unavailable.joinToString("、")}未开放）"
    return "服务能力：$joined$suffix"
}

/** A15：接入现有设置页的「AI 服务」子页，不替代原有设置分组。 */
@Composable
internal fun AiServiceSettingsSection(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = state.session
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
    ) {
        AiCard {
            Text("服务与账号", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.login.serverInput,
                onValueChange = { onEvent(AiEvent.ServerAddressChanged(it)) },
                modifier = Modifier.fillMaxWidth().testTag("ai-settings-server"),
                singleLine = true,
                enabled = state.serviceEnabled && !state.login.submitting,
                label = { Text("服务地址") },
                placeholder = { Text("https://你的服务器域名") },
                supportingText = {
                    Text("仅接受 HTTPS；登录或切换服务后会重新查询能力。")
                },
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (session) {
                            is AiSessionState.Active -> session.scope.account
                            is AiSessionState.Expired -> "${session.scope.account}（已过期）"
                            AiSessionState.LoggedOut -> "未登录"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        when (session) {
                            is AiSessionState.Active -> "已登录 · ${session.scope.server.baseUrl}"
                            is AiSessionState.Expired -> "请重新登录以恢复原任务"
                            AiSessionState.LoggedOut -> "仅 AI 功能需要登录，普通创作不需要"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (session) {
                    is AiSessionState.Active -> {
                        TextButton(
                            onClick = { onEvent(AiEvent.Logout) },
                            modifier = Modifier.testTag("ai-settings-logout"),
                        ) { Text("退出登录") }
                    }
                    is AiSessionState.Expired -> {
                        TextButton(
                            onClick = { onEvent(AiEvent.OpenLogin) },
                            enabled = state.serviceEnabled,
                            modifier = Modifier.testTag("ai-settings-relogin"),
                        ) { Text("重新登录") }
                    }
                    AiSessionState.LoggedOut -> {
                        TextButton(
                            onClick = { onEvent(AiEvent.OpenLogin) },
                            enabled = state.serviceEnabled,
                            modifier = Modifier.testTag("ai-settings-login"),
                        ) { Text("登录") }
                    }
                }
            }
            if (session is AiSessionState.Active) {
                Text(
                    aiServiceCapabilitySummary(state.gate),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AiCard {
            Text("隐私与缓存", style = MaterialTheme.typography.titleMedium)
            Text(
                "每次分析都单独授权音频与可选弹幕上传；原始视频保留在手机，不会上传。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "任务快照与结果按「服务地址 + 账号 + 任务」隔离缓存；退出或切换账号后会立即清除当前界面中的旧账号任务与结果，不展示其他账号缓存。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "断网时可查看同账号已缓存结果；刷新失败不会清除当前结果。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!state.serviceEnabled) {
            AiNotice(
                "正式 AI 服务尚未获得启用授权：当前不会发起任何真实登录、上传或分析请求；普通创作不受影响。",
                tone = AiNoticeTone.Warning,
            )
        }
        AiNotice("OSS 长期密钥和 AI API Key 由服务器管理，不在客户端输入或保存。")
        if (state.fakeMode) {
            AiNotice(
                "当前为 Debug Fake 环境：登录与上传使用本地模拟，不发送真实请求；Release 构建固定使用真实服务链路。",
                tone = AiNoticeTone.Warning,
            )
        }
    }
}
