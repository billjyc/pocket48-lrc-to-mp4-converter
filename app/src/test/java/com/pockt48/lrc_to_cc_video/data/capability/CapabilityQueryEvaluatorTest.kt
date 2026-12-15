package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N03：Android 能力数据投影、空列表/异常语义与 API 28 兼容分支。 */
class CapabilityQueryEvaluatorTest {

    private val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val software = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    @Test
    fun supportingEncodersAreProjectedWithActualIdentity() {
        val result = CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = listOf(
                    AvcEncoderObservation(hardware, supportsRequestedSpec = true),
                    AvcEncoderObservation(software, supportsRequestedSpec = false),
                ),
            ),
        )

        assertEquals(CapabilityQueryResult.Supported(listOf(hardware)), result)
    }

    @Test
    fun duplicateSupportingIdentitiesAreNormalizedAndSorted() {
        val result = CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = listOf(
                    AvcEncoderObservation(software, true),
                    AvcEncoderObservation(hardware, true),
                    AvcEncoderObservation(software, true),
                    AvcEncoderObservation(hardware, true),
                ),
            ),
        )

        assertEquals(CapabilityQueryResult.Supported(listOf(hardware, software)), result)
    }

    @Test
    fun completeScanWithoutSupportingEncoderIsUnsupported() {
        val result = CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = listOf(AvcEncoderObservation(software, supportsRequestedSpec = false)),
            ),
        )

        assertEquals(CapabilityQueryResult.Unsupported, result)
    }

    @Test
    fun emptyCompleteScanIsUnsupportedNotQueryFailed() {
        assertEquals(CapabilityQueryResult.Unsupported, CapabilityQueryEvaluator.evaluate(AvcEncoderScan()))
    }

    @Test
    fun enumerationFailureIsQueryFailedNotUnsupported() {
        val result = CapabilityQueryEvaluator.evaluate(AvcEncoderScan(enumerationFailed = true))

        assertEquals(CapabilityQueryResult.QueryFailed, result)
        assertTrue(result != CapabilityQueryResult.Unsupported)
    }

    @Test
    fun failedEncoderQueryWithoutSupportEvidenceIsQueryFailed() {
        val result = CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = listOf(AvcEncoderObservation(software, supportsRequestedSpec = false)),
                failedCodecNames = listOf("OMX.hisi.video.encoder.avc"),
            ),
        )

        assertEquals(CapabilityQueryResult.QueryFailed, result)
    }

    @Test
    fun partialFailureWithDefiniteSupportEvidenceIsSupported() {
        val result = CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = listOf(AvcEncoderObservation(hardware, supportsRequestedSpec = true)),
                failedCodecNames = listOf("broken.encoder"),
            ),
        )

        assertEquals(CapabilityQueryResult.Supported(listOf(hardware)), result)
    }

    @Test
    fun api28CannotDetermineHardwareAttributeAndApi29Can() {
        assertFalse(AndroidApiCompatibility.canDetermineHardwareAcceleration(28))
        assertFalse(AndroidApiCompatibility.canDetermineHardwareAcceleration(27))
        assertTrue(AndroidApiCompatibility.canDetermineHardwareAcceleration(29))
        assertTrue(AndroidApiCompatibility.canDetermineHardwareAcceleration(35))
    }
}
