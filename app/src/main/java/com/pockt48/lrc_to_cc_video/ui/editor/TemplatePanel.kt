package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate

/** 工具区内只试用、保存或选择覆盖目标。模板管理仍由首页负责。 */
@Composable
internal fun TemplatePanel(
    state: EditorUiState,
    templates: List<CustomVideoTemplate>,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onEvent: (EditorUiEvent) -> Unit,
) = TemplatePanelContent(state, templates, loadImage, onEvent, null)

@Composable
internal fun TemplatePanelContent(
    state: EditorUiState,
    templates: List<CustomVideoTemplate>,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onEvent: (EditorUiEvent) -> Unit,
    onLibrary: (() -> Unit)?,
) {
    val trial = state.trial
    val enabled = !state.savingTemplate && !state.exportInProgress && trial?.committing != true
    var naming by rememberSaveable(state.projectId, trial != null) { mutableStateOf(false) }
    var choosing by rememberSaveable(state.projectId, trial != null) { mutableStateOf(false) }
    var target by rememberSaveable(state.projectId, trial != null) { mutableStateOf<String?>(null) }
    val overwrite = choosing && templates.isNotEmpty() && trial == null
    BackHandler(enabled = overwrite) { choosing = false }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 8.dp).testTag("template-panel"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val description = when {
            trial?.error != null -> trial.error
            trial?.loading == true -> stringResource(R.string.ue101_template_loading)
            trial?.committing == true -> stringResource(R.string.ue101_template_committing)
            trial != null -> trial.description
            state.savingTemplate -> stringResource(R.string.ue101_template_saving)
            overwrite -> stringResource(R.string.ue101_template_choose_target)
            templates.isEmpty() -> stringResource(R.string.ue101_template_empty)
            else -> stringResource(R.string.ue101_template_choose)
        }
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            val largeText = LocalDensity.current.fontScale > 1.3f
            Text(
                description,
                Modifier.weight(1f).testTag("template-status").then(
                    if (largeText) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (trial?.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (largeText) 1 else 2,
            )
            if (onLibrary != null && trial == null && !overwrite) {
                TextButton(onClick = onLibrary, enabled = enabled, modifier = Modifier.testTag("template-library")) {
                    Text(stringResource(R.string.template_library), maxLines = 1)
                }
            }
        }
        LazyRow(
            Modifier.fillMaxWidth().weight(1f).testTag("template-cards"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (templates.isEmpty() && trial == null) {
                item {
                    val style = state.previewStyle
                    val thumb = Modifier.width(136.dp).fillMaxHeight().clip(MaterialTheme.shapes.medium)
                    val picture = style.customBackground
                    if (picture == null) {
                        Box(thumb.background(androidx.compose.ui.graphics.Color(style.background)))
                    } else {
                        TemplateThumbnail(picture.image, loadImage, thumb)
                    }
                }
            }
            items(templates, key = { it.id }) { template ->
                val active = template.id == trial?.id
                Surface(
                    onClick = {
                        if (overwrite) target = template.id
                        else onEvent(EditorUiEvent.PreviewTemplate(template.id))
                    },
                    enabled = enabled && (overwrite || !template.missingImage),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(if (active) 2.dp else 1.dp,
                        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.width(136.dp).fillMaxHeight().semantics { selected = active }
                        .testTag("template-card-${template.id}"),
                ) {
                    TemplateCardContent(template, loadImage)
                }
            }
        }
        if (trial != null && trial.options.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth().height(48.dp).testTag("template-size-choices")) {
                items(trial.options) { size ->
                    TextButton(
                        onClick = { onEvent(EditorUiEvent.SelectTrialSize(size)) },
                        enabled = enabled,
                        modifier = Modifier.height(48.dp).semantics { selected = trial.style?.size == size },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text(size.toString(), maxLines = 1) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (trial != null) {
                TextButton(
                    onClick = { onEvent(EditorUiEvent.CancelTrial) },
                    enabled = !trial.committing,
                    modifier = Modifier.height(48.dp).testTag("template-cancel"),
                ) { Text(stringResource(R.string.template_cancel)) }
                Button(
                    onClick = { onEvent(EditorUiEvent.ConfirmTrial) },
                    enabled = enabled && !trial.loading && trial.error == null && trial.style != null,
                    modifier = Modifier.height(48.dp).testTag("template-apply"),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) { Text(stringResource(R.string.template_apply)) }
            } else if (overwrite) {
                TextButton(onClick = { choosing = false }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.template_cancel))
                }
            } else {
                if (templates.isNotEmpty()) {
                    TextButton(
                        onClick = { choosing = true }, enabled = enabled,
                        modifier = Modifier.height(48.dp).testTag("template-overwrite"),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text(stringResource(R.string.ue101_template_overwrite), maxLines = 1) }
                }
                Button(
                    onClick = { naming = true }, enabled = enabled,
                    modifier = Modifier.height(48.dp).testTag("template-new"),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) { Text(stringResource(R.string.ue101_template_new), maxLines = 1) }
            }
        }
    }
    if (naming && trial == null) {
        TemplateNameDialog(R.string.template_save, "", { naming = false }) { name ->
            naming = false
            onEvent(EditorUiEvent.SaveVisualTemplate(null, name))
        }
    }
    if (overwrite) templates.firstOrNull { it.id == target }?.let { entry ->
        TemplateOverwriteDialog(entry.name, onClose = { target = null }) {
            target = null
            choosing = false
            onEvent(EditorUiEvent.SaveVisualTemplate(entry.id, entry.name))
        }
    }
}

@Composable
private fun TemplateCardContent(template: CustomVideoTemplate, loadImage: suspend (BackgroundImage, Int) -> Bitmap) {
    val thumb: @Composable (Modifier) -> Unit = { modifier ->
        if (template.missingImage) {
            Box(modifier.background(MaterialTheme.colorScheme.errorContainer), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.ue101_template_missing_short), maxLines = 1,
                    color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            TemplateThumbnail(template, loadImage, modifier.clip(MaterialTheme.shapes.small))
        }
    }
    val title: @Composable () -> Unit = {
        Text(template.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
        if (maxHeight >= 84.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                thumb(Modifier.weight(1f).fillMaxWidth())
                title()
            }
        } else {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                thumb(Modifier.size(48.dp))
                title()
            }
        }
    }
}

@Composable
internal fun TemplateOverwriteDialog(name: String, onClose: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(stringResource(R.string.ue101_template_overwrite_name, name),
                Modifier.horizontalScroll(rememberScrollState()), maxLines = 1)
        },
        text = { Text(stringResource(R.string.ue101_template_overwrite_hint)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("template-overwrite-confirm")) {
                Text(stringResource(R.string.ue101_template_overwrite_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose, modifier = Modifier.testTag("template-overwrite-cancel")) {
                Text(stringResource(R.string.template_cancel))
            }
        },
    )
}
