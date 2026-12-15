package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** EnvironmentResolution 的环境采集三态。 */
class EnvironmentResolutionTest {

    private val fingerprint = DeviceEnvironmentFingerprint("fingerprint", emptyList(), "1.11.1", 1)

    @Test
    fun exposesPendingIncompleteAndReadyStates() {
        val states = listOf(
            EnvironmentResolution.Pending,
            EnvironmentResolution.Incomplete,
            EnvironmentResolution.Ready(fingerprint),
        )

        assertEquals(3, states.distinct().size)
    }

    @Test
    fun readyCarriesTheResolvedFingerprint() {
        val ready = EnvironmentResolution.Ready(fingerprint)

        assertEquals(fingerprint, ready.fingerprint)
        assertNotEquals(EnvironmentResolution.Ready(fingerprint), EnvironmentResolution.Pending)
    }
}
