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
    fun longerVideoAllowsBrowsingTailWhileOutputUsesVideoDuration() {
        val longTimeline = listOf(Comment(0, "甲", "开始"), Comment(1_787_565, "乙", "结束"))
        val state = EditorUiState(timeline = longTimeline, style = VideoStyle(), video = video(durationUs = 1_816_000_000L))
        assertEquals(1_816_000L, state.durationMs)
        assertEquals(1_816_000_000L, state.playbackDurationUs)
        val clip = state.clip
        assertEquals(1_816_000_000L, clip?.endUs)
    }

    @Test
    fun explicitDurationOnlyConstrainsOutputNotBrowsing() {
        val state = EditorUiState(
            timeline = timeline,
            style = VideoStyle(durationMs = 9_000),
            video = video(durationUs = 1_816_000_000L),
        )
        assertEquals(9_000L, state.durationMs)
        assertEquals(9_000_000L, state.durationUs)
        assertEquals(1_816_000_000L, state.playbackDurationUs)
        assertEquals(9_000_000L, state.clip?.endUs)
    }

    @Test
    fun commentsLongerThanVideoRemainBrowsable() {
        val longComments = listOf(Comment(0, "甲", "开始"), Comment(3_000_000, "乙", "很久以后"))
        val state = EditorUiState(
            timeline = longComments,
            style = VideoStyle(durationMs = 1_800_000),
            video = video(durationUs = 1_000_000_000L),
        )
        assertEquals(1_800_000L, state.durationMs)
        assertEquals(3_003_000_000L, state.playbackDurationUs)
    }

    @Test
    fun exportModeFollowsTheAvailableVideo() {
        assertEquals(ExportMode.Composition, EditorUiState(timeline = timeline, video = video()).effectiveExportMode)
        assertEquals(ExportMode.PureDanmu, EditorUiState(timeline = timeline).effectiveExportMode)
    }

    @Test
    fun bothModesAreExportableOnceTheVideoIsAvailable() {
        // 合成执行链路已接入（P3），有视频时默认合成即可导出，切纯弹幕同样可导出。
        val composed = EditorUiState(timeline = timeline, style = VideoStyle(), video = video(), ready = true)
        assertTrue(composed.canExport)
        assertEquals(ExportMode.Composition, composed.effectiveExportMode)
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
