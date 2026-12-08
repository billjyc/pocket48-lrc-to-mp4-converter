package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.launch

@Composable
internal fun ImportScreen(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onPick: () -> Unit,
    onContinue: () -> Unit,
    onTask: () -> Unit,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var clipboardEmpty by remember { mutableStateOf(false) }
    val document = state.document
    var showErrors by remember(document) { mutableStateOf(false) }
    val hasComments = state.timeline.isNotEmpty() && !state.preparingTimeline
    val readEnabled = state.canImport && state.address.isNotBlank()
    val readLink = {
        focus.clearFocus()
        onEvent(EditorUiEvent.ImportLink)
    }

    WorkspaceScaffold(
        title = stringResource(R.string.app_name),
        bottomBar = {
            Column {
                if (hasComments) {
                    Surface {
                        WorkspaceWidth { inset ->
                            WorkspacePrimaryButton(
                                stringResource(R.string.workspace_continue),
                                onClick = onContinue,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = WorkspaceSpacing.small),
                                enabled = !state.loading,
                            )
                        }
                    }
                }
                navigation()
            }
        },
    ) { padding ->
        WorkspaceWidth(modifier.fillMaxSize().padding(padding).imePadding()) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = WorkspaceSpacing.extraLarge),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.extraLarge),
            ) {
                val task = state.export
                if (task is ExportState.Working || task is ExportState.Saved ||
                    task is ExportState.Failed || task is ExportState.Interrupted || task is ExportState.Cancelled
                ) {
                    TextButton(onClick = onTask) {
                        Text(stringResource(if (task is ExportState.Working) R.string.workspace_open_task else R.string.workspace_last_export))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium)) {
                    Text(stringResource(R.string.editor_import), style = MaterialTheme.typography.headlineSmall)
                    WorkspaceMessage(stringResource(R.string.workspace_import_hint))
                    OutlinedTextField(
                        value = state.address,
                        onValueChange = {
                            clipboardEmpty = false
                            onEvent(EditorUiEvent.AddressChanged(it))
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.editor_url)) },
                        placeholder = { Text(stringResource(R.string.editor_url_example)) },
                        trailingIcon = {
                            TextButton(enabled = state.canImport, onClick = {
                                scope.launch {
                                    val text = clipboard.getClipEntry()?.clipData?.getItemAt(0)?.text?.toString()
                                    clipboardEmpty = text.isNullOrBlank()
                                    if (!text.isNullOrBlank()) onEvent(EditorUiEvent.AddressChanged(text.trim()))
                                }
                            }) { Text(stringResource(R.string.workspace_paste)) }
                        },
                        supportingText = if (state.linkError || clipboardEmpty) {
                            { Text(state.importError ?: stringResource(R.string.workspace_clipboard_empty)) }
                        } else null,
                        isError = state.linkError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (readEnabled) readLink() }),
                        enabled = state.canImport,
                    )
                    WorkspacePrimaryButton(
                        stringResource(R.string.editor_read_url), readLink, Modifier.fillMaxWidth(), readEnabled,
                    )
                    OutlinedButton(
                        enabled = state.canImport,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { focus.clearFocus(); onPick() },
                    ) { Text(stringResource(R.string.editor_pick_file)) }
                    val progress = state.importProgress
                    if (progress != null) {
                        val percent = (progress as? ImportProgress.Reading)?.percent
                        Text(
                            if (percent != null) stringResource(R.string.workspace_downloading_percent, percent)
                            else stringResource(if (progress == ImportProgress.Parsing) R.string.workspace_parsing else R.string.workspace_reading),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    if (!state.linkError) state.importError?.let { WorkspaceMessage(it, error = true) }
                }

                if (document != null) {
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
                        Text(stringResource(R.string.workspace_current_source), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.editor_imported, state.sourceName, document.comments.size))
                        document.comments.lastOrNull()?.let {
                            WorkspaceMessage(stringResource(R.string.editor_last_comment, timestamp(it.timeMs)))
                        }
                        if (document.errors.isNotEmpty()) {
                            TextButton(onClick = { showErrors = true }) {
                                Text(stringResource(R.string.editor_error_count, document.errors.size))
                            }
                        }
                    }
                }
                if (state.recentImports.isNotEmpty()) {
                    Column {
                        Text(stringResource(R.string.workspace_recent), style = MaterialTheme.typography.titleMedium)
                        for (entry in state.recentImports) {
                            ListItem(
                                headlineContent = { Text(entry.name, maxLines = 2) },
                                supportingContent = {
                                    Text(stringResource(if (entry.source is CommentSource.File)
                                        R.string.workspace_local_source else R.string.workspace_link_source))
                                },
                                trailingContent = {
                                    TextButton(
                                        enabled = state.canImport,
                                        onClick = { onEvent(EditorUiEvent.ImportRecent(entry)) },
                                    ) { Text(stringResource(R.string.workspace_reimport)) }
                                },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                            )
                        }
                    }
                }
            }
        }
    }
    if (showErrors && document != null) ParseErrorsDialog(document.errors) { showErrors = false }
}
