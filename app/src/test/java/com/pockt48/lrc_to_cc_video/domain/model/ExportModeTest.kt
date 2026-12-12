package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 10.4 导出模式的派生、回落与拒绝策略。 */
class ExportModeTest {

    private val clip = ExportClip(0, 3_000_000, keepContext = true)
    private val timeline = listOf(Comment(0, "观众", "你好"))

    private fun video(
        access: VideoAssetAccess = VideoAssetAccess.Uri("content://media/external/video/1"),
        videoMime: String? = VideoMetadata.MIME_VIDEO_AVC,
        audioMime: String? = VideoMetadata.MIME_AUDIO_AAC,
        hdr: Boolean = false,
    ) = VideoAsset(
        id = "video-1",
        fingerprint = "fingerprint",
        access = access,
        metadata = VideoMetadata(
            displayName = "replay.mp4", durationUs = 3_000_000, rotationDegrees = 0,
            displayWidth = 1_920, displayHeight = 1_080, frameRate = 30f,
            containerMime = "video/mp4", videoMime = videoMime, audioMime = audioMime,
            hasAudio = audioMime != null, sizeBytes = 1_024, hdr = hdr, seekable = true, modifiedMs = 0,
        ),
    )

    private fun plan(video: VideoAsset?, mode: ExportMode) =
        ExportPlan(timeline = timeline, style = VideoStyle(), clip = clip, video = video, mode = mode)

    @Test
    fun defaultsToCompositionForAnAvailableVideo() {
        assertEquals(ExportMode.Composition, ExportMode.defaultFor(video()))
        assertEquals(ExportMode.Composition, plan(video(), ExportMode.defaultFor(video())).mode)
    }

    @Test
    fun defaultsToPureDanmuWithoutAUsableVideo() {
        assertEquals(ExportMode.PureDanmu, ExportMode.defaultFor(null))
        assertEquals(ExportMode.PureDanmu, ExportMode.defaultFor(video(access = VideoAssetAccess.Unavailable)))
        assertEquals(ExportMode.PureDanmu, plan(null, ExportMode.defaultFor(null)).mode)
    }

    @Test
    fun pureDanmuStaysAvailableEvenWhenTheVideoIsGone() {
        assertTrue(ExportMode.PureDanmu.allowedFor(null))
        assertTrue(ExportMode.PureDanmu.allowedFor(video(access = VideoAssetAccess.Unavailable)))
        assertTrue(ExportMode.PureDanmu.allowedFor(video()))
    }

    @Test
    fun compositionNeedsAnAvailableVideo() {
        assertTrue(ExportMode.Composition.allowedFor(video()))
        assertFalse(ExportMode.Composition.allowedFor(null))
        assertFalse(ExportMode.Composition.allowedFor(video(access = VideoAssetAccess.Unavailable)))
    }

    @Test
    fun restoreFallsBackToPureDanmuForLegacyOrUnknownValues() {
        assertEquals(ExportMode.Composition, ExportMode.restore("Composition"))
        assertEquals(ExportMode.PureDanmu, ExportMode.restore("PureDanmu"))
        assertEquals(ExportMode.PureDanmu, ExportMode.restore(""))
        assertEquals(ExportMode.PureDanmu, ExportMode.restore("FutureMode"))
    }

    @Test
    fun planRejectsCompositionWithoutAnAvailableVideo() {
        assertThrows(IllegalArgumentException::class.java) { plan(null, ExportMode.Composition) }
        assertThrows(IllegalArgumentException::class.java) {
            plan(video(access = VideoAssetAccess.Unavailable), ExportMode.Composition)
        }
    }

    @Test
    fun planRejectsCompositionForFormatsTheFirstReleaseCannotMux() {
        assertThrows(IllegalArgumentException::class.java) {
            plan(video(videoMime = "video/av01"), ExportMode.Composition)
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(video(hdr = true), ExportMode.Composition)
        }
    }

    @Test
    fun pureDanmuAcceptsFormatsThatCompositionCannotMux() {
        // 允许导入即允许只导出弹幕：格式限制只作用在合成路径，不能顺带挡住纯弹幕。
        assertEquals(ExportMode.PureDanmu, plan(video(videoMime = "video/av01"), ExportMode.PureDanmu).mode)
        assertEquals(ExportMode.PureDanmu, plan(video(hdr = true), ExportMode.PureDanmu).mode)
    }

    @Test
    fun planExposesTheModeAsASingleCompositionFlag() {
        assertTrue(plan(video(), ExportMode.Composition).composition)
        assertFalse(plan(video(), ExportMode.PureDanmu).composition)
    }

    @Test
    fun planSnapshotsTheAudioTheOutputWillActuallyCarry() {
        assertEquals(ExportAudioTrack.Original, plan(video(), ExportMode.Composition).audio)
        assertEquals(ExportAudioTrack.NoTrack, plan(video(audioMime = null), ExportMode.Composition).audio)
        assertEquals(
            ExportAudioTrack.NoTrack,
            plan(video(), ExportMode.Composition).copy(style = VideoStyle(videoKeepAudio = false)).audio,
        )
        assertEquals(ExportAudioTrack.PureDanmu, plan(video(), ExportMode.PureDanmu).audio)
    }
}
