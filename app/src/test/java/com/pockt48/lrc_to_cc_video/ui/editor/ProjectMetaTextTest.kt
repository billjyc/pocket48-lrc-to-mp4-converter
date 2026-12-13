package com.pockt48.lrc_to_cc_video.ui.editor

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectMetaTextTest {
    @Test
    fun showsTodayWithTheClockTimeAndAspect() {
        val now = at(2026, 12, 13, 15, 30)
        val edited = at(2026, 12, 13, 14, 26)

        assertEquals("今天 14:26 · 16:9", ProjectMetaText.subtitle(edited, "16:9", now))
    }

    @Test
    fun showsYesterdayAcrossTheDayBoundary() {
        val now = at(2026, 12, 13, 10, 0)
        val edited = at(2026, 12, 12, 22, 5)

        assertEquals("昨天 22:05 · 8:3", ProjectMetaText.subtitle(edited, "8:3", now))
    }

    @Test
    fun showsTheMonthAndDayForOlderEdits() {
        val now = at(2026, 12, 13, 10, 0)
        val edited = at(2026, 12, 1, 9, 5)

        assertEquals("12-01 09:05 · 16:9", ProjectMetaText.subtitle(edited, "16:9", now))
    }

    @Test
    fun keepsOnlyTheKnownPartsWhenTimeOrAspectIsMissing() {
        val now = at(2026, 12, 13, 10, 0)
        val edited = at(2026, 12, 13, 8, 0)

        assertEquals("今天 08:00", ProjectMetaText.subtitle(edited, null, now))
        assertEquals("16:9", ProjectMetaText.subtitle(null, "16:9", now))
        assertNull(ProjectMetaText.subtitle(null, null, now))
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
