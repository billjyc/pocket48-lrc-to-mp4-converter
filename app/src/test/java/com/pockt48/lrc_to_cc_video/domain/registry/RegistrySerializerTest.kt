package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderB
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.historicalSecondRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.literalNullRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.singleFieldChangedRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.singleRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.unicodeNullRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.unicodeValidRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordB
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import org.junit.Assert.assertEquals
import org.junit.Test

/** §2 黄金测试向量：逐字节比较规范化文本与 SHA-256（期望值来自修订契约，非待测实现生成）。 */
class RegistrySerializerTest {

    private fun assertGolden(
        schemaVersion: Int,
        records: List<VerifiedOutputRecord>,
        expectedText: String,
        expectedSha: String,
    ) {
        val text = RegistrySerializer.canonicalText(schemaVersion, records)
        assertEquals(expectedText, text)
        assertEquals(expectedSha, RegistrySerializer.sha256Hex(text))
    }

    @Test
    fun emptyRegistry() {
        assertGolden(
            1,
            emptyList(),
            """{"schemaVersion":"1","records":[]}""",
            "dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8",
        )
    }

    @Test
    fun singleRecord() {
        assertGolden(
            1,
            listOf(singleRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "048225311297eb0079869cf66ad48fc6472a664c9da4df18d31a9fbad0fac848",
        )
    }

    @Test
    fun multiRecordSortedHistorical() {
        assertGolden(
            1,
            listOf(singleRecord, historicalSecondRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"},{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:01Z"}]}""",
            "85d83e874c7970fd238a2f7dc1d177e10916225ddc6080532b5a5ade30895072",
        )
    }

    @Test
    fun unicodeNullSpecialHistorical() {
        assertGolden(
            1,
            listOf(unicodeNullRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":null,"avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":null,"pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"854","height":"480","fps":"24"},"mode":"PureDanmu","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 \"\u5f15\u7528\" \\ \u6362\u884c\n","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "74b268ebafedc27434fb3bf352300af62ec9db277d419b792ca1e5d8fd0b3943",
        )
    }

    @Test
    fun schemaVersionTwo() {
        assertGolden(
            2,
            listOf(singleRecord),
            """{"schemaVersion":"2","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "1c3408243fa40e6ef69a6439fa48e925d8cce421614a402e8b7f905cd269b28e",
        )
    }

    @Test
    fun multiRecordValid() {
        assertGolden(
            1,
            listOf(validRecordB, validRecordA),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"},{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:01Z"}]}""",
            "7a890034193751bbd3322265c9c7bd9bad2c0e7ac17d7ca84545c8986bdddd38",
        )
    }

    @Test
    fun unicodeValid() {
        assertGolden(
            1,
            listOf(unicodeValidRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":null,"avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 / \"\u5f15\u7528\" \\ \u007f \u0000\u0001\b\t\n\f\r \u00e9 e\u0301","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "39802acb28efb27328fc53115d07482360c5810ef0e120710e91ae9eb7be4fdc",
        )
    }

    @Test
    fun literalNull() {
        assertGolden(
            1,
            listOf(literalNullRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"null","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 / \"\u5f15\u7528\" \\ \u007f \u0000\u0001\b\t\n\f\r \u00e9 e\u0301","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "dd1bb630bcd81a88e9890a6252cde1a2a9fcafa9da7fa75009c77ecfd596a46d",
        )
    }

    @Test
    fun singleFieldChanged() {
        assertGolden(
            1,
            listOf(singleFieldChangedRecord),
            """{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}""",
            "a0d8e712d3363334c198f104f0764381df12a3e572d47947144896313ea4c52c",
        )
    }

    @Test
    fun encoderListOrderAndDuplicatesNormalizeToSameBytes() {
        val canonical = RegistrySerializer.canonicalText(1, listOf(validRecordB, validRecordA))
        val canonicalFromVariants = RegistrySerializer.canonicalText(
            1,
            listOf(
                validRecordB.copy(environment = validRecordB.environment.copy(avcEncoders = listOf(encoderB, encoderA))),
                validRecordA.copy(environment = validRecordA.environment.copy(avcEncoders = listOf(encoderA, encoderA, encoderB, encoderA))),
            ),
        )
        assertEquals(canonical, canonicalFromVariants)
    }
}
