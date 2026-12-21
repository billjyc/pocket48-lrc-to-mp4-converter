package com.pockt48.lrc_to_cc_video.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object WorkspaceSpacing {
    val small = 8.dp
    val medium = 12.dp
    val large = 20.dp
    val extraLarge = 24.dp
    val section = 32.dp
    val action = 52.dp
    val touch = 48.dp
}

internal val WorkspaceShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(20.dp),
)

internal val WorkspaceTypography = Typography(
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    displayLarge = TextStyle(fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

internal val ViewerMatte = Color(0xFF0E1013)
internal val ViewerForeground = Color(0xFFF5F6F7)
internal val ViewerSecondary = Color(0xFFADB4BE)
internal val ViewerAccent = Color(0xFFC9F66C)
internal val ViewerError = Color(0xFFFF9B9B)
internal val ViewerTrack = Color(0xFF3D444D)

internal val WorkspaceLight = lightColorScheme(
    primary = Color(0xFF314719), onPrimary = Color(0xFFF0FFD4),
    primaryContainer = Color(0xFFD8E9B9), onPrimaryContainer = Color(0xFF19210D),
    secondary = Color(0xFF004F73), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1E8F4), onSecondaryContainer = Color(0xFF123446),
    surface = Color(0xFFF4F5F1), background = Color(0xFFF4F5F1), onSurface = Color(0xFF191C20),
    onBackground = Color(0xFF191C20), surfaceContainer = Color(0xFFECEEE8),
    surfaceVariant = Color(0xFFE2E6DD), surfaceContainerHigh = Color(0xFFE2E6DD),
    onSurfaceVariant = Color(0xFF48515A),
    outline = Color(0xFF66725E), outlineVariant = Color(0xFFD1D6CA),
    error = Color(0xFFA43139), errorContainer = Color(0xFFFBE5E6), onErrorContainer = Color(0xFF690D16),
)

internal val WorkspaceDark = darkColorScheme(
    primary = Color(0xFFC9F66C), onPrimary = Color(0xFF19210D),
    primaryContainer = Color(0xFF344521), onPrimaryContainer = Color(0xFFF0FFD4),
    secondary = Color(0xFF82CFFF), onSecondary = Color(0xFF0E2636),
    secondaryContainer = Color(0xFF253846), onSecondaryContainer = Color(0xFFD1E8F4),
    surface = Color(0xFF15171B), background = Color(0xFF15171B), onSurface = Color(0xFFF5F6F7),
    onBackground = Color(0xFFF5F6F7), surfaceContainer = Color(0xFF1D2025),
    surfaceVariant = Color(0xFF252A30), surfaceContainerHigh = Color(0xFF252A30),
    onSurfaceVariant = Color(0xFF9BA3AD),
    outline = Color(0xFF6C7682), outlineVariant = Color(0xFF353B43),
    error = Color(0xFFFF9B9B), errorContainer = Color(0xFF56202A), onErrorContainer = Color(0xFFFFDADD),
)
