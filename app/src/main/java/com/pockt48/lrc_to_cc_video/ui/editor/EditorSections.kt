package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.LineError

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
