package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.GroupTitle
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private val animationOptions = listOf(150, 250, 500)

@Composable
internal fun DraftStyleScreen(
    fields: EditorStyleFields,
    canPreview: Boolean,
    onEvent: (EditorUiEvent) -> Unit,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_style),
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
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                    .padding(bottom = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                val style = fields.style
                val change = { value: VideoStyle -> onEvent(EditorUiEvent.StyleChanged(value)) }
                GroupTitle(R.string.workspace_picture)
                Choices(R.string.editor_background, listOf(VideoStyle.GREEN, VideoStyle.BLUE), style.background, {
                    stringResource(if (it == VideoStyle.GREEN) R.string.editor_green else R.string.editor_blue)
                }) { change(style.copy(background = it)) }
                if (style.background == VideoStyle.GREEN && style.nickname == VideoStyle.DEFAULT_NICKNAME) {
                    WorkspaceMessage(stringResource(R.string.editor_green_hint))
                }
                Choices(R.string.editor_resolution, VideoSize.entries, style.size, { it.toString() }) {
                    change(style.copy(size = it))
                }
                GroupTitle(R.string.workspace_text, separate = true)
                NumberSlider(R.string.editor_font, style.font, 18..40, R.string.editor_value_px) {
                    change(style.copy(font = it))
                }
                NicknameColorField(fields.nicknameInput, style.nickname, fields.nicknameError) {
                    onEvent(EditorUiEvent.NicknameChanged(it))
                }
                WorkspaceMessage(stringResource(R.string.editor_wrap_hint))
                GroupTitle(R.string.workspace_scroll, separate = true)
                NumberSlider(R.string.editor_visible, style.visible, 3..8, R.string.editor_value_rows) {
                    change(style.copy(visible = it))
                }
                NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) {
                    change(style.copy(row = it))
                }
                if (fields.mayCropOldComments) WorkspaceMessage(stringResource(R.string.editor_crop_hint))
                Choices(R.string.editor_animation, animationOptions, style.animationMs, {
                    stringResource(R.string.editor_seconds, (it / 1000.0).toString())
                }) { change(style.copy(animationMs = it)) }
                GroupTitle(R.string.workspace_timing, separate = true)
                TimingField(fields.offsetInput, R.string.editor_offset, R.string.editor_offset_hint, fields.offsetError) {
                    onEvent(EditorUiEvent.OffsetChanged(it))
                }
                TimingField(fields.durationInput, R.string.editor_duration, R.string.editor_duration_hint, fields.durationError) {
                    onEvent(EditorUiEvent.DurationChanged(it))
                }
                fields.settingsError?.let { WorkspaceMessage(it, error = true) }
                TextButton(onClick = { onEvent(EditorUiEvent.ResetStyle) }) {
                    Text(stringResource(R.string.workspace_reset_style))
                }
            }
        }
    }
}

@Composable
private fun TimingField(value: String, @StringRes label: Int, @StringRes hint: Int, error: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(if (error) R.string.workspace_invalid_time else hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = error,
        singleLine = true,
    )
}
