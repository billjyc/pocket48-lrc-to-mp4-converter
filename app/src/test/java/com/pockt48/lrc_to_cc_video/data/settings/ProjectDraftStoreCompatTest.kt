package com.pockt48.lrc_to_cc_video.data.settings

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectDraftStoreCompatTest {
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
