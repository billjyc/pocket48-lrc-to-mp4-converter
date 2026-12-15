package com.pockt48.lrc_to_cc_video.domain.registry

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android 运行时跨平台一致性：规范化文本与 SHA-256 必须与 JVM 黄金向量一致。
 * 仅验证已批准的 Registry 序列化契约，不写入正式 Registry。
 */
@RunWith(AndroidJUnit4::class)
class RegistrySerializationCrossPlatformTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
    private val envBase = DeviceEnvironmentFingerprint(
        buildFingerprint = "HUAWEI/NOH-AN00/...:31",
        avcEncoders = listOf(encoderA),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    private val spec = OutputSpec(1280, 720, 30)

    private fun record(
        encoder: EncoderIdentity = encoderA,
        environment: DeviceEnvironmentFingerprint = envBase,
        evidenceRef: String = "evidence-1",
        verifiedAtUtc: String = "2026-12-15T00:00:00Z",
    ) = VerifiedOutputRecord(
        device = device,
        environment = environment,
        encoder = encoder,
        spec = spec,
        mode = ExportMode.Composition,
        evidenceRef = evidenceRef,
        verifiedAtUtc = verifiedAtUtc,
    )

    private fun hash(schemaVersion: Int, records: List<VerifiedOutputRecord>): String {
        val result = VerifiedOutputRegistry.build(schemaVersion, records)
        assertTrue("Expected Success but was $result", result is RegistryBuildResult.Success)
        return (result as RegistryBuildResult.Success).registry.version.contentHash
    }

    @Test
    fun emptyRegistryMatchesJvmGoldenVector() {
        assertEquals(
            """{"schemaVersion":"1","records":[]}""",
            RegistrySerializer.canonicalText(1, emptyList()),
        )
        assertEquals(
            "dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8",
            hash(1, emptyList()),
        )
    }

    @Test
    fun singleRecordMatchesJvmGoldenVector() {
        assertEquals(
            "048225311297eb0079869cf66ad48fc6472a664c9da4df18d31a9fbad0fac848",
            hash(1, listOf(record())),
        )
    }

    @Test
    fun multiRecordValidMatchesJvmGoldenVector() {
        val envTwo = envBase.copy(avcEncoders = listOf(encoderA, encoderB))
        val first = record(environment = envTwo, evidenceRef = "evidence-1")
        val second = record(
            encoder = encoderB,
            environment = envTwo,
            evidenceRef = "evidence-2",
            verifiedAtUtc = "2026-12-15T00:00:01Z",
        )
        assertEquals(
            "7a890034193751bbd3322265c9c7bd9bad2c0e7ac17d7ca84545c8986bdddd38",
            hash(1, listOf(second, first)),
        )
    }

    @Test
    fun unicodeValidMatchesJvmGoldenVectorAndCanonicalText() {
        val unicode = record(
            environment = envBase.copy(buildFingerprint = null),
            evidenceRef = "证据-🎵 / \"引用\" \\ \u007f \u0000\u0001\u0008\u0009\u000a\u000c\u000d é e\u0301",
        )
        assertEquals(
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":null,"avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 / \"\u5f15\u7528\" \\ \u007f \u0000\u0001\b\t\n\f\r \u00e9 e\u0301","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            RegistrySerializer.canonicalText(1, listOf(unicode)),
        )
        assertEquals(
            "39802acb28efb27328fc53115d07482360c5810ef0e120710e91ae9eb7be4fdc",
            hash(1, listOf(unicode)),
        )
    }

    @Test
    fun literalNullAndSchemaVersionDifferAsApproved() {
        val literalNull = record(
            environment = envBase.copy(buildFingerprint = "null"),
            evidenceRef = "证据-🎵 / \"引用\" \\ \u007f \u0000\u0001\u0008\u0009\u000a\u000c\u000d é e\u0301",
        )
        assertEquals(
            "dd1bb630bcd81a88e9890a6252cde1a2a9fcafa9da7fa75009c77ecfd596a46d",
            hash(1, listOf(literalNull)),
        )
        assertEquals(
            "1c3408243fa40e6ef69a6439fa48e925d8cce421614a402e8b7f905cd269b28e",
            hash(2, listOf(record())),
        )
        assertEquals(
            "a0d8e712d3363334c198f104f0764381df12a3e572d47947144896313ea4c52c",
            hash(1, listOf(record(evidenceRef = "evidence-2"))),
        )
    }
}
