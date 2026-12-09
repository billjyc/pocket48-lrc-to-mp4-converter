package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.ui.components.CustomColorButton
import com.pockt48.lrc_to_cc_video.ui.components.parseRgbColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage

private val animationOptions = listOf(150, 250, 500)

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
        keyboardOptions = KeyboardOptions(
            keyboardType = if (label == R.string.editor_offset) KeyboardType.Text else KeyboardType.Decimal,
        ),
        isError = error,
        singleLine = true,
    )
}

@Composable
internal fun PlacementGuide(onClose: () -> Unit) {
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
