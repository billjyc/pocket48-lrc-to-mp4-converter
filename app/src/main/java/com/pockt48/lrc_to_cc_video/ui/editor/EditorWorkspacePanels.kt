package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import com.pockt48.lrc_to_cc_video.ui.components.ChoiceSurface
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSlider
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceTextStyle
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs

internal enum class DefaultStyleTab(@param:StringRes val label: Int) {
    Presets(R.string.workbench_style_presets),
    Font(R.string.workbench_style_font),
    Color(R.string.workbench_style_color),
    Scroll(R.string.workbench_style_scroll),
}

internal enum class StyleTab(@param:StringRes val label: Int) {
    Presets(R.string.ue101_workspace_presets),
    Size(R.string.editor_font),
    Color(R.string.workbench_style_color),
    Format(R.string.ue101_workspace_format),
    Layout(R.string.ue101_workspace_layout),
    Scroll(R.string.workbench_style_scroll),
}

@Composable
internal fun StylePanelContent(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onApplyDefaults: () -> Unit,
    onSaveDefaults: (() -> Unit)?,
) {
    var tab by rememberSaveable { mutableStateOf(StyleTab.Presets) }
    val style = state.style
    val controls = rememberSaveableStateHolder()
    WorkspaceSecondaryTabs(StyleTab.entries, tab, { stringResource(it.label) }, { tab = it })
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        when (tab) {
            StyleTab.Presets, StyleTab.Color, StyleTab.Format -> controls.SaveableStateProvider("text") {
                WorkspaceTextStyle(
                    style = style.text,
                    tab = tab,
                    enabled = state.ready,
                    onChange = { onEvent(EditorUiEvent.TextStyleChanged(it)) },
                    onApplyDefaults = onApplyDefaults,
                    onSaveDefaults = onSaveDefaults,
                )
            }
            StyleTab.Size -> {
                StyleSlider(
                    R.string.editor_font, style.font, 18..40, R.string.editor_value_px, "style-size-slider", state.ready,
                ) { onEvent(EditorUiEvent.TextStyleChanged(style.text.copy(fontSizePx = it))) }
                LineHeightWarning(style)
            }
            StyleTab.Layout -> {
                StyleSlider(
                    R.string.ue101_workspace_rows, style.visible, 3..8, R.string.ue101_workspace_rows_value,
                    "style-rows-slider", state.ready,
                ) { onEvent(EditorUiEvent.StyleChanged(style.copy(visible = it))) }
                StyleSlider(
                    R.string.ue101_workspace_line_height, style.row, 34..100, R.string.editor_value_px,
                    "style-row-height-slider", state.ready,
                ) { onEvent(EditorUiEvent.StyleChanged(style.copy(row = it))) }
                LineHeightWarning(style)
            }
            StyleTab.Scroll -> ScrollSpeed(style, state.ready) { onEvent(EditorUiEvent.StyleChanged(it)) }
        }
    }
}

@Composable
private fun StyleSlider(
    @StringRes labelId: Int,
    value: Int,
    range: IntRange,
    @StringRes valueId: Int,
    tag: String,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    val label = stringResource(labelId)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 256.dp
        val textStyle = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 2.dp else 8.dp),
        ) {
            Text(label, style = textStyle)
            WorkspaceSlider(
                value = value.toFloat(),
                onValueChange = { onChange(it.roundToInt()) },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                thumbHeight = 48.dp,
                modifier = Modifier.weight(1f).testTag(tag).semantics { contentDescription = label },
                enabled = enabled,
            )
            Text(stringResource(valueId, value), style = textStyle, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun LineHeightWarning(style: VideoStyle) {
    // CommentRenderer 逐行取设定高度和实际文字所需高度的较大值。
    if (style.font > style.row) {
        Text(
            stringResource(R.string.ue101_workspace_line_warning),
            Modifier.testTag("style-line-height-warning"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScrollSpeed(style: VideoStyle, enabled: Boolean, onChange: (VideoStyle) -> Unit) {
    Text(
        stringResource(R.string.ue101_workspace_ms, style.animationMs),
        Modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(500 to R.string.workbench_gentle, 250 to R.string.workbench_standard, 150 to R.string.workbench_fast)
            .forEach { (ms, label) ->
                val selected = style.animationMs == ms
                ChoiceSurface(
                    Modifier.height(48.dp).selectable(selected, enabled, Role.RadioButton) {
                        onChange(style.copy(animationMs = ms))
                    },
                    selected, enabled,
                ) {
                    Text(stringResource(label), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
    }
}
