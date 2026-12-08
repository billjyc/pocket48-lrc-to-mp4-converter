package com.pockt48.lrc_to_cc_video.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderProgressTest {
    @Test
    fun holdsBackInputAndReportsOnlyWrittenSamplesAcrossFourHours() {
        val frames = 432_000L
        val progress = EncoderProgress(frames)
        assertTrue(progress.hasInputCapacity(31))
        assertFalse(progress.hasInputCapacity(32))
        assertEquals(0, progress.sampleWritten())
        assertTrue(progress.hasInputCapacity(32))
        repeat(215_998) { progress.sampleWritten() }
        assertEquals(49, progress.sampleWritten())
        repeat(215_999) { progress.sampleWritten() }
        assertEquals(99, progress.sampleWritten())
        assertEquals(frames, progress.writtenFrames)
        assertThrows(IllegalStateException::class.java) { progress.sampleWritten() }
    }

    @Test
    fun detectsStallsAndRetainsTheOriginalWriterFailure() {
        var now = 0L
        val progress = EncoderProgress(30) { now }
        now = 14_000_000_000
        progress.checkHealthy()
        progress.sampleWritten()
        now = 28_999_999_999
        progress.checkHealthy()
        now++
        assertThrows(IllegalStateException::class.java) { progress.checkHealthy() }

        val failure = IllegalArgumentException("muxer failure")
        progress.failed(failure)
        assertSame(failure, assertThrows(IllegalArgumentException::class.java) { progress.checkHealthy() })
    }
}
