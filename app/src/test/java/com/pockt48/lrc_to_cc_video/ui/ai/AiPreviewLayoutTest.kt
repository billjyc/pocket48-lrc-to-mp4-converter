package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.model.displayedSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPreviewLayoutTest {
    private fun fitted(width: Int, height: Int, rotation: Int, containerWidth: Float = 1000f): Pair<Float, Float> {
        val (w, h) = displayedSize(width, height, rotation)
        val aspect = requireNotNull(AiPreviewLayout.videoAspect(w, h))
        val container = AiPreviewLayout.containerAspect(aspect)
        return AiPreviewLayout.fittedSize(containerWidth, containerWidth / container, aspect)
    }

    @Test
    fun portrait916KeepsAspectInsideA34ContainerWithPillarbox() {
        val (w, h) = fitted(540, 960, 0)
        assertEquals(540f / 960f, w / h, 1e-4f)
        assertEquals(1000f / (3f / 4f), h, 1e-2f)
        assertTrue(w < 1000f)
    }

    @Test
    fun landscape169FillsTheWidthExactly() {
        val (w, h) = fitted(1920, 1080, 0)
        assertEquals(1000f, w, 1e-3f)
        assertEquals(1920f / 1080f, w / h, 1e-4f)
    }

    @Test
    fun rotationMetadataSwapsTheDisplayedAspect() {
        val (w90, h90) = fitted(1920, 1080, 90)
        assertEquals(1080f / 1920f, w90 / h90, 1e-4f)
        val (w270, h270) = fitted(1920, 1080, -90)
        assertEquals(1080f / 1920f, w270 / h270, 1e-4f)
        val (w180, h180) = fitted(1920, 1080, 180)
        assertEquals(1920f / 1080f, w180 / h180, 1e-4f)
    }

    @Test
    fun ultraWideAndSquareNeverStretchOrCrop() {
        for ((w, h) in listOf(2560 to 1080, 1080 to 1080, 720 to 1600)) {
            val aspect = w.toFloat() / h
            val container = AiPreviewLayout.containerAspect(aspect)
            val (fw, fh) = AiPreviewLayout.fittedSize(1000f, 1000f / container, aspect)
            assertEquals(aspect, fw / fh, 1e-4f)
            assertTrue(fw <= 1000f + 1e-3f && fh <= 1000f / container + 1e-3f)
        }
    }

    @Test
    fun invalidSizeFallsBackWithoutStretchingDecision() {
        assertNull(AiPreviewLayout.videoAspect(0, 1080))
        assertEquals(16f / 9f, AiPreviewLayout.containerAspect(null), 1e-6f)
        assertFalse(AiPreviewLayout.fitsByHeight(16f / 9f, 16f / 9f))
    }
}
