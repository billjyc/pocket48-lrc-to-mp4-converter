package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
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
            TextButton(onClick = onNew, enabled = !state.working) { Text(stringResource(R.string.template_new)) }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = inset)) {
                if (state.working) item { WorkspaceMessage(stringResource(R.string.template_working)) }
                state.error?.let { error -> item { WorkspaceMessage(error, error = true) } }
                if (!state.working && state.templates.isEmpty()) {
                    item { WorkspaceMessage(stringResource(R.string.template_empty)) }
                }
                items(state.templates, key = { it.id }, contentType = { "template" }) { template ->
                    TemplateListItem(template, loadImage, !state.working,
                        onUse = { applyId = template.id },
                        onEdit = { onEvent(CustomTemplateEvent.Open(template.id, use = false)) },
                        onAction = { action = it; targetId = template.id })
                }
            }
        }
    }
    state.templates.firstOrNull { it.id == applyId }?.let { template ->
        AlertDialog(onDismissRequest = { applyId = null },
            title = { Text(template.name) },
            text = { Text(stringResource(R.string.style_template_apply_quick_scope)) },
            confirmButton = { TextButton(onClick = {
                applyId = null
                onEvent(CustomTemplateEvent.Open(template.id, use = true))
            }) { Text(stringResource(R.string.template_apply)) } },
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
    val image = template.background.image
    val ratio = if (VideoFrameSize.isValid(image.width, image.height)) {
        VideoFrameSize.Custom(image.width, image.height).aspectLabel
    } else {
        var width = image.width
        var height = image.height
        while (height != 0) {
            val remainder = width % height
            width = height
            height = remainder
        }
        "${image.width / width}:${image.height / width}"
    }
    val used = template.lastUsedAt?.let {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
    }
    val metadataColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = WorkspaceSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            verticalAlignment = Alignment.Top,
        ) {
            if (!template.missingImage) {
                TemplateThumbnail(image, loadImage, Modifier.size(width = 64.dp, height = 48.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    template.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(ratio, style = MaterialTheme.typography.bodyMedium, color = metadataColor)
                Text(
                    if (used != null) stringResource(R.string.template_last_used, used)
                    else stringResource(R.string.template_not_used),
                    style = MaterialTheme.typography.bodyMedium,
                    color = metadataColor,
                )
                if (template.missingImage) WorkspaceMessage(stringResource(R.string.template_missing), error = true)
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small, Alignment.End),
        ) {
            TextButton(onClick = onUse, enabled = enabled && !template.missingImage) {
                Text(stringResource(R.string.template_use), maxLines = 1, softWrap = false)
            }
            TextButton(onClick = onEdit, enabled = enabled) {
                Text(stringResource(R.string.template_edit), maxLines = 1, softWrap = false)
            }
            Box {
                TextButton(onClick = { menu = true }, enabled = enabled) {
                    Text(stringResource(R.string.template_more), maxLines = 1, softWrap = false)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    LibraryAction.entries.forEach {
                        DropdownMenuItem(text = { Text(stringResource(it.label)) }, enabled = enabled,
                            onClick = { menu = false; onAction(it) })
                    }
                }
            }
        }
    }
}

private enum class LibraryAction(val label: Int) {
    Rename(R.string.template_rename), Duplicate(R.string.template_duplicate), Delete(R.string.template_delete),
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
