package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * D3-07 需要显式确认的 AI 恢复动作：创建结果未知时的原请求核验，或上传完成后首次创建分析任务。
 * 用户确认前不发送任何请求；确认内容由调用方按当前任务状态给出，确认事件由 ViewModel 绑定任务身份校验。
 */
@Composable
internal fun AiVerifyOriginalDialog(
    visible: Boolean,
    verifying: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = { if (!verifying) onDismiss() },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !verifying,
                modifier = Modifier.testTag("ai-verify-confirm"),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !verifying,
                modifier = Modifier.testTag("ai-verify-cancel"),
            ) { Text(cancelLabel) }
        },
    )
}
