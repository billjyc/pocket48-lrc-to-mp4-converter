package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage

/** D3-03：导出期间保持屏幕常亮，终态或离开界面时恢复原状态。 */
@Composable
internal fun KeepScreenOn(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        if (!active) return@DisposableEffect onDispose {}
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
}

/** D3-03：所有导出流程共用的前台运行提示。 */
@Composable
internal fun ExportForegroundNotice(modifier: Modifier = Modifier) {
    WorkspaceMessage(
        stringResource(R.string.d3_export_foreground_notice),
        modifier.testTag("export.foreground.notice"),
    )
}

/**
 * D3-03：取消确认对话框。
 * 用户确认后由调用方派发取消并等待真实停止；点击外部或“继续导出”保持当前导出。
 */
@Composable
internal fun ExportCancelDialog(
    title: String,
    message: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onContinue: () -> Unit,
    tagPrefix: String,
) {
    AlertDialog(
        onDismissRequest = onContinue,
        modifier = Modifier.testTag("$tagPrefix.dialog"),
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                modifier = Modifier.testTag("$tagPrefix.confirm"),
            ) {
                Text(
                    stringResource(R.string.d3_export_cancel_action),
                    color = if (confirmEnabled) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onContinue,
                modifier = Modifier.testTag("$tagPrefix.continue"),
            ) { Text(stringResource(R.string.d3_export_continue)) }
        },
    )
}
