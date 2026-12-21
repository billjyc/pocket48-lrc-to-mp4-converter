package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundExportAdvisoryTest {
    @Test
    fun showsAdvisoryForKnownStrictBackgroundOems() {
        assertTrue(BackgroundExportAdvisory.shouldShow("HUAWEI", "HUAWEI"))
        assertTrue(BackgroundExportAdvisory.shouldShow("HONOR", "HONOR"))
        assertTrue(BackgroundExportAdvisory.shouldShow("HUAWEI", "HONOR"))
        assertTrue(BackgroundExportAdvisory.shouldShow("OPPO", "OPPO"))
        assertTrue(BackgroundExportAdvisory.shouldShow("vivo", "vivo"))
        assertTrue(BackgroundExportAdvisory.shouldShow("Xiaomi", "Redmi"))
    }

    @Test
    fun doesNotShowAdvisoryForStockOrUnknownOems() {
        assertFalse(BackgroundExportAdvisory.shouldShow("Google", "google"))
        assertFalse(BackgroundExportAdvisory.shouldShow("samsung", "google"))
        assertFalse(BackgroundExportAdvisory.shouldShow(null, null))
        assertFalse(BackgroundExportAdvisory.shouldShow(" ", ""))
    }
}
