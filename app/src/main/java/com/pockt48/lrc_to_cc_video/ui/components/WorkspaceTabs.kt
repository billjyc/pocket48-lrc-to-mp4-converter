package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/**
 * 工作台二级 Tab：同一一级工具内切换参数分组。
 *
 * 采用轻量文字页签：选中仅用主题色文字与底部短指示线，不再绘制整块背景；
 * 宽度均分可用空间，窄屏或大字体导致文字超宽时横向滚动，确保每个页签都可触达。
 */
@Composable
internal fun <T> WorkspaceSecondaryTabs(
    tabs: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val indicatorShape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val tabMinWidth = if (tabs.isEmpty()) 0.dp else (maxWidth / tabs.size).coerceAtLeast(WorkspaceSpacing.touch)
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .testTag("editor-secondary-tabs")
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val active = tab == selected
                    val text = label(tab)
                    val tint = if (active) scheme.primary else scheme.onSurfaceVariant
                    Box(
                        Modifier.widthIn(min = tabMinWidth)
                            .heightIn(min = WorkspaceSpacing.touch)
                            .testTag("editor-secondary-tab-$text")
                            .selectable(selected = active, enabled = enabled, role = Role.Tab, onClick = { onSelect(tab) })
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.labelLarge,
                            color = tint,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                        if (active) {
                            Spacer(
                                Modifier.align(Alignment.BottomCenter)
                                    .width(26.dp)
                                    .height(3.dp)
                                    .background(scheme.primary, indicatorShape),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = scheme.outlineVariant)
        }
    }
}

/** 页签保持固定，只有配置区在小窗口或放大字体时纵向滚动。 */
@Composable
internal fun WorkspaceTabBody(
    modifier: Modifier = Modifier,
    scrollKey: Any? = null,
    content: @Composable () -> Unit,
) {
    val scroll = key(scrollKey) { rememberScrollState() }
    Column(
        modifier.fillMaxWidth().verticalScroll(scroll).padding(vertical = WorkspaceSpacing.small),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
    ) { content() }
}
