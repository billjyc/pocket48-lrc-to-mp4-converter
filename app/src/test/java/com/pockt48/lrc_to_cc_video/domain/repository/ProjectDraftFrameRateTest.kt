package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ProjectDraft.frameRateFps 是独立的项目级字段（PD-1）。 */
class ProjectDraftFrameRateTest {

    private fun draft(frameRateFps: Int? = null) = ProjectDraft(
        id = "draft-1",
        imported = ImportedComments("样例", LrcDocument(emptyList(), emptyList())),
        style = VideoStyle(),
        frameRateFps = frameRateFps,
    )

    @Test
    fun projectFrameRateDefaultsToNullForLegacyDrafts() {
        assertNull(draft().frameRateFps)
    }

    @Test
    fun projectFrameRateIsCarriedIndependently() {
        assertEquals(60, draft(frameRateFps = 60).frameRateFps)
        assertEquals(30, draft(frameRateFps = 30).frameRateFps)
    }

    @Test
    fun projectFrameRateIsIndependentOfLegacyGlobalPreference() {
        // OutputPreferences.frameRateFps 仅保留历史兼容字段（默认仍为 30），不再是新建项目默认来源；
        // 项目级 frameRateFps 单独保存在草稿上，新建项目默认由 ProjectFrameRate.DEFAULT_FPS 决定。
        assertEquals(30, OutputPreferences().frameRateFps)
        assertEquals(60, draft(frameRateFps = 60).frameRateFps)
        assertEquals(null, draft().frameRateFps)
    }
}
