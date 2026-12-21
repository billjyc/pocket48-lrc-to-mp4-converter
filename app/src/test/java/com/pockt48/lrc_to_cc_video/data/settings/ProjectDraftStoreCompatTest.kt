package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectDraftStoreCompatTest {
    @Test
    fun legacyDraftProtectsExistingVideoButAllowsEmptyProjectToReuseReplay() {
        val legacy = JSONObject()
            .put("version", 1)
            .put("id", "0b6f6a1e-1f0f-4f3c-8a1c-77c1a2e2a111")
            .put("video", "video-legacy")

        assertEquals(VideoSelection.ManualPick, ProjectDraftRecordRules.videoSelection(legacy))
        legacy.put("videoSelection", "future-mode")
        assertEquals(VideoSelection.ManualPick, ProjectDraftRecordRules.videoSelection(legacy))
        legacy.remove("videoSelection")
        legacy.remove("video")
        assertEquals(VideoSelection.Automatic, ProjectDraftRecordRules.videoSelection(legacy))
    }

    @Test
    fun unknownOrCorruptSelectionValueFallsBackToAutomaticWithoutBreakingProject() {
        val unknown = JSONObject().put("version", 2).put("videoSelection", "future-mode")
        val corrupt = JSONObject().put("version", 2).put("videoSelection", 123)

        assertEquals(VideoSelection.Automatic, ProjectDraftRecordRules.videoSelection(unknown))
        assertEquals(VideoSelection.Automatic, ProjectDraftRecordRules.videoSelection(corrupt))
    }

    @Test
    fun manualAndRemovedSelectionsRoundTripThroughProjectRecord() {
        val record = JSONObject().put("version", 2)
        ProjectDraftRecordRules.storeVideoSelection(record, VideoSelection.ManualReplace)
        assertEquals(VideoSelection.ManualReplace, ProjectDraftRecordRules.videoSelection(record))

        ProjectDraftRecordRules.storeVideoSelection(record, VideoSelection.Removed)
        assertEquals(VideoSelection.Removed, ProjectDraftRecordRules.videoSelection(record))

        record.put("video", "auto-video")
        ProjectDraftRecordRules.storeVideoSelection(record, VideoSelection.Automatic)
        assertEquals("automatic", record.getString("videoSelection"))
        assertEquals(VideoSelection.Automatic, ProjectDraftRecordRules.videoSelection(record))
    }

    @Test
    fun legacyDraftWithoutVideoFieldLoadsAsPureDanmuMode() {
        val legacy = JSONObject()
            .put("version", 1)
            .put("id", "0b6f6a1e-1f0f-4f3c-8a1c-77c1a2e2a111")
            .put("name", "旧草稿")

        assertNull(legacy.videoSourceId())
    }

    @Test
    fun blankVideoFieldIsTreatedAsMissing() {
        val record = JSONObject().put("version", 1).put("video", "")

        assertNull(record.videoSourceId())
    }

    @Test
    fun storedVideoReferenceIsReadBackUnchanged() {
        val record = JSONObject().put("version", 1).put("video", "6f1d6f5e-0f39-4d31-9d4b-1f6a2c1c9e77")

        assertEquals("6f1d6f5e-0f39-4d31-9d4b-1f6a2c1c9e77", record.videoSourceId())
    }
}
