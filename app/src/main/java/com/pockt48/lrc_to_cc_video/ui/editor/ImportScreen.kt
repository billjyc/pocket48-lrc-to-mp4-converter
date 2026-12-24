package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.saveable.rememberSaveable
import android.graphics.Bitmap
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiHomeTasksSection
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.ui.taskcenter.HomeTaskDynamicsSection
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportScreen(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onEdit: () -> Unit,
    onTask: () -> Unit,
    onHelp: () -> Unit,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onTemplates: () -> Unit,
    onNewTemplate: () -> Unit,
    templates: List<CustomVideoTemplate>,
    onApplyTemplate: (String) -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    aiState: AiWorkspaceUiState? = null,
    onAiEvent: (AiEvent) -> Unit = {},
    onOpenAi: (() -> Unit)? = null,
    onPickLocalVideo: (() -> Unit)? = null,
    taskHighlights: List<TaskRow> = emptyList(),
    onOpenTaskHighlight: ((TaskRow) -> Unit)? = null,
    onOpenTaskCenter: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var clipboardEmpty by remember { mutableStateOf(false) }
    val document = state.document
    var showErrors by remember(document) { mutableStateOf(false) }
    val hasProject = document != null && (document.comments.isNotEmpty() || state.video != null || state.currentSource is CommentSource.VideoProject)
    val readEnabled = state.canImport && state.address.isNotBlank()
    var pendingTemplate by rememberSaveable { mutableStateOf<String?>(null) }
    var renameCurrent by rememberSaveable { mutableStateOf(false) }
    var deleteCurrent by rememberSaveable(state.importRevision) { mutableStateOf(false) }
    var renameRecent by remember { mutableStateOf<RecentImport?>(null) }
    val readLink = {
        focus.clearFocus()
        onEvent(EditorUiEvent.ImportLink)
    }
    var showAllRecent by rememberSaveable { mutableStateOf(false) }
    var openedRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    val showImport = openedRevision == state.importRevision
    val templateEnabled = state.ready && !state.loading && !state.submitting && !state.awaitingPermission

    WorkspaceScaffold(
        title = stringResource(R.string.app_name),
        branded = true,
        actions = { TextButton(onClick = onHelp) { Text(stringResource(R.string.phase8_help)) } },
        bottomBar = navigation,
    ) { padding ->
        WorkspaceWidth(modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = WorkspaceSpacing.large)
                    .testTag("workspace-home-content"),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                StartCreationCard(enabled = state.canImport, onClick = { openedRevision = state.importRevision })
                if (taskHighlights.isNotEmpty() && onOpenTaskHighlight != null) {
                    HomeTaskDynamicsSection(
                        rows = taskHighlights,
                        onOpenTask = onOpenTaskHighlight,
                        onOpenTaskCenter = onOpenTaskCenter,
                    )
                }
                if (aiState != null) {
                    AiHomeTasksSection(
                        state = aiState,
                        onEvent = onAiEvent,
                        onOpenAiWorkspace = onOpenAi,
                        suppressTaskCard = taskHighlights.any { it.key.owner is TaskOwner.Ai },
                    )
                }
                if (state.loading && !showImport) {
                    ImportIndicator(state.importProgress)
                    TextButton(onClick = { onEvent(EditorUiEvent.CancelImport) }, enabled = !state.committingImport) {
                        Text(stringResource(R.string.phase8_cancel_import))
                    }
                }
                if (!showImport) state.importError?.let { WorkspaceMessage(it, error = true) }
                state.projectActionError?.let { WorkspaceMessage(it, error = true) }
                state.settingsError?.let { WorkspaceMessage(it, error = true) }
                val recent = state.recentImports.filterNot { hasProject && it.source == state.currentSource }
                val metaNow = remember(state.recentImports, state.style.size) { System.currentTimeMillis() }
                val currentEntry = state.recentImports.firstOrNull { it.source == state.currentSource }
                if (hasProject || recent.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.workspace_recent), style = MaterialTheme.typography.titleMedium)
                        if (recent.size > 2) TextButton(onClick = { showAllRecent = !showAllRecent }) {
                            Text(stringResource(if (showAllRecent) R.string.studio_hide_recents else R.string.studio_more_recents))
                        }
                    }
                    if (hasProject) {
                        StudioProjectRow(
                            name = state.sourceName,
                            source = state.currentSource,
                            onOpen = onEdit.takeUnless { state.loading || state.updatingProject },
                            actionsEnabled = state.canImport,
                            onRename = { renameCurrent = true },
                            onDelete = { deleteCurrent = true },
                            parseErrorCount = document?.errors?.size ?: 0,
                            onViewErrors = { showErrors = true },
                            meta = ProjectMetaText.subtitle(
                                currentEntry?.lastEditedAt,
                                state.style.size.aspectLabel,
                                metaNow,
                            ),
                        )
                    }
                    for (entry in if (showAllRecent) recent else recent.take(2)) {
                        key(entry.source) {
                            StudioProjectRow(
                                name = entry.displayName,
                                source = entry.source,
                                onOpen = if (state.canImport) ({ onEvent(EditorUiEvent.ImportRecent(entry)) }) else null,
                                actionsEnabled = state.canImport,
                                onRename = { renameRecent = entry },
                                onDelete = { onEvent(EditorUiEvent.DeleteRecentProject(entry.source)) },
                                meta = ProjectMetaText.entrySubtitle(entry, metaNow),
                            )
                        }
                    }
                }
                val templateList = templates.filterNot { it.missingImage }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.template_library), style = MaterialTheme.typography.titleMedium)
                    if (templates.isNotEmpty()) {
                        TextButton(onClick = onTemplates, enabled = templateEnabled) {
                            Text(stringResource(R.string.phase8_view_all))
                        }
                    }
                }
                if (templateList.isEmpty()) {
                    if (templates.isEmpty()) {
                        WorkspaceMessage(stringResource(R.string.template_empty))
                        WorkspaceMessage(stringResource(R.string.template_empty_hint))
                    } else {
                        WorkspaceMessage(stringResource(R.string.ue101_template_missing_library), error = true)
                    }
                    OutlinedButton(
                        onClick = onNewTemplate,
                        enabled = templateEnabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("template-empty-new"),
                    ) { Text(stringResource(R.string.template_new)) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
                        for (template in templateList.take(2)) {
                            key(template.id) {
                                TemplateTile(
                                    template = template,
                                    loadImage = loadImage,
                                    enabled = templateEnabled,
                                    onClick = { pendingTemplate = template.id },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (templateList.size < 2) {
                            NewTemplateTile(
                                enabled = templateEnabled,
                                onClick = onNewTemplate,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (templateList.size >= 2) {
                        OutlinedButton(onClick = onNewTemplate, enabled = templateEnabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.template_new))
                        }
                    }
                }
            }
        }
    }
    if (renameCurrent && state.document != null) {
        TemplateNameDialog(R.string.studio_rename_project, state.sourceName, { renameCurrent = false },
            nameLabel = R.string.studio_project_name) {
            renameCurrent = false
            onEvent(EditorUiEvent.RenameProject(it))
        }
    }
    if (deleteCurrent && hasProject) {
        AlertDialog(
            onDismissRequest = { deleteCurrent = false },
            title = { Text(stringResource(R.string.studio_delete_draft_title, state.sourceName)) },
            text = { Text(stringResource(R.string.studio_delete_draft_message)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteCurrent = false
                    onEvent(EditorUiEvent.DeleteCurrentProject)
                }) { Text(stringResource(R.string.studio_delete_project)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCurrent = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    renameRecent?.let { entry ->
        TemplateNameDialog(R.string.studio_rename_project, entry.displayName, { renameRecent = null },
            nameLabel = R.string.studio_project_name) {
            renameRecent = null
            onEvent(EditorUiEvent.RenameProject(it, entry.source))
        }
    }
    templates.firstOrNull { it.id == pendingTemplate && !it.missingImage }?.let { template ->
        AlertDialog(
            onDismissRequest = { pendingTemplate = null },
            title = { Text(stringResource(R.string.ue101_template_preselect_title, template.name)) },
            text = { Text(stringResource(R.string.ue101_template_preselect_hint)) },
            confirmButton = { TextButton(enabled = templateEnabled, onClick = { pendingTemplate = null; onApplyTemplate(template.id) }) {
                Text(stringResource(R.string.ue101_template_preselect))
            } },
            dismissButton = { TextButton(onClick = { pendingTemplate = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    if (showImport) {
        // 大字体下内容会超出半展开高度，直接全展开，并保留底部间距避免主按钮贴到屏幕边缘。
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { openedRevision = null }, sheetState = sheetState) {
            Column(
                Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = WorkspaceSpacing.large)
                    .padding(bottom = WorkspaceSpacing.large).testTag("import.sheet"),
            ) {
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
                    if (onPickLocalVideo != null) {
                        OutlinedButton(
                            onClick = { openedRevision = null; onPickLocalVideo() },
                            enabled = state.canImport,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("导入本地视频") }
                    }
                    if (state.loading) {
                        ImportIndicator(state.importProgress)
                        TextButton(onClick = { onEvent(EditorUiEvent.CancelImport) }, enabled = !state.committingImport) {
                            Text(stringResource(R.string.phase8_cancel_import))
                        }
                    }
                    if (!state.linkError) state.importError?.let { WorkspaceMessage(it, error = true) }
                }
            }
        }
    }
    if (showErrors && document != null) ParseErrorsDialog(document.errors) { showErrors = false }
}

/** 最近项目的稳定身份标识：同名项目用来源区分，不依赖显示名称唯一。 */
internal fun CommentSource.stableKey(): String = when (this) {
    is CommentSource.Link -> "link:$address"
    is CommentSource.File -> "file:$uri"
    is CommentSource.VideoProject -> "video:$projectId"
}

@Composable
private fun StartCreationCard(enabled: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(
            Modifier.padding(WorkspaceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        ) {
            val content = MaterialTheme.colorScheme.onPrimaryContainer
            Text(
                stringResource(R.string.home_hero_eyebrow),
                style = MaterialTheme.typography.labelLarge,
                color = content.copy(alpha = .75f),
            )
            Text(
                stringResource(R.string.creation_title),
                style = MaterialTheme.typography.headlineSmall,
                color = content,
            )
            Text(
                stringResource(R.string.home_hero_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = content.copy(alpha = .8f),
            )
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(top = WorkspaceSpacing.small / 2)
                    .heightIn(min = WorkspaceSpacing.touch),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                WorkspaceGlyph(Glyph.Add, description = null, tint = LocalContentColor.current)
                Text(stringResource(R.string.home_hero_action), Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun TemplateTile(
    template: CustomVideoTemplate,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 108.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(WorkspaceSpacing.small / 2)) {
            TemplateThumbnail(
                template,
                loadImage,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small),
            )
            Text(
                template.name,
                Modifier.padding(start = 2.dp, top = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun NewTemplateTile(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 108.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxSize().padding(WorkspaceSpacing.small),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            WorkspaceGlyph(Glyph.Add, description = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.template_new),
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
private fun StudioProjectRow(
    name: String,
    source: CommentSource?,
    onOpen: (() -> Unit)?,
    actionsEnabled: Boolean,
    onRename: () -> Unit,
    onDelete: (() -> Unit)? = null,
    parseErrorCount: Int = 0,
    onViewErrors: (() -> Unit)? = null,
    /** 「今天 14:26 · 16:9」；旧记录没有时间与比例时回退到来源类型。 */
    meta: String? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val subtitle = meta ?: when (source) {
        is CommentSource.File, is CommentSource.VideoProject -> stringResource(R.string.workspace_local_source)
        is CommentSource.Link -> stringResource(R.string.workspace_link_source)
        null -> null
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp)
                .then(if (onOpen == null) Modifier else Modifier.clickable(onClick = onOpen)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 40.dp, height = 28.dp)
                    .border(1.dp, tint, MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                WorkspaceGlyph(Glyph.Video, stringResource(R.string.video_project_placeholder), Modifier.size(16.dp), tint)
            }
            Column {
                Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null && subtitle != name) {
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = tint)
                }
            }
        }
        Box {
            IconButton(
                onClick = { showMenu = true },
                enabled = actionsEnabled,
                modifier = source?.let { Modifier.testTag("project-menu-${it.stableKey()}") } ?: Modifier,
            ) {
                WorkspaceGlyph(Glyph.More, stringResource(R.string.studio_recent_project_actions, name))
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.studio_rename)) },
                    onClick = { showMenu = false; onRename() },
                )
                if (parseErrorCount > 0 && onViewErrors != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.editor_error_count, parseErrorCount)) },
                        onClick = { showMenu = false; onViewErrors() },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.studio_delete_project)) },
                        onClick = { showMenu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun TaskSummary(task: ExportState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    if (task == ExportState.Idle) return
    val title = when (task) {
        is ExportState.Working -> taskStageLabel(task)
        is ExportState.Failed -> R.string.workspace_render_failed
        is ExportState.Cancelled -> R.string.editor_cancelled
        is ExportState.Interrupted -> R.string.phase8_interrupted
        is ExportState.Saved -> R.string.workspace_result_title
        ExportState.Idle -> return
    }
    Surface(modifier = modifier.fillMaxWidth(), onClick = onOpen, shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (task is ExportState.Working) {
                    Text(stringResource(R.string.workspace_progress_value, task.progress), color = MaterialTheme.colorScheme.primary)
                }
                Icon(painterResource(R.drawable.ic_workspace_back), null, Modifier.scale(scaleX = -1f, scaleY = 1f))
            }
            when (task) {
                is ExportState.Working -> {
                    task.projectName?.let { WorkspaceMessage(it) }
                    TaskElapsed(task)
                    LinearProgressIndicator(progress = { task.progress / 100f }, modifier = Modifier.fillMaxWidth())
                }
                is ExportState.Failed -> WorkspaceMessage(task.message, error = true)
                else -> Unit
            }
        }
    }
}
