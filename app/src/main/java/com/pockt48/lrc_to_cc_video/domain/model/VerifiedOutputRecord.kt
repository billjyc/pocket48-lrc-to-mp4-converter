package com.pockt48.lrc_to_cc_video.domain.model

/** 一条已人工审核通过的 VERIFIED 输出记录。 */
internal data class VerifiedOutputRecord(
    val device: DeviceIdentity,
    val environment: DeviceEnvironmentFingerprint,
    val encoder: EncoderIdentity,
    val spec: OutputSpec,
    val mode: ExportMode,
    val evidenceRef: String,
    val verifiedAtUtc: String,
)
