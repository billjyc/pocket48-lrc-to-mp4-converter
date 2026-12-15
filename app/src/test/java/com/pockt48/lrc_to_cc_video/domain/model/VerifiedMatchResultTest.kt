package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** VerifiedMatchResult 保持五态：四态 + Ambiguous。 */
class VerifiedMatchResultTest {

    private val record = VerifiedOutputRecord(
        device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        environment = DeviceEnvironmentFingerprint("fingerprint", emptyList(), "1.11.1", 1),
        encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", true),
        spec = OutputSpec(1280, 720, 30),
        mode = ExportMode.Composition,
        evidenceRef = "evidence-1",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )

    @Test
    fun exposesExactlyTheFiveFrozenStates() {
        val states = listOf(
            VerifiedMatchResult.EnvironmentPending,
            VerifiedMatchResult.EnvironmentIncomplete,
            VerifiedMatchResult.NotMatched,
            VerifiedMatchResult.Matched(record),
            VerifiedMatchResult.Ambiguous(listOf(record)),
        )

        assertEquals(5, states.distinct().size)
    }

    @Test
    fun matchedAndAmbiguousCarryTheirPayloads() {
        assertEquals(record, VerifiedMatchResult.Matched(record).record)
        assertEquals(listOf(record), VerifiedMatchResult.Ambiguous(listOf(record)).candidates)
    }

    @Test
    fun statesAreDistinct() {
        assertNotEquals(VerifiedMatchResult.EnvironmentPending, VerifiedMatchResult.EnvironmentIncomplete)
        assertNotEquals(VerifiedMatchResult.NotMatched, VerifiedMatchResult.Matched(record))
        assertNotEquals(VerifiedMatchResult.Matched(record), VerifiedMatchResult.Ambiguous(listOf(record)))
    }
}
