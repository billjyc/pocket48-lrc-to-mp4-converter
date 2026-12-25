package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/** 信息面板按可用宽度换行。外层已可滚动时沿用其滚动范围。 */
@Composable
internal fun MediaPanelBody(
    page: Any,
    modifier: Modifier = Modifier,
    fixedAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scroll = key(page) { rememberScrollState() }
        val bounded = constraints.hasBoundedHeight
        Column(
            Modifier.fillMaxWidth().padding(horizontal = WorkspaceSpacing.medium, vertical = WorkspaceSpacing.small),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        ) {
            val body = if (bounded) Modifier.weight(1f, fill = false).verticalScroll(scroll) else Modifier
            Column(body.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
                content()
            }
            fixedAction?.invoke()
        }
    }
}

@Composable
internal fun MediaInfoRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun MediaAction(
    label: String,
    tag: String,
    enabled: Boolean = true,
    primary: Boolean = false,
    description: String? = null,
    onClick: () -> Unit,
) {
    val modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag(tag).let {
        if (description == null) it else it.semantics { contentDescription = description }
    }
    val padding = PaddingValues(horizontal = 10.dp)
    val content: @Composable RowScope.() -> Unit = { Text(label) }
    if (primary) {
        Button(onClick, modifier, enabled, MaterialTheme.shapes.medium, contentPadding = padding, content = content)
    } else {
        TextButton(onClick, modifier, enabled, contentPadding = padding, content = content)
    }
}

@Composable
internal fun MediaLabel(text: String, title: Boolean = false, error: Boolean = false) {
    Text(
        text,
        color = when {
            error -> MaterialTheme.colorScheme.error
            title -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        style = if (title) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
    )
}
