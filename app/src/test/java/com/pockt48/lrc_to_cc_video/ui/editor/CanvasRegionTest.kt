package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.RegionHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasRegionTest {
    @Test fun boundsSnapAndOverflowFollowTheSelectedTarget() {
        val base = NormalizedRect.Default
        assertEquals(0f, moveCanvasRegion(base, -.095f, 0f, false, null).left, .00001f)
        assertEquals(0f, moveCanvasRegion(base, -2f, 0f, false, null).left, .00001f)
        val overflow = moveCanvasRegion(base, -2f, 0f, true, null)
        assertTrue(overflow.left < 0f)
        assertEquals(NormalizedRect.MIN_VISIBLE, overflow.visibleWidth, .00001f)
        val comment = moveCanvasRegion(base, .3f, 0f, false, RegionHandle.BottomRight)
        assertEquals(1f, comment.right, .00001f)
        val video = moveCanvasRegion(base, .3f, 0f, true, RegionHandle.BottomRight)
        assertEquals(1.2f, video.right, .00001f)
        assertEquals(base, moveCanvasRegion(base, -2f, 0f, true, RegionHandle.BottomRight))
    }
}
