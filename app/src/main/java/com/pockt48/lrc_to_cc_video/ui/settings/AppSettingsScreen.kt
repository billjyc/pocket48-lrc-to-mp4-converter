package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.GroupTitle
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun AppSettingsScreen(
    model: AppSettingsViewModel,
    versionName: String,
    navigation: @Composable () -> Unit,
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_nav_settings),
        bottomBar = navigation,
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                    .padding(bottom = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                GroupTitle(R.string.workspace_appearance)
                Choices(R.string.workspace_theme, Appearance.entries, state.appearance, {
                    stringResource(when (it) {
                        Appearance.System -> R.string.workspace_follow_system
                        Appearance.Light -> R.string.workspace_light
                        Appearance.Dark -> R.string.workspace_dark
                    })
                }, state.canEdit, model::changeAppearance)

                GroupTitle(R.string.workspace_new_defaults, separate = true)
                WorkspaceMessage(stringResource(R.string.workspace_defaults_hint))
                val defaults = state.defaults
                Choices(R.string.editor_background, listOf(VideoStyle.GREEN, VideoStyle.BLUE), defaults.background, {
                    stringResource(if (it == VideoStyle.GREEN) R.string.editor_green else R.string.editor_blue)
                }, state.canEdit) { model.changeDefaults(defaults.copy(background = it)) }
                Choices(R.string.editor_resolution, VideoSize.entries, defaults.size, { it.toString() }, state.canEdit) {
                    model.changeDefaults(defaults.copy(size = it))
                }
                NumberSlider(R.string.editor_font, defaults.font, 18..40, R.string.editor_value_px, state.canEdit) {
                    model.changeDefaults(defaults.copy(font = it))
                }
                NicknameColorField(state.colorInput, defaults.nickname, !state.colorValid, state.canEdit, model::changeNickname)
                WorkspacePrimaryButton(
                    stringResource(R.string.workspace_save_defaults), model::saveDefaults,
                    Modifier.fillMaxWidth(), state.canSave,
                )
                when (state.status) {
                    PreferencesStatus.Loading, PreferencesStatus.Saving -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    PreferencesStatus.Saved -> WorkspaceMessage(stringResource(R.string.workspace_preferences_saved))
                    PreferencesStatus.ReadFailed -> {
                        WorkspaceMessage(stringResource(R.string.workspace_preferences_read_failed), error = true)
                        TextButton(onClick = model::reload) { Text(stringResource(R.string.workspace_check_again)) }
                    }
                    PreferencesStatus.SaveFailed -> WorkspaceMessage(stringResource(R.string.workspace_preferences_save_failed), error = true)
                    PreferencesStatus.Ready -> Unit
                }

                GroupTitle(R.string.workspace_storage, separate = true)
                PreferenceValue(stringResource(R.string.workspace_default_fps), stringResource(R.string.workspace_fps_value, VideoStyle.FPS))
                PreferenceValue(stringResource(R.string.workspace_default_folder), stringResource(R.string.workspace_folder_value))
                GroupTitle(R.string.workspace_about, separate = true)
                PreferenceValue(stringResource(R.string.app_name), stringResource(R.string.workspace_app_version, versionName))
            }
        }
    }
}

@Composable
private fun PreferenceValue(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    WorkspaceMessage(value)
}
