package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class StoredTextFormatTest {
    @Test
    fun roundTripsAllEightCombinationsAndDistinguishesExplicitRegularFromMissing() {
        for (bits in 0..7) {
            val format = TextFormat(bold = bits and 1 != 0, italic = bits and 2 != 0, underline = bits and 4 != 0)
            assertEquals(format, format.toFlags().toTextFormat(TextFormat.NicknameDefault))
        }
        assertEquals(TextFormat(), 0.toTextFormat(TextFormat.NicknameDefault))
        assertEquals(TextFormat.NicknameDefault, null.toTextFormat(TextFormat.NicknameDefault))
        assertEquals(TextFormat(), 8.toTextFormat(TextFormat()))
    }
}
