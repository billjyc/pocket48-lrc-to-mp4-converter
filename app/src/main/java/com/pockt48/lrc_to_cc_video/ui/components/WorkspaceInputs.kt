package com.pockt48.lrc_to_cc_video.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.editor.ChoiceCheck
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlin.math.roundToInt

/**
 * 工作台统一的选中卡片容器：未选中为表面高亮色与描边，选中使用品牌绿容器、主色描边与内容色。
 * 供预设、昵称/正文目标、背景与分辨率等选择卡片复用，避免同层级出现不一致的选中样式。
 */
@Composable
internal fun ChoiceSurface(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = when {
        selected && enabled -> scheme.primaryContainer
        selected -> scheme.primaryContainer.copy(alpha = 0.38f)
        !enabled -> scheme.surfaceContainerHigh.copy(alpha = 0.5f)
        else -> scheme.surfaceContainerHigh
    }
    val contentColor = when {
        selected && enabled -> scheme.onPrimaryContainer
        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
        else -> scheme.onSurface
    }
    val border = when {
        selected && enabled -> scheme.primary
        selected -> scheme.primary.copy(alpha = 0.38f)
        !enabled -> scheme.outlineVariant.copy(alpha = 0.5f)
        else -> scheme.outlineVariant
    }
    Surface(
        modifier = modifier.heightIn(min = WorkspaceSpacing.touch),
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = contentColor,
        border = BorderStroke(1.dp, border),
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/** 工作台统一的分段按钮配色：选中态使用品牌绿语义，禁用态降透明度保留层次。 */
@Composable
internal fun workspaceSegmentedColors() = SegmentedButtonDefaults.colors(
    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    activeBorderColor = MaterialTheme.colorScheme.primary,
    inactiveContainerColor = Color.Transparent,
    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
    inactiveBorderColor = MaterialTheme.colorScheme.outline,
    disabledActiveContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
    disabledActiveContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledActiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
    disabledInactiveContainerColor = Color.Transparent,
    disabledInactiveContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledInactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun workspaceChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    labelColor = MaterialTheme.colorScheme.onSurface,
    iconColor = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
    disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledLeadingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledSelectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
)

@Composable
private fun workspaceChipBorder(enabled: Boolean, selected: Boolean) =
    FilterChipDefaults.filterChipBorder(
        enabled = enabled,
        selected = selected,
        borderColor = MaterialTheme.colorScheme.outlineVariant,
        selectedBorderColor = MaterialTheme.colorScheme.primary,
        disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledSelectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
    )

/**
 * 统一筛选芯片：选中态同时使用品牌绿容器、主色描边和勾选图标作为非颜色提示。
 * 有前置图标时勾选图标放在尾部，避免覆盖原有色块。
 */
@Composable
internal fun WorkspaceChoiceChip(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = label,
        leadingIcon = leadingIcon ?: if (selected) {
            { ChoiceCheck(Modifier.padding(horizontal = 1.dp)) }
        } else {
            null
        },
        trailingIcon = if (leadingIcon != null && selected) {
            { ChoiceCheck(Modifier.padding(horizontal = 1.dp)) }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch),
        colors = workspaceChipColors(),
        border = workspaceChipBorder(enabled = enabled, selected = selected),
    )
}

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
            WorkspaceChoiceChip(
                enabled = enabled,
                selected = color == value,
                onClick = { onChange(formatRgbColor(value)) },
                label = { Text(stringResource(label)) },
                leadingIcon = { ColorSample(value) },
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
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch),
                        colors = workspaceSegmentedColors(),
                        label = { Text(title(value), maxLines = 1) },
                    )
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (value in choices) {
                    WorkspaceChoiceChip(
                        enabled = enabled,
                        selected = selected == value,
                        onClick = { onSelect(value) },
                        label = { Text(title(value)) },
                    )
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

