package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.StringRes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

@Composable
internal fun VideoDimensions(
    size: VideoFrameSize,
    enabled: Boolean = true,
    supported: Set<VideoFrameSize>? = null,
    showSizeChoices: Boolean = true,
    onSelect: (VideoFrameSize) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val preset = size as? VideoSize
    val aspects = VideoAspect.entries.filter { aspect -> supported == null || aspect.sizes.any { it in supported } }
    if (aspects.isNotEmpty()) Choices(R.string.studio_aspect, aspects, preset?.aspect, { it.label }, enabled) { aspect ->
        val preferred = (preset ?: VideoSize.MEDIUM).withAspect(aspect)
        val candidate = if (supported == null || preferred in supported) preferred
            else aspect.sizes.first { it in supported }
        onSelect(candidate)
    }
    val sizes = preset?.aspect?.sizes?.filter { supported == null || it in supported }.orEmpty()
    if (sizes.isNotEmpty() && showSizeChoices) {
        Choices(R.string.editor_resolution, sizes, preset, { it.toString() }, enabled, onSelect = onSelect)
    }
    TextButton(onClick = { editing = true }, enabled = enabled) {
        Text(stringResource(R.string.studio_custom_size, size.toString()))
    }
    if (editing) {
        CustomSizeDialog(size, { editing = false }) { selection ->
            onSelect(selection)
            editing = false
        }
    }
}

@Composable
internal fun CustomSizeDialog(size: VideoFrameSize, onDismiss: () -> Unit, onSelect: (VideoFrameSize) -> Unit) {
    var width by rememberSaveable { mutableStateOf(size.width.toString()) }
    var height by rememberSaveable { mutableStateOf(size.height.toString()) }
    val selection = VideoFrameSize.parseCustom(width, height)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.studio_custom_size_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(width, { width = it }, Modifier.fillMaxWidth().testTag("custom-size-width"), singleLine = true,
                    label = { Text(stringResource(R.string.studio_output_width)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(height, { height = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.studio_output_height)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text(stringResource(R.string.studio_size_limits,
                    VideoFrameSize.MIN_SIDE, VideoFrameSize.MAX_SIDE, VideoFrameSize.MAX_PIXELS),
                    color = if (selection == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = selection != null, onClick = { selection?.let(onSelect) }) {
                Text(stringResource(R.string.studio_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun BackgroundControl(color: Int, enabled: Boolean = true, customSelected: Boolean = false, onSelect: (Int) -> Unit) {
    Text(stringResource(R.string.editor_background))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkspaceChoiceChip(!customSelected && color == VideoStyle.GREEN, enabled, { onSelect(VideoStyle.GREEN) },
            label = { Text(stringResource(R.string.editor_green)) }, leadingIcon = { ColorSample(VideoStyle.GREEN) })
        WorkspaceChoiceChip(!customSelected && color == VideoStyle.BLUE, enabled, { onSelect(VideoStyle.BLUE) },
            label = { Text(stringResource(R.string.editor_blue)) }, leadingIcon = { ColorSample(VideoStyle.BLUE) })
    }
    CustomColorButton(color, enabled, onSelect = onSelect)
}

@Composable
internal fun CustomColorButton(color: Int, enabled: Boolean, label: Int = R.string.studio_custom_color, onSelect: (Int) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { editing = true }, enabled = enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorSample(color)
            Text(stringResource(label))
        }
    }
    if (editing) WorkspaceColorDialog(color, label, onDismiss = { editing = false }, onSelect = onSelect)
}

/**
 * 统一自定义颜色弹窗：HSV 色板、色相条、RGB 滑条与 HEX 输入共享同一份颜色状态。
 * 取消或点击弹窗外不提交；非法 HEX 时应用按钮禁用，色板保留最后一个合法颜色。
 */
@Composable
internal fun WorkspaceColorDialog(
    color: Int,
    @StringRes label: Int,
    onDismiss: () -> Unit,
    recentColors: List<Int> = emptyList(),
    onSelect: (Int) -> Unit,
) {
    var current by rememberSaveable { mutableIntStateOf(color or 0xff000000.toInt()) }
    var hsv by rememberSaveable { mutableStateOf(rgbToHsv(current)) }
    var input by rememberSaveable { mutableStateOf(formatRgbColor(current)) }
    val parsed = parseRgbColor(input)
    val setRgb = { value: Int ->
        current = value
        hsv = rgbToHsv(value, hsv[0])
        input = formatRgbColor(value)
    }
    val setHsv = { hue: Float, saturation: Float, brightness: Float ->
        hsv = floatArrayOf(hue, saturation, brightness)
        current = hsvToRgb(hue, saturation, brightness)
        input = formatRgbColor(current)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(label)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SaturationValuePanel(hsv[0], hsv[1], hsv[2], { s, v -> setHsv(hsv[0], s, v) })
                HueBar(hsv[0], { hue -> setHsv(hue, hsv[1], hsv[2]) })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 8.dp).size(48.dp).background(Color(current), MaterialTheme.shapes.medium)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                        .testTag("color-picker-preview"))
                    OutlinedTextField(input, {
                        input = it
                        parseRgbColor(it)?.let { valid ->
                            current = valid
                            hsv = rgbToHsv(valid, hsv[0])
                        }
                    }, Modifier.weight(1f).testTag("color-picker-hex"), singleLine = true,
                        label = { Text(stringResource(R.string.studio_hex)) }, isError = parsed == null,
                        supportingText = {
                            if (parsed == null) Text(stringResource(R.string.workspace_invalid_color))
                        })
                }
                RgbSliders(current, setRgb)
                if (recentColors.isNotEmpty()) {
                    Text(stringResource(R.string.style_recent_colors))
                    StyleSwatches(recentColors, current, true, onPick = setRgb)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(onSelect); onDismiss() }) {
                Text(stringResource(R.string.studio_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
internal fun backgroundLabel(color: Int): String = when (color) {
    VideoStyle.GREEN -> stringResource(R.string.editor_green)
    VideoStyle.BLUE -> stringResource(R.string.editor_blue)
    VideoStyle.BLACK -> stringResource(R.string.canvas_black)
    else -> stringResource(R.string.studio_custom_color)
}

@Composable
internal fun ColorSample(color: Int) {
    Spacer(Modifier.size(20.dp).background(Color(color), MaterialTheme.shapes.small)
        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small))
}

@Composable
private fun RgbSliders(color: Int, onSelect: (Int) -> Unit) {
    val channels = listOf(R.string.studio_red to 16, R.string.studio_green to 8, R.string.studio_blue to 0)
    for ((label, shift) in channels) {
        NumberSlider(label, (color ushr shift) and 255, 0..255, R.string.studio_channel) { value ->
            onSelect((color and (255 shl shift).inv()) or (value shl shift))
        }
    }
}
