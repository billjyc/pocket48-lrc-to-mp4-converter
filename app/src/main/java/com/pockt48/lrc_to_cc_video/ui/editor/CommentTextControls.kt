package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleEditor
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage

private val animationOptions = listOf(150, 250, 500)

@Composable
internal fun CommentTextControls(
    style: VideoStyle,
    mayCrop: Boolean,
    change: (VideoStyle) -> Unit,
) {
    DanmuStyleEditor(style.text, { change(style.copy(text = it)) })
    WorkspaceMessage(stringResource(R.string.editor_wrap_hint))
    NumberSlider(R.string.editor_visible, style.visible, 3..8, R.string.editor_value_rows) { change(style.copy(visible = it)) }
    NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) { change(style.copy(row = it)) }
    if (mayCrop) WorkspaceMessage(stringResource(R.string.editor_crop_hint))
    Choices(R.string.editor_animation, animationOptions, style.animationMs, {
        stringResource(R.string.editor_seconds, (it / 1000.0).toString())
    }) { change(style.copy(animationMs = it)) }
}

@Composable
internal fun TimingField(
    value: String,
    @StringRes label: Int,
    @StringRes hint: Int,
    error: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    onChange: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bringIntoView = rememberImeAwareBringIntoView(focused)
    OutlinedTextField(
        value, onChange,
        Modifier.fillMaxWidth().then(modifier)
            .bringIntoViewRequester(bringIntoView)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            },
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(if (error) R.string.workspace_invalid_time else hint)) },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (label == R.string.editor_offset) KeyboardType.Text else KeyboardType.Decimal,
        ),
        isError = error,
        singleLine = true,
    )
}
