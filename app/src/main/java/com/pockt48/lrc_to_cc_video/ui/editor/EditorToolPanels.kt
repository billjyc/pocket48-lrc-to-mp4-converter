package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.ChoiceSurface
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.ColorSample
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceColorDialog
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage

@Composable
internal fun CommentLayoutControls(fields: EditorStyleFields, onEvent: (EditorUiEvent) -> Unit) {
    val style = fields.style
    var advanced by rememberSaveable { mutableStateOf(false) }
    NumberSlider(R.string.workbench_visible, style.visible, 3..8, R.string.workbench_visible_value) {
        onEvent(EditorUiEvent.StyleChanged(style.copy(visible = it)))
    }
    WorkspaceMessage(stringResource(R.string.workbench_visible_help))
    ToolLabel(R.string.workbench_spacing, stringResource(R.string.editor_value_px, style.row))
    Choices(R.string.workbench_spacing, listOf(48, 68, 88), style.row, {
        stringResource(when (it) {
            48 -> R.string.workbench_tight
            68 -> R.string.workbench_comfortable
            else -> R.string.workbench_loose
        })
    }, showLabel = false) { onEvent(EditorUiEvent.StyleChanged(style.copy(row = it))) }
    ToolLabel(R.string.workbench_speed, stringResource(R.string.editor_seconds, (style.animationMs / 1000.0).toString()))
    Choices(R.string.workbench_speed, listOf(500, 250, 150), style.animationMs, {
        stringResource(when (it) {
            500 -> R.string.workbench_gentle
            250 -> R.string.workbench_standard
            else -> R.string.workbench_fast
        })
    }, showLabel = false) { onEvent(EditorUiEvent.StyleChanged(style.copy(animationMs = it))) }
    ToolRow(stringResource(R.string.workbench_exact_layout), expanded = advanced) { advanced = !advanced }
    if (advanced) {
        NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) {
            onEvent(EditorUiEvent.StyleChanged(style.copy(row = it)))
        }
        WorkspaceMessage(stringResource(R.string.workbench_reference_size))
        Choices(R.string.editor_animation, listOf(150, 250, 500), style.animationMs, {
            stringResource(R.string.editor_seconds, (it / 1000.0).toString())
        }) { onEvent(EditorUiEvent.StyleChanged(style.copy(animationMs = it))) }
    }
    if (fields.mayCropOldComments) WorkspaceMessage(stringResource(R.string.editor_crop_hint))
    WorkspaceMessage(stringResource(R.string.editor_wrap_hint))
}

@Composable
internal fun BackgroundControls(
    style: VideoStyle,
    onSolid: (Int) -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
) {
    var colorPicker by rememberSaveable { mutableStateOf(false) }
    val picture = style.customBackground
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BackgroundOption(R.string.workbench_solid, picture == null, { colorPicker = true }, Modifier.weight(1f)) {
            ColorSample(style.background)
        }
        BackgroundOption(R.string.workbench_picture, picture != null,
            { onTemplate(TemplateEditorAction.Pick) }, Modifier.weight(1f)) {
            if (picture == null) WorkspaceGlyph(Glyph.Picture, null, Modifier.size(20.dp))
            else TemplateThumbnail(picture.image, loadImage, Modifier.size(28.dp, 20.dp))
        }
    }
    if (picture != null) {
        WorkspaceMessage(stringResource(R.string.workbench_replace_help))
        ToolRow(stringResource(R.string.workbench_save_template)) { onTemplate(TemplateEditorAction.Save) }
    }
    ToolRow(stringResource(R.string.template_library), onClick = onLibrary)
    if (colorPicker) WorkspaceColorDialog(
        style.background, R.string.workbench_solid_color, { colorPicker = false }, onSelect = onSolid,
    )
}

@Composable
private fun BackgroundOption(
    @StringRes label: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sample: @Composable () -> Unit,
) {
    ChoiceSurface(
        modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        selected = selected,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            sample()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (selected) ChoiceCheck(Modifier.size(14.dp))
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun TimeSyncControls(state: EditorUiState, onEvent: (EditorUiEvent) -> Unit, playback: EditorPlayback) {
    SyncTool(state, onEvent) {
        playback.updateClip(null)
        playback.replay()
    }
}

@Composable
private fun SyncTool(state: EditorUiState, onEvent: (EditorUiEvent) -> Unit, onReplay: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    var durationFocused by rememberSaveable { mutableStateOf(false) }
    var offsetFocused by rememberSaveable { mutableStateOf(false) }
    val durationFocus = remember { FocusRequester() }
    val offsetFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (offsetFocused) offsetFocus.requestFocus()
        else if (durationFocused) durationFocus.requestFocus()
    }
    val editing = custom || state.durationInput.isNotBlank()
    ToolLabel(R.string.workbench_duration, timestamp(state.durationMs))
    Choices(R.string.workbench_duration, listOf(false, true), editing, {
        stringResource(if (it) R.string.workbench_time_custom else R.string.workbench_time_auto)
    }, showLabel = false) {
        custom = it
        if (!it) onEvent(EditorUiEvent.DurationChanged(""))
        else if (state.durationInput.isEmpty()) onEvent(EditorUiEvent.DurationChanged(secondsInput(state.durationMs.toInt())))
    }
    if (editing) TimingField(
        state.durationInput, R.string.editor_duration, R.string.editor_duration_hint, state.durationError,
        onChange = { onEvent(EditorUiEvent.DurationChanged(it)) },
        modifier = Modifier.testTag("clip.duration.input"),
        focusRequester = durationFocus,
        onFocusChanged = { focused -> if (focused) { durationFocused = true; offsetFocused = false } },
    ) else WorkspaceMessage(stringResource(R.string.editor_duration_hint))
    TimingField(
        state.offsetInput, R.string.editor_offset, R.string.workbench_offset_help, state.offsetError,
        onChange = { onEvent(EditorUiEvent.OffsetChanged(it)) },
        modifier = Modifier.testTag("clip.offset.input"),
        focusRequester = offsetFocus,
        onFocusChanged = { focused -> if (focused) { offsetFocused = true; durationFocused = false } },
    )
    OffsetSteps(state.style.offsetMs) { onEvent(EditorUiEvent.OffsetChanged(secondsInput(it))) }
    OutlinedButton(
        onClick = { onEvent(EditorUiEvent.OffsetChanged(secondsInput(0))) },
        enabled = state.style.offsetMs != 0 || state.offsetError,
        modifier = Modifier.heightIn(min = 48.dp).testTag("offset-reset"),
    ) { Text(stringResource(R.string.workbench_offset_reset)) }
    if (state.hasCommentsBeyondDuration) WorkspaceMessage(stringResource(R.string.editor_beyond_duration))
    ToolRow(stringResource(R.string.workbench_sync), onClick = onReplay)
}

/** 时间偏移的粗调步进：与实际偏移同一输入通道，避免出现第二套偏移语义。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OffsetSteps(offsetMs: Int, onChange: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (step in OFFSET_STEPS_MS) {
            val label = if (step < 1_000) "0.1s" else "1s"
            OutlinedButton(onClick = { onChange(offsetMs - step) }) {
                Text(stringResource(R.string.workbench_offset_step_back, label))
            }
            OutlinedButton(onClick = { onChange(offsetMs + step) }) {
                Text(stringResource(R.string.workbench_offset_step_forward, label))
            }
        }
    }
}

private val OFFSET_STEPS_MS = listOf(100, 1_000)

@Composable
internal fun KeepAudioRow(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.video_audio_keep), style = MaterialTheme.typography.bodyLarge)
            if (!enabled) WorkspaceMessage(stringResource(R.string.video_audio_missing))
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** 比例菜单：横向滑动的比例选项，比例形状与底部文字对齐；标题与确认由底部栏承载。 */
@Composable
internal fun RatioPanelContent(
    selected: VideoAspect,
    onSelect: (VideoAspect) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("ratio-options"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RATIO_PANEL_ASPECTS.forEach { aspect ->
            RatioOption(aspect, aspect == selected) { onSelect(aspect) }
        }
    }
}

private val RatioOptionWidth = 50.dp
private val RatioShapeBoxHeight = 48.dp
private val RatioShapeMaxSide = 46.dp

@Composable
private fun RatioOption(aspect: VideoAspect, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.width(RatioOptionWidth)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .testTag("ratio-option-${aspect.label}")
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        Box(Modifier.height(RatioShapeBoxHeight), contentAlignment = Alignment.BottomCenter) {
            RatioShape(aspect, selected)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            aspect.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 比例形状按实际比例缩放并贴底对齐，标签始终在同一条底部基线。 */
@Composable
private fun RatioShape(aspect: VideoAspect, selected: Boolean) {
    val ratio = aspect.sizes.first().ratio
    val width = when {
        ratio == 1f -> 34.dp
        ratio > 1f -> RatioShapeMaxSide
        else -> RatioShapeMaxSide * ratio
    }
    val height = when {
        ratio == 1f -> 34.dp
        ratio > 1f -> RatioShapeMaxSide / ratio
        else -> RatioShapeMaxSide
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(width, height)
            .background(
                if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                MaterialTheme.shapes.small,
            )
            .border(
                1.5.dp,
                if (selected) scheme.primary else scheme.outlineVariant,
                MaterialTheme.shapes.small,
            )
    )
}
