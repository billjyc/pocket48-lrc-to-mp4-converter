package com.pockt48.lrc_to_cc_video.debug.bootstrap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapPtsInspectorTest {

    @Test
    fun strictlyIncreasing30FpsPtsReportsFactsWithoutInventingTolerance() {
        val pts = List(45) { index -> index * 1_000_000L / 30 }
        val stats = BootstrapPtsInspector.inspect(pts)
        assertEquals(45, stats.sampleCount)
        assertEquals(0L, stats.firstPtsUs)
        assertEquals(pts.last(), stats.lastPtsUs)
        assertTrue(stats.strictlyIncreasing)
        assertEquals(0, stats.duplicateTimestampCount)
        assertEquals(0, stats.nonMonotonicCount)
        assertNotNull(stats.averageFps)
        assertEquals(30.0, stats.averageFps!!, 0.2)
        assertTrue(stats.minIntervalUs!! in 33_333L..33_334L)
        assertTrue(stats.maxIntervalUs!! in 33_333L..33_334L)
        assertEquals("PENDING", stats.frameRateTolerancePolicy)
    }

    @Test
    fun duplicateTimestampIsDetectedAndFailsStrictIncrease() {
        val stats = BootstrapPtsInspector.inspect(listOf(0L, 33_333L, 33_333L, 66_666L))
        assertEquals(1, stats.duplicateTimestampCount)
        assertEquals(0, stats.nonMonotonicCount)
        assertFalse(stats.strictlyIncreasing)
    }

    @Test
    fun nonMonotonicTimestampsAreDetected() {
        val stats = BootstrapPtsInspector.inspect(listOf(0L, 66_666L, 33_333L))
        assertEquals(1, stats.nonMonotonicCount)
        assertFalse(stats.strictlyIncreasing)
        assertEquals(-33_333L, stats.minIntervalUs)
    }

    @Test
    fun emptyAndSingleSampleAreHandled() {
        val empty = BootstrapPtsInspector.inspect(emptyList())
        assertEquals(0, empty.sampleCount)
        assertNull(empty.firstPtsUs)
        assertNull(empty.averageFps)
        assertFalse(empty.strictlyIncreasing)

        val single = BootstrapPtsInspector.inspect(listOf(0L))
        assertEquals(1, single.sampleCount)
        assertEquals(0L, single.spanUs)
        assertNull(single.averageFps)
        assertTrue(single.strictlyIncreasing)
    }
}
