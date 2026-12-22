package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pockt48.lrc_to_cc_video.R

/**
 * D3-07 创建结果未知时的核验确认：明确说明可能产生费用，复用原幂等键与冻结参数，
 * 用户确认前不发送任何请求。
 */
@Composable
internal fun AiVerifyOriginalDialog(
    visible: Boolean,
    verifying: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = { if (!verifying) onDismiss() },
        title = { Text(stringResource(R.string.d3_ai_verify_title)) },
        text = { Text(stringResource(R.string.d3_ai_verify_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !verifying,
                modifier = Modifier.testTag("ai-verify-confirm"),
            ) { Text(stringResource(R.string.d3_ai_verify_confirm)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !verifying,
                modifier = Modifier.testTag("ai-verify-cancel"),
            ) { Text(stringResource(R.string.d3_ai_verify_cancel)) }
        },
    )
}
