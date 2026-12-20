package com.pockt48.lrc_to_cc_video.domain.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectIndexRulesTest {
    private fun entry(name: String, source: String, id: String? = null, editedAt: Long? = null) = RecentImport(
        name = name,
        source = CommentSource.File(source),
        projectId = id,
        lastEditedAt = editedAt,
    )

    @Test
    fun reconcileBindsLegacyEntryWithoutIdAndPreservesCustomNameAndTime() {
        val legacy = entry("旧名", "content://a", editedAt = 100L).copy(customName = "自定义名")

        val result = RecentImportRules.reconcile(
            listOf(legacy),
            entry("清单名", "content://a", id = "project-a"),
            editedAt = 999L,
        )

        assertEquals(1, result.size)
        assertEquals("project-a", result.single().projectId)
        assertEquals("自定义名", result.single().customName)
        assertEquals(100L, result.single().lastEditedAt)
    }

    @Test
    fun reconcileIsIdempotentAndKeepsSingleEntryPerProjectId() {
        val initial = listOf(entry("旧名", "content://a", id = "project-a", editedAt = 100L))
        val desired = entry("新名", "content://a", id = "project-a")

        val first = RecentImportRules.reconcile(initial, desired, editedAt = 500L)
        val second = RecentImportRules.reconcile(first, desired, editedAt = 500L)

        assertEquals(1, first.size)
        assertEquals("新名", first.single().name)
        assertEquals(100L, first.single().lastEditedAt)
        assertSame(first, second)
    }

    @Test
    fun sameNameDifferentSourcesAreNeverMerged() {
        val a = entry("同名", "content://a", id = "project-a", editedAt = 200L)
        val b = entry("同名", "content://b", id = "project-b", editedAt = 100L)

        val result = RecentImportRules.reconcile(listOf(a), b, editedAt = 300L)

        assertEquals(2, result.size)
        assertEquals(setOf("project-a", "project-b"), result.map { it.projectId }.toSet())
    }

    @Test
    fun orderedDeduplicatesRepeatedStableProjectIds() {
        val older = entry("旧", "content://a", id = "project-a", editedAt = 100L)
        val newer = entry("新", "content://a", id = "project-a", editedAt = 200L)
        val other = entry("其他", "content://b", id = "project-b", editedAt = 150L)

        val result = RecentImportRules.ordered(listOf(older, other, newer))

        assertEquals(listOf("project-a", "project-b"), result.map { it.projectId })
        assertEquals("新", result.first().name)
        assertTrue(result.none { it.name == "旧" })
    }
}
