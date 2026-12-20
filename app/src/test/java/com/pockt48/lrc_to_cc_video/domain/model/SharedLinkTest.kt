package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedLinkTest {
    @Test
    fun liveIdStandardAndIndexLinksResolveToTheSameLiveSource() {
        val id = "1341159893559480320"
        val inputs = listOf(
            id,
            "https://h5.48.cn/2019appshare/memberLiveShare/?id=$id",
            "https://h5.48.cn/2019appshare/memberLiveShare/index.html?id=$id",
        )
        val liveIds = inputs.map { input ->
            val url = requireNotNull(SharedLink.urlIn(input)).toHttpUrl()
            Pocket48Replay.liveId(url)
        }
        assertEquals(listOf(id, id, id), liveIds)
    }
    @Test
    fun liveIdsPreserveDigitsAndRequireTheEntireInput() {
        for (id in listOf("000123", "1341159893559480320", "9".repeat(30))) {
            assertEquals("https://h5.48.cn/2019appshare/memberLiveShare/?id=$id", SharedLink.urlIn(" $id "))
        }
        for (invalid in listOf("12345", "1".repeat(31), "id=123456", "-123456", "１２３４５６")) {
            assertNull(SharedLink.urlIn(invalid))
        }
    }

    @Test
    fun keepsAPlainLinkUnchanged() {
        assertEquals("https://pocket48.com/live/123", SharedLink.urlIn("https://pocket48.com/live/123"))
    }

    @Test
    fun extractsTheLinkFromSharedCopy() {
        assertEquals(
            "https://pocket48.com/live/123",
            SharedLink.urlIn("我在口袋48发现了一场直播，快来看！ https://pocket48.com/live/123 一起围观吧"),
        )
    }

    @Test
    fun trimsChinesePunctuationAfterTheLink() {
        assertEquals("https://pocket48.com/live/123", SharedLink.urlIn("https://pocket48.com/live/123，快来看"))
        assertEquals("https://pocket48.com/live/123", SharedLink.urlIn("https://pocket48.com/live/123。"))
    }

    @Test
    fun returnsNullWhenTheTextHasNoLink() {
        assertNull(SharedLink.urlIn("这场直播真有意思"))
        assertNull(SharedLink.urlIn("lrc-without-a-web-address"))
    }

    @Test
    fun returnsNullForBlankText() {
        assertNull(SharedLink.urlIn("   \n "))
    }
}
