package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import kotlin.math.roundToInt

private val hueStops = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color(hsvToRgb(it, 1f, 1f)) }

/**
 * 饱和度/明度二维选择区。手势在按下时即消费，因此放在可滚动弹层内也不会触发外层滚动。
 * 指示器使用黑白双环，在任意色块、深浅主题下都可辨识。
 */
@Composable
internal fun SaturationValuePanel(
    hue: Float,
    saturation: Float,
    value: Float,
    onChange: (saturation: Float, value: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.color_picker_sv_area)
    val state = stringResource(R.string.color_picker_sv_state, (saturation * 100).roundToInt(), (value * 100).roundToInt())
    Canvas(
        modifier.fillMaxWidth().height(160.dp)
            .clip(MaterialTheme.shapes.medium)
            .testTag("color-picker-sv")
            .semantics { contentDescription = label; stateDescription = state }
            .dragSelect { x, y -> onChange(x, 1f - y) },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color(hsvToRgb(hue, 1f, 1f)))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        indicator(Offset(saturation * size.width, (1f - value) * size.height))
    }
}

/** 色相选择条，0°–360° 覆盖完整色环。 */
@Composable
internal fun HueBar(hue: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.color_picker_hue)
    val state = stringResource(R.string.color_picker_hue_state, hue.roundToInt() % 360)
    Canvas(
        modifier.fillMaxWidth().height(32.dp)
            .clip(MaterialTheme.shapes.small)
            .testTag("color-picker-hue")
            .semantics { contentDescription = label; stateDescription = state }
            .dragSelect { x, _ -> onChange((x * 360f).coerceAtMost(359.99f)) },
    ) {
        drawRect(Brush.horizontalGradient(hueStops))
        indicator(Offset(hue / 360f * size.width, size.height / 2f))
    }
}

private fun DrawScope.indicator(center: Offset) {
    val radius = 10.dp.toPx()
    val x = center.x.coerceIn(0f, size.width)
    val y = center.y.coerceIn(0f, size.height)
    drawCircle(Color.Black, radius + 1.5.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
    drawCircle(Color.White, radius, Offset(x, y), style = Stroke(2.5.dp.toPx()))
}

/** 按下即选取并持续跟随拖动，坐标归一化到 0..1；消费全部事件以避免与弹层滚动冲突。 */
private fun Modifier.dragSelect(onPosition: (x: Float, y: Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val width = size.width.toFloat().coerceAtLeast(1f)
        val height = size.height.toFloat().coerceAtLeast(1f)
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onPosition((down.position.x / width).coerceIn(0f, 1f), (down.position.y / height).coerceIn(0f, 1f))
        drag(down.id) { change ->
            change.consume()
            onPosition((change.position.x / width).coerceIn(0f, 1f), (change.position.y / height).coerceIn(0f, 1f))
        }
    }
}
