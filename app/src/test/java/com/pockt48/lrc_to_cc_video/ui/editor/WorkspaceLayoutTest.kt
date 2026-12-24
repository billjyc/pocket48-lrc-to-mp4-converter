package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.pm.ActivityInfo
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceLayoutTest {
    @Test
    fun oldRatioOpensCanvasAndNewProjectsStartOnStyle() {
        assertEquals(listOf("Video", "Ai", "Template", "Style", "Canvas", "Clips"), Panel.entries.map { it.name })
        assertEquals(Panel.Canvas, Panel.restore("Ratio"))
        assertEquals(Panel.Style, Panel.restore(null))
        assertEquals(Panel.Style, Panel.restore("removed"))
        Panel.entries.forEach { assertEquals(it, Panel.restore(it.name)) }
    }

    @Test
    fun baselineReservesThreeControlRowsAndRoomForTheMonitor() {
        for (scale in listOf(1f, 1.3f, 2f)) {
            val layout = workspaceLayout(320, 568, scale)
            assertFalse(layout.wide)
            assertTrue(layout.toolsHeightDp >= 4 * 48)
            assertTrue(568 - 56 - 48 - 70 - 60 - 2 - layout.toolsHeightDp >= 96)
        }
        assertTrue(workspaceLayout(840, 480, 1.3f).wide)
        assertEquals(200, workspaceLayout(320, 568, 1f).toolsHeightDp)
    }

    @Test
    fun shortSplitScreenReservesMonitorTransportAndTimelineBesideTools() {
        for ((width, height) in listOf(360 to 400, 500 to 350, 500 to 300)) {
            val layout = workspaceLayout(width, height, 2f)
            assertTrue(layout.wide)
            assertTrue(layout.toolsWidthDp >= 200)
            assertTrue(width - layout.toolsWidthDp >= 152)
            assertTrue(layout.toolsHeightDp >= 4 * 48)
            val body = height - layout.topDp - layout.navigationDp - 2
            assertTrue(body >= layout.toolsHeightDp)
            assertTrue(body - 48 - 70 - 32 >= 48)
        }
    }

    @Test
    fun previewFollowsOutputIncludingSquareAndHistoricalDimensions() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, previewOrientation(VideoFrameSize.Custom(1280, 480)))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, previewOrientation(VideoFrameSize.Custom(480, 854)))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, previewOrientation(VideoFrameSize.Custom(720, 720)))
    }

    @Test
    fun styleTabsSeparateTypographyFromColorAndLayoutFromSpeed() {
        assertEquals(listOf("Presets", "Size", "Color", "Format", "Layout", "Scroll"), StyleTab.entries.map { it.name })
    }
}
