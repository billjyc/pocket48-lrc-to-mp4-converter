package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiServiceSettingsSection
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.DanmuPalette
import com.pockt48.lrc_to_cc_video.ui.components.GroupTitle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceBrandIdentity
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal enum class SettingsPage(val label: Int) {
    Theme(R.string.workspace_theme),
    TextStyle(R.string.phase8_default_style),
    Picture(R.string.phase8_default_picture),
    Storage(R.string.phase8_storage_management),
    AiService(R.string.ai_service_address),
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
    section: SettingsPage? = null,
    onBack: () -> Unit = {},
    createStyleSample: ((List<Comment>, VideoStyle) -> PreviewPainter)? = null,
    aiState: AiWorkspaceUiState? = null,
    onAiEvent: (AiEvent) -> Unit = {},
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    if (section == SettingsPage.TextStyle) {
        DefaultStyleScreen(model, state, checkNotNull(createStyleSample), onBack)
        return
    }
    var confirmDiscard by rememberSaveable(section) { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val configurable = section == SettingsPage.Picture
    val requestBack = {
        if (!configurable || state.status != PreferencesStatus.Saving) {
            if (configurable && state.savedDefaults != null && state.isDirty(DefaultsScope.Picture)) confirmDiscard = true else onBack()
        }
    }
    BackHandler(enabled = section != null, onBack = requestBack)
    WorkspaceScaffold(
        title = stringResource(section?.label ?: R.string.workspace_nav_settings),
        onBack = requestBack.takeIf { section != null },
        actions = {
            if (configurable) {
                TextButton(
                    onClick = { model.saveDefaults(DefaultsScope.Picture) },
                    enabled = state.canEdit && state.isDirty(DefaultsScope.Picture),
                ) { Text(stringResource(R.string.workspace_save_action)) }
            }
        },
        bottomBar = { if (section == null) navigation() },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            val scroll = key(section) { rememberScrollState() }
            Column(Modifier.verticalScroll(scroll).padding(horizontal = minOf(inset, 16.dp))
                .padding(vertical = WorkspaceSpacing.medium), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val defaults = state.defaults
                when (section) {
                    null -> {
                        val saved = state.savedDefaults ?: defaults
                        GroupTitle(R.string.workspace_appearance)
                        SettingsRow(R.string.workspace_theme, stringResource(appearanceLabel(state.appearance))) { onSection(SettingsPage.Theme) }
                        GroupTitle(R.string.phase8_creation_preferences, separate = true)
                        val palette = DanmuPalette.matching(saved.text)
                        SettingsRow(R.string.phase8_default_style, stringResource(R.string.phase8_default_style_summary,
                            saved.font, stringResource(palette?.title ?: R.string.workbench_custom_palette))) { onSection(SettingsPage.TextStyle) }
                        SettingsRow(R.string.phase8_default_picture, pictureDescription(saved)) {
                            onSection(SettingsPage.Picture)
                        }
                        GroupTitle(R.string.workspace_storage, separate = true)
                        SettingsRow(R.string.phase8_storage_management, stringResource(R.string.workspace_folder_value,
                            state.output.galleryPath)) { onSection(SettingsPage.Storage) }
                        GroupTitle(R.string.ai_service_title, separate = true)
                        SettingsRow(
                            R.string.ai_service_address,
                            aiStatusSummary(aiState),
                        ) { onSection(SettingsPage.AiService) }
                        GroupTitle(R.string.phase8_support, separate = true)
                        SettingsRow(R.string.phase8_guide, null) { onSection(SettingsPage.Guide) }
                        SettingsRow(R.string.phase8_about, stringResource(R.string.workspace_app_version, versionName)) { onSection(SettingsPage.About) }
                    }
                    SettingsPage.Theme -> Choices(R.string.workspace_theme, Appearance.entries, state.appearance,
                        { stringResource(appearanceLabel(it)) }, state.canEdit, onSelect = model::changeAppearance)
                    SettingsPage.TextStyle -> Unit
                    SettingsPage.Picture -> DefaultPictureControls(
                        defaults, state.canEdit && state.savedDefaults != null, model::changeDefaults,
                    )
                    SettingsPage.Storage -> StorageControls(
                        state.output, state.canEdit, model::changeExportFolder, onClear = { confirmClear = true },
                    )
                    SettingsPage.AiService -> {
                        if (aiState != null) {
                            AiServiceSettingsSection(aiState, onAiEvent)
                        } else {
                            WorkspaceMessage(stringResource(R.string.ai_service_address))
                        }
                    }
                    SettingsPage.Guide -> HelpContent()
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
                    PreferencesStatus.Saved -> if (configurable || section in setOf(SettingsPage.Theme, SettingsPage.Storage)) {
                        WorkspaceMessage(stringResource(if (section == SettingsPage.Storage && state.coversCleared) R.string.phase8_covers_cleared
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
    Choices(R.string.phase8_guide, GuideMode.entries, choice, { stringResource(it.label) },
        showLabel = initial == null, onSelect = { choice = it })
    WorkspaceMessage(stringResource(choice?.instructions ?: R.string.phase8_guide_unknown))
}

@Composable
private fun SettingsRow(label: Int, detail: String?, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                detail?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            WorkspaceGlyph(Glyph.Chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun appearanceLabel(value: Appearance) = when (value) {
    Appearance.System -> R.string.workspace_follow_system
    Appearance.Light -> R.string.workspace_light
    Appearance.Dark -> R.string.workspace_dark
}

private fun aiStatusSummary(state: AiWorkspaceUiState?): String? = when (val session = state?.session) {
    is com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active -> "已登录 · ${session.scope.account}"
    is com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Expired -> "登录已过期"
    com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.LoggedOut, null -> "未登录"
}
