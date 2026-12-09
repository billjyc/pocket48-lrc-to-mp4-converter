package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSizeTest {
    @Test
    fun everyPresetFitsItsAdvertisedAspectAndHasEvenDimensions() {
        for (aspect in VideoAspect.entries) {
            val (width, height) = aspect.label.split(':').map(String::toInt)
            assertEquals(3, aspect.sizes.size)
            for (size in aspect.sizes) {
                assertEquals(width * size.height, height * size.width)
                assertTrue(size.width % 2 == 0 && size.height % 2 == 0)
                assertEquals(size, VideoSize.restore(size.name, null))
            }
        }
    }

    @Test
    fun switchingAspectKeepsResolutionTierAndLegacySizesRestore() {
        assertEquals(VideoSize.MEDIUM, VideoSize.restore(null, 1280))
        assertEquals(VideoSize.LANDSCAPE_MEDIUM, VideoSize.MEDIUM.withAspect(VideoAspect.Landscape))
        assertEquals(VideoSize.PORTRAIT_MEDIUM, VideoSize.MEDIUM.withAspect(VideoAspect.Portrait))
        assertEquals(VideoSize.SQUARE_MEDIUM, VideoSize.PORTRAIT_MEDIUM.withAspect(VideoAspect.Square))
    }
}
