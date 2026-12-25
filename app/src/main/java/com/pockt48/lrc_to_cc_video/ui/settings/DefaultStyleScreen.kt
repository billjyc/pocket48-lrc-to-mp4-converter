package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.MonitorCanvas
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.editor.StyleControls
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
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
    val restore = model::restoreStyle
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
            BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = minOf(inset, 12.dp))) {
                val height = maxHeight
                val compact = height < 500.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                var showSample by rememberSaveable(compact) { mutableStateOf(!compact) }
                Column(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (height >= 380.dp) {
                        StyleSample(state.defaults.newStyle(), createStyleSample, showSample) { showSample = !showSample }
                    }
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
                    Surface(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column {
                            StyleControls(state.defaults.newStyle(), enabled, onChange = model::changeStyle)
                        }
                    }
                    if (height >= 420.dp) WorkspaceMessage(stringResource(R.string.defaults_scope))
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
    style: VideoStyle,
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

            // 固定示例的字号基准，避免默认画面从横屏切到竖屏时改变示例的文字缩放比例。
            val sample = style.copy(size = VideoSize.MEDIUM)
            val frame = rememberMonitorFrame(comments, sample, createStyleSample) { 900_000L }
            MonitorCanvas(STYLE_SAMPLE_SIZE, frame, false, 112.dp, Modifier.clip(MaterialTheme.shapes.small),
                matte = Color(background.color))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.style_preview_hint), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SampleBackground.entries.forEach { item ->
                    val title = stringResource(item.title)
                    val selected = item == background
                    Box(
                        Modifier.size(48.dp).semantics { contentDescription = title }
                            .selectable(selected, role = Role.RadioButton) { background = item },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(30.dp).border(if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape).padding(4.dp).background(Color(item.color), CircleShape))
                    }
                }
            }
        }
    }
}
