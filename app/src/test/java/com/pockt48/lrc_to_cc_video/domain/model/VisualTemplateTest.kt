package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualTemplateTest {
    @Test fun applyingVisualsKeepsTimingAndSoundFromLatestProject() {
        val base = VideoStyle(size = VideoSize.LANDSCAPE_LARGE, durationMs = 3245, offsetMs = -12, videoKeepAudio = false)
        val other = VideoStyle(size = VideoSize.PORTRAIT_SMALL, row = 64, visible = 7, videoRegion = NormalizedRect.Default)
        val result = base.withVisuals(other, VideoSize.PORTRAIT_LARGE)
        assertEquals(base.copy(size = VideoSize.PORTRAIT_LARGE, row = 64, visible = 7, videoRegion = NormalizedRect.Default), result)
        assertEquals(34, base.row)
        assertEquals(4, base.visible)
    }

    @Test fun switchingBackgroundKeepsPortraitTextScaleAndRoundTripsWithinImage() {
        val base = VideoStyle(size = VideoSize.PORTRAIT_LARGE, solidRegion = NormalizedRect(.2f, .4f, .8f, .6f))
        val picture = base.withBackgroundImage(BackgroundImage("square", 100, 100))
        assertEquals(base.scale, picture.scale, 0f)
        assertEquals(.2f, picture.commentRegion.left, .00001f)
        val returned = picture.withBackgroundImage(null)
        assertEquals(base.solidRegion.bottom, returned.solidRegion.bottom, .00001f)
        assertEquals(base.solidRegion.top, returned.solidRegion.top, .00001f)
        assertNull(returned.customBackground)
        val legacy = picture.copy(textScaleByLongEdge = null)
        assertEquals(legacy.scale, legacy.withBackgroundImage(null).scale, 0f)
    }

    @Test fun outOfBoundsProjectsToReachableBoxEvenForThinImage() {
        val base = VideoStyle(solidRegion = NormalizedRect(.8f, .7f, .95f, .9f))
        val cropped = base.withBackgroundImage(BackgroundImage("tall", 1, 500))
        assertTrue(cropped.commentRegion.right <= 1f)
        assertTrue(cropped.commentRegion.width >= NormalizedRect.MIN_SIDE - 0.000001f)
        assertTrue(cropped.withBackgroundImage(null).solidRegion.left >= 0f)
    }
}
