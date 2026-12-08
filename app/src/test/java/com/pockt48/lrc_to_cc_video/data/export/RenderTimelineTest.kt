package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderTimelineTest {
    @Test
    fun boundsLayoutWorkForADenseBurstAndPreservesOrderOfNewestRows() {
        val old = List(6) { index -> Comment(1_000L + index, "", "old $index") }
        val burst = List(100_000) { index -> Comment(14_400_000, "", "burst $index") }
        val timeline = RenderTimeline(old + burst, visibleRows = 6, animationUs = 250_000)
        val during = checkNotNull(timeline.window(14_400_001_000))
        val rows = buildList { during.forEachRow { add(it) } }
        assertEquals(listOf(100_005, 100_004, 100_003, 100_002, 100_001, 100_000, 5, 4, 3, 2, 1, 0), rows)

        val done = checkNotNull(timeline.window(14_400_250_000))
        assertEquals(rows.take(6), buildList { done.forEachRow { add(it) } })
    }

    @Test
    fun honorsMillisecondBoundariesAndEasingLateInALongVideo() {
        val timestampMs = 14_399_999L
        val timestampUs = timestampMs * 1_000
        val timeline = RenderTimeline(listOf(Comment(timestampMs, "", "中🍋")), 6, 250_000)
        assertNull(timeline.window(timestampUs - 1))
        assertEquals(0, timeline.window(timestampUs)?.latestRow)
        assertEquals(0f, timeline.progress(0, timestampUs), 0f)
        assertEquals(0.5f, timeline.progress(0, timestampUs + 125_000), 0.0001f)
        assertEquals(1f, timeline.progress(0, timestampUs + 250_000), 0f)
        assertTrue(timeline.needsRedraw(timestampUs - 1, timestampUs))
        assertTrue(timeline.needsRedraw(timestampUs + 249_999, timestampUs + 250_000))
        assertFalse(timeline.needsRedraw(timestampUs + 250_000, timestampUs + 300_000))
    }

    @Test
    fun sparseFourHourClipReusesItsDrawingBetweenBursts() {
        val comments = listOf(
            Comment(0, "", "开场"),
            Comment(7_200_000, "", "两小时"),
            Comment(14_399_000, "", "接近四小时"),
        )
        val plan = ExportPlan(comments, VideoStyle(), durationMs = 14_400_000)
        val timeline = RenderTimeline(comments, 6, 250_000)
        var previousUs = -1L
        var lastRow = -1
        var redraws = 0
        for (index in 0 until plan.frameCount) {
            val currentUs = plan.presentationTimeUs(index)
            if (timeline.needsRedraw(previousUs, currentUs)) {
                lastRow = checkNotNull(timeline.window(currentUs)).latestRow
                redraws++
            }
            previousUs = currentUs
        }
        assertEquals(432_000L, plan.frameCount)
        assertEquals(2, lastRow)
        assertTrue("Sparse gaps should reuse the drawn texture: $redraws redraws", redraws in 3..30)
    }

}
