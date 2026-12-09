package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.BackgroundControl
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.CustomColorButton
import com.pockt48.lrc_to_cc_video.ui.components.GroupTitle
import com.pockt48.lrc_to_cc_video.ui.components.NicknameColorField
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.VideoDimensions
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceBrandIdentity
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
import com.pockt48.lrc_to_cc_video.ui.editor.Palette
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal enum class SettingsPage(val label: Int) {
    Theme(R.string.workspace_theme),
    TextStyle(R.string.phase8_default_style),
    Picture(R.string.phase8_default_picture),
    Export(R.string.phase8_default_export),
    Storage(R.string.phase8_storage_management),
    Guide(R.string.phase8_guide),
    About(R.string.phase8_about),
}

internal enum class GuideMode(val label: Int, val instructions: Int) {
    Green(R.string.editor_green, R.string.phase8_guide_green),
    Blue(R.string.editor_blue, R.string.phase8_guide_blue),
    Solid(R.string.phase8_solid, R.string.phase8_guide_solid),
    Picture(R.string.template_background, R.string.phase8_guide_picture),
}

@Composable
internal fun AppSettingsScreen(
    model: AppSettingsViewModel,
    versionName: String,
    navigation: @Composable () -> Unit,
    onSection: (SettingsPage) -> Unit,
    onTemplates: () -> Unit,
    section: SettingsPage? = null,
    onBack: () -> Unit = {},
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    var confirmDiscard by rememberSaveable(section) { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val configurable = section == SettingsPage.TextStyle || section == SettingsPage.Picture
    val requestBack = {
        if (!configurable || state.status != PreferencesStatus.Saving) {
            if (configurable && state.savedDefaults != null && state.dirty) confirmDiscard = true else onBack()
        }
    }
    BackHandler(enabled = section != null, onBack = requestBack)
    WorkspaceScaffold(
        title = stringResource(section?.label ?: R.string.workspace_nav_settings),
        onBack = requestBack.takeIf { section != null },
        bottomBar = {
            if (section == null) navigation()
            if (configurable) WorkspaceFooter {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = requestBack, enabled = state.status != PreferencesStatus.Saving) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    WorkspacePrimaryButton(stringResource(R.string.workspace_save_defaults), model::saveDefaults,
                        Modifier.weight(1f), state.canSave)
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                .padding(vertical = WorkspaceSpacing.medium), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (configurable) WorkspaceMessage(stringResource(R.string.workspace_defaults_hint))
                val defaults = state.defaults
                when (section) {
                    null -> {
                        val saved = state.savedDefaults ?: defaults
                        GroupTitle(R.string.workspace_appearance)
                        SettingsRow(R.string.workspace_theme, stringResource(appearanceLabel(state.appearance))) { onSection(SettingsPage.Theme) }
                        GroupTitle(R.string.phase8_creation_preferences, separate = true)
                        val palette = Palette.entries.firstOrNull { it.nickname == saved.nickname && it.body == saved.bodyColor }
                        SettingsRow(R.string.phase8_default_style, stringResource(R.string.phase8_default_style_summary,
                            saved.font, stringResource(palette?.title ?: R.string.workbench_custom_palette))) { onSection(SettingsPage.TextStyle) }
                        SettingsRow(R.string.phase8_default_picture, "${backgroundLabel(saved.background)} · ${saved.size}") {
                            onSection(SettingsPage.Picture)
                        }
                        SettingsRow(R.string.template_library, null, onTemplates)
                        GroupTitle(R.string.workspace_storage, separate = true)
                        SettingsRow(R.string.phase8_default_export, stringResource(R.string.phase8_fixed_export_summary)) { onSection(SettingsPage.Export) }
                        SettingsRow(R.string.phase8_storage_management, stringResource(R.string.workspace_folder_value)) { onSection(SettingsPage.Storage) }
                        GroupTitle(R.string.phase8_support, separate = true)
                        SettingsRow(R.string.phase8_guide, null) { onSection(SettingsPage.Guide) }
                        SettingsRow(R.string.phase8_about, stringResource(R.string.workspace_app_version, versionName)) { onSection(SettingsPage.About) }
                    }
                    SettingsPage.Theme -> Choices(R.string.workspace_theme, Appearance.entries, state.appearance,
                        { stringResource(appearanceLabel(it)) }, state.canEdit, onSelect = model::changeAppearance)
                    SettingsPage.TextStyle -> {
                        val chosen = Palette.entries.firstOrNull { it.nickname == defaults.nickname && it.body == defaults.bodyColor }
                        Choices(R.string.workbench_palettes, Palette.entries, chosen, { stringResource(it.title) }, state.canEdit) {
                            model.changeDefaults(defaults.copy(nickname = it.nickname, bodyColor = it.body))
                        }
                        NumberSlider(R.string.editor_font, defaults.font, 18..40, R.string.editor_value_px, state.canEdit) {
                            model.changeDefaults(defaults.copy(font = it))
                        }
                        NicknameColorField(defaults.nickname, state.canEdit, onChange = model::changeNickname)
                        CustomColorButton(defaults.bodyColor, state.canEdit, R.string.template_body_color) {
                            model.changeDefaults(defaults.copy(bodyColor = it))
                        }
                        if (!state.dirty && state.status == PreferencesStatus.Ready)
                            WorkspaceMessage(stringResource(R.string.phase8_settings_unchanged))
                    }
                    SettingsPage.Picture -> {
                        BackgroundControl(defaults.background, state.canEdit) { model.changeDefaults(defaults.copy(background = it)) }
                        VideoDimensions(defaults.size, state.canEdit) { model.changeDefaults(defaults.copy(size = it)) }
                        if (!state.dirty && state.status == PreferencesStatus.Ready)
                            WorkspaceMessage(stringResource(R.string.phase8_settings_unchanged))
                    }
                    SettingsPage.Export -> {
                        PreferenceValue(R.string.phase8_format, stringResource(R.string.phase8_fixed_format))
                        PreferenceValue(R.string.workspace_default_fps, stringResource(R.string.workspace_fps_value, VideoStyle.FPS))
                        PreferenceValue(R.string.phase8_audio, stringResource(R.string.phase8_no_audio))
                        PreferenceValue(R.string.phase8_resolution, (state.savedDefaults ?: defaults).size.toString())
                    }
                    SettingsPage.Storage -> {
                        PreferenceValue(R.string.workspace_default_folder, stringResource(R.string.workspace_folder_value))
                        WorkspaceMessage(stringResource(R.string.phase8_cache_info))
                        TextButton(onClick = { confirmClear = true }, enabled = state.canEdit) { Text(stringResource(R.string.phase8_clear_covers)) }
                    }
                    SettingsPage.Guide -> BackgroundGuide()
                    SettingsPage.About -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            WorkspaceBrandIdentity(stringResource(R.string.app_name), Modifier.weight(1f))
                            WorkspaceMessage(stringResource(R.string.workspace_app_version, versionName))
                        }
                        Text(stringResource(R.string.muke_tagline), style = MaterialTheme.typography.bodyMedium)
                        WorkspaceMessage(stringResource(R.string.muke_description))
                    }
                }
                when (state.status) {
                    PreferencesStatus.Loading, PreferencesStatus.Saving -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    PreferencesStatus.Saved -> if (configurable || section == SettingsPage.Theme || section == SettingsPage.Storage) {
                        WorkspaceMessage(stringResource(if (section == SettingsPage.Storage) R.string.phase8_covers_cleared
                            else R.string.workspace_preferences_saved))
                    }
                    PreferencesStatus.ReadFailed -> {
                        WorkspaceMessage(stringResource(R.string.workspace_preferences_read_failed), error = true)
                        TextButton(onClick = model::reload) { Text(stringResource(R.string.workspace_check_again)) }
                    }
                    PreferencesStatus.SaveFailed -> WorkspaceMessage(stringResource(R.string.workspace_preferences_save_failed), error = true)
                    PreferencesStatus.Ready -> Unit
                }
            }
        }
    }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text(stringResource(R.string.phase8_discard_settings)) },
        confirmButton = { TextButton(onClick = { model.discardDefaults(); confirmDiscard = false; onBack() }) {
            Text(stringResource(R.string.phase8_discard))
        } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.phase8_clear_covers)) },
        text = { Text(stringResource(R.string.phase8_cache_info)) },
        confirmButton = { TextButton(onClick = { confirmClear = false; model.clearCovers() }) { Text(stringResource(R.string.phase8_clear)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun BackgroundGuide(initial: GuideMode? = null) {
    var choice by rememberSaveable(initial) { mutableStateOf(initial) }
    Choices(R.string.phase8_guide, GuideMode.entries, choice, { stringResource(it.label) }, onSelect = { choice = it })
    WorkspaceMessage(stringResource(choice?.instructions ?: R.string.phase8_guide_unknown))
}

@Composable
private fun SettingsRow(label: Int, detail: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
            detail?.let { WorkspaceMessage(it) }
        }
        Icon(painterResource(R.drawable.ic_workspace_back), null, Modifier.scale(scaleX = -1f, scaleY = 1f))
    }
    HorizontalDivider()
}

private fun appearanceLabel(value: Appearance) = when (value) {
    Appearance.System -> R.string.workspace_follow_system
    Appearance.Light -> R.string.workspace_light
    Appearance.Dark -> R.string.workspace_dark
}

@Composable
private fun PreferenceValue(label: Int, value: String) {
    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
    WorkspaceMessage(value)
}
