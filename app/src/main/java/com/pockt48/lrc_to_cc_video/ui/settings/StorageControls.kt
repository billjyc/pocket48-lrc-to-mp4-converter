package com.pockt48.lrc_to_cc_video.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph

private const val STORAGE_PROVIDER = "com.android.externalstorage.documents"

// 选择器仅用于定位公共相册目录。发布仍通过 MediaStore，无需长期持有目录的读取权限。
internal fun albumFolder(uri: Uri): String? {
    if (uri.scheme != "content" || uri.authority != STORAGE_PROVIDER || !DocumentsContract.isTreeUri(uri)) return null
    return OutputPreferences.selectedFolder(DocumentsContract.getTreeDocumentId(uri))
}

@Composable
internal fun StorageControls(
    output: OutputPreferences,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
) {
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val folder = albumFolder(uri)
            error = if (folder == null) R.string.workspace_folder_error else null
            if (folder != null) onSelect(folder)
        }
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceGlyph(Glyph.Download, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.workspace_default_folder), style = MaterialTheme.typography.titleMedium)
            }
            Text(output.galleryPath, Modifier.testTag("settings-folder"), style = MaterialTheme.typography.titleSmall)
            WorkspaceMessage(stringResource(error ?: R.string.workspace_folder_hint), error = error != null)
            WorkspacePrimaryButton(
                stringResource(R.string.workspace_save_export_folder),
                {
                    error = null
                    try {
                        picker.launch(DocumentsContract.buildDocumentUri(STORAGE_PROVIDER, "primary:${output.galleryPath}"))
                    } catch (_: ActivityNotFoundException) {
                        error = R.string.settings_no_picker
                    }
                },
                Modifier.fillMaxWidth().testTag("settings-choose-folder"), enabled,
            )
            if (output.galleryPath != OutputPreferences().galleryPath) {
                TextButton(enabled = enabled, onClick = { error = null; onSelect(OutputPreferences.DefaultFolder) }) {
                    Text(stringResource(R.string.settings_reset_folder))
                }
            }
        }
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_covers), style = MaterialTheme.typography.titleMedium)
            WorkspaceMessage(stringResource(R.string.phase8_cache_info))
            TextButton(onClick = onClear, enabled = enabled) { Text(stringResource(R.string.phase8_clear_covers)) }
        }
    }
}
