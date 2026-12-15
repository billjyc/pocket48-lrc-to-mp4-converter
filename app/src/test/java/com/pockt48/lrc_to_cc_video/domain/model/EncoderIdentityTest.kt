package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** EncoderIdentity 保持两字段身份模型，字段相等性由两字段共同决定。 */
class EncoderIdentityTest {

    @Test
    fun identityIsDeterminedByCodecNameAndHardwareFlag() {
        val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)

        assertEquals("OMX.hisi.video.encoder.avc", hardware.codecName)
        assertEquals(true, hardware.hardwareAccelerated)
        assertEquals(hardware, EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true))
    }

    @Test
    fun sameCodecNameWithDifferentHardwareFlagIsADifferentIdentity() {
        val hardware = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = true)
        val software = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

        assertNotEquals(hardware, software)
    }

    @Test
    fun differentCodecNamesAreDifferentIdentities() {
        assertNotEquals(
            EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true),
            EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = true),
        )
    }
}
