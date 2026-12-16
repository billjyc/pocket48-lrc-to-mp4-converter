package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import kotlin.math.abs

/**
 * 顶栏下方覆盖式输出规格浮层（UX-03-03-B-03）。
 * 无标题、无关闭/完成按钮；打开与关闭只影响浮层本身，不改变项目配置或播放状态。
 * 分辨率/帧率选择通过既有 EditorUiEvent 落盘并触发真实能力查询；比例变化需二次确认。
 */
@Composable
internal fun OutputSpecOverlay(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = state.style
    val currentSize = style.size
    val currentFps = state.effectiveFrameRateFps
    val editable = state.ready && !state.exportInProgress
    var advanced by rememberSaveable { mutableStateOf(false) }
    var pendingSize by remember { mutableStateOf<VideoFrameSize?>(null) }
    var widthInput by rememberSaveable { mutableStateOf(currentSize.width.toString()) }
    var heightInput by rememberSaveable { mutableStateOf(currentSize.height.toString()) }
    LaunchedEffect(currentSize) {
        widthInput = currentSize.width.toString()
        heightInput = currentSize.height.toString()
    }

    val requestSize: (VideoFrameSize) -> Unit = { target ->
        if (editable && target != state.style.size) {
            if (requiresAspectRatioConfirmation(state.style.size, target)) {
                pendingSize = target
            } else {
                onEvent(EditorUiEvent.StyleChanged(state.style.copy(size = target)))
            }
        }
    }

    Surface(
        modifier = modifier
            .testTag("output-spec-overlay")
            // 吃掉浮层内部空白区域的点击，避免穿透到关闭遮罩。
            .pointerInput(Unit) { detectTapGestures { } },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.editor_resolution), style = MaterialTheme.typography.titleMedium)
            val resolutionIndex = standardResolutionIndex(currentSize)
            DiscreteSpecSlider(
                labels = OutputPresets.RESOLUTIONS.map { it.label },
                selectedIndex = resolutionIndex,
                enabledAt = { editable },
                description = stringResource(R.string.output_spec_resolution_slider, outputSpecLabel(currentSize)),
                tagPrefix = "output-resolution",
                onCommit = { index -> requestSize(standardResolutionSize(index)) },
            )
            if (resolutionIndex == null) {
                WorkspaceMessage(
                    stringResource(R.string.output_spec_custom_active, currentSize.toString()),
                    Modifier.testTag("output-custom-size-active"),
                )
            }

            Text(stringResource(R.string.workbench_frame_rate), style = MaterialTheme.typography.titleMedium)
            DiscreteSpecSlider(
                labels = OutputPresets.FRAME_RATES.map { it.toString() },
                selectedIndex = OutputPresets.FRAME_RATES.indexOf(currentFps).takeIf { it >= 0 },
                enabledAt = { index ->
                    editable && outputFrameRateOptionEnabled(state, OutputPresets.FRAME_RATES[index])
                },
                description = stringResource(R.string.output_spec_fps_slider, currentFps),
                tagPrefix = "output-fps",
                onCommit = { index ->
                    val fps = OutputPresets.FRAME_RATES[index]
                    if (editable && fps != currentFps) onEvent(EditorUiEvent.FrameRateChanged(fps))
                },
            )
            val gatedFps = OutputPresets.FRAME_RATES.filter {
                (it == 24 || it == 25) && !outputFrameRateOptionEnabled(state, it)
            }
            if (gatedFps.isNotEmpty()) {
                val reason = when (gatedFps) {
                    listOf(24) -> R.string.output_spec_fps_gate_reason_24
                    listOf(25) -> R.string.output_spec_fps_gate_reason_25
                    else -> R.string.output_spec_fps_gate_reason
                }
                WorkspaceMessage(
                    stringResource(reason),
                    Modifier.testTag("output-fps-gate-reason"),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val mode = state.effectiveExportMode
            val modes = state.exportModeOptions
            Text(stringResource(R.string.workbench_export_mode), style = MaterialTheme.typography.titleMedium)
            Choices(
                R.string.workbench_export_mode,
                modes,
                mode,
                { stringResource(if (it == ExportMode.Composition) R.string.workbench_mode_composition else R.string.workbench_mode_pure_danmu) },
                enabled = editable,
                showLabel = false,
            ) { onEvent(EditorUiEvent.ExportModeChanged(it)) }
            WorkspaceMessage(
                stringResource(
                    when {
                        modes.size <= 1 -> R.string.workbench_mode_locked_help
                        mode == ExportMode.Composition -> R.string.workbench_mode_composition_help
                        else -> R.string.workbench_mode_pure_danmu_help
                    },
                ),
            )
            if (mode == ExportMode.Composition) {
                KeepAudioRow(
                    checked = style.videoKeepAudio && state.video?.metadata?.hasAudio == true,
                    enabled = editable && state.video?.metadata?.hasAudio == true,
                ) { onEvent(EditorUiEvent.StyleChanged(style.copy(videoKeepAudio = it))) }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OutputCapabilityStatus(state)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ToolRow(
                stringResource(R.string.output_spec_advanced),
                expanded = advanced,
                onClick = { advanced = !advanced },
            )
            if (advanced) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthInput,
                        onValueChange = { widthInput = it.filter(Char::isDigit) },
                        modifier = Modifier.weight(1f).testTag("output-custom-width"),
                        singleLine = true,
                        enabled = editable,
                        label = { Text(stringResource(R.string.studio_output_width)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = { heightInput = it.filter(Char::isDigit) },
                        modifier = Modifier.weight(1f).testTag("output-custom-height"),
                        singleLine = true,
                        enabled = editable,
                        label = { Text(stringResource(R.string.studio_output_height)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                val parsed = VideoFrameSize.parseCustom(widthInput, heightInput)
                val invalid = parsed == null && (widthInput.isNotBlank() || heightInput.isNotBlank())
                Text(
                    if (invalid) stringResource(R.string.output_spec_custom_invalid) else stringResource(
                        R.string.studio_size_limits,
                        VideoFrameSize.MIN_SIDE,
                        VideoFrameSize.MAX_SIDE,
                        VideoFrameSize.MAX_PIXELS,
                    ),
                    modifier = Modifier.testTag("output-custom-size-hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { parsed?.let(requestSize) },
                    enabled = editable && parsed != null && parsed != currentSize,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("output-custom-apply"),
                ) { Text(stringResource(R.string.output_spec_custom_apply)) }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().testTag("output-spec-summary"), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.output_spec_summary_label),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    outputSpecSummary(currentSize, currentFps),
                    modifier = Modifier.testTag("output-spec-summary-value"),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }

    pendingSize?.let { target ->
        AlertDialog(
            modifier = Modifier.testTag("output-aspect-dialog"),
            onDismissRequest = { pendingSize = null },
            title = { Text(stringResource(R.string.output_aspect_warning_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.output_aspect_warning_message,
                        state.style.size.toString(),
                        target.toString(),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingSize = null
                        if (editable) onEvent(EditorUiEvent.StyleChanged(state.style.copy(size = target)))
                    },
                    modifier = Modifier.testTag("output-aspect-confirm"),
                ) { Text(stringResource(R.string.output_aspect_warning_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingSize = null },
                    modifier = Modifier.testTag("output-aspect-cancel"),
                ) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun OutputCapabilityStatus(state: EditorUiState) {
    val loading = !state.capabilityAppliesToCurrentState || state.capability.loading
    val resolving = outputCapabilityResolving(state)
    val notice = outputCapabilityNoticeOf(state)
    val stateLabel = outputCapabilityStateLabelOf(state)
    Column(
        Modifier.fillMaxWidth().testTag("output-capability-status"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading || resolving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp).testTag("output-capability-progress"),
                    strokeWidth = 2.dp,
                )
            }
            Text(
                stringResource(R.string.output_capability_state_label, stringResource(stateLabel)),
                modifier = Modifier.testTag("output-capability-state"),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            stringResource(notice.text),
            modifier = Modifier.testTag("output-capability-notice"),
            style = MaterialTheme.typography.bodyMedium,
            color = if (notice.error) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun DiscreteSpecSlider(
    labels: List<String>,
    selectedIndex: Int?,
    enabledAt: (Int) -> Boolean,
    description: String,
    tagPrefix: String,
    onCommit: (Int) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(0) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val shownIndex = previewIndex ?: selectedIndex
    val scheme = MaterialTheme.colorScheme
    val latestEnabledAt by rememberUpdatedState(enabledAt)
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestLabels by rememberUpdatedState(labels)
    val nearestEnabled: (Float) -> Int? = { x ->
        val count = latestLabels.size
        if (count <= 1 || widthPx <= 0) {
            null
        } else {
            val slot = widthPx.toFloat() / count
            val raw = (x / slot - 0.5f).coerceIn(0f, (count - 1).toFloat())
            latestLabels.indices.filter { latestEnabledAt(it) }
                .minByOrNull { abs(it - raw) }
        }
    }

    Column {
        Box(
            Modifier.fillMaxWidth()
                .height(48.dp)
                .testTag("$tagPrefix-slider")
                .onSizeChanged { widthPx = it.width }
                .semantics {
                    contentDescription = description
                    stateDescription = shownIndex?.let { labels.getOrNull(it) }.orEmpty()
                }
                .pointerInput(labels) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        previewIndex = nearestEnabled(down.position.x)
                        var lastIndex = previewIndex
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) {
                                change.consume()
                                val next = nearestEnabled(change.position.x)
                                if (next != lastIndex) {
                                    lastIndex = next
                                    previewIndex = next
                                }
                            }
                        }
                        previewIndex = null
                        lastIndex?.let(latestOnCommit)
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val count = labels.size
                if (count <= 1) return@Canvas
                val slot = size.width / count
                val y = size.height / 2
                fun xAt(index: Int) = slot * (index + 0.5f)
                drawLine(
                    scheme.outlineVariant,
                    Offset(xAt(0), y),
                    Offset(xAt(count - 1), y),
                    4.dp.toPx(),
                    StrokeCap.Round,
                )
                if (shownIndex != null) {
                    val x = xAt(shownIndex)
                    drawLine(
                        scheme.primary,
                        Offset(xAt(0), y),
                        Offset(x, y),
                        4.dp.toPx(),
                        StrokeCap.Round,
                    )
                    drawCircle(scheme.primary, 8.dp.toPx(), Offset(x, y))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                val enabled = enabledAt(index)
                val selected = shownIndex == index
                val color = when {
                    selected -> scheme.primary
                    !enabled -> scheme.onSurface.copy(alpha = 0.38f)
                    else -> scheme.onSurfaceVariant
                }
                Box(
                    Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("$tagPrefix-$label")
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onCommit(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = color,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
