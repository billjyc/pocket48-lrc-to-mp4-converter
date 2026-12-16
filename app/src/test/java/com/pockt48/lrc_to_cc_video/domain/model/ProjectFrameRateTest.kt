package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectFrameRateTest {

    @Test
    fun newProjectDefaultIs30Fps() {
        assertEquals(30, ProjectFrameRate.DEFAULT_FPS)
    }

    @Test
    fun validProjectFrameRateWinsOverLegacyGlobalPreference() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            assertEquals(fps, ProjectFrameRate.migrate(fps, 24))
            assertEquals(fps, ProjectFrameRate.migrate(fps, 60))
        }
    }

    @Test
    fun missingOrInvalidProjectFrameRateInheritsRecoverableLegacyGlobalPreference() {
        for (legacy in listOf(24, 25, 30, 50, 60)) {
            assertEquals(legacy, ProjectFrameRate.migrate(null, legacy))
            assertEquals(legacy, ProjectFrameRate.migrate(29, legacy))
            assertEquals(legacy, ProjectFrameRate.migrate(0, legacy))
        }
    }

    @Test
    fun missingProjectFrameRateAndUnrecoverableLegacyFallsBackTo30() {
        assertEquals(30, ProjectFrameRate.migrate(null, null))
        assertEquals(30, ProjectFrameRate.migrate(null, 29))
        assertEquals(30, ProjectFrameRate.migrate(null, 0))
        assertEquals(30, ProjectFrameRate.migrate(null, -1))
        assertEquals(30, ProjectFrameRate.migrate(null, Int.MIN_VALUE))
        assertEquals(30, ProjectFrameRate.migrate(null, Int.MAX_VALUE))
        assertEquals(30, ProjectFrameRate.migrate(29, 31))
    }

    @Test
    fun dataLayerValidityIncludes24And25IndependentOfExportGate() {
        assertTrue(ProjectFrameRate.isValid(24))
        assertTrue(ProjectFrameRate.isValid(25))
        assertTrue(ProjectFrameRate.isValid(30))
        assertTrue(ProjectFrameRate.isValid(50))
        assertTrue(ProjectFrameRate.isValid(60))
        assertFalse(ProjectFrameRate.isValid(null))
        assertFalse(ProjectFrameRate.isValid(0))
        assertFalse(ProjectFrameRate.isValid(-1))
        assertFalse(ProjectFrameRate.isValid(29))
        assertFalse(ProjectFrameRate.isValid(31))
    }
}
