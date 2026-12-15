package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CapabilityState 双维度推导：声明查询 × 验证证据（§3.3 / 03-capability-matrix §1）。 */
class CapabilityStateMapperTest {

    private val record = VerifiedOutputRecord(
        device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        environment = DeviceEnvironmentFingerprint("fingerprint", emptyList(), "1.11.1", 1),
        encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", true),
        spec = OutputSpec(1280, 720, 30),
        mode = ExportMode.Composition,
        evidenceRef = "evidence-1",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )
    private val matched = VerifiedMatchResult.Matched(record)
    private val ambiguous = VerifiedMatchResult.Ambiguous(listOf(record))
    private val supported = CapabilityQueryResult.Supported(listOf(record.encoder))
    private val allMatches = listOf(
        VerifiedMatchResult.EnvironmentPending,
        VerifiedMatchResult.EnvironmentIncomplete,
        VerifiedMatchResult.NotMatched,
        matched,
        ambiguous,
    )

    @Test
    fun declarationStatesDominateVerificationEvidence() {
        for (match in allMatches) {
            assertEquals(
                CapabilityState.NotQueried,
                CapabilityStateMapper.derive(CapabilityQueryResult.NotQueried, match),
            )
            assertEquals(
                CapabilityState.QueryFailed,
                CapabilityStateMapper.derive(CapabilityQueryResult.QueryFailed, match),
            )
            assertEquals(
                CapabilityState.Unsupported,
                CapabilityStateMapper.derive(CapabilityQueryResult.Unsupported, match),
            )
        }
    }

    @Test
    fun supportedWithMatchedIsAvailable() {
        assertEquals(CapabilityState.Available, CapabilityStateMapper.derive(supported, matched))
    }

    @Test
    fun supportedWithoutValidMatchIsUnverified() {
        assertEquals(CapabilityState.Unverified, CapabilityStateMapper.derive(supported, VerifiedMatchResult.NotMatched))
        assertEquals(CapabilityState.Unverified, CapabilityStateMapper.derive(supported, VerifiedMatchResult.EnvironmentPending))
        assertEquals(CapabilityState.Unverified, CapabilityStateMapper.derive(supported, VerifiedMatchResult.EnvironmentIncomplete))
    }

    @Test
    fun supportedWithAmbiguousIsUndeterminedAndNotSilentlyConverted() {
        val state = CapabilityStateMapper.derive(supported, ambiguous)

        assertNull(state)
        assertNotEquals(CapabilityState.Available, state)
        assertNotEquals(CapabilityState.Unverified, state)
    }
}
