package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal enum class AiNoticeTone { Neutral, Accent, Warning, Error }

@Composable
internal fun AiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.padding(16.dp), content = content)
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
        ) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }
}

@Composable
internal fun AiPageWidth(
    modifier: Modifier = Modifier,
    content: @Composable (horizontalPadding: androidx.compose.ui.unit.Dp) -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val inset = if (maxWidth < 600.dp) 16.dp else 24.dp
        Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { content(inset) }
    }
}

@Composable
internal fun AiSectionTitle(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun AiPill(text: String, modifier: Modifier = Modifier, tone: AiNoticeTone = AiNoticeTone.Neutral) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        AiNoticeTone.Accent -> scheme.primaryContainer to scheme.onPrimaryContainer
        AiNoticeTone.Warning -> scheme.secondaryContainer to scheme.onSecondaryContainer
        AiNoticeTone.Error -> scheme.errorContainer to scheme.onErrorContainer
        AiNoticeTone.Neutral -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Surface(modifier, shape = RoundedCornerShape(999.dp), color = container, contentColor = content) {
        Text(
            text,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun AiNotice(
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: AiNoticeTone = AiNoticeTone.Neutral,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val container = when (tone) {
        AiNoticeTone.Error -> scheme.errorContainer
        AiNoticeTone.Warning -> scheme.secondaryContainer
        AiNoticeTone.Accent -> scheme.primaryContainer
        AiNoticeTone.Neutral -> scheme.surfaceVariant
    }
    val content = when (tone) {
        AiNoticeTone.Error -> scheme.onErrorContainer
        AiNoticeTone.Warning -> scheme.onSecondaryContainer
        AiNoticeTone.Accent -> scheme.onPrimaryContainer
        AiNoticeTone.Neutral -> scheme.onSurfaceVariant
    }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container, contentColor = content) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = action,
                )
            }
        }
    }
}

@Composable
internal fun AiFakeBadge(modifier: Modifier = Modifier) {
    val largeFont = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    AiPill(
        if (largeFont) "Fake" else "模拟数据 · Fake",
        modifier.testTag("ai-fake-badge").semantics { contentDescription = "模拟数据 · Fake" },
        AiNoticeTone.Warning,
    )
}

@Composable
internal fun AiPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    WorkspacePrimaryButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled && !loading,
    )
    if (loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

@Composable
internal fun AiSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = WorkspaceSpacing.action),
        shape = MaterialTheme.shapes.medium,
    ) { Text(label) }
}

@Composable
internal fun AiBottomBar(
    header: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    WorkspaceFooter {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        ) {
            header?.invoke()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
internal fun AiCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    testTag: String? = null,
) {
    val tag = if (testTag != null) Modifier.testTag(testTag) else Modifier
    Row(
        modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch)
            .then(tag)
            .semantics { role = Role.Checkbox }
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun AiStepList(steps: List<AiStepUi>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEach { step -> AiStepRow(step) }
    }
}

@Composable
private fun AiStepRow(step: AiStepUi) {
    val scheme = MaterialTheme.colorScheme
    val (container, content, symbol) = when (step.status) {
        AiStepStatus.Done -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, "✓")
        AiStepStatus.Active -> Triple(scheme.primary, scheme.onPrimary, step.number.toString())
        AiStepStatus.Failed -> Triple(scheme.errorContainer, scheme.onErrorContainer, "!")
        AiStepStatus.Cancelled -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, "×")
        AiStepStatus.Skipped -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, "–")
        AiStepStatus.Pending -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, step.number.toString())
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(shape = CircleShape, color = container, contentColor = content, modifier = Modifier.size(28.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    if (step.status == AiStepStatus.Active) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = content,
                        )
                    } else {
                        Text(symbol, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                step.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (step.status == AiStepStatus.Pending) scheme.onSurfaceVariant else scheme.onSurface,
            )
            if (step.detail.isNotBlank()) {
                Text(
                    step.detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (step.status == AiStepStatus.Failed) scheme.error else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun AiEmptyState(
    symbol: String,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(symbol, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actions != null) {
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

@Composable
internal fun AiResultTabs(selected: AiResultTab, onSelect: (AiResultTab) -> Unit, modifier: Modifier = Modifier) {
    WorkspaceSecondaryTabs(
        tabs = AiResultTab.entries.toList(),
        selected = selected,
        label = { tab ->
            when (tab) {
                AiResultTab.Highlights -> "高光"
                AiResultTab.Summary -> "总结"
                AiResultTab.Danmu -> "弹幕"
            }
        },
        onSelect = onSelect,
        modifier = modifier.testTag("ai-result-tabs"),
    )
}

@Composable
internal fun AiTimeline(
    durationMs: Long,
    intervals: List<Pair<Long, Long>>,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val description = "候选区间 ${intervals.size} 个，原片时长 ${AiFormat.time(durationMs)}"
    Canvas(
        modifier = modifier.fillMaxWidth().height(36.dp)
            .semantics { contentDescription = description },
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(trackColor, Offset.Zero, Size(size.width, size.height), radius)
        if (durationMs <= 0L) return@Canvas
        for ((start, end) in intervals) {
            val left = (start.coerceIn(0L, durationMs).toFloat() / durationMs) * size.width
            val right = (end.coerceIn(0L, durationMs).toFloat() / durationMs) * size.width
            val width = (right - left).coerceAtLeast(4f)
            drawRoundRect(
                accent,
                Offset(left.coerceAtMost(size.width - width), size.height * 0.22f),
                Size(width, size.height * 0.56f),
                CornerRadius(4f, 4f),
            )
        }
    }
}

@Composable
internal fun AiDanmuChart(buckets: List<Int>, modifier: Modifier = Modifier) {
    val max = buckets.maxOrNull()?.coerceAtLeast(1) ?: 1
    val accent = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.surfaceVariant
    val description = "弹幕活跃度，共 ${buckets.sum()} 条有效留言"
    Canvas(
        modifier = modifier.fillMaxWidth().height(64.dp)
            .semantics { contentDescription = description },
    ) {
        if (buckets.isEmpty()) return@Canvas
        val gap = size.width * 0.01f
        val barWidth = (size.width - gap * (buckets.size - 1)) / buckets.size
        buckets.forEachIndexed { index, value ->
            val fraction = value.toFloat() / max
            val height = (size.height * fraction).coerceAtLeast(4f)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = if (value > 0) accent else base,
                topLeft = Offset(left, size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }
}

@Composable
internal fun AiScoreBadge(score: Int, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    score.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            "推荐分",
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AiInfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            Modifier.padding(start = 12.dp).weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
        )
    }
}

/** 可选择的芯片按钮，用于档位、分类与筛选。 */
@Composable
internal fun AiChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = WorkspaceSpacing.touch),
        shape = MaterialTheme.shapes.medium,
        color = when {
            selected && enabled -> scheme.primaryContainer
            !enabled -> scheme.surfaceVariant.copy(alpha = .5f)
            else -> scheme.surfaceVariant
        },
        contentColor = when {
            selected && enabled -> scheme.onPrimaryContainer
            !enabled -> scheme.onSurface.copy(alpha = .38f)
            else -> scheme.onSurface
        },
        border = BorderStroke(
            1.dp,
            when {
                selected && enabled -> scheme.primary
                else -> scheme.outlineVariant
            },
        ),
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun AiStepProgressBar(progress: Float?, modifier: Modifier = Modifier) {
    if (progress == null) {
        LinearProgressIndicator(modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier.fillMaxWidth())
    }
}

internal val AiCardSpacing = 12.dp
internal val AiPagePadding = 16.dp
