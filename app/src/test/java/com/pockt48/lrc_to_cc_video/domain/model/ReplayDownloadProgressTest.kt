package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayDownloadProgressTest {
    @Test
    fun `fraction is null when the total size is unknown`() {
        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 4_000_000,
            totalBytes = null,
        )

        assertNull(progress.fraction)
    }

    @Test
    fun `fraction reports real byte ratio`() {
        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 25,
            totalBytes = 100,
        )

        assertEquals(0.25f, progress.fraction!!, 0.0001f)
    }

    @Test
    fun `fraction is clamped when the estimate is behind the real bytes`() {
        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 120,
            totalBytes = 100,
        )

        assertEquals(1f, progress.fraction!!, 0f)
    }

    @Test
    fun `fraction of a zero total is treated as unknown`() {
        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 10,
            totalBytes = 0,
        )

        assertNull(progress.fraction)
    }

    @Test
    fun `display name falls back to live id when metadata is missing`() {
        val source = ReplayMediaSource(
            liveId = "1337961670523031552",
            playlistUrl = "https://idol-vod.48.cn/a.m3u8",
            title = "",
            streamerName = "",
            startedAtMs = 0L,
        )

        assertEquals("回放 1337961670523031552", source.displayName)
    }

    @Test
    fun `display name combines title and streamer`() {
        val source = ReplayMediaSource(
            liveId = "1",
            playlistUrl = "https://idol-vod.48.cn/a.m3u8",
            title = "生日公演",
            streamerName = "成员A",
            startedAtMs = 0L,
        )

        assertEquals("生日公演_成员A", source.displayName)
    }
}
