package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceDefaultsTest {
    @Test
    fun freshVsSavedDefaults() {
        val fresh = ProjectDefaults().newStyle()
        assertEquals(4, fresh.visible)
        assertEquals(34, fresh.row)
        assertEquals(26, fresh.text.fontSizePx)
        assertEquals(250, fresh.animationMs)
        val old = fresh.copy(visible = 6, row = 68, animationMs = 500)
        assertEquals(old, ProjectDefaults.fromLegacy(old).newStyle())
    }
}
