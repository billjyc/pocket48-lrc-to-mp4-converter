package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportEngineKindTest {

    @Test
    fun defaultsToLegacyWhenPreferenceIsMissing() {
        assertEquals(ExportEngineKind.Legacy, ExportEngineKind.restore(null))
        assertEquals(ExportEngineKind.Legacy, ExportEngineKind.restore(""))
        assertEquals(ExportEngineKind.Legacy, ExportEngineKind.restore("unknown"))
    }

    @Test
    fun restoresKnownEnginesIgnoringCase() {
        assertEquals(ExportEngineKind.Legacy, ExportEngineKind.restore("Legacy"))
        assertEquals(ExportEngineKind.Media3, ExportEngineKind.restore("Media3"))
        assertEquals(ExportEngineKind.Media3, ExportEngineKind.restore("media3"))
    }
}
