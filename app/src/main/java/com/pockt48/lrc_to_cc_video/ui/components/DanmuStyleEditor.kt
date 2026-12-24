package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.pockt48.lrc_to_cc_video.ui.editor.StyleTab
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.editor.ChoiceCheck
import kotlin.math.roundToInt

internal enum class DanmuPalette(@param:StringRes val title: Int, val nickname: Int, val body: Int) {
    Gold(R.string.workbench_gold, 0xFFFFD477.toInt(), 0xFFFFF3DE.toInt()),
    Peach(R.string.workbench_peach, 0xFFFFB78A.toInt(), 0xFFFFF5E6.toInt()),
    Champagne(R.string.workbench_champagne, 0xFFEBD39B.toInt(), 0xFFF5E9D6.toInt()),
    Pink(R.string.workbench_pink, 0xFFFFB8CF.toInt(), 0xFFFFF4E8.toInt()),
    Mint(R.string.workbench_mint, 0xFFA8E6CF.toInt(), 0xFFFFFFFF.toInt()),
    Forest(R.string.workbench_forest, VideoStyle.DEFAULT_NICKNAME, VideoStyle.DEFAULT_BODY_COLOR);

    companion object {
        fun matching(style: DanmuTextStyle) = entries.firstOrNull {
            it.nickname == style.nicknameColor && it.body == style.messageColor
        }
    }
}

private enum class TextTarget(@param:StringRes val label: Int, @param:StringRes val pickerLabel: Int) {
    Nickname(R.string.style_nickname, R.string.style_custom_nickname),
    Message(R.string.style_message, R.string.style_custom_message);

    fun color(style: DanmuTextStyle) = if (this == Nickname) style.nicknameColor else style.messageColor
    fun format(style: DanmuTextStyle) = if (this == Nickname) style.nicknameFormat else style.messageFormat
}

private enum class FormatOption(@param:StringRes val label: Int, val glyph: String) {
    Bold(R.string.style_bold, "B"), Italic(R.string.style_italic, "I"), Underline(R.string.style_underline, "U");

    fun isActive(format: TextFormat) = when (this) {
        Bold -> format.bold
        Italic -> format.italic
        Underline -> format.underline
    }

    fun toggle(format: TextFormat) = when (this) {
        Bold -> format.copy(bold = !format.bold)
        Italic -> format.copy(italic = !format.italic)
        Underline -> format.copy(underline = !format.underline)
    }
}

private val standardColors = listOf(
    0xFFFFD477, 0xFFFFB78A, 0xFFC8DF78, 0xFF81CDF4, 0xFFFFB8CF,
    0xFFFFF3DE, 0xFFFFFFFF, 0xFFB9ADFF, 0xFFA8E6CF, 0xFFE4E9E1,
).map(Long::toInt)

internal enum class DanmuStyleSection { Presets, Font, Color }

@Composable
internal fun DanmuStyleEditor(
    style: DanmuTextStyle,
    onStyleChange: (DanmuTextStyle) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    section: DanmuStyleSection? = null,
) {
    var target by rememberSaveable { mutableStateOf(TextTarget.Nickname) }
    var colorPicker by rememberSaveable { mutableStateOf<TextTarget?>(null) }
    var exactSize by rememberSaveable { mutableStateOf(false) }
    var recentColors by rememberSaveable { mutableStateOf(intArrayOf()) }
    val activeColor = target.color(style)
    val setColor: (TextTarget, Int) -> Unit = { destination, color ->
        onStyleChange(if (destination == TextTarget.Nickname) style.copy(nicknameColor = color) else style.copy(messageColor = color))
        recentColors = (listOf(color) + recentColors.toList()).distinct().take(6).toIntArray()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (section == null || section == DanmuStyleSection.Presets) {
            PalettePicker(style, enabled) { onStyleChange(style.copy(nicknameColor = it.nickname, messageColor = it.body)) }
        }
        if (section == null || section == DanmuStyleSection.Font) {
            GroupTitle(R.string.style_size_and_font, separate = section == null)
            val sizes = listOf(22, 26, 34)
            Choices(R.string.editor_font, sizes, style.fontSizePx, {
                stringResource(when (it) {
                    22 -> R.string.workbench_small
                    26 -> R.string.workbench_standard
                    else -> R.string.workbench_large
                })
            }, enabled = enabled, showLabel = false) { onStyleChange(style.copy(fontSizePx = it)) }
            val sizeLabel = stringResource(R.string.editor_font)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceSlider(style.fontSizePx.toFloat(), {
                    onStyleChange(style.copy(fontSizePx = it.roundToInt()))
                }, DanmuTextStyle.FontSizeRange.first.toFloat()..DanmuTextStyle.FontSizeRange.last.toFloat(),
                    Modifier.weight(1f).semantics { contentDescription = sizeLabel }, enabled)
                OutlinedButton(onClick = { exactSize = true }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.editor_value_px, style.fontSizePx))
                }
            }
            Choices(R.string.template_font_family, CommentFont.entries, style.family, {
                stringResource(when (it) {
                    CommentFont.SansSerif -> R.string.template_font_sans
                    CommentFont.Serif -> R.string.template_font_serif
                    CommentFont.Monospace -> R.string.template_font_mono
                })
            }, enabled = enabled) { onStyleChange(style.copy(family = it)) }
        }

        if (section == null || section == DanmuStyleSection.Color) {
            GroupTitle(R.string.style_color_and_format, separate = section == null)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextTarget.entries.forEach { option ->
                    val selected = option == target
                    val label = stringResource(option.label)
                    val summary = FormatOption.entries.filter { it.isActive(option.format(style)) }
                        .map { stringResource(it.label) }.joinToString(" · ").ifBlank { stringResource(R.string.style_regular) }
                    ChoiceSurface(Modifier.weight(1f).heightIn(min = 65.dp).fillMaxHeight()
                        .testTag("editor-target-${option.name}")
                        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = { target = option }), selected) {
                        Column(Modifier.fillMaxWidth().padding(start = 10.dp, top = 9.dp, bottom = 9.dp, end = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ColorDot(option.color(style), sizeDp = 14)
                                Text(label, style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            }
                            Text("${formatRgbColor(option.color(style))} · $summary",
                                style = MaterialTheme.typography.labelMedium,
                                color = LocalContentColor.current.copy(alpha = 0.75f))
                        }
                        if (selected) {
                            ChoiceCheck(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp))
                        }
                    }
                }
            }
            Text(stringResource(R.string.style_editing_target, stringResource(target.label), formatRgbColor(activeColor)),
                style = MaterialTheme.typography.bodySmall)
            StyleSwatches((standardColors + activeColor + recentColors.toList()).distinct(), activeColor, enabled,
                onPick = { setColor(target, it) }, onCustom = { colorPicker = target })
            FormatToolbar(target.format(style), enabled) { format ->
                onStyleChange(if (target == TextTarget.Nickname) style.copy(nicknameFormat = format) else style.copy(messageFormat = format))
            }
        }
    }
    if (exactSize) FontSizeDialog(style.fontSizePx, { exactSize = false }) { onStyleChange(style.copy(fontSizePx = it)) }
    colorPicker?.let { destination ->
        WorkspaceColorDialog(destination.color(style), destination.pickerLabel, { colorPicker = null },
            recentColors.toList()) { setColor(destination, it) }
    }
}

/** 独立设置页继续使用完整编辑器。工作台各页至多占三行。 */
@Composable
internal fun WorkspaceTextStyle(
    style: DanmuTextStyle,
    tab: StyleTab,
    enabled: Boolean,
    onChange: (DanmuTextStyle) -> Unit,
    onApplyDefaults: () -> Unit,
    onSaveDefaults: (() -> Unit)?,
) {
    var target by rememberSaveable { mutableStateOf(TextTarget.Nickname) }
    var recent by rememberSaveable { mutableStateOf(intArrayOf()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (tab == StyleTab.Presets) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DanmuPalette.entries.forEach { palette ->
                val selected = DanmuPalette.matching(style) == palette
                ChoiceSurface(
                    Modifier.height(48.dp).testTag("editor-preset-" + palette.name)
                        .selectable(selected, enabled, Role.RadioButton) {
                            onChange(style.copy(nicknameColor = palette.nickname, messageColor = palette.body))
                        },
                    selected, enabled,
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ColorDot(palette.nickname)
                        ColorDot(palette.body)
                        Text(stringResource(palette.title), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        TextButton(onClick = onApplyDefaults, modifier = Modifier.height(48.dp), enabled = enabled) {
            Text(stringResource(R.string.style_apply_defaults), style = MaterialTheme.typography.labelLarge)
        }
        if (onSaveDefaults != null) {
            TextButton(onClick = onSaveDefaults, modifier = Modifier.height(48.dp), enabled = enabled) {
                Text(stringResource(R.string.style_make_default), style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextTarget.entries.forEach { item ->
            val selected = target == item
            ChoiceSurface(
                Modifier.weight(1f).height(48.dp).testTag("editor-target-" + item.name)
                    .selectable(selected, enabled, Role.RadioButton) { target = item },
                selected, enabled,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ColorDot(item.color(style))
                    Text(stringResource(item.label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (tab == StyleTab.Format) {
        FormatToolbar(target.format(style), enabled, horizontal = true) { format ->
            onChange(
                if (target == TextTarget.Nickname) style.copy(nicknameFormat = format)
                else style.copy(messageFormat = format),
            )
        }
        return
    }
    val active = target.color(style)
    val selectColor: (Int) -> Unit = { color ->
        onChange(
            if (target == TextTarget.Nickname) style.copy(nicknameColor = color)
            else style.copy(messageColor = color),
        )
        recent = (listOf(color) + recent.toList()).distinct().take(6).toIntArray()
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()) {
        (standardColors + active).distinct().forEach { color ->
            WorkspaceSwatch(color, active, enabled, selectColor)
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { picking = true }, enabled = enabled, modifier = Modifier.height(48.dp)) {
            Text(stringResource(R.string.style_custom_color), style = MaterialTheme.typography.labelMedium)
        }
        Text(formatRgbColor(active), style = MaterialTheme.typography.labelMedium)
        recent.forEach { color -> WorkspaceSwatch(color, active, enabled, selectColor) }
    }
    if (picking) {
        WorkspaceColorDialog(active, target.pickerLabel, { picking = false }, recent.toList(), selectColor)
    }
}

@Composable
private fun WorkspaceSwatch(color: Int, active: Int, enabled: Boolean, selectColor: (Int) -> Unit) {
    Box(
        Modifier.size(48.dp).selectable(color == active, enabled, Role.RadioButton) { selectColor(color) }
            .semantics { contentDescription = formatRgbColor(color) },
        contentAlignment = Alignment.Center,
    ) { ColorDot(color, color == active, 28) }
}

@Composable
private fun PalettePicker(style: DanmuTextStyle, enabled: Boolean, onSelect: (DanmuPalette) -> Unit) {
    val selected = DanmuPalette.matching(style)
    GroupTitle(R.string.workbench_palettes)
    Text(stringResource(selected?.title ?: R.string.workbench_custom_palette), style = MaterialTheme.typography.labelMedium)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val exampleName = stringResource(R.string.workbench_palette_example_name)
        val exampleBody = stringResource(R.string.workbench_palette_example_body)
        val count = if (maxWidth >= 345.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DanmuPalette.entries.chunked(count).forEach { group ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { palette ->
                        val active = selected == palette
                        ChoiceSurface(Modifier.weight(1f).heightIn(min = 94.dp).fillMaxHeight()
                            .testTag("editor-preset-${palette.name}")
                            .selectable(active, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(palette) }), active) {
                            Column(Modifier.fillMaxWidth().padding(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(buildAnnotatedString {
                                    withStyle(SpanStyle(color = Color(palette.nickname), fontWeight = FontWeight.Bold)) {
                                        append(exampleName.trimEnd())
                                    }
                                    append('\n')
                                    withStyle(SpanStyle(color = Color(palette.body))) { append(exampleBody.trim()) }
                                }, Modifier.fillMaxWidth().background(Color(0xFF302922), MaterialTheme.shapes.small)
                                    .padding(horizontal = 5.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelMedium)
                                Text(stringResource(palette.title), Modifier.fillMaxWidth().padding(end = 18.dp),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (active) {
                                ChoiceCheck(Modifier.align(Alignment.BottomEnd).padding(end = 7.dp, bottom = 7.dp))
                            }
                        }
                    }
                    repeat(count - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun StyleSwatches(
    colors: List<Int>, selected: Int, enabled: Boolean, onPick: (Int) -> Unit,
    onCustom: (() -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = (maxWidth / 48.dp).toInt().coerceIn(1, 5)
        val slots = colors.map<Int, Int?> { it } + if (onCustom == null) emptyList() else listOf(null)
        Column {
            slots.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { color ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                            if (color == null) {
                                TextButton(onClick = checkNotNull(onCustom), enabled = enabled, modifier = Modifier.heightIn(min = 48.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                    Text(stringResource(R.string.style_custom_color), style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                val label = formatRgbColor(color)
                                Box(Modifier.size(48.dp).selectable(color == selected, enabled = enabled, role = Role.RadioButton,
                                    onClick = { onPick(color) }).semantics { contentDescription = label },
                                    contentAlignment = Alignment.Center) {
                                    ColorDot(color, color == selected, 28)
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ColorDot(color: Int, selected: Boolean = false, sizeDp: Int = 16) {
    val swatch = Color(color)
    Box(Modifier.size(sizeDp.dp).background(swatch, CircleShape).border(
        if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape,
    ), contentAlignment = Alignment.Center) {
        if (selected) Text("✓", color = if (swatch.luminance() > .35f) Color.Black else Color.White)
    }
}

@Composable
private fun FormatToolbar(
    format: TextFormat,
    enabled: Boolean,
    horizontal: Boolean = false,
    onChange: (TextFormat) -> Unit,
) {
    val row = if (horizontal) Modifier.horizontalScroll(rememberScrollState()) else Modifier
    Row(Modifier.fillMaxWidth().then(row).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FormatOption.entries.forEach { option ->
            val active = option.isActive(format)
            val item = if (horizontal) Modifier.widthIn(min = 88.dp) else Modifier.weight(1f)
            ChoiceSurface(item.heightIn(min = 50.dp).fillMaxHeight()
                .testTag("editor-format-${option.name}")
                .toggleable(active, enabled = enabled, role = Role.Checkbox,
                    onValueChange = { onChange(option.toggle(format)) }), active) {
                Column(Modifier.padding(vertical = 3.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(option.glyph, fontWeight = if (option == FormatOption.Bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (option == FormatOption.Italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (option == FormatOption.Underline) TextDecoration.Underline else null)
                    Text(stringResource(option.label), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun FontSizeDialog(current: Int, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf(current.toString()) }
    val valid = input.toIntOrNull()?.takeIf { it in DanmuTextStyle.FontSizeRange }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.workbench_exact_font)) },
        text = {
            OutlinedTextField(input, { input = it }, singleLine = true, isError = valid == null,
                label = { Text(stringResource(R.string.editor_font)) },
                supportingText = { Text(stringResource(R.string.style_font_range)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        },
        confirmButton = {
            TextButton(enabled = valid != null, onClick = { valid?.let(onApply); onDismiss() }) { Text(stringResource(R.string.studio_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } })
}
