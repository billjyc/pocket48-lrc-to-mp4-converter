package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.size
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.ui.components.CustomColorButton
import com.pockt48.lrc_to_cc_video.ui.components.parseRgbColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.ui.components.BackgroundControl
import com.pockt48.lrc_to_cc_video.ui.components.VideoDimensions
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private enum class StyleTab(@param:StringRes val label: Int) {
    Text(R.string.studio_text_motion), Picture(R.string.workspace_picture), Timing(R.string.workspace_timing),
}

private val animationOptions = listOf(150, 250, 500)

@Composable
internal fun DraftStyleScreen(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    positionMs: () -> Float,
    canPreview: Boolean,
    onEvent: (EditorUiEvent) -> Unit,
    onBack: () -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onPreview: () -> Unit,
) {
    val fields = state.styleFields
    var tab by rememberSaveable { mutableStateOf(StyleTab.Text) }
    var showPlacement by rememberSaveable { mutableStateOf(false) }
    WorkspaceScaffold(
        title = state.sourceName.ifBlank { stringResource(R.string.studio_edit_title) },
        actions = {
            TextButton(onClick = { onEvent(EditorUiEvent.ResetStyle) }) {
                Text(stringResource(R.string.workspace_reset_style))
            }
        },
        onBack = onBack,
        bottomBar = {
            WorkspaceFooter {
                WorkspacePrimaryButton(
                    stringResource(R.string.workspace_to_preview), onPreview, Modifier.fillMaxWidth(),
                    enabled = canPreview,
                )
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = inset)) {
                val twoColumns = maxWidth >= 540.dp
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(vertical = WorkspaceSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                ) {
                    Text(stringResource(R.string.studio_edit_title), style = MaterialTheme.typography.headlineMedium)
                    if (twoColumns) {
                        Row(horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.extraLarge)) {
                            DraftMonitor(state, createPreview, stringResource(R.string.studio_current_preview),
                                modifier = Modifier.weight(1f), simulate = tab != StyleTab.Picture, positionMs = positionMs)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium)) {
                                StyleInspector(fields, tab, { tab = it }, onEvent, { showPlacement = true }, onTemplate, onLibrary, loadImage)
                            }
                        }
                    } else {
                        DraftMonitor(state, createPreview, stringResource(R.string.studio_current_preview),
                            simulate = tab != StyleTab.Picture, positionMs = positionMs)
                        StyleInspector(fields, tab, { tab = it }, onEvent, { showPlacement = true }, onTemplate, onLibrary, loadImage)
                    }
                }
            }
        }
    }
    if (showPlacement) PlacementGuide { showPlacement = false }
}

@Composable
private fun StyleInspector(
    fields: EditorStyleFields,
    tab: StyleTab,
    onTab: (StyleTab) -> Unit,
    onEvent: (EditorUiEvent) -> Unit,
    onPlacement: () -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
) {
    val style = fields.style
    val change = { value: VideoStyle -> onEvent(EditorUiEvent.StyleChanged(value)) }
    SecondaryTabRow(selectedTabIndex = tab.ordinal) {
        StyleTab.entries.forEach { item ->
            Tab(selected = item == tab, onClick = { onTab(item) },
                text = { Text(stringResource(item.label)) })
        }
    }
    when (tab) {
        StyleTab.Text -> {
            CommentTextControls(style, fields.mayCropOldComments, change) {
                onEvent(EditorUiEvent.NicknameChanged(it))
            }
        }
        StyleTab.Picture -> {
            val picture = style.customBackground
            BackgroundControl(style.background, customSelected = picture != null) {
                onEvent(EditorUiEvent.SolidBackgroundChanged(it))
            }
            FilterChip(picture != null, { onTemplate(TemplateEditorAction.Region) }, label = { Text(stringResource(R.string.template_background)) })
            if (picture != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TemplateThumbnail(picture.image, loadImage, Modifier.size(width = 72.dp, height = 48.dp))
                    Text(picture.name ?: stringResource(R.string.template_background))
                }
                TextButton(onClick = { onTemplate(TemplateEditorAction.Region) }) { Text(stringResource(R.string.template_edit_region)) }
                TextButton(onClick = { onTemplate(TemplateEditorAction.Save) }) { Text(stringResource(R.string.template_save)) }
                TextButton(onClick = { onTemplate(TemplateEditorAction.Region) }) {
                    Text(stringResource(R.string.template_output_summary, style.size.toString()))
                }
                WorkspaceMessage(stringResource(R.string.template_fit_hint))
            }
            TextButton(onClick = { onTemplate(TemplateEditorAction.Pick) }) {
                Text(stringResource(if (picture == null) R.string.template_choose_image else R.string.template_replace_image))
            }
            TextButton(onClick = onLibrary) { Text(stringResource(R.string.template_library)) }
            if (picture == null && style.background == VideoStyle.GREEN && style.nickname == VideoStyle.DEFAULT_NICKNAME) {
                WorkspaceMessage(stringResource(R.string.editor_green_hint))
            }
            if (picture == null) VideoDimensions(style.size) { change(style.copy(size = it)) }
            if (picture == null) TextButton(onClick = onPlacement) {
                Text(stringResource(R.string.studio_placement))
            }
        }
        StyleTab.Timing -> {
            TimingField(fields.offsetInput, R.string.editor_offset, R.string.editor_offset_hint, fields.offsetError) {
                onEvent(EditorUiEvent.OffsetChanged(it))
            }
            TimingField(fields.durationInput, R.string.editor_duration, R.string.editor_duration_hint, fields.durationError) {
                onEvent(EditorUiEvent.DurationChanged(it))
            }
        }
    }
    fields.settingsError?.let { WorkspaceMessage(it, error = true) }
}

@Composable
internal fun CommentTextControls(
    style: VideoStyle,
    mayCrop: Boolean,
    change: (VideoStyle) -> Unit,
    onNickname: (String) -> Unit = { input -> parseRgbColor(input)?.let { change(style.copy(nickname = it)) } },
) {
    NumberSlider(R.string.editor_font, style.font, 18..40, R.string.editor_value_px) { change(style.copy(font = it)) }
    NicknameColorField(style.nickname, onChange = onNickname)
    CustomColorButton(style.bodyColor, enabled = true, label = R.string.template_body_color) { change(style.copy(bodyColor = it)) }
    Choices(R.string.template_font_family, CommentFont.entries, style.typeface, {
        stringResource(when (it) {
            CommentFont.SansSerif -> R.string.template_font_sans
            CommentFont.Serif -> R.string.template_font_serif
            CommentFont.Monospace -> R.string.template_font_mono
        })
    }) { change(style.copy(typeface = it)) }
    WorkspaceMessage(stringResource(R.string.editor_wrap_hint))
    NumberSlider(R.string.editor_visible, style.visible, 3..8, R.string.editor_value_rows) { change(style.copy(visible = it)) }
    NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) { change(style.copy(row = it)) }
    if (mayCrop) WorkspaceMessage(stringResource(R.string.editor_crop_hint))
    Choices(R.string.editor_animation, animationOptions, style.animationMs, {
        stringResource(R.string.editor_seconds, (it / 1000.0).toString())
    }) { change(style.copy(animationMs = it)) }
}

@Composable
internal fun TimingField(value: String, @StringRes label: Int, @StringRes hint: Int, error: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(if (error) R.string.workspace_invalid_time else hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = error,
        singleLine = true,
    )
}

@Composable
private fun PlacementGuide(onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.studio_placement)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().aspectRatio(16f / 9f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.studio_placement_host))
                    }
                    Column(Modifier.weight(1.25f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(colors.surfaceContainer), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.studio_placement_caption))
                        }
                        Box(Modifier.height(42.dp).fillMaxWidth().background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.studio_placement_comments), color = colors.onPrimaryContainer)
                        }
                    }
                }
                WorkspaceMessage(stringResource(R.string.studio_placement_hint))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.editor_close)) } },
    )
}
