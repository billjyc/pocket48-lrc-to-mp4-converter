package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.saveable.rememberSaveable
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportScreen(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onPick: () -> Unit,
    onEdit: () -> Unit,
    onPreview: () -> Unit,
    onGenerate: () -> Unit,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    onTask: () -> Unit,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onTemplates: (() -> Unit)? = null,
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

    var showAllRecent by rememberSaveable { mutableStateOf(false) }
    var openedRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    val showImport = openedRevision == state.importRevision

    WorkspaceScaffold(
        title = stringResource(R.string.studio_brand),
        branded = true,
        actions = {
            if (hasComments) TextButton(onClick = { openedRevision = state.importRevision }, enabled = state.canImport) {
                Text(stringResource(R.string.studio_import))
            }
        },
        bottomBar = {
            Column {
                WorkspaceFooter(includeNavigationInset = false) {
                    WorkspacePrimaryButton(
                        stringResource(if (hasComments) R.string.studio_generate else R.string.studio_import),
                        onClick = if (hasComments) onGenerate else ({ openedRevision = state.importRevision }),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = if (hasComments) state.canExport else state.canImport,
                    )
                }
                navigation()
            }
        },
    ) { padding ->
        WorkspaceWidth(modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                Text(stringResource(R.string.studio_workspace), style = MaterialTheme.typography.headlineMedium)
                if (onTemplates != null) TextButton(onClick = onTemplates, enabled = state.ready && !state.submitting && !state.awaitingPermission) {
                    Text(stringResource(R.string.template_library))
                }
                val task = state.export
                if (task is ExportState.Working) {
                    TextButton(onClick = onTask) {
                        Text(stringResource(R.string.workspace_open_task))
                    }
                }
                if (state.loading && !showImport) ImportIndicator(state.importProgress)
                if (!showImport) state.importError?.let { WorkspaceMessage(it, error = true) }
                val recent = state.recentImports.filter { it.source != state.currentSource }
                if (document != null || recent.isNotEmpty()) {
                    val visibleRecent = if (document == null) 2 else 1
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.workspace_recent), style = MaterialTheme.typography.titleMedium)
                            if (recent.size > visibleRecent) TextButton(onClick = { showAllRecent = !showAllRecent }) {
                                Text(stringResource(if (showAllRecent) R.string.studio_hide_recents else R.string.studio_more_recents))
                            }
                        }
                        if (document != null) {
                            StudioProjectRow(state.sourceName,
                                stringResource(R.string.editor_imported, stringResource(R.string.workspace_current_source),
                                    document.comments.size), selected = true,
                                onOpen = if (hasComments) onEdit else null)
                        }
                        val entries = if (showAllRecent) recent else recent.take(visibleRecent)
                        for (entry in entries) {
                            if (document != null || entry != entries.first()) HorizontalDivider()
                            val sourceLabel = stringResource(if (entry.source is CommentSource.File)
                                R.string.workspace_local_source else R.string.workspace_link_source)
                            StudioProjectRow(entry.name, sourceLabel, selected = false,
                                onOpen = if (state.canImport) ({ onEvent(EditorUiEvent.ImportRecent(entry)) }) else null)
                        }
                        if (document != null && document.errors.isNotEmpty()) TextButton(onClick = { showErrors = true }) {
                            Text(stringResource(R.string.editor_error_count, document.errors.size))
                        }
                    }
                }
                if (hasComments) {
                    DraftMonitor(state, createPreview, stringResource(R.string.studio_current_preview),
                        Modifier.clickable(onClick = onPreview))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.studio_project_parameters), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onEdit) { Text(stringResource(R.string.studio_edit)) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioStat(stringResource(R.string.studio_output_canvas),
                            state.style.size.toString(), Modifier.weight(1.2f))
                        StudioStat(stringResource(R.string.studio_aspect), state.style.size.aspectLabel, Modifier.weight(.8f))
                        val solidOrTemplate = state.style.customBackground?.let {
                            it.name ?: stringResource(R.string.template_background)
                        } ?: backgroundLabel(state.style.background)
                        StudioStat(stringResource(R.string.editor_background), solidOrTemplate, Modifier.weight(1f))
                    }
                } else {
                    WorkspaceMessage(stringResource(R.string.studio_import_hint))
                    Box(Modifier.fillMaxWidth().height(136.dp).background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant), contentAlignment = Alignment.Center) {
                        WorkspaceMessage(stringResource(R.string.studio_canvas_empty))
                    }
                }
                if (task != ExportState.Idle && task !is ExportState.Working) {
                    TextButton(onClick = onTask) { Text(stringResource(R.string.workspace_last_export)) }
                }
            }
        }
    }
    if (showImport) {
        ModalBottomSheet(onDismissRequest = { openedRevision = null }) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = WorkspaceSpacing.large)) {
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
                    if (state.loading) ImportIndicator(state.importProgress)
                    if (!state.linkError) state.importError?.let { WorkspaceMessage(it, error = true) }
                }
            }
        }
    }
    if (showErrors && document != null) ParseErrorsDialog(document.errors) { showErrors = false }
}

@Composable
private fun ImportIndicator(progress: ImportProgress?) {
    val percent = (progress as? ImportProgress.Reading)?.percent
    val message = when {
        percent != null -> stringResource(R.string.workspace_downloading_percent, percent)
        progress == ImportProgress.Parsing -> stringResource(R.string.workspace_parsing)
        else -> stringResource(R.string.workspace_reading)
    }
    Text(message, style = MaterialTheme.typography.labelLarge)
    if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun StudioProjectRow(name: String, subtitle: String, selected: Boolean, onOpen: (() -> Unit)?) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (onOpen == null) Modifier else Modifier.clickable(onClick = onOpen))
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(27.dp).height(30.dp).border(1.dp, tint, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center) {
            Text("LRC", color = tint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
        }
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onOpen != null) Icon(painterResource(R.drawable.ic_workspace_back), null,
            modifier = Modifier.scale(scaleX = -1f, scaleY = 1f), tint = tint)
    }
}

@Composable
private fun StudioStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
