package com.pockt48.lrc_to_cc_video.data.replay.hls

import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsMediaPlaylistTest {
    private val base = "https://idol-vod.48.cn/vod/live/1337961670523031552/index.m3u8"

    @Test
    fun `parses media playlist with durations and root relative uris`() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:0
            #EXTINF:5.000,
            /vod/live/1337961670523031552/000.ts
            #EXTINF:5.760,
            /vod/live/1337961670523031552/001.ts
            #EXTINF:4.200,
            https://idol-vod.48.cn/vod/live/1337961670523031552/002.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = HlsMediaPlaylist.parse(text, base)

        assertEquals(3, playlist.segments.size)
        assertEquals(14_960L, playlist.totalDurationMs)
        assertEquals(
            "https://idol-vod.48.cn/vod/live/1337961670523031552/000.ts",
            playlist.segments[0].url,
        )
        assertEquals(listOf(0, 1, 2), playlist.segments.map { it.index })
        assertEquals(5_760L, playlist.segments[1].durationMs)
        assertEquals(
            "https://idol-vod.48.cn/vod/live/1337961670523031552/002.ts",
            playlist.segments[2].url,
        )
    }

    @Test
    fun `resolves relative uris against the playlist directory`() {
        val text = """
            #EXTM3U
            #EXTINF:2.0,
            000.ts
            #EXTINF:2.0,
            ../other/001.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = HlsMediaPlaylist.parse(text, base)

        assertEquals("https://idol-vod.48.cn/vod/live/1337961670523031552/000.ts", playlist.segments[0].url)
        assertEquals("https://idol-vod.48.cn/vod/live/other/001.ts", playlist.segments[1].url)
    }

    @Test
    fun `rejects master playlists`() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1200000
            low/index.m3u8
        """.trimIndent()

        val error = runCatching { HlsMediaPlaylist.parse(text, base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("多码率"))
    }

    @Test
    fun `rejects encrypted playlists`() {
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:5.0,
            000.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val error = runCatching { HlsMediaPlaylist.parse(text, base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("加密"))
    }

    @Test
    fun `accepts explicit METHOD NONE`() {
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:5.0,
            000.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        assertEquals(1, HlsMediaPlaylist.parse(text, base).segments.size)
    }

    @Test
    fun `rejects fmp4 playlists`() {
        val text = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:5.0,
            000.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        val error = runCatching { HlsMediaPlaylist.parse(text, base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("fMP4"))
    }

    @Test
    fun `rejects playlists without endlist because the replay is not finished`() {
        val text = """
            #EXTM3U
            #EXTINF:5.0,
            000.ts
        """.trimIndent()

        val error = runCatching { HlsMediaPlaylist.parse(text, base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("尚未结束"))
    }

    @Test
    fun `rejects empty playlists`() {
        val error = runCatching { HlsMediaPlaylist.parse("#EXTM3U\n#EXT-X-ENDLIST", base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("没有可分片"))
    }

    @Test
    fun `rejects non positive segment durations`() {
        val text = """
            #EXTM3U
            #EXTINF:0,
            000.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val error = runCatching { HlsMediaPlaylist.parse(text, base) }.exceptionOrNull()

        assertTrue(error is ReplayDownloadException)
    }
}
