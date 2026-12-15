package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult

internal object CacheTestFixtures {
    val deviceA = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    val deviceB = DeviceIdentity("HUAWEI", "PGFM10", 31)

    val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    val fingerprint = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoderA, encoderB),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    val ready = EnvironmentResolution.Ready(fingerprint)

    val spec720p30 = OutputSpec(1280, 720, 30)
    val spec1080p30 = OutputSpec(1920, 1080, 30)
    val spec720p60 = OutputSpec(1280, 720, 60)

    private fun buildEmptyRegistry(schemaVersion: Int): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(schemaVersion, emptyList())
        check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
        return result.registry
    }

    val registryV1: VerifiedOutputRegistry = buildEmptyRegistry(1)
    val registryV2: VerifiedOutputRegistry = buildEmptyRegistry(2)
    val version1: RegistryVersion = registryV1.version
    val version2: RegistryVersion = registryV2.version

    val record = VerifiedOutputRecord(
        device = deviceA,
        environment = fingerprint,
        encoder = encoderA,
        spec = spec720p30,
        mode = ExportMode.Composition,
        evidenceRef = "evidence-a",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )
    val secondRecord = record.copy(
        encoder = encoderB,
        evidenceRef = "evidence-b",
    )

    val matched = VerifiedMatchResult.Matched(record)
    val ambiguous = VerifiedMatchResult.Ambiguous(listOf(record, secondRecord))
}
