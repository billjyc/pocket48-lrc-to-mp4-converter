package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectDraftRecordRulesTest {
    @Test
    fun legacyV1UpgradePreservesFieldsAndDefaultsClipsAndRevision() {
        val legacy = legacyRecord()

        val upgraded = ProjectDraftRecordRules.upgradeToV2(legacy)

        assertEquals(2, upgraded.getInt("version"))
        assertEquals(0L, upgraded.getLong("revision"))
        assertEquals(0, upgraded.getJSONArray("clips").length())
        assertEquals("旧草稿", upgraded.getString("name"))
        assertEquals(60, upgraded.getInt("frameRateFps"))
        assertEquals(842_000L, upgraded.getLong("positionUs"))
        assertEquals("854x480", upgraded.getJSONObject("style").getString("size"))
        // 原 v1 记录不被就地修改。
        assertEquals(1, legacy.getInt("version"))
    }

    @Test
    fun clipRoundTripKeepsOrderSelectionReferencesAndHalfOpenRange() {
        val clips = listOf(
            ProjectClip(
                id = "clip-a",
                title = "码头",
                range = ExportRange(522_000_000, 564_000_000, keepContext = false),
                selected = true,
                assetId = "asset-1",
                fingerprint = "fp-1",
                recommendationRef = "acct-job-h1",
            ),
            ProjectClip(
                id = "clip-b",
                title = "手动片段",
                range = ExportRange(2_000_000, 5_000_000, keepContext = true),
                selected = false,
            ),
        )

        val decoded = ProjectDraftRecordRules.decodeClips(ProjectDraftRecordRules.encodeClips(clips))

        assertEquals(clips, decoded)
    }

    @Test
    fun clipsRejectDuplicateIdsAndMissingEndBoundary() {
        val duplicate = JSONArray().apply {
            put(clipJson("same", 0, 1_000_000))
            put(clipJson("same", 1_000_000, 2_000_000))
        }
        val missingEnd = JSONArray().apply { put(clipJson("clip", 0, null)) }

        assertTrue(runCatching { ProjectDraftRecordRules.decodeClips(duplicate) }.isFailure)
        assertTrue(runCatching { ProjectDraftRecordRules.decodeClips(missingEnd) }.isFailure)
    }

    @Test
    fun missingLegacyIdDerivesDeterministicIdFromSourceNeverFromName() {
        val first = legacyRecord().apply { remove("id") }
        val second = legacyRecord(name = "旧草稿").apply {
            remove("id")
            put("source", "content://other")
        }

        val firstId = ProjectDraftRecordRules.resolvedId(first)
        val repeat = ProjectDraftRecordRules.resolvedId(JSONObject(first.toString()))
        val secondId = ProjectDraftRecordRules.resolvedId(second)

        assertEquals(firstId, repeat)
        assertNotEquals(firstId, secondId)
        assertTrue(UUID_REGEX.matches(firstId))
    }

    @Test
    fun recentEntryExtractsProjectMetadataWithoutReadingLrcOrBackground() {
        val record = legacyRecord().apply {
            put("id", "0b6f6a1e-1f0f-4f3c-8a1c-77c1a2e2a111")
            put("replay", JSONObject().put("liveId", "123").put("playlistUrl", "https://x").put("title", "直播标题"))
        }

        val entry = ProjectDraftRecordRules.recentEntry(record)

        assertEquals("0b6f6a1e-1f0f-4f3c-8a1c-77c1a2e2a111", entry?.projectId)
        assertEquals("旧草稿", entry?.name)
        assertEquals("直播标题", entry?.title)
        assertEquals(CommentSource.Link("https://h5.48.cn/?id=123"), entry?.source)
    }

    @Test
    fun sourceKeyDistinguishesSourcesWithSameName() {
        val file = ProjectDraftRecordRules.sourceKey(CommentSource.File("content://a"))
        val link = ProjectDraftRecordRules.sourceKey(CommentSource.Link("https://h5.48.cn/?id=1"))
        val video = ProjectDraftRecordRules.sourceKey(CommentSource.VideoProject("project-1"))

        assertNotEquals(file, link)
        assertNotEquals(link, video)
        assertNull(ProjectDraftRecordRules.sourceKey(legacyRecord().apply { remove("source"); remove("sourceType") }))
    }

    private fun legacyRecord(name: String = "旧草稿") = JSONObject()
        .put("version", 1)
        .put("id", "0b6f6a1e-1f0f-4f3c-8a1c-77c1a2e2a222")
        .put("name", name)
        .put("sourceType", "link")
        .put("source", "https://h5.48.cn/?id=123")
        .put("frameRateFps", 60)
        .put("positionUs", 842_000L)
        .put("style", JSONObject().put("size", "854x480"))

    private fun clipJson(id: String, startUs: Long, endUs: Long?): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", "片段")
        put(
            "range",
            JSONObject().apply {
                put("startUs", startUs)
                if (endUs != null) put("endUs", endUs)
                put("keepContext", true)
            },
        )
    }

    private companion object {
        val UUID_REGEX = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
