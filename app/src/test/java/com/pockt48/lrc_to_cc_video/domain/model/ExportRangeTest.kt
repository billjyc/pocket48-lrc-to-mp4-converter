package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportRangeTest {
    @Test
    fun galleryFolderAcceptsASingleVisibleFolderName() {
        assertTrue(OutputPreferences.isValidFolder("直播片段 2026"))
        for (name in listOf("", "..", "../回放", "A/B", "A\\B", ".hidden", "尾点.", "A:B")) {
            assertFalse(name, OutputPreferences.isValidFolder(name))
        }
    }

    @Test
    fun configurableFrameRateControlsRangeValidationEncodingAndPreview() {
        assertNull(ExportRange(0L, 40_000L).resolve(1_000_000L, 24))
        val clip = checkNotNull(ExportRange(0L, 200_000L).resolve(1_000_000L, 25))
        assertEquals(5L, clip.frameCount)
        assertEquals(40_000L, clip.outputPtsUs(1))
        assertEquals(160_000L, clip.previewTimeUs(clip.endUs))
        assertEquals(200_000L, clip.presentationEndUs)
    }

    @Test
    fun mapsNonAlignedOriginAndExclusiveEndWithOutputPtsStartingAtZero() {
        val clip = checkNotNull(ExportRange(750_001, 1_751_001).resolve(2_000_000))
        assertEquals(31L, clip.frameCount)
        assertEquals(0L, clip.outputPtsUs(0))
        assertEquals(750_001L, clip.projectTimeUs(0))
        assertEquals(783_334L, clip.previewTimeUs(783_334))
        assertEquals(1_750_001L, clip.previewTimeUs(clip.endUs))
        assertEquals(1_033_333L, clip.presentationEndUs)
    }

    @Test
    fun keepsEqualTimestampOrderAndUsesOnlyTheAlreadyShiftedProjectTime() {
        val style = VideoStyle(offsetMs = -200, durationMs = 600)
        val timeline = style.timeline(listOf(100L, 200L, 500L, 500L, 600L).mapIndexed { index, time ->
            Comment(time, "", index.toString())
        })
        val range = ExportRange(300_000, 400_000)
        val context = PrepareExportUseCase()(timeline, style, range)
        val fresh = PrepareExportUseCase()(timeline, style, range.copy(keepContext = false))
        assertEquals(listOf("0", "1", "2", "3"), context.timeline.map { it.message })
        assertEquals(listOf(0L, 0L, 300L, 300L), context.timeline.map { it.timeMs })
        assertEquals(listOf("2", "3"), fresh.timeline.map { it.message })
    }

    @Test
    fun customRangeHasAMinimumWhileTheLegacyFullTimelineStillSupportsASingleFrame() {
        assertNull(ExportRange(0L, 33_000L).resolve(100_000L))
        assertEquals(2L, ExportRange(0L, 34_000L).resolve(100_000L)?.frameCount)
        assertEquals(1L, ExportRange().resolve(1_000L)?.frameCount)
        assertNull(ExportRange(0L, 100_001L).resolve(100_000L))
        assertNull(ExportRange(100_000L).resolve(100_000L))
        assertEquals(14_399_999_000L, parseExportTimeUs("03:59:59.999"))
        assertNull(parseExportTimeUs("03:60:00.000"))
        assertNull(parseExportTimeUs("00:06:58.25"))
    }

    @Test
    fun acceptsABackgroundOnlyClipAndCountsDensityBeforeTheExclusiveEnd() {
        val timeline = listOf(Comment(1_000, "", "later"), Comment(2_000, "", "at end"))
        val plan = PrepareExportUseCase()(timeline, VideoStyle(durationMs = 3_000), ExportRange(100_000, 200_000))
        assertEquals(emptyList<Comment>(), plan.timeline)
        assertEquals(3L, plan.frameCount)
        assertEquals(1, exportTimelineDensity(timeline, 2_000_000).sum())
    }
}
