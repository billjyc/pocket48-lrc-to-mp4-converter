package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedLinkTest {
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
