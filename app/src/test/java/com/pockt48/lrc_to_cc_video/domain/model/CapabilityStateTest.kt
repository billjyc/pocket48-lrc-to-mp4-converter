package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** CapabilityState 保持五态：声明查询 × 验证证据合成后的最终状态。 */
class CapabilityStateTest {

    @Test
    fun exposesExactlyTheFiveFrozenStates() {
        assertEquals(
            listOf(
                CapabilityState.Available,
                CapabilityState.Unverified,
                CapabilityState.Unsupported,
                CapabilityState.NotQueried,
                CapabilityState.QueryFailed,
            ),
            CapabilityState.entries.toList(),
        )
    }
}
