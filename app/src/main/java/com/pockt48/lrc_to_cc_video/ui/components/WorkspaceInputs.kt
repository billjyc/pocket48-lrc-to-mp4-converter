package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlin.math.roundToInt

private val nicknameColors = listOf(
    R.string.studio_color_lime to 0xFFC8DF78.toInt(),
    R.string.studio_color_gold to 0xFFF7D470.toInt(),
    R.string.studio_color_sky to 0xFF74D9FF.toInt(),
    R.string.studio_color_pink to 0xFFF8A9DB.toInt(),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NicknameColorField(
    color: Int,
    enabled: Boolean = true,
    showValue: Boolean = false,
    onChange: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.editor_nickname))
        if (showValue) Text(formatRgbColor(color), style = MaterialTheme.typography.labelMedium,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
        nicknameColors.forEach { (label, value) ->
            FilterChip(
                enabled = enabled, selected = color == value, onClick = { onChange(formatRgbColor(value)) },
                label = { Text(stringResource(label)) }, leadingIcon = { ColorSample(value) },
            )
        }
    }
    CustomColorButton(color, enabled) { onChange(formatRgbColor(it)) }
}

@Composable
internal fun GroupTitle(@StringRes label: Int, separate: Boolean = false) {
    if (separate) HorizontalDivider(Modifier.padding(vertical = WorkspaceSpacing.small))
    Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(
    @StringRes label: Int,
    choices: List<T>,
    selected: T?,
    title: @Composable (T) -> String,
    enabled: Boolean = true,
    showLabel: Boolean = true,
    onSelect: (T) -> Unit,
) {
    if (showLabel) Text(stringResource(label))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (choices.size in 2..3 && maxWidth >= 280.dp && LocalDensity.current.fontScale <= 1.2f) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { index, value ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index, choices.size, MaterialTheme.shapes.small),
                        onClick = { onSelect(value) },
                        selected = selected == value,
                        enabled = enabled,
                        label = { Text(title(value)) },
                    )
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (value in choices) {
                    FilterChip(enabled = enabled, selected = selected == value, onClick = { onSelect(value) },
                        label = { Text(title(value)) })
                }
            }
        }
    }
}

@Composable
internal fun NumberSlider(
    @StringRes label: Int,
    value: Int,
    range: IntRange,
    @StringRes format: Int,
    enabled: Boolean = true,
    onChange: (Int) -> Unit,
) {
    val labelText = stringResource(label)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(labelText, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(format, value), style = MaterialTheme.typography.labelLarge,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
    WorkspaceSlider(
        value = value.toFloat(),
        enabled = enabled,
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
    )
}

