package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** CapabilityQueryResult 保持四态：声明查询产出，不含验证维度。 */
class CapabilityQueryResultTest {

    @Test
    fun exposesExactlyTheFourFrozenStates() {
        val states = listOf(
            CapabilityQueryResult.NotQueried,
            CapabilityQueryResult.QueryFailed,
            CapabilityQueryResult.Unsupported,
            CapabilityQueryResult.Supported(listOf(EncoderIdentity("c2.android.avc.encoder", false))),
        )

        assertEquals(4, states.distinct().size)
    }

    @Test
    fun objectStatesAreDistinct() {
        assertNotEquals(CapabilityQueryResult.NotQueried, CapabilityQueryResult.QueryFailed)
        assertNotEquals(CapabilityQueryResult.NotQueried, CapabilityQueryResult.Unsupported)
        assertNotEquals(CapabilityQueryResult.QueryFailed, CapabilityQueryResult.Unsupported)
    }

    @Test
    fun supportedCarriesTheDeclaredEncoderList() {
        val encoders = listOf(
            EncoderIdentity("OMX.hisi.video.encoder.avc", true),
            EncoderIdentity("c2.android.avc.encoder", false),
        )
        val result = CapabilityQueryResult.Supported(encoders)

        assertEquals(encoders, result.encoders)
        assertNotEquals(
            CapabilityQueryResult.Supported(encoders),
            CapabilityQueryResult.Supported(encoders.reversed()),
        )
    }
}
