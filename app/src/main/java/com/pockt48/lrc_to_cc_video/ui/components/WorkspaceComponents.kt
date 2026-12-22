package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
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
                // 顶栏高度固定：字体放大上限与大字号工作台一致，避免 2.0 字体下标题/操作被挤成省略号或裁切。
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        density.density,
                        density.fontScale.coerceAtMost(1.3f),
                    ),
                ) {
                    TopAppBar(
                        title = {
                            if (branded) {
                                WorkspaceBrandIdentity(title)
                            } else {
                                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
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
                }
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
internal fun WorkspaceBrandIdentity(title: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.muke_brand_english),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
