package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleEditor
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleSection
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.editor.DefaultStyleTab as StyleTab
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.MonitorCanvas
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.editor.rememberMonitorFrame

internal val STYLE_SAMPLE_SIZE = VideoFrameSize.Custom(680, 216)

private enum class SampleBackground(@param:StringRes val title: Int, val color: Int) {
    Warm(R.string.style_preview_warm, 0xFF654223.toInt()),
    Dark(R.string.style_preview_dark, 0xFF1B2027.toInt()),
    Green(R.string.editor_green, VideoStyle.GREEN),
    Light(R.string.style_preview_light, 0xFFEFE0C6.toInt()),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DefaultStyleScreen(
    model: AppSettingsViewModel,
    state: AppSettingsUiState,
    createStyleSample: (List<Comment>, VideoStyle) -> PreviewPainter,
    onBack: () -> Unit,
) {
    val dirty = state.isDirty(DefaultsScope.Text)
    val saving = state.status == PreferencesStatus.Saving
    val enabled = state.canEdit && state.savedDefaults != null
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    var leaveAfterSave by rememberSaveable { mutableStateOf(false) }
    var saveRequested by rememberSaveable { mutableStateOf(false) }
    var showActions by rememberSaveable { mutableStateOf(false) }
    var styleTab by rememberSaveable { mutableStateOf(StyleTab.Presets) }
    val restore = { model.changeText(DanmuTextStyle()) }
    val save = {
        saveRequested = true
        model.saveDefaults(DefaultsScope.Text)
    }
    val snackbar = remember { SnackbarHostState() }
    val success = stringResource(R.string.workspace_preferences_saved)
    val requestBack = {
        if (!saving) {
            if (dirty) confirmExit = true else onBack()
        }
    }
    BackHandler(onBack = requestBack)
    LaunchedEffect(state.status, saveRequested) {
        if (!saveRequested) return@LaunchedEffect
        when (state.status) {
            PreferencesStatus.Saved -> {
                if (leaveAfterSave) {
                    leaveAfterSave = false
                    onBack()
                } else snackbar.showSnackbar(success)
                saveRequested = false
            }
            PreferencesStatus.SaveFailed -> {
                leaveAfterSave = false
                saveRequested = false
            }
            else -> Unit
        }
    }
    WorkspaceScaffold(
        title = stringResource(R.string.phase8_default_style),
        onBack = requestBack,
        actions = {
            TextButton(onClick = save, enabled = enabled && dirty && !saving) {
                Text(stringResource(R.string.workspace_save_action), fontWeight = FontWeight.SemiBold)
            }
            Box {
                IconButton(onClick = { showActions = true }, enabled = enabled) {
                    WorkspaceGlyph(Glyph.More, stringResource(R.string.workspace_more_actions))
                }
                DropdownMenu(showActions, onDismissRequest = { showActions = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.style_restore_factory)) }, onClick = {
                        showActions = false
                        restore()
                    })
                    DropdownMenuItem(text = { Text(stringResource(android.R.string.cancel)) }, onClick = {
                        showActions = false
                        requestBack()
                    })
                }
            }
        },
        bottomBar = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = inset)) {
                val compact = maxHeight < 590.dp
                var showSample by rememberSaveable(compact) { mutableStateOf(!compact) }
                Column(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WorkspaceMessage(stringResource(R.string.workspace_defaults_hint))
                    StyleSample(state.defaults.text, createStyleSample, showSample) { showSample = !showSample }
                    if (state.status == PreferencesStatus.Loading || saving) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (state.status == PreferencesStatus.ReadFailed) {
                        WorkspaceMessage(stringResource(R.string.workspace_preferences_read_failed), error = true)
                        TextButton(onClick = model::reload) { Text(stringResource(R.string.workspace_check_again)) }
                    }
                    if (state.status == PreferencesStatus.SaveFailed) {
                        WorkspaceMessage(stringResource(R.string.workspace_preferences_save_failed), error = true)
                    }
                    val styleTabs = listOf(StyleTab.Presets, StyleTab.Font, StyleTab.Color)
                    val activeTab = styleTab.takeIf { it in styleTabs } ?: StyleTab.Presets
                    WorkspaceSecondaryTabs(styleTabs, activeTab, { stringResource(it.label) }, { styleTab = it })
                    DanmuStyleEditor(
                        state.defaults.text, model::changeText,
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), enabled,
                        section = when (activeTab) {
                            StyleTab.Presets -> DanmuStyleSection.Presets
                            StyleTab.Font -> DanmuStyleSection.Font
                            StyleTab.Color -> DanmuStyleSection.Color
                            StyleTab.Scroll -> DanmuStyleSection.Font
                        },
                    )
                }
            }
        }
    }
    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        title = { Text(stringResource(R.string.style_save_before_leaving)) },
        text = { Text(stringResource(R.string.workspace_defaults_hint)) },
        confirmButton = {
            TextButton(onClick = { confirmExit = false; leaveAfterSave = true; save() }) {
                Text(stringResource(R.string.style_save_defaults))
            }
        },
        dismissButton = {
            FlowRow {
                TextButton(onClick = { confirmExit = false }) { Text(stringResource(R.string.style_keep_editing)) }
                TextButton(onClick = { confirmExit = false; model.discardDefaults(); onBack() }) {
                    Text(stringResource(R.string.phase8_discard))
                }
            }
        },
    )
}

@Composable
private fun StyleSample(
    text: DanmuTextStyle,
    createStyleSample: (List<Comment>, VideoStyle) -> PreviewPainter,
    expanded: Boolean,
    toggle: () -> Unit,
) {
    var background by rememberSaveable { mutableStateOf(SampleBackground.Warm) }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.style_preview), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = toggle) {
                Text(stringResource(if (expanded) R.string.style_preview_collapse else R.string.style_preview_expand))
            }
        }
        if (expanded) {
            val first = stringResource(R.string.style_sample_message_first)
            val second = stringResource(R.string.style_sample_message_second)
            val third = stringResource(R.string.style_sample_message_third)
            val comments = remember(first, second, third) {
                listOf(Comment(0, "云野z", first), Comment(180, "DELULU", second), Comment(360, "七露", third))
            }
            val style = remember(text) { VideoStyle(text = text, row = 44, visible = 3) }
            val frame = rememberMonitorFrame(comments, style, createStyleSample) { 900_000L }
            MonitorCanvas(STYLE_SAMPLE_SIZE, frame, false, 112.dp, Modifier.clip(MaterialTheme.shapes.small),
                matte = Color(background.color))
            Choices(R.string.style_preview_hint, SampleBackground.entries, background,
                { stringResource(it.title) }, showLabel = false) { background = it }
            Text(stringResource(R.string.style_preview_hint), Modifier.padding(bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
