package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** DeviceEnvironmentFingerprint 字段一致性。 */
class DeviceEnvironmentFingerprintTest {

    private val encoders = listOf(EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true))

    @Test
    fun fingerprintKeepsAllFieldsConsistently() {
        val fingerprint = DeviceEnvironmentFingerprint(
            buildFingerprint = "HUAWEI/NOH-AN00/...:31",
            avcEncoders = encoders,
            media3Version = "1.11.1",
            pipelineVersion = 1,
        )

        assertEquals("HUAWEI/NOH-AN00/...:31", fingerprint.buildFingerprint)
        assertEquals(encoders, fingerprint.avcEncoders)
        assertEquals("1.11.1", fingerprint.media3Version)
        assertEquals(1, fingerprint.pipelineVersion)
        assertEquals(
            fingerprint,
            DeviceEnvironmentFingerprint("HUAWEI/NOH-AN00/...:31", encoders, "1.11.1", 1),
        )
    }

    @Test
    fun nullableFieldsArePreservedAndDistinguishFingerprints() {
        val withBuild = DeviceEnvironmentFingerprint("fingerprint", encoders, null, 1)
        val withoutBuild = DeviceEnvironmentFingerprint(null, encoders, null, 1)

        assertNotEquals(withBuild, withoutBuild)
        assertEquals(null, withoutBuild.buildFingerprint)
        assertEquals(null, withBuild.media3Version)
    }

    @Test
    fun anyChangedFieldProducesADifferentFingerprint() {
        val base = DeviceEnvironmentFingerprint("fingerprint", encoders, "1.11.1", 1)

        assertNotEquals(base, base.copy(buildFingerprint = "other"))
        assertNotEquals(base, base.copy(avcEncoders = emptyList()))
        assertNotEquals(base, base.copy(media3Version = "1.12.0"))
        assertNotEquals(base, base.copy(pipelineVersion = 2))
    }
}
