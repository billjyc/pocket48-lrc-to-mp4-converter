package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LineError

@Composable
internal fun ExportSection(
    export: ExportState,
    exportError: String?,
    actionError: String?,
    onShareError: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.editor_share_title)
    val shareFailure = stringResource(R.string.editor_share_failed)
    if (export != ExportState.Idle || actionError != null || exportError != null) {
        Section(modifier) {
            when (export) {
                is ExportState.Working -> {
                    Text(when {
                        export.cancelling -> stringResource(R.string.editor_cancelling)
                        export.saving -> stringResource(R.string.editor_saving)
                        else -> stringResource(R.string.editor_encoding, export.progress)
                    })
                    LinearProgressIndicator(progress = { export.progress / 100f }, Modifier.fillMaxWidth())
                    OutlinedButton(
                        enabled = !export.cancelling,
                        onClick = { onCancel(export.id) },
                    ) { Text(stringResource(R.string.editor_cancel)) }
                }
                is ExportState.Saved -> {
                    Text(stringResource(R.string.editor_saved))
                    Text(export.filename)
                    OutlinedButton(onClick = {
                        val uri = Uri.parse(export.uri)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(context.contentResolver, export.filename, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        try {
                            context.startActivity(Intent.createChooser(share, shareTitle))
                        } catch (error: ActivityNotFoundException) {
                            onShareError(error.localizedMessage ?: shareFailure)
                        } catch (error: SecurityException) {
                            onShareError(error.localizedMessage ?: shareFailure)
                        }
                    }) { Text(stringResource(R.string.editor_share)) }
                }
                is ExportState.Failed -> ErrorText(export.message)
                is ExportState.Cancelled -> Text(stringResource(R.string.editor_cancelled))
                is ExportState.Interrupted -> Text(stringResource(R.string.editor_interrupted))
                ExportState.Idle -> Unit
            }
            exportError?.let { ErrorText(it) }
            actionError?.let { ErrorText(it) }
        }
    }
}

@Composable
internal fun ParseErrorsDialog(errors: List<LineError>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.editor_parse_errors)) },
        text = {
            LazyColumn {
                items(errors, key = { it.line }) { error ->
                    Text(
                        stringResource(R.string.editor_parse_error_row, error.line, error.reason),
                        Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.editor_close)) } },
    )
}

@Composable
internal fun Section(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
internal fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = MaterialTheme.colorScheme.error)
}
