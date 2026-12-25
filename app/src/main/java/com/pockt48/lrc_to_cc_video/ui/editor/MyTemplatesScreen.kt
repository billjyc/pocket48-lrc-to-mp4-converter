package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.text.DateFormat
import java.util.Date

@Composable
internal fun MyTemplatesScreen(
    state: CustomTemplateUiState,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onEvent: (CustomTemplateEvent) -> Unit,
    onNew: () -> Unit,
    onBack: () -> Unit,
) {
    var applyId by rememberSaveable { mutableStateOf<String?>(null) }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    var action by rememberSaveable { mutableStateOf(LibraryAction.Rename) }
    val closeDialog = { targetId = null }
    WorkspaceScaffold(
        title = stringResource(R.string.template_library),
        onBack = onBack,
        actions = {
            if (state.templates.isNotEmpty()) {
                Button(onClick = onNew, enabled = !state.working, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(end = WorkspaceSpacing.small).heightIn(min = WorkspaceSpacing.touch)
                        .testTag("templates-new-top")) {
                    Text(stringResource(R.string.template_new_short), maxLines = 1, softWrap = false)
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            if (!state.working && state.templates.isEmpty() && state.error == null) {
                TemplatesEmpty(onNew)
                return@WorkspaceWidth
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth - inset * 2 >= 320.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(horizontal = inset, vertical = WorkspaceSpacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.working) item(span = { GridItemSpan(maxLineSpan) }) {
                        WorkspaceMessage(stringResource(R.string.template_working))
                    }
                    state.error?.let { error -> item(span = { GridItemSpan(maxLineSpan) }) {
                        WorkspaceMessage(error, error = true)
                    } }
                    items(state.templates, key = { it.id }, contentType = { "template" }) { template ->
                        TemplateListItem(template, loadImage, !state.working,
                            onUse = { applyId = template.id },
                            onEdit = { onEvent(CustomTemplateEvent.Open(template.id, use = false)) },
                            onAction = { action = it; targetId = template.id })
                    }
                    if (state.templates.isNotEmpty()) item(contentType = "new") {
                        NewTemplateCard(onNew, !state.working)
                    }
                }
            }
        }
    }
    state.templates.firstOrNull { it.id == applyId }?.let { template ->
        AlertDialog(onDismissRequest = { applyId = null },
            title = { Text(template.name) },
            text = { Text(stringResource(R.string.ue101_template_library_hint)) },
            confirmButton = { TextButton(onClick = {
                applyId = null
                onEvent(CustomTemplateEvent.Open(template.id, use = true))
            }) { Text(stringResource(R.string.ue101_template_trial)) } },
            dismissButton = { TextButton(onClick = { applyId = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    val entry = state.templates.firstOrNull { it.id == targetId }
    if (entry != null) when (action) {
        LibraryAction.Rename -> TemplateNameDialog(R.string.template_rename, entry.name, closeDialog) {
            closeDialog()
            onEvent(CustomTemplateEvent.Rename(entry.id, it))
        }
        LibraryAction.Duplicate -> TemplateNameDialog(R.string.template_duplicate,
            stringResource(R.string.template_copy_name, entry.name), closeDialog) {
            closeDialog()
            onEvent(CustomTemplateEvent.Duplicate(entry.id, it))
        }
        LibraryAction.Delete -> AlertDialog(
            onDismissRequest = closeDialog,
            title = { Text(stringResource(R.string.template_delete_title, entry.name)) },
            text = { Text(stringResource(R.string.template_delete_text)) },
            confirmButton = { TextButton(onClick = {
                closeDialog()
                onEvent(CustomTemplateEvent.Delete(entry.id))
            }) { Text(stringResource(R.string.template_delete)) } },
            dismissButton = { TextButton(onClick = closeDialog) { Text(stringResource(R.string.template_cancel)) } },
        )
    }
}

@Composable
private fun TemplateListItem(
    template: CustomVideoTemplate,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    enabled: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onAction: (LibraryAction) -> Unit,
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val ratio = template.style.size.visualAspect
    val used = template.lastUsedAt?.let {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
    }
    val metadataColor = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("template-card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = WorkspaceSpacing.small)) {
            Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (template.missingImage) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.template_missing), Modifier.padding(WorkspaceSpacing.small),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TemplateThumbnail(template, loadImage, Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        .clip(MaterialTheme.shapes.small))
                }
                Text(template.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    ratio + " · " + if (used != null) stringResource(R.string.template_last_used, used)
                    else stringResource(R.string.template_not_used),
                    style = MaterialTheme.typography.bodyMedium, color = metadataColor,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = WorkspaceSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onUse, enabled = enabled && !template.missingImage,
                    modifier = Modifier.weight(1f).heightIn(min = WorkspaceSpacing.touch),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(stringResource(R.string.template_use), maxLines = 1)
                }
                TextButton(
                    onClick = onEdit, enabled = enabled,
                    modifier = Modifier.weight(1f).heightIn(min = WorkspaceSpacing.touch),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(stringResource(R.string.template_edit), maxLines = 1)
                }
                Box {
                    Box(
                        Modifier.size(WorkspaceSpacing.touch).clip(MaterialTheme.shapes.medium)
                            .clickable(enabled = enabled, role = Role.Button) { menu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        WorkspaceGlyph(Glyph.More, stringResource(R.string.template_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        LibraryAction.entries.forEach {
                            DropdownMenuItem(text = { Text(stringResource(it.label)) },
                                enabled = enabled && (it != LibraryAction.Duplicate || !template.missingImage),
                                onClick = { menu = false; onAction(it) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewTemplateCard(onNew: () -> Unit, enabled: Boolean) {
    val stroke = MaterialTheme.colorScheme.outline
    Box(
        Modifier.fillMaxWidth().heightIn(min = 160.dp).testTag("templates-new-card")
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .drawBehind {
                drawRoundRect(stroke, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    cornerRadius = CornerRadius(8.dp.toPx()))
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onNew),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
            Text("+", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.template_new), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TemplatesEmpty(onNew: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = WorkspaceSpacing.extraLarge, vertical = WorkspaceSpacing.section)
            .testTag("templates-empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
    ) {
        Spacer(Modifier.height(WorkspaceSpacing.section))
        Text(stringResource(R.string.template_empty_title), style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.template_empty_hint), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        WorkspacePrimaryButton(stringResource(R.string.template_new), onNew, Modifier.testTag("templates-new-empty"))
    }
}

private enum class LibraryAction(val label: Int) {
    Rename(R.string.template_rename), Duplicate(R.string.template_duplicate), Delete(R.string.template_delete),
}

@Composable
internal fun TemplateThumbnail(
    template: CustomVideoTemplate,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    modifier: Modifier = Modifier,
) {
    val image = template.background?.image
    if (image != null) {
        TemplateThumbnail(image, loadImage, modifier)
    } else {
        val label = stringResource(R.string.ue101_template_solid)
        Box(modifier.background(Color(template.style.background)).semantics { contentDescription = label })
    }
}

@Composable
internal fun TemplateThumbnail(
    image: BackgroundImage,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    modifier: Modifier = Modifier,
) {
    val bitmap by rememberTemplateBitmap(image, 180, loadImage)
    Box(modifier.background(ViewerMatte)) {
        bitmap?.getOrNull()?.let {
            Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        }
    }
}
