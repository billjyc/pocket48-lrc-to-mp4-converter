package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.StringRes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
    if (sizes.isNotEmpty()) {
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
private fun CustomSizeDialog(size: VideoFrameSize, onDismiss: () -> Unit, onSelect: (VideoFrameSize) -> Unit) {
    var width by rememberSaveable { mutableStateOf(size.width.toString()) }
    var height by rememberSaveable { mutableStateOf(size.height.toString()) }
    val selection = VideoFrameSize.parseCustom(width, height)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.studio_custom_size_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(width, { width = it }, Modifier.fillMaxWidth(), singleLine = true,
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
        FilterChip(!customSelected && color == VideoStyle.GREEN, { onSelect(VideoStyle.GREEN) },
            label = { Text(stringResource(R.string.editor_green)) }, leadingIcon = { ColorSample(VideoStyle.GREEN) }, enabled = enabled)
        FilterChip(!customSelected && color == VideoStyle.BLUE, { onSelect(VideoStyle.BLUE) },
            label = { Text(stringResource(R.string.editor_blue)) }, leadingIcon = { ColorSample(VideoStyle.BLUE) }, enabled = enabled)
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

@Composable
internal fun WorkspaceColorDialog(
    color: Int,
    @StringRes label: Int,
    onDismiss: () -> Unit,
    recentColors: List<Int> = emptyList(),
    showHexInitially: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf(formatRgbColor(color)) }
    var showHex by rememberSaveable { mutableStateOf(showHexInitially) }
    val parsed = parseRgbColor(input)
    val active = parsed ?: color
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(label)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorSample(active)
                RgbSliders(active) { input = formatRgbColor(it) }
                TextButton(onClick = {
                    if (showHex && parsed == null) input = formatRgbColor(active)
                    showHex = !showHex
                }) {
                    Text(stringResource(if (showHex) R.string.studio_hide_hex else R.string.studio_show_hex))
                }
                if (showHex) {
                    OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.studio_hex)) }, isError = parsed == null,
                        supportingText = {
                            if (parsed == null) Text(stringResource(R.string.workspace_invalid_color))
                        })
                }
                if (recentColors.isNotEmpty()) {
                    Text(stringResource(R.string.style_recent_colors))
                    StyleSwatches(recentColors, active, true, onPick = { input = formatRgbColor(it) })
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
