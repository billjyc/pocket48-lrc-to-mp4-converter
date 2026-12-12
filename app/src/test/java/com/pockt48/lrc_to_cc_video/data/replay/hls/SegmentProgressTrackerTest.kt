package com.pockt48.lrc_to_cc_video.data.replay.hls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentProgressTrackerTest {
    @Test
    fun `total is unknown before any segment completes`() {
        val tracker = SegmentProgressTracker(totalDurationMs = 60_000)

        tracker.addBytes(1024)

        val snapshot = tracker.snapshot()
        assertEquals(1024L, snapshot.downloadedBytes)
        assertNull(snapshot.totalBytes)
        assertEquals(0, snapshot.completedSegments)
    }

    @Test
    fun `estimates total bytes from completed duration`() {
        val tracker = SegmentProgressTracker(totalDurationMs = 60_000)

        tracker.addBytes(5_000_000)
        tracker.segmentCompleted(6_000)

        val snapshot = tracker.snapshot()
        assertEquals(5_000_000L, snapshot.downloadedBytes)
        assertEquals(50_000_000L, snapshot.totalBytes)
        assertEquals(1, snapshot.completedSegments)
    }

    @Test
    fun `estimate never drops below already downloaded bytes`() {
        val tracker = SegmentProgressTracker(totalDurationMs = 1_000)

        // 最后一小段时按比例估算可能小于已下载量，必须收敛到已下载字节。
        tracker.addBytes(9_000_000)
        tracker.segmentCompleted(1_000)

        assertEquals(9_000_000L, tracker.snapshot().totalBytes)
    }

    @Test
    fun `seed keeps resume progress instead of restarting from zero`() {
        val tracker = SegmentProgressTracker(totalDurationMs = 60_000)

        tracker.seed(bytes = 30_000_000, durationMs = 30_000, segments = 5)
        tracker.addBytes(1_000_000)

        val snapshot = tracker.snapshot()
        assertEquals(31_000_000L, snapshot.downloadedBytes)
        assertEquals(5, snapshot.completedSegments)
        assertEquals(62_000_000L, snapshot.totalBytes)
    }

    @Test
    fun `zero total duration is coerced so the estimate stays finite`() {
        val tracker = SegmentProgressTracker(totalDurationMs = 0)

        tracker.addBytes(2_000)
        tracker.segmentCompleted(1_000)

        assertTrue(tracker.snapshot().totalBytes!! >= 2_000L)
    }
}
