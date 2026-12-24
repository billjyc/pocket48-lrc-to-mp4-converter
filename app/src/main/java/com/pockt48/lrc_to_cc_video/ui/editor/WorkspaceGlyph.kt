package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

internal enum class Glyph {
    Type, Layout, Template, Picture, Video, Time, Export, Play, Pause, Fullscreen, More, Add, Check, Chevron, Up, Down,
    Clip, Ai, Sound, Download, Ratio,
}

@Composable
internal fun WorkspaceGlyph(
    glyph: Glyph,
    description: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val icon = modifier.size(24.dp)
    Canvas(if (description == null) icon else icon.semantics { contentDescription = description }) {
        val unit = size.minDimension / 24f
        val stroke = 1.8f * unit
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun line(x: Float, y: Float, a: Float, b: Float) =
            drawLine(tint, point(x, y), point(a, b), stroke, StrokeCap.Round)
        fun rectangle(x: Float, y: Float, w: Float, h: Float) =
            drawRect(tint, point(x, y), Size(w * unit, h * unit), style = Stroke(stroke))
        when (glyph) {
            Glyph.Type -> {
                line(4f, 4f, 20f, 4f)
                line(12f, 4f, 12f, 20f)
                line(8f, 20f, 16f, 20f)
            }
            Glyph.Layout -> {
                rectangle(3f, 4f, 18f, 16f); line(9f, 4f, 9f, 20f); line(9f, 10f, 21f, 10f)
            }
            Glyph.Template -> {
                rectangle(3f, 3f, 7f, 7f)
                rectangle(14f, 3f, 7f, 7f)
                rectangle(3f, 14f, 7f, 7f)
                rectangle(14f, 14f, 7f, 7f)
            }
            Glyph.Picture -> {
                rectangle(3f, 4f, 18f, 16f); line(6f, 15f, 10f, 10f); line(10f, 10f, 17f, 16f)
                drawCircle(tint, unit, point(16f, 8f))
            }
            Glyph.Video -> {
                rectangle(3f, 5f, 18f, 14f); line(7f, 5f, 7f, 19f); line(17f, 5f, 17f, 19f)
                drawPath(Path().apply {
                    moveTo(10f * unit, 9.5f * unit); lineTo(10f * unit, 14.5f * unit)
                    lineTo(14.5f * unit, 12f * unit); close()
                }, tint)
            }
            Glyph.Time -> {
                drawCircle(tint, 8.5f * unit, point(12f, 12f), style = Stroke(stroke))
                line(12f, 7f, 12f, 12f); line(12f, 12f, 16f, 12f)
            }
            Glyph.Export -> {
                line(12f, 3f, 12f, 16f); line(7f, 8f, 12f, 3f); line(12f, 3f, 17f, 8f); line(4f, 20f, 20f, 20f)
            }
            Glyph.Play -> drawPath(Path().apply {
                moveTo(7f * unit, 4f * unit); lineTo(19f * unit, 12f * unit); lineTo(7f * unit, 20f * unit); close()
            }, tint)
            Glyph.Pause -> {
                line(8f, 5f, 8f, 19f); line(16f, 5f, 16f, 19f)
            }
            Glyph.Fullscreen -> for (x in listOf(4f, 20f)) for (y in listOf(4f, 20f)) {
                line(x, y, x + if (x == 4f) 5f else -5f, y)
                line(x, y, x, y + if (y == 4f) 5f else -5f)
            }
            Glyph.More -> listOf(5f, 12f, 19f).forEach { drawCircle(tint, 1.4f * unit, point(it, 12f)) }
            Glyph.Add -> {
                line(6f, 12f, 18f, 12f)
                line(12f, 6f, 12f, 18f)
            }
            Glyph.Check -> {
                line(5f, 12f, 10f, 17f); line(10f, 17f, 19f, 7f)
            }
            Glyph.Chevron -> {
                line(9f, 6f, 15f, 12f); line(15f, 12f, 9f, 18f)
            }
            Glyph.Up, Glyph.Down -> {
                val top = if (glyph == Glyph.Up) 9f else 15f
                val side = if (glyph == Glyph.Up) 15f else 9f
                line(6f, side, 12f, top); line(12f, top, 18f, side)
            }
            Glyph.Clip -> {
                drawCircle(tint, 2.6f * unit, point(6.5f, 7f), style = Stroke(stroke))
                drawCircle(tint, 2.6f * unit, point(6.5f, 17f), style = Stroke(stroke))
                line(8.6f, 8.4f, 20f, 17f)
                line(8.6f, 15.6f, 20f, 7f)
            }
            Glyph.Ai -> {
                drawPath(Path().apply {
                    moveTo(11f * unit, 3f * unit); lineTo(13f * unit, 9f * unit)
                    lineTo(19f * unit, 11f * unit); lineTo(13f * unit, 13f * unit)
                    lineTo(11f * unit, 19f * unit); lineTo(9f * unit, 13f * unit)
                    lineTo(3f * unit, 11f * unit); lineTo(9f * unit, 9f * unit); close()
                }, tint)
                line(18.5f, 3.5f, 18.5f, 7.5f); line(16.5f, 5.5f, 20.5f, 5.5f)
            }
            Glyph.Sound -> {
                drawPath(Path().apply {
                    moveTo(4f * unit, 9.5f * unit); lineTo(8f * unit, 9.5f * unit)
                    lineTo(12.5f * unit, 6f * unit); lineTo(12.5f * unit, 18f * unit)
                    lineTo(8f * unit, 14.5f * unit); lineTo(4f * unit, 14.5f * unit); close()
                }, tint)
                drawArc(
                    tint, -40f, 80f, false,
                    topLeft = Offset(7f * unit, 8f * unit), size = Size(8f * unit, 8f * unit),
                    style = Stroke(stroke),
                )
                drawArc(
                    tint, -40f, 80f, false,
                    topLeft = Offset(4f * unit, 5f * unit), size = Size(14f * unit, 14f * unit),
                    style = Stroke(stroke),
                )
            }
            Glyph.Download -> {
                line(12f, 4f, 12f, 15f); line(8f, 11f, 12f, 15f); line(12f, 15f, 16f, 11f)
                line(4f, 19.5f, 20f, 19.5f)
            }
            Glyph.Ratio -> {
                rectangle(3f, 5f, 18f, 14f); rectangle(8f, 9f, 8f, 6f)
            }
        }
    }
}

@Composable
internal fun ChoiceCheck(modifier: Modifier = Modifier) =
    WorkspaceGlyph(Glyph.Check, null, modifier.size(16.dp), MaterialTheme.colorScheme.primary)

@Composable
internal fun ToolLabel(@StringRes label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ToolRow(label: String, detail: String? = null, expanded: Boolean? = null, onClick: (() -> Unit)? = null) {
    val base = Modifier.fillMaxWidth().heightIn(min = if (onClick == null) 36.dp else 48.dp)
    Row(if (onClick == null) base else base.clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.weight(1f).padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
        detail?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (onClick != null) WorkspaceGlyph(
            if (expanded == null) Glyph.Chevron else if (expanded) Glyph.Up else Glyph.Down,
            null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
