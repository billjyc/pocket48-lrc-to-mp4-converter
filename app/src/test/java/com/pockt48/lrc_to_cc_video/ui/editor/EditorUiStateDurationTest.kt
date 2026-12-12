package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorUiStateDurationTest {
    private val timeline = listOf(Comment(0, "观众", "你好"), Comment(190_000, "观众", "再见"))

    private fun video(durationUs: Long = 423_199_000) = VideoAsset(
        id = "video-1",
        fingerprint = "fingerprint",
        access = VideoAssetAccess.Uri("content://media/external/video/1"),
        metadata = VideoMetadata(
            displayName = "replay.mp4", durationUs = durationUs, rotationDegrees = 0,
            displayWidth = 1_920, displayHeight = 1_080, frameRate = 30f,
            containerMime = "video/mp4", videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC, hasAudio = true,
            sizeBytes = 1_024, hdr = false, seekable = true, modifiedMs = 0,
        ),
    )

    @Test
    fun videoDurationReplacesTheLrcDurationWhileTheDurationIsAuto() {
        val state = EditorUiState(timeline = timeline, style = VideoStyle(), video = video())
        assertEquals(423_199L, state.durationMs)
        assertEquals(423_199_000L, state.durationUs)
    }

    @Test
    fun explicitDurationStillWinsOverTheVideo() {
        val state = EditorUiState(timeline = timeline, style = VideoStyle(durationMs = 9_000), video = video())
        assertEquals(9_000L, state.durationMs)
    }

    @Test
    fun withoutUsableVideoDurationTheLrcTimelineStaysTheBase() {
        val auto = EditorUiState(timeline = timeline)
        assertEquals(190_000L + VideoStyle.DEFAULT_TAIL_MS, auto.durationMs)
        val blankVideo = EditorUiState(timeline = timeline, video = video(durationUs = 0))
        assertEquals(190_000L + VideoStyle.DEFAULT_TAIL_MS, blankVideo.durationMs)
    }

    @Test
    fun exportModeFollowsTheAvailableVideo() {
        assertEquals(ExportMode.Composition, EditorUiState(timeline = timeline, video = video()).effectiveExportMode)
        assertEquals(ExportMode.PureDanmu, EditorUiState(timeline = timeline).effectiveExportMode)
    }

    @Test
    fun selectingPureDanmuWithAVideoIsKeptWhileCompositionStaysBlocked() {
        // 有视频时默认合成，但执行链路未接入前不接单；用户显式选纯弹幕则立即可导出。
        val composed = EditorUiState(timeline = timeline, style = VideoStyle(), video = video(), ready = true)
        assertFalse(composed.canExport)
        assertTrue(composed.copy(exportMode = ExportMode.PureDanmu).canExport)
    }

    @Test
    fun exportModeFallsBackWhenTheVideoBecomesUnusable() {
        val state = EditorUiState(timeline = timeline, video = video(), exportMode = ExportMode.Composition)
        assertEquals(ExportMode.PureDanmu, state.copy(video = null).effectiveExportMode)
        assertEquals(
            ExportMode.PureDanmu,
            state.copy(video = video().copy(access = VideoAssetAccess.Unavailable)).effectiveExportMode,
        )
    }
}
