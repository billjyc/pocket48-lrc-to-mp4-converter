package com.pockt48.lrc_to_cc_video.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTimestampTest {
    @Test
    fun keepsMillisecondPrecisionAcrossTimeBoundaries() {
        assertEquals("00:00:00.000", timestamp(0))
        assertEquals("00:00:00.007", timestamp(7))
        assertEquals("00:00:59.999", timestamp(59_999))
        assertEquals("00:01:00.000", timestamp(60_000))
        assertEquals("01:00:00.001", timestamp(3_600_001))
        assertEquals("100:00:00.000", timestamp(360_000_000))
    }
}
