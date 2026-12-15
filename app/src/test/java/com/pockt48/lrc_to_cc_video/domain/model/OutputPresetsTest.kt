package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 标准输出预设与 OutputSpec 的冻结契约。 */
class OutputPresetsTest {

    @Test
    fun resolutionsMatchTheFrozenContract() {
        assertEquals(
            listOf(
                ResolutionPreset(854, 480, "480p"),
                ResolutionPreset(1280, 720, "720p"),
                ResolutionPreset(1920, 1080, "1080p"),
            ),
            OutputPresets.RESOLUTIONS,
        )
    }

    @Test
    fun frameRatesMatchTheFrozenContract() {
        assertEquals(listOf(24, 25, 30, 50, 60), OutputPresets.FRAME_RATES)
    }

    @Test
    fun outputSpecKeepsItsFieldsAndDistinguishesFps() {
        val spec = OutputSpec(width = 1920, height = 1080, fps = 30)

        assertEquals(1920, spec.width)
        assertEquals(1080, spec.height)
        assertEquals(30, spec.fps)
        assertEquals(spec, OutputSpec(1920, 1080, 30))
        assertNotEquals(spec, OutputSpec(1920, 1080, 60))
        assertNotEquals(spec, OutputSpec(1280, 720, 30))
    }
}
