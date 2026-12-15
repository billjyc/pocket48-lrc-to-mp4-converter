package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** EncoderIdentity 去重、冲突判断与稳定排序（Rev.2.2 §6.2 / §6.4）。 */
class EncoderIdentityNormalizerTest {

    private val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val software = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    @Test
    fun identicalEncoderIdentitiesAreDeduplicated() {
        val result = EncoderIdentityNormalizer.normalize(listOf(software, hardware, software, hardware))

        assertEquals(EncoderNormalizationResult.Normalized(listOf(hardware, software)), result)
    }

    @Test
    fun sameCodecNameWithDifferentHardwareFlagIsAConflict() {
        val softwareVariant = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = false)
        val result = EncoderIdentityNormalizer.normalize(listOf(hardware, softwareVariant))

        assertTrue(result is EncoderNormalizationResult.Conflict)
        assertEquals(
            EncoderNormalizationResult.Conflict(listOf("OMX.hisi.video.encoder.avc")),
            result,
        )
    }

    @Test
    fun conflictingCodecNamesAreSortedAndDetailsRecorded() {
        val conflictA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = false)
        val conflictB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = true)
        val result = EncoderIdentityNormalizer.normalize(listOf(conflictB, conflictA, hardware, software))

        assertEquals(
            EncoderNormalizationResult.Conflict(
                listOf("OMX.hisi.video.encoder.avc", "c2.android.avc.encoder"),
            ),
            result,
        )
    }

    @Test
    fun differentEncodersAreKeptIndependentlyAndSorted() {
        assertEquals(
            EncoderNormalizationResult.Normalized(listOf(hardware, software)),
            EncoderIdentityNormalizer.normalize(listOf(hardware, software)),
        )
        assertEquals(
            EncoderNormalizationResult.Normalized(listOf(hardware, software)),
            EncoderIdentityNormalizer.normalize(listOf(software, hardware)),
        )
    }

    @Test
    fun sameCodecNameSameHardwareDifferentKeyFieldsIsNotExpressibleInTwoFieldModel() {
        // EncoderIdentity 只有 codecName + hardwareAccelerated 两个身份字段，
        // 「同名同硬件但能力不同」在当前模型下无法区分（§6.3 PENDING）。
        val first = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
        val second = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

        assertEquals(first, second)
        assertEquals(
            EncoderNormalizationResult.Normalized(listOf(first)),
            EncoderIdentityNormalizer.normalize(listOf(first, second)),
        )
    }

    @Test
    fun differentInputOrdersProduceTheSameNormalizedListAndFingerprint() {
        val inputs = listOf(
            listOf(hardware, software),
            listOf(software, hardware),
        )
        val normalized = inputs.map { input ->
            val result = EncoderIdentityNormalizer.normalize(input)
            assertTrue(result is EncoderNormalizationResult.Normalized)
            (result as EncoderNormalizationResult.Normalized).encoders
        }
        assertEquals(normalized[0], normalized[1])

        val fingerprints = normalized.map { encoders ->
            DeviceEnvironmentFingerprint("fingerprint", encoders, "1.11.1", 1)
        }
        assertEquals(fingerprints[0], fingerprints[1])
    }

    @Test
    fun conflictCannotBeMistakenForANormalizedFingerprint() {
        val result = EncoderIdentityNormalizer.normalize(
            listOf(
                EncoderIdentity("OMX.hisi.video.encoder.avc", true),
                EncoderIdentity("OMX.hisi.video.encoder.avc", false),
            ),
        )

        assertNotEquals(EncoderNormalizationResult.Normalized(emptyList()), result)
        assertTrue(result is EncoderNormalizationResult.Conflict)
    }
}
