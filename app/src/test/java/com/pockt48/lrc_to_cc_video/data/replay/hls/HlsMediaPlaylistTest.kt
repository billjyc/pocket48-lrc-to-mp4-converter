package com.pockt48.lrc_to_cc_video.data.replay.hls

import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // #EXT-X-MEDIA-SEQUENCE:0 → 每个分片携带 0 + index 的媒体序号与确定性 URL 指纹。
        assertEquals(listOf(0L, 1L, 2L), playlist.segments.map { it.mediaSequence })
        playlist.segments.forEach { segment ->
            assertTrue(ReplaySegmentIdentity.isValidFingerprint(segment.sourceFingerprint))
            assertEquals(ReplaySegmentIdentity.fingerprint(segment.url), segment.sourceFingerprint)
        }
    }

    @Test
    fun `parses media sequence into segment identity and keeps query params in fingerprint`() {
        val text = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:100
            #EXTINF:5.0,
            010.ts?token=old&media=1
            #EXTINF:5.0,
            011.ts?token=old&media=2
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = HlsMediaPlaylist.parse(text, "https://idol-vod.48.cn/vod/live/1/index.m3u8")
        assertEquals(listOf(100L, 101L), playlist.segments.map { it.mediaSequence })
        val first = playlist.segments[0]
        val samePathDifferentQuery = requireNotNull(
            ReplaySegmentIdentity.fingerprint("https://idol-vod.48.cn/vod/live/1/010.ts?token=new&media=1"),
        )
        val samePathDifferentIdentity = requireNotNull(
            ReplaySegmentIdentity.fingerprint("https://idol-vod.48.cn/vod/live/1/010.ts?token=old&media=2"),
        )
        assertFalse(first.sourceFingerprint == samePathDifferentQuery)
        assertFalse(first.sourceFingerprint == samePathDifferentIdentity)
        // 指纹为摘要，不包含原始签名或查询参数。
        assertEquals(64, first.sourceFingerprint.length)
        assertFalse(first.sourceFingerprint.contains("token"))
    }

    @Test
    fun `defaults media sequence to zero per hls spec when tag absent`() {
        val text = """
            #EXTM3U
            #EXTINF:2.0,
            000.ts
            #EXTINF:2.0,
            001.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val playlist = HlsMediaPlaylist.parse(text, base)
        assertEquals(listOf(0L, 1L), playlist.segments.map { it.mediaSequence })
    }

    @Test
    fun `rejects invalid media sequence tag`() {
        val negative = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:-1
            #EXTINF:2.0,
            000.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertTrue(
            runCatching { HlsMediaPlaylist.parse(negative, base) }.exceptionOrNull() is ReplayDownloadException,
        )
        val invalid = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:abc
            #EXTINF:2.0,
            000.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val error = runCatching { HlsMediaPlaylist.parse(invalid, base) }.exceptionOrNull()
        assertTrue(error is ReplayDownloadException)
        assertTrue(error!!.message!!.contains("媒体序号"))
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
