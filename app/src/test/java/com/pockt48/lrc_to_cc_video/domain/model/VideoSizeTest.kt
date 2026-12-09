package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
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
    @Test
    fun customSizeKeepsExactDimensionsAndRoundTripsThroughStorage() {
        val size = VideoFrameSize.Custom(800, 608)
        assertEquals("25:19", size.aspectLabel)
        assertEquals(size, VideoFrameSize.parseCustom(" 800 ", "608"))
        assertEquals(size, VideoFrameSize.restore(size.storageKey, 1280))
        assertEquals(VideoSize.PORTRAIT_MEDIUM, VideoFrameSize.restore("PORTRAIT_MEDIUM", null))
        assertEquals(VideoSize.MEDIUM, VideoFrameSize.restore("broken", 1280))
    }

    @Test
    fun invalidCustomDimensionsAreRejectedBeforePreviewOrExport() {
        for ((width, height) in listOf("0" to "720", "721" to "720", "4096" to "4096",
            "4098" to "600", "abc" to "720", "2147483648" to "720")) {
            assertNull(VideoFrameSize.parseCustom(width, height))
        }
        assertEquals(VideoFrameSize.Custom(4096, 2160), VideoFrameSize.parseCustom("4096", "2160"))
    }
}
