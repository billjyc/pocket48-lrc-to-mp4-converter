package com.pockt48.lrc_to_cc_video.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun LrcToCcVideoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) WorkspaceDark else WorkspaceLight,
        typography = WorkspaceTypography,
        shapes = WorkspaceShapes,
        content = content,
    )
}
