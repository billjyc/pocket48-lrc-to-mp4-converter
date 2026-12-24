package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun MediaPanelRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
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
    val modifier = Modifier.height(48.dp).testTag(tag).let {
        if (description == null) it else it.semantics { contentDescription = description }
    }
    val padding = PaddingValues(horizontal = 10.dp)
    val content: @Composable RowScope.() -> Unit = { Text(label, maxLines = 1, softWrap = false) }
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
        maxLines = 1,
        softWrap = false,
        color = when {
            error -> MaterialTheme.colorScheme.error
            title -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        style = if (title) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
    )
}
