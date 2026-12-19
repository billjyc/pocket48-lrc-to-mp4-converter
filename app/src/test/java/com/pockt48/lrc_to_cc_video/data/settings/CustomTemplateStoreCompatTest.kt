package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomTemplateStoreCompatTest {
    @Test
    fun legacyTemplateWithoutNewerFieldsKeepsStoredTimingAndUsesSafeDefaults() {
        // 旧版本模板记录：没有 videoRegion / videoFit / videoAudio 及较新的文字格式字段。
        val legacy = JSONObject()
            .put("id", "legacy-template")
            .put("name", "旧模板")
            .put("created", 1L)
            .put("updated", 2L)
            .put("image", "image-1")
            .put("imageWidth", 1280)
            .put("imageHeight", 720)
            .put("left", 0.0)
            .put("top", 0.0)
            .put("right", 1.0)
            .put("bottom", 1.0)
            .put("size", "1280x480")
            .put("nickname", VideoStyle.DEFAULT_NICKNAME)
            .put("face", "SansSerif")
            .put("font", 44)
            .put("row", 68)
            .put("visible", 6)
            .put("animation", 250)
            .put("offset", -750)
            .put("duration", 12_000)

        val template = decodeTemplate(legacy)

        assertEquals("legacy-template", template.id)
        assertEquals("旧模板", template.name)
        assertEquals(-750, template.style.offsetMs)
        assertEquals(12_000, template.style.durationMs)
        assertEquals(VideoStyle.GREEN, template.style.background)
        assertEquals(NormalizedRect.Full, template.style.videoRegion)
        assertEquals(VideoFitMode.Fit, template.style.videoFitMode)
        assertTrue(template.style.videoKeepAudio)
    }
}
