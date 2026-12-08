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
    val large = 16.dp
    val extraLarge = 24.dp
    val section = 32.dp
    val action = 52.dp
    val touch = 48.dp
}

internal val WorkspaceShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

internal val WorkspaceTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

private val LightSurface = Color(0xFFF7F9FC)
private val DarkSurface = Color(0xFF111820)

internal val WorkspaceLight = lightColorScheme(
    primary = Color(0xFF005B76), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEAF4), onPrimaryContainer = Color(0xFF073848),
    secondary = Color(0xFF435667), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAE7F0), onSecondaryContainer = Color(0xFF14212D),
    surface = LightSurface, background = LightSurface, onSurface = Color(0xFF14212D),
    onBackground = Color(0xFF14212D), surfaceContainer = Color(0xFFE9EFF4),
    surfaceVariant = Color(0xFFE9EFF4), onSurfaceVariant = Color(0xFF435667),
    outline = Color(0xFF617585), outlineVariant = Color(0xFFCBD6DF),
    error = Color(0xFFA9212B), errorContainer = Color(0xFFFBE5E6), onErrorContainer = Color(0xFF690D16),
)

internal val WorkspaceDark = darkColorScheme(
    primary = Color(0xFF8DD3EB), onPrimary = Color(0xFF082F40),
    primaryContainer = Color(0xFF154B5F), onPrimaryContainer = Color(0xFFCBEEFA),
    secondary = Color(0xFFB3C4D1), onSecondary = Color(0xFF182832),
    secondaryContainer = Color(0xFF304350), onSecondaryContainer = Color(0xFFEEF4FA),
    surface = DarkSurface, background = DarkSurface, onSurface = Color(0xFFEEF4FA),
    onBackground = Color(0xFFEEF4FA), surfaceContainer = Color(0xFF1C2832),
    surfaceVariant = Color(0xFF1C2832), onSurfaceVariant = Color(0xFFB3C4D1),
    outline = Color(0xFF8195A5), outlineVariant = Color(0xFF405161),
    error = Color(0xFFFFB3B7), errorContainer = Color(0xFF56202A), onErrorContainer = Color(0xFFFFDADD),
)
