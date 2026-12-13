package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectDefaultsTest {
    @Test
    fun newProjectsStartOnBlackBackgroundAt1080pLandscape() {
        val style = ProjectDefaults().newStyle()

        assertEquals(VideoStyle.BLACK, style.background)
        assertEquals(VideoSize.LANDSCAPE_LARGE, style.size)
        assertEquals(1920, style.size.width)
        assertEquals(1080, style.size.height)
        assertEquals(VideoAspect.Landscape, (style.size as VideoSize).aspect)
    }

    @Test
    fun legacyDefaultsKeepTheStoredStyle() {
        val legacy = VideoStyle(size = VideoSize.MEDIUM, background = VideoStyle.GREEN)

        val defaults = ProjectDefaults.fromLegacy(legacy)

        assertEquals(VideoSize.MEDIUM, defaults.size)
        assertEquals(VideoStyle.GREEN, defaults.background)
        assertEquals(legacy, defaults.newStyle())
    }

    @Test
    fun videoStyleItselfKeepsItsHistoricalDefaults() {
        assertEquals(VideoSize.MEDIUM, VideoStyle().size)
        assertEquals(0xff00ff00.toInt(), VideoStyle().background)
    }
}
