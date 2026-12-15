package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord

internal object RegistryTestFixtures {
    val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    val spec720p30 = OutputSpec(1280, 720, 30)
    val spec480p24 = OutputSpec(854, 480, 24)

    val envBase = DeviceEnvironmentFingerprint(
        buildFingerprint = "HUAWEI/NOH-AN00/...:31",
        avcEncoders = listOf(encoderA),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    val envTwoEncoders = envBase.copy(avcEncoders = listOf(encoderA, encoderB))

    fun record(
        encoder: EncoderIdentity = encoderA,
        environment: DeviceEnvironmentFingerprint = envBase,
        spec: OutputSpec = spec720p30,
        mode: ExportMode = ExportMode.Composition,
        evidenceRef: String = "evidence-1",
        verifiedAtUtc: String = "2026-12-15T00:00:00Z",
    ) = VerifiedOutputRecord(
        device = device,
        environment = environment,
        encoder = encoder,
        spec = spec,
        mode = mode,
        evidenceRef = evidenceRef,
        verifiedAtUtc = verifiedAtUtc,
    )

    // §2.2 单记录（schemaVersion 1）。
    val singleRecord = record()

    // §2.3 第二条记录：encoder 不属于其环境集合（仅字节级测试）。
    val historicalSecondRecord = record(
        encoder = encoderB,
        evidenceRef = "evidence-2",
        verifiedAtUtc = "2026-12-15T00:00:01Z",
    )

    // §2.6 两条有效记录，同环境两个编码器。
    val validRecordA = record(encoder = encoderA, environment = envTwoEncoders, evidenceRef = "evidence-1")
    val validRecordB = record(
        encoder = encoderB,
        environment = envTwoEncoders,
        evidenceRef = "evidence-2",
        verifiedAtUtc = "2026-12-15T00:00:01Z",
    )

    // §2.4 Unicode/null/特殊字符（buildFingerprint 与 media3Version 均 null，仅字节级）。
    val unicodeNullRecord = record(
        environment = envBase.copy(buildFingerprint = null, media3Version = null),
        spec = spec480p24,
        mode = ExportMode.PureDanmu,
        evidenceRef = "证据-🎵 \"引用\" \\ 换行\n",
    )

    // §2.7 结构有效的 Unicode/控制字符/DEL/斜杠。
    val unicodeValidRecord = record(
        environment = envBase.copy(buildFingerprint = null),
        evidenceRef = "证据-🎵 / \"引用\" \\ \u007f \u0000\u0001\u0008\u0009\u000a\u000c\u000d é e\u0301",
    )

    // §2.8 仅把 buildFingerprint 由 null 改为字符串 "null"。
    val literalNullRecord = unicodeValidRecord.copy(
        environment = unicodeValidRecord.environment.copy(buildFingerprint = "null"),
    )

    // §2.9 仅 evidenceRef 改变。
    val singleFieldChangedRecord = singleRecord.copy(evidenceRef = "evidence-2")
}
