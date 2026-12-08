package com.pockt48.lrc_to_cc_video.ui.components

import java.util.Locale

private val rgbHex = Regex("[0-9A-Fa-f]{6}")

internal fun parseRgbColor(value: String): Int? {
    val rgb = value.trim().removePrefix("#")
    if (!rgb.matches(rgbHex)) return null
    return rgb.toInt(16) or 0xff000000.toInt()
}

internal fun formatRgbColor(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xffffff)
