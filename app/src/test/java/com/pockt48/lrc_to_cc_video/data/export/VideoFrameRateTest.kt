package com.pockt48.lrc_to_cc_video.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFrameRateTest {
    @Test
    fun usesVideoDurationAndPreservesFractionalRates() {
        assertEquals(30f, averageVideoFrameRate(600, 20_000_000)!!, .0001f)
        assertEquals(29.97003f, averageVideoFrameRate(600, 20_020_000)!!, .0001f)
    }

    @Test
    fun incompleteMetadataLeavesFrameRateUnknown() {
        assertNull(averageVideoFrameRate(null, 20_000_000))
        assertNull(averageVideoFrameRate(600, null))
        assertNull(averageVideoFrameRate(600, 0))
    }
}
