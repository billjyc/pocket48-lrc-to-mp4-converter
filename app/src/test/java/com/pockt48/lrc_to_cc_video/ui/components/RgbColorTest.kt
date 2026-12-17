package com.pockt48.lrc_to_cc_video.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RgbColorTest {
    @Test
    fun hsvRoundTripKeepsEveryPrimaryAndSecondaryColor() {
        for (rgb in listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xC9F66C, 0x15171B, 0xFFFFFF, 0x000000)) {
            val color = rgb or 0xff000000.toInt()
            val hsv = rgbToHsv(color)
            assertEquals(formatRgbColor(color), formatRgbColor(hsvToRgb(hsv[0], hsv[1], hsv[2])))
        }
    }

    @Test
    fun grayscaleKeepsTheProvidedHue() {
        assertEquals(210f, rgbToHsv(0xFF808080.toInt(), fallbackHue = 210f)[0], 0f)
        assertEquals(0f, rgbToHsv(0xFF000000.toInt(), fallbackHue = 0f)[1], 0f)
    }

    @Test
    fun hsvMapsKnownColors() {
        assertEquals(0xFFFF0000.toInt(), hsvToRgb(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), hsvToRgb(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), hsvToRgb(240f, 1f, 1f))
        assertEquals(0xFFFFFFFF.toInt(), hsvToRgb(33f, 0f, 1f))
    }

    @Test
    fun invalidHexIsRejected() {
        assertNull(parseRgbColor("#12"))
        assertNull(parseRgbColor("#GGGGGG"))
        assertNull(parseRgbColor(""))
        assertEquals(0xFF112233.toInt(), parseRgbColor(" #112233 "))
    }
}
