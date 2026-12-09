package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkspaceScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    branded: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (branded) StudioMark()
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(painterResource(R.drawable.ic_workspace_back), stringResource(R.string.workspace_back))
                            }
                        }
                    },
                    actions = { actions() },
                )
                HorizontalDivider()
            }
        },
        bottomBar = bottomBar,
        content = content,
    )
}

@Composable
internal fun WorkspaceWidth(
    modifier: Modifier = Modifier,
    content: @Composable (horizontalPadding: androidx.compose.ui.unit.Dp) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val inset = if (maxWidth < 600.dp) WorkspaceSpacing.large else WorkspaceSpacing.extraLarge
        Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { content(inset) }
    }
}

@Composable
internal fun WorkspacePrimaryButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = WorkspaceSpacing.action),
        shape = MaterialTheme.shapes.medium,
    ) { Text(label) }
}

@Composable
internal fun WorkspaceMessage(
    message: String, modifier: Modifier = Modifier, error: Boolean = false,
) {
    Column(modifier) {
        Text(message, style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun WorkspaceFooter(includeNavigationInset: Boolean = true, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            HorizontalDivider()
            WorkspaceWidth(if (includeNavigationInset) Modifier.navigationBarsPadding() else Modifier) { inset ->
                Column(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = WorkspaceSpacing.small)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun StudioMark() {
    val tint = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 24
        drawLine(tint, Offset(1 * unit, 5 * unit), Offset(15 * unit, 5 * unit), 2 * unit)
        drawLine(tint, Offset(1 * unit, 11 * unit), Offset(23 * unit, 11 * unit), 2 * unit)
        drawLine(tint, Offset(7 * unit, 17 * unit), Offset(23 * unit, 17 * unit), 2 * unit)
    }
}
