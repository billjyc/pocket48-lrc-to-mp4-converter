package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** VerifiedOutputRecord 的字段一致性。 */
class VerifiedOutputRecordTest {

    private val record = VerifiedOutputRecord(
        device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        environment = DeviceEnvironmentFingerprint(
            buildFingerprint = "fingerprint",
            avcEncoders = listOf(EncoderIdentity("OMX.hisi.video.encoder.avc", true)),
            media3Version = "1.11.1",
            pipelineVersion = 1,
        ),
        encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", true),
        spec = OutputSpec(1280, 720, 30),
        mode = ExportMode.Composition,
        evidenceRef = "evidence-1",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )

    @Test
    fun recordKeepsAllFieldsConsistently() {
        assertEquals(DeviceIdentity("HUAWEI", "NOH-AN00", 31), record.device)
        assertEquals(EncoderIdentity("OMX.hisi.video.encoder.avc", true), record.encoder)
        assertEquals(OutputSpec(1280, 720, 30), record.spec)
        assertEquals(ExportMode.Composition, record.mode)
        assertEquals("evidence-1", record.evidenceRef)
        assertEquals("2026-12-15T00:00:00Z", record.verifiedAtUtc)
        assertEquals(record, record.copy())
    }

    @Test
    fun changedPayloadProducesADifferentRecord() {
        assertNotEquals(record, record.copy(mode = ExportMode.PureDanmu))
        assertNotEquals(record, record.copy(spec = OutputSpec(1920, 1080, 30)))
        assertNotEquals(record, record.copy(encoder = EncoderIdentity("c2.android.avc.encoder", false)))
    }
}
