package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorPlaybackTest {
    private fun playback(positionUs: Long = 10_000_000L): EditorPlayback =
        EditorPlayback(mutableLongStateOf(positionUs))

    @Test
    fun projectClipIdentitySurvivesReorderAndExitsOnDeletionEvenWithIdenticalSibling() {
        val first = ProjectClip("a", "A", ExportRange(3_000_000L, 5_000_000L))
        val twin = first.copy(id = "b")
        val initial = EditorUiState(projectId = "p", style = VideoStyle(durationMs = 10_000), clips = listOf(first, twin))
        val playback = playback(1_000_000L)
        playback.previewProjectClip(first.id, initial.resolveClipLocate(first))
        assertEquals("a", playback.previewingClipId)
        playback.advance(3_250_000L, initial.playbackDurationUs)
        val run = playback.run
        playback.refreshProjectClip(initial.copy(clips = listOf(twin, first.copy(title = "new", selected = false))))
        assertEquals("new", playback.previewLabel)
        assertEquals(3_250_000L, playback.timeUs())
        assertEquals(run, playback.run)
        playback.refreshProjectClip(initial.copy(clips = listOf(twin)))
        assertNull(playback.previewingClipId)
        assertNull(playback.clip)
        assertFalse(playback.playing)
        assertEquals(1_000_000L, playback.timeUs())
    }

    @Test
    fun changingPreviewedRangeRetainsPauseAndSeekForgetsClipId() {
        val clip = ProjectClip("a", "A", ExportRange(3_000_000L, 5_000_000L))
        val state = EditorUiState(projectId = "p", style = VideoStyle(durationMs = 10_000), clips = listOf(clip))
        val playback = playback(1_000_000L)
        playback.previewProjectClip(clip.id, state.resolveClipLocate(clip))
        playback.pause()
        val adjusted = clip.copy(range = ExportRange(4_000_000L, 7_000_000L))
        playback.refreshProjectClip(state.copy(clips = listOf(adjusted)))
        assertEquals(4_000_000L, playback.timeUs())
        assertEquals(7_000_000L, playback.clip?.endUs)
        assertFalse(playback.playing)
        playback.seek(2_000_000L)
        playback.refreshProjectClip(state)
        assertNull(playback.previewingClipId)
        assertEquals(2_000_000L, playback.timeUs())
    }

    @Test
    fun previewRangeRecordsAnchorUpdatesTargetAndRestoresOnExit() {
        val playback = playback(10_000_000L)
        val seeks = mutableListOf<Long>()
        playback.onSeek = { seeks += it }

        playback.previewRange(ExportClip(4_000_000L, 6_000_000L, keepContext = true), "高光 A")
        assertEquals(4_000_000L, playback.timeUs())
        assertTrue(playback.playing)
        assertEquals("高光 A", playback.previewLabel)
        assertEquals(4_000_000L, playback.clip?.startUs)
        assertTrue(playback.previewActive)

        // 连续点击只更新目标，首次锚点仍是 10s / 暂停。
        playback.previewRange(ExportClip(8_000_000L, 9_000_000L, keepContext = true), "高光 B")
        assertEquals(8_000_000L, playback.timeUs())
        assertEquals(9_000_000L, playback.clip?.endUs)
        assertEquals("高光 B", playback.previewLabel)
        assertEquals(listOf(4_000_000L, 8_000_000L), seeks)

        // 播放到区间末尾自动停止。
        playback.advance(9_500_000L, 30_000_000L)
        assertEquals(9_000_000L, playback.timeUs())
        assertFalse(playback.playing)

        playback.exitPreview()
        assertEquals(10_000_000L, playback.timeUs())
        assertFalse(playback.playing)
        assertNull(playback.clip)
        assertNull(playback.previewLabel)
        assertFalse(playback.previewActive)
        assertFalse(playback.playing)
        assertEquals(10_000_000L, seeks.last())
    }

    @Test
    fun savedPositionUsesAnchorWhileTemporaryPreviewIsActive() {
        val playback = playback(3_000_000L)
        assertEquals(3_000_000L, playback.savedPositionUs())
        playback.previewRange(ExportClip(4_000_000L, 6_000_000L, keepContext = true), "高光")
        assertEquals(4_000_000L, playback.timeUs())
        assertEquals("预览中保存位置应使用首次锚点", 3_000_000L, playback.savedPositionUs())
        playback.exitPreview()
        assertEquals(3_000_000L, playback.savedPositionUs())
    }

    @Test
    fun locatePreviewIsNotOverwrittenByExportRangeUpdates() {
        val playback = playback(1_000_000L)
        val target = com.pockt48.lrc_to_cc_video.domain.model.LocateTarget(
            projectId = "project-a",
            assetId = "video-a",
            assetFingerprint = "fp-a",
            startUs = 11_000_000L,
            endUs = 41_000_000L,
            title = "高光",
            kind = com.pockt48.lrc_to_cc_video.domain.model.LocateKind.Highlight,
        )
        playback.previewLocate(target, ExportClip(11_000_000L, 41_000_000L, keepContext = true))
        // 定位预览期间导出区间变化不得覆盖高光目标与位置。
        playback.updateClip(ExportClip(2_000_000L, 5_000_000L, keepContext = true))
        assertEquals(11_000_000L, playback.clip?.startUs)
        assertEquals(41_000_000L, playback.clip?.endUs)
        assertEquals(11_000_000L, playback.timeUs())
        assertTrue(playback.playing)
    }

    @Test
    fun exitRestoresOriginalPlayingIntent() {
        val playback = playback(3_000_000L)
        playback.toggle(10_000_000L)
        assertTrue(playback.playing)

        playback.previewRange(ExportClip(5_000_000L, 7_000_000L, keepContext = true), "章节")
        playback.advance(7_000_000L, 10_000_000L)
        assertFalse(playback.playing)
        assertTrue(playback.previewActive)
        // 播放到末尾停止不丢弃锚点，退出仍恢复首次播放意图。
        playback.exitPreview()
        assertEquals(3_000_000L, playback.timeUs())
        assertTrue(playback.playing)
    }

    @Test
    fun orientationRebindKeepsPositionObserversAndPlaybackIntentAlive() {
        val playback = playback(1_000_000L)
        val displayed = derivedStateOf { playback.timeUs() }
        playback.toggle(10_000_000L)
        assertEquals(1_000_000L, displayed.value)
        val replacement = mutableLongStateOf(-1L)
        playback.bindPosition(replacement)
        assertEquals(1_000_000L, replacement.longValue)
        playback.advance(1_500_000L, 10_000_000L)
        assertTrue(playback.playing)
        assertEquals(1_500_000L, displayed.value)
    }

    @Test
    fun fullscreenEndpointSeeksTheLastIncludedFrameAndRevealsTheLogicalEnd() {
        val playback = playback(1_000_000L)
        val clip = ExportClip(9_000_000L, 10_000_000L, keepContext = true)
        playback.previewRange(clip, "片段")
        var targetUs = -1L
        playback.onSeek = { targetUs = it }
        playback.seekFraction(1f, 30_000_000L)
        assertEquals(9_966_666L, targetUs)
        assertEquals(10_000_000L, playback.timeUs())
        assertEquals(10_000_000L, playback.revealTimeUs)
        assertEquals(9_966_666L, playback.previewTimeUs())
        playback.toggle(30_000_000L)
        assertEquals(9_000_000L, playback.timeUs())
        assertTrue(playback.playing)
    }

    @Test
    fun fullscreenSliderRetainsClipAndOriginalEditAnchor() {
        val playback = playback(1_000_000L)
        val clip = ExportClip(4_000_000L, 6_000_000L, keepContext = true)
        playback.previewRange(clip, "片段")
        playback.seekFraction(.75f, 20_000_000L)
        assertEquals(5_500_000L, playback.timeUs())
        assertFalse(playback.playing)
        assertEquals(clip, playback.clip)
        assertTrue(playback.previewActive)
        playback.exitPreview()
        assertEquals(1_000_000L, playback.timeUs())
    }

    @Test
    fun userSeekCancelsTemporaryPreviewWithoutRestoringAnchor() {
        val playback = playback(1_000_000L)
        playback.previewRange(ExportClip(4_000_000L, 6_000_000L, keepContext = true), "高光")
        playback.seek(12_000_000L)
        assertEquals(12_000_000L, playback.timeUs())
        assertFalse(playback.playing)
        assertNull(playback.clip)
        assertFalse(playback.previewActive)
    }

    @Test
    fun updateClipNullExitsPreviewAndRestoresAnchor() {
        val playback = playback(2_000_000L)
        playback.previewRange(ExportClip(4_000_000L, 6_000_000L, keepContext = true), "导出区间")
        playback.updateClip(null)
        assertEquals(2_000_000L, playback.timeUs())
        assertNull(playback.clip)
        assertFalse(playback.previewActive)
    }

    @Test
    fun initializeClampsRestoredPositionAndDoesNotResetValidPosition() {
        val playback = playback(-1L)
        playback.initialize(initialUs = 15_000_000L, durationUs = 10_000_000L)
        assertEquals(10_000_000L, playback.timeUs())

        playback.seek(3_000_000L)
        playback.initialize(initialUs = 15_000_000L, durationUs = 10_000_000L)
        assertEquals(3_000_000L, playback.timeUs())
    }

    @Test
    fun playbackFailureStopsPlaybackAndExplicitRetryBumpsVersionOnce() {
        val playback = playback(2_000_000L)
        playback.toggle(10_000_000L)
        assertTrue(playback.playing)

        playback.reportPlaybackError("原视频无法播放")
        assertNotNull(playback.playbackError)
        // 失败由播放器绑定暂停时间轴；再次播放视为显式重试并清除过期错误。
        playback.pause()
        playback.toggle(10_000_000L)
        assertNull(playback.playbackError)
        assertEquals(1, playback.retryVersion)
        assertTrue(playback.playing)

        // 无错误时的播放/暂停不触发重试。
        playback.toggle(10_000_000L)
        playback.toggle(10_000_000L)
        assertEquals(1, playback.retryVersion)

        // 重播在失败态下同样触发一次重试。
        playback.reportPlaybackError("原视频无法播放")
        playback.pause()
        playback.replay()
        assertNull(playback.playbackError)
        assertEquals(2, playback.retryVersion)
        assertTrue(playback.playing)
    }

    @Test
    fun projectContextChangeClearsStalePlaybackError() {
        val playback = playback(1_000_000L)
        playback.onProjectContextChanged("project-a", "video-a", "fp-a")
        playback.reportPlaybackError("原视频无法播放")
        playback.onProjectContextChanged("project-b", "video-b", "fp-b")
        assertNull(playback.playbackError)
    }

    @Test
    fun projectContextChangeDropsStaleLocatePreviewAndError() {
        val playback = playback(1_000_000L)
        playback.onProjectContextChanged("project-a", "video-a", "fp-a")
        val target = com.pockt48.lrc_to_cc_video.domain.model.LocateTarget(
            projectId = "project-a",
            assetId = "video-a",
            assetFingerprint = "fp-a",
            startUs = 4_000_000L,
            endUs = 6_000_000L,
            title = "高光",
            kind = com.pockt48.lrc_to_cc_video.domain.model.LocateKind.Highlight,
        )
        playback.previewLocate(target, ExportClip(4_000_000L, 6_000_000L, keepContext = true))
        assertTrue(playback.previewActive)
        assertNotNull(playback.clip)

        // 切换到项目 B：旧项目的定位预览自动失效，播放器暂停，位置恢复预览前的编辑位置。
        playback.onProjectContextChanged("project-b", "video-b", "fp-b")
        assertFalse(playback.previewActive)
        assertNull(playback.clip)
        assertFalse(playback.playing)
        assertEquals(1_000_000L, playback.timeUs())

        // 同一项目/素材内的普通重绘不影响预览。
        playback.previewLocate(target, ExportClip(4_000_000L, 6_000_000L, keepContext = true))
        playback.previewLocate(target, ExportClip(4_500_000L, 5_500_000L, keepContext = true))
        assertEquals(4_500_000L, playback.clip?.startUs)
        playback.onProjectContextChanged("project-a", "video-a", "fp-a")
        assertTrue(playback.previewActive)
    }
}
