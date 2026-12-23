package com.pockt48.lrc_to_cc_video.data.replay

import org.junit.Assert.assertEquals
import org.junit.Test

class PublicStorageReplayPublisherTest {
    @Test
    fun sanitizeFileNameReplacesIllegalCharactersAndKeepsReadableTitle() {
        assertEquals("SNH48_直播回放_2026", PublicStorageReplayPublisher.sanitizeFileName("SNH48/直播回放:2026"))
        assertEquals("回放", PublicStorageReplayPublisher.sanitizeFileName("  .  "))
        assertEquals("回放 1001", PublicStorageReplayPublisher.sanitizeFileName("回放 1001"))
    }
}
