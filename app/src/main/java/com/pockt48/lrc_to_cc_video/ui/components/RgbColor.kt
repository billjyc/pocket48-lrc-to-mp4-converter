package com.pockt48.lrc_to_cc_video.ui.components

import java.util.Locale
import kotlin.math.roundToInt

private val rgbHex = Regex("[0-9A-Fa-f]{6}")

internal fun parseRgbColor(value: String): Int? {
    val rgb = value.trim().removePrefix("#")
    if (!rgb.matches(rgbHex)) return null
    return rgb.toInt(16) or 0xff000000.toInt()
}

internal fun formatRgbColor(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xffffff)

/**
 * 将 RGB 颜色转换为 [色相 0..360)、饱和度 0..1、明度 0..1。
 * 灰阶和黑色没有确定色相时保留 [fallbackHue]，避免在 RGB 或 HEX 编辑后色相条无故跳回 0°。
 */
internal fun rgbToHsv(color: Int, fallbackHue: Float = 0f): FloatArray {
    val r = ((color ushr 16) and 255) / 255f
    val g = ((color ushr 8) and 255) / 255f
    val b = (color and 255) / 255f
    val max = maxOf(r, g, b)
    val delta = max - minOf(r, g, b)
    val hue = when {
        delta == 0f -> fallbackHue
        max == r -> 60f * (((g - b) / delta).mod(6f))
        max == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }
    return floatArrayOf(hue.mod(360f), if (max == 0f) 0f else delta / max, max)
}

/** 将 HSV 转换为不透明 ARGB；输入超出范围时夹取。 */
internal fun hsvToRgb(hue: Float, saturation: Float, value: Float): Int {
    val h = hue.mod(360f)
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val chroma = v * s
    val x = chroma * (1f - kotlin.math.abs((h / 60f).mod(2f) - 1f))
    val m = v - chroma
    val (r, g, b) = when ((h / 60f).toInt()) {
        0 -> Triple(chroma, x, 0f)
        1 -> Triple(x, chroma, 0f)
        2 -> Triple(0f, chroma, x)
        3 -> Triple(0f, x, chroma)
        4 -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    fun channel(value: Float) = ((value + m) * 255f).roundToInt().coerceIn(0, 255)
    return 0xff000000.toInt() or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}
