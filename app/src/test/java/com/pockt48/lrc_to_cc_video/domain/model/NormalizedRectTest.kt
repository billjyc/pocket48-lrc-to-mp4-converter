package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun videoRegionPanAllowsOverflowButKeepsAReachableEdge() {
        val region = NormalizedRect(.1f, .2f, .9f, .8f)
        val right = region.pan(4f, 0f)
        assertEquals(1f - NormalizedRect.MIN_VISIBLE, right.left, TOLERANCE)
        assertEquals(NormalizedRect.MIN_VISIBLE, right.visibleWidth, TOLERANCE)
        assertEquals(region.width, right.width, TOLERANCE)
        val topLeft = region.pan(-3f, -3f)
        assertEquals(NormalizedRect.MIN_VISIBLE - region.width, topLeft.left, TOLERANCE)
        assertEquals(NormalizedRect.MIN_VISIBLE - region.height, topLeft.top, TOLERANCE)
        assertEquals(NormalizedRect.MIN_VISIBLE, topLeft.visibleWidth, TOLERANCE)
        assertEquals(NormalizedRect.MIN_VISIBLE, topLeft.visibleHeight, TOLERANCE)
    }

    @Test
    fun videoRegionPanKeepsRegionsSmallerThanTheReachableEdgeFullyVisible() {
        val small = NormalizedRect(.4f, .4f, .45f, .45f)
        val panned = small.pan(-9f, 9f)
        assertEquals(0f, panned.left, TOLERANCE)
        assertEquals(1f - small.height, panned.top, TOLERANCE)
        assertEquals(small.width, panned.visibleWidth, TOLERANCE)
        assertEquals(small.height, panned.visibleHeight, TOLERANCE)
        assertEquals(0f, small.move(-9f, 9f).left, 0f)
    }

    @Test
    fun resizingAnOverflowedVideoRegionKeepsTheReachableEdge() {
        val region = NormalizedRect(.1f, .2f, .9f, .8f).pan(4f, 0f)
        val shrunk = region.resize(RegionHandle.Left, .1f, .5f)
        assertEquals(.1f, shrunk.left, TOLERANCE)
        assertEquals(region.right, shrunk.right, TOLERANCE)
        val collapsed = region.resize(RegionHandle.Left, 1f, .5f)
        assertEquals(NormalizedRect.MIN_VISIBLE, collapsed.visibleWidth, TOLERANCE)
        assertEquals(region.right - 1f, collapsed.width, TOLERANCE)
    }

    @Test
    fun videoRegionPanStepsAccumulateLikeOneLargeDrag() {
        val region = NormalizedRect(.1f, .2f, .9f, .8f)
        var stepped = region
        repeat(80) { stepped = stepped.pan(.05f, .02f) }
        val oneShot = region.pan(4f, 1.6f)
        assertEquals(oneShot.left, stepped.left, .0001f)
        assertEquals(oneShot.top, stepped.top, .0001f)
        assertEquals(oneShot.right, stepped.right, .0001f)
        assertEquals(oneShot.bottom, stepped.bottom, .0001f)
    }

    @Test
    fun onlyVideoRegionRestoreAcceptsOverflowAndStillRejectsLossOfTheReachableEdge() {
        val overflowed = NormalizedRect(.1f, .2f, .9f, .8f).pan(4f, 4f)
        assertTrue(overflowed.right > 1f && overflowed.bottom > 1f)
        assertNull(NormalizedRect.fromEdges(overflowed.left, overflowed.top, overflowed.right, overflowed.bottom))
        assertEquals(overflowed, NormalizedRect.fromEdges(overflowed.left, overflowed.top, overflowed.right, overflowed.bottom,
            allowOverflow = true))
        assertNull(NormalizedRect.fromEdges(1.2f, .2f, 2f, .8f, allowOverflow = true))
        assertNull(NormalizedRect.fromEdges(-.5f, .2f, .03f, .8f, allowOverflow = true))
        assertEquals(NormalizedRect.Full, NormalizedRect.fromEdges(0f, 0f, 1f, 1f, allowOverflow = true))
    }

    @Test
    fun thinBottomStripIsStillValidButFlaggedAsDegenerate() {
        // 历史手势调试遗留的 8% 高贴底区域：合法（可触达），但会让画面只露出一条边。
        val strip = NormalizedRect.fromEdges(0f, .92f, 1f, 1f, allowOverflow = true)
        assertNotNull(strip)
        assertTrue(strip!!.videoRegionLooksDegenerate)
        val narrow = NormalizedRect.fromEdges(.375f, .92f, .583f, 1f, allowOverflow = true)!!
        assertTrue(narrow.videoRegionLooksDegenerate)
    }

    @Test
    fun fullAndReasonableCustomRegionsAreNotFlagged() {
        assertFalse(NormalizedRect.Full.videoRegionLooksDegenerate)
        assertFalse(NormalizedRect.Default.videoRegionLooksDegenerate)
        assertFalse(NormalizedRect(.25f, .25f, .75f, .75f).videoRegionLooksDegenerate)
        // 越界到只剩一条可触达边缘时同样属于「只露出一条边」，需要提示。
        assertTrue(NormalizedRect.fromEdges(.1f, .2f, .9f, .8f, allowOverflow = true)!!.pan(1f, 0f)
            .videoRegionLooksDegenerate)
    }

    @Test
    fun resettingFromAFullCanvasRegionKeepsAnEdgeToGrab() {
        val panned = NormalizedRect.Full.pan(0f, -1f)
        assertEquals(NormalizedRect.MIN_VISIBLE, panned.bottom, TOLERANCE)
        assertEquals(NormalizedRect.MIN_VISIBLE, panned.visibleHeight, TOLERANCE)
        assertEquals(NormalizedRect.Full, NormalizedRect.Full.pan(0f, 0f))
    }

    @Test
    fun uniformScaleKeepsTheFocalPointAndPreservesAspectRatio() {
        val region = NormalizedRect(.2f, .3f, .6f, .6f)
        val scaled = region.scaleUniform(2f, .5f, .5f)
        assertEquals(region.width * 2f, scaled.width, TOLERANCE)
        assertEquals(region.height * 2f, scaled.height, TOLERANCE)
        assertEquals(region.width / region.height, scaled.width / scaled.height, TOLERANCE)
        // 以同一焦点缩回 0.5 回到原区域，验证焦点在缩放中保持不动。
        val back = scaled.scaleUniform(.5f, .5f, .5f)
        assertEquals(region.left, back.left, TOLERANCE)
        assertEquals(region.top, back.top, TOLERANCE)
        assertEquals(region.right, back.right, TOLERANCE)
        assertEquals(region.bottom, back.bottom, TOLERANCE)
    }

    @Test
    fun uniformScaleClampsToTheMinimumSideAndKeepsAReachableEdge() {
        val region = NormalizedRect(.3f, .3f, .7f, .7f)
        val shrunk = region.scaleUniform(.0001f, .5f, .5f)
        assertTrue(shrunk.width >= NormalizedRect.MIN_SIDE - TOLERANCE)
        assertTrue(shrunk.visibleWidth >= minOf(shrunk.width, NormalizedRect.MIN_VISIBLE) - TOLERANCE)
        val grown = region.scaleUniform(100f, .5f, .5f)
        assertTrue(grown.width > 1f && grown.height > 1f)
        assertEquals(1f, grown.visibleWidth, TOLERANCE)
        assertEquals(1f, grown.visibleHeight, TOLERANCE)
    }

    @Test
    fun cornerScaleKeepsTheOppositeCornerFixedAndPreservesAspectRatio() {
        val region = NormalizedRect(.1f, .2f, .5f, .5f)
        val scaled = region.scaleFromCorner(RegionHandle.BottomRight, .9f, .9f)
        assertEquals(region.left, scaled.left, TOLERANCE)
        assertEquals(region.top, scaled.top, TOLERANCE)
        assertEquals(scaled.width / scaled.height, region.width / region.height, TOLERANCE)
    }

    @Test
    fun snapperAlignsCenterAndEdgesAndReturnsGuides() {
        val nearCenter = RegionSnapper.snap(NormalizedRect(.245f, .4f, .755f, .6f))
        assertEquals(.5f, (nearCenter.region.left + nearCenter.region.right) / 2f, TOLERANCE)
        assertTrue(.5f in nearCenter.verticalGuides)

        val nearLeft = RegionSnapper.snap(NormalizedRect(.005f, .2f, .5f, .5f))
        assertEquals(0f, nearLeft.region.left, TOLERANCE)
        assertTrue(0f in nearLeft.verticalGuides)

        val offTarget = RegionSnapper.snap(NormalizedRect(.3f, .3f, .6f, .6f))
        assertTrue(offTarget.verticalGuides.isEmpty() && offTarget.horizontalGuides.isEmpty())
        assertEquals(NormalizedRect(.3f, .3f, .6f, .6f), offTarget.region)
    }

    private companion object {
        const val TOLERANCE = .00001f
    }
}
