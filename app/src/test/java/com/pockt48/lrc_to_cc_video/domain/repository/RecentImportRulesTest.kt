package com.pockt48.lrc_to_cc_video.domain.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RecentImportRulesTest {
    private fun entry(address: String, editedAt: Long? = null) =
        RecentImport(name = address, source = CommentSource.Link(address), lastEditedAt = editedAt)

    private fun List<RecentImport>.addresses() = map { (it.source as CommentSource.Link).address }

    @Test
    fun ordersByLastEditedTimeAndKeepsLegacyEntriesInTheirOriginalOrder() {
        val legacyFirst = entry("https://a")
        val legacySecond = entry("https://b")
        val edited = entry("https://c", editedAt = 100L)
        val newest = entry("https://d", editedAt = 200L)

        val ordered = RecentImportRules.ordered(listOf(legacyFirst, edited, legacySecond, newest))

        assertEquals(listOf(newest, edited, legacyFirst, legacySecond), ordered)
    }

    @Test
    fun rememberPutsANewSourceFirstAndStampsTheEditTime() {
        val existing = entry("https://a", editedAt = 100L)
        val fresh = entry("https://b")

        val result = RecentImportRules.remember(listOf(existing), fresh, editedAt = 200L)

        assertEquals(listOf("https://b", "https://a"), result.addresses())
        assertEquals(200L, result.first().lastEditedAt)
    }

    @Test
    fun rememberKeepsAnExistingSourceUntouchedSoOpeningIsNotAnEdit() {
        val entries = listOf(entry("https://a", editedAt = 100L), entry("https://b", editedAt = 50L))

        val result = RecentImportRules.remember(entries, entries.last(), editedAt = 300L)

        assertSame(entries, result)
    }

    @Test
    fun rememberFillsStableProjectIdWithoutChangingEditTimeOrOrder() {
        val older = entry("https://a", editedAt = 100L)
        val newer = entry("https://b", editedAt = 200L)
        val bound = older.copy(projectId = "project-1")

        val result = RecentImportRules.remember(listOf(newer, older), bound, editedAt = 999L)

        assertEquals(listOf("https://b", "https://a"), result.addresses())
        assertEquals(null, result[0].projectId)
        assertEquals("project-1", result[1].projectId)
        assertEquals(100L, result[1].lastEditedAt)
    }

    @Test
    fun rememberLimitsTheHistoryToTheNewestFiveProjects() {
        val entries = (1..RecentImportRules.Limit).map { entry("https://$it", editedAt = it.toLong()) }

        val result = RecentImportRules.remember(entries, entry("https://new"), editedAt = 1_000L)

        assertEquals(RecentImportRules.Limit, result.size)
        assertEquals(CommentSource.Link("https://new"), result.first().source)
        assertEquals(CommentSource.Link("https://4"), result.last().source)
    }

    @Test
    fun touchStampsALegacyEntryAndMovesItToTheFront() {
        val entries = listOf(entry("https://a", editedAt = 100L), entry("https://b"))

        val result = RecentImportRules.touch(entries, entries.last().source, editedAt = 500L)

        assertEquals(listOf("https://b", "https://a"), result.addresses())
        assertEquals(500L, result.first().lastEditedAt)
    }

    @Test
    fun touchIgnoresEditsWithinTheMergeInterval() {
        val entries = listOf(entry("https://a", editedAt = 100L))

        val result = RecentImportRules.touch(entries, entries.single().source, editedAt = 100L + 1_000L)

        assertSame(entries, result)
    }

    @Test
    fun touchUpdatesWithTheLatestTimeAfterTheMergeInterval() {
        val entries = listOf(entry("https://a", editedAt = 100L))
        val later = 100L + RecentImportRules.EditIntervalMs

        val result = RecentImportRules.touch(entries, entries.single().source, editedAt = later)

        assertEquals(later, result.single().lastEditedAt)
        assertEquals(1, result.size)
    }

    @Test
    fun touchIgnoresASourceThatWasNeverImported() {
        val entries = listOf(entry("https://a", editedAt = 100L))

        val result = RecentImportRules.touch(entries, CommentSource.Link("https://unknown"), editedAt = 500L)

        assertSame(entries, result)
    }

    @Test
    fun touchRecordsANewAspectWithoutMovingTheEditTimeForward() {
        val source = CommentSource.Link("https://a")
        val entries = listOf(RecentImport("项目", source, lastEditedAt = 100L, aspectLabel = "16:9"))

        val result = RecentImportRules.touch(entries, source, editedAt = 1_000L, aspectLabel = "8:3")

        assertEquals(100L, result.single().lastEditedAt)
        assertEquals("8:3", result.single().aspectLabel)
    }
}
