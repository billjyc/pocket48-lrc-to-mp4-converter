package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.ChoiceSurface
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.ColorSample
import com.pockt48.lrc_to_cc_video.ui.components.NumberSlider
import com.pockt48.lrc_to_cc_video.ui.components.VideoDimensions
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
internal fun OutputTool(
    state: EditorUiState,
    result: WorkspaceOutput?,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    val style = state.style
    val mode = state.effectiveExportMode
    val current = result?.takeIf { it.selected == style.size && it.image == style.customBackground?.image }
    val audio = audioStateOf(mode, state.video, style.videoKeepAudio)

    // ② 导出模式
    val modes = state.exportModeOptions
    Choices(R.string.workbench_export_mode, modes, mode, {
        stringResource(
            if (it == ExportMode.Composition) R.string.workbench_mode_composition
            else R.string.workbench_mode_pure_danmu
        )
    }) { onEvent(EditorUiEvent.ExportModeChanged(it)) }
    WorkspaceMessage(
        stringResource(
            when {
                modes.size <= 1 -> R.string.workbench_mode_locked_help
                mode == ExportMode.Composition -> R.string.workbench_mode_composition_help
                else -> R.string.workbench_mode_pure_danmu_help
            }
        )
    )

    // ③ 分辨率和帧率
    ResolutionOptions(state, result, showUnsupported = true, onEvent = onEvent)
    ToolRow(stringResource(R.string.workbench_other_sizes), expanded = advanced) { advanced = !advanced }
    if (advanced) VideoDimensions(style.size, supported = current?.takeUnless { it.failed }?.supported) {
        onEvent(EditorUiEvent.StyleChanged(style.copy(size = it)))
    }
    ToolRow(stringResource(R.string.workbench_frame_rate), "${state.effectiveFrameRateFps} FPS", onClick = null)

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // ④ 导出区间与实际时长
    ExportRangeControls(state, playback) { onEvent(EditorUiEvent.ExportRangeChanged(it)) }

    // ⑤ 保留原声：纯弹幕不读取视频，因此不展示该行
    if (mode == ExportMode.Composition) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        KeepAudioRow(checked = audio == ExportAudioState.Original, enabled = state.video?.metadata?.hasAudio == true) {
            onEvent(EditorUiEvent.StyleChanged(style.copy(videoKeepAudio = it)))
        }
    }

    // ⑥ 最终输出规格
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(stringResource(R.string.workbench_output_summary), style = MaterialTheme.typography.titleMedium)
    ToolRow(stringResource(R.string.editor_resolution), style.size.toString(), onClick = null)
    ToolRow(stringResource(R.string.workbench_frame_rate), "${state.effectiveFrameRateFps} FPS", onClick = null)
    ToolRow(
        stringResource(R.string.workbench_format),
        if (audio == ExportAudioState.Original) "MP4 · H.264 / AAC" else "MP4 · H.264",
        onClick = null,
    )
    ToolRow(stringResource(R.string.workbench_duration), timestamp(state.clip?.durationUs?.div(1_000) ?: state.durationMs), onClick = null)
    ToolRow(stringResource(R.string.workbench_audio), stringResource(audio.label), onClick = null)
}

/** 保留原声开关。素材无音轨时禁用并说明原因，不当作错误处理。 */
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

@Composable
internal fun CanvasRatioControls(
    state: EditorUiState,
    result: WorkspaceOutput?,
    onEvent: (EditorUiEvent) -> Unit,
) {
    val style = state.style
    val current = result?.takeIf { it.selected == style.size && it.image == style.customBackground?.image }
    ResolutionOptions(state, result, showUnsupported = false, onEvent = onEvent)
    VideoDimensions(style.size, supported = current?.takeUnless { it.failed }?.supported, showSizeChoices = false) {
        onEvent(EditorUiEvent.StyleChanged(style.copy(size = it)))
    }
}

@Composable
private fun ResolutionOptions(
    state: EditorUiState,
    result: WorkspaceOutput?,
    showUnsupported: Boolean,
    onEvent: (EditorUiEvent) -> Unit,
) {
    val style = state.style
    val current = result?.takeIf { it.selected == style.size && it.image == style.customBackground?.image }
    ToolLabel(R.string.editor_resolution, style.size.toString())
    if (current == null) {
        WorkspaceMessage(stringResource(R.string.workbench_loading_sizes))
    } else if (current.failed) {
        WorkspaceMessage(stringResource(R.string.workbench_sizes_failed), error = true)
    } else {
        val suggested = if (style.customBackground == null) {
            ((style.size as? VideoSize) ?: VideoSize.MEDIUM).aspect.sizes
        } else current.recommended
        val options = suggested.filter { it in current.supported }
        if (showUnsupported && style.size !in current.supported) {
            WorkspaceMessage(stringResource(R.string.workbench_unsupported_size), error = true)
        }
        if (options.isEmpty()) WorkspaceMessage(stringResource(R.string.workbench_no_sizes))
        options.forEach { size ->
            val title = when (size) {
                VideoSize.LANDSCAPE_MEDIUM -> R.string.workbench_720
                VideoSize.LANDSCAPE_LARGE -> R.string.workbench_1080
                else -> null
            }
            OutputSizeOption(size, title?.let { stringResource(it) }, style.size == size) {
                onEvent(EditorUiEvent.StyleChanged(style.copy(size = size)))
            }
        }
    }
}

@Composable
private fun OutputSizeOption(size: VideoFrameSize, title: String?, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ChoiceSurface(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
        selected = selected,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 固定勾选占位，切换选项时文字不左右跳动。
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                if (selected) ChoiceCheck()
            }
            Text(title ?: size.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (title != null) Text(size.toString(), style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current.copy(alpha = 0.75f), fontFamily = FontFamily.Monospace)
        }
    }
}
