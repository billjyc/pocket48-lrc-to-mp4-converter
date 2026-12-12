package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRangeConflictTest {
    @Test
    fun reportsAConflictOnlyWhenTheRangeEndsAfterTheVideo() {
        val video = 205_000_000L
        assertTrue(videoRangeConflict(ExportRange(0, 300_000_000), video))
        assertFalse(videoRangeConflict(ExportRange(0, 205_000_000), video))
        assertFalse(videoRangeConflict(ExportRange(0, 100_000_000), video))
    }

    @Test
    fun rangeStartingAfterTheVideoAlsoConflicts() {
        val video = 205_000_000L
        assertTrue(videoRangeConflict(ExportRange(startUs = 240_000_000, endUs = 300_000_000), video))
        assertTrue(videoRangeConflict(ExportRange(startUs = 240_000_000), video))
        assertFalse(videoRangeConflict(ExportRange(startUs = 204_000_000), video))
        assertFalse(videoRangeConflict(ExportRange(startUs = 0, endUs = 205_000_000), video))
    }

    @Test
    fun fullRangeAndMissingVideoNeverConflict() {
        assertFalse(videoRangeConflict(ExportRange(), 205_000_000L))
        assertFalse(videoRangeConflict(ExportRange(), null))
        assertFalse(videoRangeConflict(ExportRange(0, 300_000_000), null))
        assertFalse(videoRangeConflict(ExportRange(0, 300_000_000), 0L))
    }

    @Test
    fun emptyRangeWithoutEndFallsBackToTheLrcDuration() {
        assertFalse(videoRangeConflict(ExportRange(startUs = 1_000_000), 205_000_000L))
    }
}
