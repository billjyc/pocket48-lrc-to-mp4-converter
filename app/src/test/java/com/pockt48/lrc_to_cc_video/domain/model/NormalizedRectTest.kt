package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizedRectTest {
    @Test
    fun solidProjectsUseOutputCoordinatesAndDefaultToTheWholeFrame() {
        val style = VideoStyle(size = VideoSize.MEDIUM)
        assertEquals(PixelBounds(0, 0, 1280, 480), style.commentBounds)
        val solid = style.copy(solidRegion = NormalizedRect(.5f, .25f, .75f, .75f))
        assertEquals(PixelBounds(640, 120, 960, 360), solid.commentBounds)
        val picture = CustomBackground(BackgroundImage("fixture", 480, 480), NormalizedRect.Full)
        assertEquals(PixelBounds(400, 0, 880, 480), solid.copy(customBackground = picture).commentBounds)
    }

    @Test
    fun mapsAStandardAndNonStandardImageThroughLetterboxing() {
        val area = NormalizedRect(.25f, .25f, .75f, .75f)
        val landscape = PictureBounds.fit(1920, 1080, 1280f, 720f)
        assertEquals(PixelBounds(320, 180, 960, 540), landscape.project(area))
        val portrait = PictureBounds.fit(1080, 1920, 720f, 1280f)
        assertEquals(PixelBounds(180, 320, 540, 960), portrait.project(area))
        val letterbox = PictureBounds.fit(1600, 1200, 1280f, 720f)
        assertFalse(letterbox.contains(100f, 360f))
        assertEquals(PixelBounds(400, 180, 880, 540), letterbox.project(area))
        assertEquals(PixelBounds(600, 270, 1320, 810),
            PictureBounds.fit(1600, 1200, 1920f, 1080f).project(area))
    }

    @Test
    fun reversesFitZoomAndPanAcrossViewportSizes() {
        val sizes = listOf(350f to 600f, 640f to 280f)
        for ((width, height) in sizes) {
            val transformed = PictureBounds.fit(911, 1313, width, height).transform(3.5f, 45f, -36f)
            assertEquals(.33f, transformed.fractionX(transformed.x(.33f)), .00001f)
            assertEquals(.72f, transformed.fractionY(transformed.y(.72f)), .00001f)
        }
    }

    @Test
    fun regionMovementAndEightHandlesRespectBoundsAndMinimumArea() {
        val initial = NormalizedRect(.2f, .25f, .7f, .85f)
        val moved = initial.move(4f, -3f)
        assertEquals(1f, moved.right, 0f)
        assertEquals(0f, moved.top, 0f)
        assertEquals(initial.width, moved.width, .00001f)
        assertEquals(initial.height, moved.height, .00001f)
        for (handle in RegionHandle.entries) {
            val resized = initial.resize(handle, if (handle.x == 0) 10f else -10f, if (handle.y == 0) 10f else -10f)
            if (handle.x != 0) assertEquals(initial.left, resized.left, 0f)
            if (handle.x != 2) assertEquals(initial.right, resized.right, 0f)
            if (handle.y != 0) assertEquals(initial.top, resized.top, 0f)
            if (handle.y != 2) assertEquals(initial.bottom, resized.bottom, 0f)
            assertTrue(resized.width >= .019999f && resized.height >= .019999f)
        }
        assertNull(NormalizedRect.fromEdges(.6f, .2f, .4f, .5f))
        assertNull(NormalizedRect.fromEdges(.1f, .2f, .11f, .8f))
        assertNull(NormalizedRect.fromEdges(-.01f, .1f, .6f, .6f))
        assertNull(NormalizedRect.fromEdges(.1f, Float.NaN, .7f, 1f))
    }
}
