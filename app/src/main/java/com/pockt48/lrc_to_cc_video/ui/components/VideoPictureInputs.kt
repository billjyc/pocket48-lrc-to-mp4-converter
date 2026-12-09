package com.pockt48.lrc_to_cc_video.ui.components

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
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

@Composable
internal fun VideoDimensions(size: VideoSize, enabled: Boolean = true, onSelect: (VideoSize) -> Unit) {
    Choices(R.string.studio_aspect, VideoAspect.entries, size.aspect, { it.label }, enabled) { onSelect(size.withAspect(it)) }
    Choices(R.string.editor_resolution, size.aspect.sizes, size, { it.toString() }, enabled, onSelect)
}

@Composable
internal fun BackgroundControl(color: Int, enabled: Boolean = true, onSelect: (Int) -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.editor_background))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(color == VideoStyle.GREEN, { onSelect(VideoStyle.GREEN) },
            label = { Text(stringResource(R.string.editor_green)) }, enabled = enabled)
        FilterChip(color == VideoStyle.BLUE, { onSelect(VideoStyle.BLUE) },
            label = { Text(stringResource(R.string.editor_blue)) }, enabled = enabled)
    }
    TextButton(onClick = { custom = true }, enabled = enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorSample(color)
            Text(stringResource(R.string.studio_custom_background, formatRgbColor(color)))
        }
    }
    if (custom) {
        var input by rememberSaveable { mutableStateOf(formatRgbColor(color)) }
        val parsed = parseRgbColor(input)
        val active = parsed ?: color
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text(stringResource(R.string.studio_background_dialog)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.studio_hex)) }, isError = parsed == null,
                        supportingText = { Text(stringResource(R.string.workspace_invalid_color)) },
                        leadingIcon = { ColorSample(active) })
                    RgbSliders(active) { input = formatRgbColor(it) }
                }
            },
            confirmButton = {
                TextButton(enabled = parsed != null, onClick = { parsed?.let(onSelect); custom = false }) {
                    Text(stringResource(R.string.studio_apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { custom = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
internal fun backgroundLabel(color: Int): String = when (color) {
    VideoStyle.GREEN -> stringResource(R.string.editor_green)
    VideoStyle.BLUE -> stringResource(R.string.editor_blue)
    else -> formatRgbColor(color)
}

@Composable
private fun ColorSample(color: Int) {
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
