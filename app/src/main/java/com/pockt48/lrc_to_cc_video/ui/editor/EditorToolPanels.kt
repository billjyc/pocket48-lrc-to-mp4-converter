package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.ColorSample
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.VideoDimensions
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceColorDialog
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.formatRgbColor
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte

internal enum class Palette(@param:StringRes val title: Int, val nickname: Int, val body: Int) {
    Gold(R.string.workbench_gold, 0xFFFFD477.toInt(), 0xFFFFF3DE.toInt()),
    Peach(R.string.workbench_peach, 0xFFFFB78A.toInt(), 0xFFFFF5E6.toInt()),
    Champagne(R.string.workbench_champagne, 0xFFEBD39B.toInt(), 0xFFF5E9D6.toInt()),
    Pink(R.string.workbench_pink, 0xFFFFB8CF.toInt(), 0xFFFFF4E8.toInt()),
    Mint(R.string.workbench_mint, 0xFFA8E6CF.toInt(), 0xFFFFFFFF.toInt()),
    Forest(R.string.workbench_forest, VideoStyle.DEFAULT_NICKNAME, VideoStyle.DEFAULT_BODY_COLOR),
}

@Composable
internal fun StyleTool(style: VideoStyle, onEvent: (EditorUiEvent) -> Unit) {
    var precise by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var bodyPicker by rememberSaveable { mutableStateOf(false) }
    val selected = Palette.entries.firstOrNull { it.nickname == style.nickname && it.body == style.bodyColor }
    ToolLabel(R.string.workbench_palettes, stringResource(selected?.title ?: R.string.workbench_custom_palette))
    val sampleBackground = Color(style.background).takeIf {
        style.customBackground == null && it.luminance() < .15f
    } ?: ViewerMatte
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pairs = if (maxWidth < 300.dp) Palette.entries.chunked(1) else Palette.entries.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pairs.forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { palette ->
                        PaletteCard(palette, selected == palette, sampleBackground,
                            onSelect = { onEvent(EditorUiEvent.PaletteChanged(palette.nickname, palette.body)) },
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
    ToolLabel(R.string.editor_font, stringResource(R.string.editor_value_px, style.font))
    val fontSizes = listOf(22, 26, 34)
    Choices(R.string.workbench_exact_font, fontSizes + 0, style.font.takeIf { it in fontSizes } ?: 0, {
        stringResource(when (it) {
            22 -> R.string.workbench_small
            26 -> R.string.workbench_standard
            34 -> R.string.workbench_large
            else -> R.string.workbench_exact_font
        })
    }, showLabel = false) {
        if (it == 0) precise = !precise
        else onEvent(EditorUiEvent.StyleChanged(style.copy(font = it)))
    }
    if (precise || style.font !in fontSizes) {
        NumberSlider(R.string.editor_font, style.font, 18..40, R.string.editor_value_px) {
            onEvent(EditorUiEvent.StyleChanged(style.copy(font = it)))
        }
        WorkspaceMessage(stringResource(R.string.workbench_reference_size))
    }
    ToolRow(stringResource(R.string.workbench_custom_style), expanded = advanced) { advanced = !advanced }
    if (advanced) {
        NicknameColorField(style.nickname, showValue = true) { onEvent(EditorUiEvent.NicknameChanged(it)) }
        ToolRow(stringResource(R.string.template_body_color), formatRgbColor(style.bodyColor)) { bodyPicker = true }
        Choices(R.string.template_font_family, CommentFont.entries, style.typeface, {
            stringResource(when (it) {
                CommentFont.SansSerif -> R.string.template_font_sans
                CommentFont.Serif -> R.string.template_font_serif
                CommentFont.Monospace -> R.string.template_font_mono
            })
        }) { onEvent(EditorUiEvent.StyleChanged(style.copy(typeface = it))) }
    }
    if (bodyPicker) WorkspaceColorDialog(style.bodyColor, R.string.template_body_color, { bodyPicker = false }) {
        onEvent(EditorUiEvent.StyleChanged(style.copy(bodyColor = it)))
    }
}

@Composable
private fun PaletteCard(
    palette: Palette,
    selected: Boolean,
    background: Color,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val name = stringResource(R.string.workbench_palette_example_name)
    val body = stringResource(R.string.workbench_palette_example_body)
    Surface(modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect),
        shape = MaterialTheme.shapes.medium, color = scheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outlineVariant)) {
        Column(Modifier.heightIn(min = 58.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(palette.title), style = MaterialTheme.typography.labelLarge)
                if (selected) ChoiceCheck()
            }
            Text(buildAnnotatedString {
                withStyle(SpanStyle(color = Color(palette.nickname), fontWeight = FontWeight.Bold)) { append(name) }
                withStyle(SpanStyle(color = Color(palette.body))) { append(body) }
            }, Modifier.fillMaxWidth().background(background, MaterialTheme.shapes.small).padding(horizontal = 4.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun LayoutTool(
    fields: EditorStyleFields, onEvent: (EditorUiEvent) -> Unit, onTemplate: (TemplateEditorAction) -> Unit,
    pendingImage: Boolean, onChoose: () -> Unit,
) {
    val style = fields.style
    var advanced by rememberSaveable { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    ToolRow(stringResource(R.string.workbench_region),
        if (style.customBackground != null) stringResource(R.string.workbench_region_applied) else null) {
        if (style.customBackground != null) onTemplate(TemplateEditorAction.Region)
        else if (pendingImage) onChoose()
        else guide = true
    }
    NumberSlider(R.string.workbench_visible, style.visible, 3..8, R.string.workbench_visible_value) {
        onEvent(EditorUiEvent.StyleChanged(style.copy(visible = it)))
    }
    WorkspaceMessage(stringResource(R.string.workbench_visible_help))
    ToolLabel(R.string.workbench_spacing, stringResource(R.string.editor_value_px, style.row))
    Choices(R.string.workbench_spacing, listOf(48, 68, 88), style.row, {
        stringResource(when (it) {
            48 -> R.string.workbench_tight
            68 -> R.string.workbench_comfortable
            else -> R.string.workbench_loose
        })
    }, showLabel = false) { onEvent(EditorUiEvent.StyleChanged(style.copy(row = it))) }
    ToolLabel(R.string.workbench_speed, stringResource(R.string.editor_seconds, (style.animationMs / 1000.0).toString()))
    Choices(R.string.workbench_speed, listOf(500, 250, 150), style.animationMs, {
        stringResource(when (it) {
            500 -> R.string.workbench_gentle
            250 -> R.string.workbench_standard
            else -> R.string.workbench_fast
        })
    }, showLabel = false) { onEvent(EditorUiEvent.StyleChanged(style.copy(animationMs = it))) }
    ToolRow(stringResource(R.string.workbench_exact_layout), expanded = advanced) { advanced = !advanced }
    if (advanced) {
        NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) {
            onEvent(EditorUiEvent.StyleChanged(style.copy(row = it)))
        }
        WorkspaceMessage(stringResource(R.string.workbench_reference_size))
        Choices(R.string.editor_animation, listOf(150, 250, 500), style.animationMs, {
            stringResource(R.string.editor_seconds, (it / 1000.0).toString())
        }) { onEvent(EditorUiEvent.StyleChanged(style.copy(animationMs = it))) }
    }
    if (fields.mayCropOldComments) WorkspaceMessage(stringResource(R.string.editor_crop_hint))
    WorkspaceMessage(stringResource(R.string.editor_wrap_hint))
    if (guide) PlacementGuide { guide = false }
}

private enum class BackgroundMode(@param:StringRes val label: Int) {
    Picture(R.string.workbench_picture), Green(R.string.editor_green), Blue(R.string.editor_blue), Solid(R.string.workbench_solid),
}

@Composable
internal fun BackgroundTool(
    style: VideoStyle,
    pendingImage: Boolean,
    onPicture: () -> Unit,
    onSolid: (Int) -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
) {
    var colorPicker by rememberSaveable { mutableStateOf(false) }
    val picture = style.customBackground
    val mode = when {
        picture != null || pendingImage -> BackgroundMode.Picture
        style.background == VideoStyle.GREEN -> BackgroundMode.Green
        style.background == VideoStyle.BLUE -> BackgroundMode.Blue
        else -> BackgroundMode.Solid
    }
    val solidColor = style.background.takeUnless { it == VideoStyle.GREEN || it == VideoStyle.BLUE } ?: 0xFF244255.toInt()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val modes = BackgroundMode.entries.chunked(if (maxWidth < 300.dp) 2 else 4)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { option ->
                        val selected = mode == option
                        val scheme = MaterialTheme.colorScheme
                        Surface(Modifier.weight(1f).selectable(selected, role = Role.RadioButton, onClick = {
                            when (option) {
                                BackgroundMode.Picture -> onPicture()
                                BackgroundMode.Green -> onSolid(VideoStyle.GREEN)
                                BackgroundMode.Blue -> onSolid(VideoStyle.BLUE)
                                BackgroundMode.Solid -> colorPicker = true
                            }
                        }), color = if (selected) scheme.primaryContainer else scheme.surfaceContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outline)) {
                            Column(Modifier.heightIn(min = 56.dp).padding(horizontal = 3.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                when (option) {
                                    BackgroundMode.Picture -> if (picture == null) WorkspaceGlyph(Glyph.Picture, null, Modifier.size(20.dp))
                                        else TemplateThumbnail(picture.image, loadImage, Modifier.size(28.dp, 20.dp))
                                    BackgroundMode.Green -> ColorSample(VideoStyle.GREEN)
                                    BackgroundMode.Blue -> ColorSample(VideoStyle.BLUE)
                                    BackgroundMode.Solid -> ColorSample(solidColor)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (selected) ChoiceCheck(Modifier.size(12.dp))
                                    Text(stringResource(option.label), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    when (mode) {
        BackgroundMode.Picture -> {
            if (picture == null) {
                Text(stringResource(R.string.workbench_picture_empty), style = MaterialTheme.typography.titleMedium)
                WorkspaceMessage(stringResource(R.string.workbench_pick_help))
            } else {
                val ratio = picture.image.width.toFloat() / picture.image.height
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TemplateThumbnail(picture.image, loadImage, Modifier.size(76.dp, 48.dp))
                    Column {
                        Text(picture.name ?: stringResource(R.string.template_background), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.workbench_picture_ratio, pictureAspect(ratio)),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ onTemplate(TemplateEditorAction.Pick) }, Modifier.weight(1f)) {
                    Text(stringResource(if (picture == null) R.string.template_choose_image else R.string.template_replace_image))
                }
                OutlinedButton(onLibrary, Modifier.weight(1f)) { Text(stringResource(R.string.template_library)) }
            }
            if (picture != null) {
                WorkspaceMessage(stringResource(R.string.workbench_replace_help))
                ToolRow(stringResource(R.string.template_edit_region)) { onTemplate(TemplateEditorAction.Region) }
                ToolRow(stringResource(R.string.workbench_save_template)) { onTemplate(TemplateEditorAction.Save) }
            }
        }
        BackgroundMode.Solid -> ToolRow(stringResource(R.string.workbench_solid_color), formatRgbColor(style.background)) {
            colorPicker = true
        }
        BackgroundMode.Green -> if (style.nickname == VideoStyle.DEFAULT_NICKNAME) {
            WorkspaceMessage(stringResource(R.string.editor_green_hint))
        }
        BackgroundMode.Blue -> Unit
    }
    if (colorPicker) WorkspaceColorDialog(solidColor, R.string.workbench_solid_color, { colorPicker = false }, onSolid)
}

private fun pictureAspect(ratio: Float): String = when {
    kotlin.math.abs(ratio - 16f / 9f) < .005f -> "16:9"
    kotlin.math.abs(ratio - 9f / 16f) < .005f -> "9:16"
    else -> String.format(java.util.Locale.ROOT, "%.2f:1", ratio)
}

@Composable
internal fun TimeTool(state: EditorUiState, onEvent: (EditorUiEvent) -> Unit, onReplay: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    val editing = custom || state.durationInput.isNotBlank()
    ToolLabel(R.string.workbench_duration, timestamp(state.durationMs))
    Choices(R.string.workbench_duration, listOf(false, true), editing, {
        stringResource(if (it) R.string.workbench_time_custom else R.string.workbench_time_auto)
    }, showLabel = false) {
        custom = it
        if (!it) onEvent(EditorUiEvent.DurationChanged(""))
        else if (state.durationInput.isEmpty()) onEvent(EditorUiEvent.DurationChanged(secondsInput(state.durationMs.toInt())))
    }
    if (editing) TimingField(state.durationInput, R.string.editor_duration, R.string.editor_duration_hint, state.durationError) {
        onEvent(EditorUiEvent.DurationChanged(it))
    } else WorkspaceMessage(stringResource(R.string.editor_duration_hint))
    TimingField(state.offsetInput, R.string.editor_offset, R.string.workbench_offset_help, state.offsetError) {
        onEvent(EditorUiEvent.OffsetChanged(it))
    }
    if (state.hasCommentsBeyondDuration) WorkspaceMessage(stringResource(R.string.editor_beyond_duration))
    ToolRow(stringResource(R.string.workbench_sync), onClick = onReplay)
}

@Composable
internal fun OutputTool(style: VideoStyle, result: WorkspaceOutput?, onSelect: (VideoFrameSize) -> Unit) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    val current = result?.takeIf { it.selected == style.size && it.image == style.customBackground?.image }
    ToolLabel(R.string.editor_resolution, style.size.toString())
    if (current == null) {
        WorkspaceMessage(stringResource(R.string.workbench_loading_sizes))
    } else if (current.failed) {
        WorkspaceMessage(stringResource(R.string.workbench_sizes_failed), error = true)
    } else {
        val suggested = if (style.customBackground == null) {
            ((style.size as? VideoSize) ?: VideoSize.MEDIUM).aspect.sizes
        } else current.recommended
        val options = suggested.filter { it in current.supported }
        if (style.size !in current.supported) WorkspaceMessage(stringResource(R.string.workbench_unsupported_size), error = true)
        if (options.isEmpty()) WorkspaceMessage(stringResource(R.string.workbench_no_sizes))
        options.forEach { size ->
            val title = when (size) {
                VideoSize.LANDSCAPE_MEDIUM -> R.string.workbench_720
                VideoSize.LANDSCAPE_LARGE -> R.string.workbench_1080
                else -> null
            }
            OutputSizeOption(size, title?.let { stringResource(it) }, style.size == size) { onSelect(size) }
        }
    }
    ToolRow(stringResource(R.string.workbench_other_sizes), expanded = advanced) { advanced = !advanced }
    if (advanced) VideoDimensions(style.size, supported = current?.takeUnless { it.failed }?.supported, onSelect = onSelect)
    ToolRow(stringResource(R.string.workbench_frame_rate), "${VideoStyle.FPS} FPS", onClick = null)
    ToolRow(stringResource(R.string.workbench_format), "MP4 · H.264", onClick = null)
    ToolRow(stringResource(R.string.workbench_audio), stringResource(R.string.workbench_no_audio), onClick = null)
}

@Composable
private fun OutputSizeOption(size: VideoFrameSize, title: String?, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium, color = scheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outlineVariant)) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selected) ChoiceCheck()
            Text(title ?: size.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (title != null) Text(size.toString(), style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
        }
    }
}
