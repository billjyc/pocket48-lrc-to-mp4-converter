package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkspaceSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    disabledColor: Color = MaterialTheme.colorScheme.outline,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val primary = if (enabled) activeColor else disabledColor
    val track = trackColor
    Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, modifier = modifier,
        enabled = enabled, thumb = { Canvas(Modifier.size(16.dp)) { drawCircle(primary) } },
        track = {
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val from = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
                val to = size.width - from
                val fraction = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
                val y = size.height / 2
                val widthPx = size.height / 2
                drawLine(track, Offset(from, y), Offset(to, y), widthPx, StrokeCap.Round)
                if (fraction > 0f) {
                    drawLine(primary, Offset(from, y), Offset(from + (to - from) * fraction.coerceIn(0f, 1f), y),
                        widthPx, StrokeCap.Round)
                }
            }
        })
}
