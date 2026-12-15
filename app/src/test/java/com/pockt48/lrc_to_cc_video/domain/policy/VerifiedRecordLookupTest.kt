package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** VERIFIED 记录匹配（Rev.2.2 §4.2 / §4.3 / §4.6）。 */
class VerifiedRecordLookupTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
    private val fingerprint = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoderA, encoderB),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    private val spec = OutputSpec(1280, 720, 30)
    private val version = RegistryVersion(schemaVersion = 1, contentHash = "hash-1")
    private val ready = EnvironmentResolution.Ready(fingerprint)

    private fun record(
        encoder: EncoderIdentity = encoderA,
        deviceIdentity: DeviceIdentity = device,
        environmentFingerprint: DeviceEnvironmentFingerprint = fingerprint,
        outputSpec: OutputSpec = spec,
        exportMode: ExportMode = ExportMode.Composition,
        evidenceRef: String = "evidence-a",
        verifiedAtUtc: String = "2026-12-15T00:00:00Z",
    ) = VerifiedOutputRecord(
        device = deviceIdentity,
        environment = environmentFingerprint,
        encoder = encoder,
        spec = outputSpec,
        mode = exportMode,
        evidenceRef = evidenceRef,
        verifiedAtUtc = verifiedAtUtc,
    )

    private fun registry(
        vararg records: VerifiedOutputRecord,
        registryVersion: RegistryVersion = version,
    ) = VerifiedOutputRegistry(registryVersion, records.toList())

    private fun lookup(
        registry: VerifiedOutputRegistry = registry(record()),
        query: CapabilityQueryResult = CapabilityQueryResult.NotQueried,
        environmentResolution: EnvironmentResolution = ready,
        outputSpec: OutputSpec = spec,
        exportMode: ExportMode = ExportMode.Composition,
        deviceIdentity: DeviceIdentity = device,
        currentRegistryVersion: RegistryVersion = version,
    ) = VerifiedRecordLookup.lookup(
        device = deviceIdentity,
        spec = outputSpec,
        mode = exportMode,
        environmentResolution = environmentResolution,
        capabilityQueryResult = query,
        registry = registry,
        currentRegistryVersion = currentRegistryVersion,
    )

    @Test
    fun singleMatchingRecordReturnsMatchedWithTheRecord() {
        val only = record()

        assertEquals(VerifiedMatchResult.Matched(only), lookup(registry = registry(only)))
    }

    @Test
    fun noCandidateReturnsNotMatched() {
        assertEquals(VerifiedMatchResult.NotMatched, lookup(registry = registry()))
    }

    @Test
    fun everyLookupKeyElementMustMatch() {
        val only = record()

        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookup(registry = registry(only), deviceIdentity = DeviceIdentity("HUAWEI", "PGFM10", 31)),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookup(registry = registry(only), outputSpec = OutputSpec(1920, 1080, 30)),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookup(registry = registry(only), exportMode = ExportMode.PureDanmu),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookup(
                registry = registry(only),
                environmentResolution = EnvironmentResolution.Ready(fingerprint.copy(media3Version = "1.12.0")),
            ),
        )
    }

    @Test
    fun unresolvedEnvironmentReturnsEnvironmentPendingOrIncomplete() {
        assertEquals(
            VerifiedMatchResult.EnvironmentPending,
            lookup(environmentResolution = EnvironmentResolution.Pending),
        )
        assertEquals(
            VerifiedMatchResult.EnvironmentIncomplete,
            lookup(environmentResolution = EnvironmentResolution.Incomplete),
        )
    }

    @Test
    fun oldRegistryVersionRecordsAreNotReused() {
        val oldVersion = RegistryVersion(schemaVersion = 1, contentHash = "hash-old")
        val oldRegistry = registry(record(), registryVersion = oldVersion)

        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookup(registry = oldRegistry, currentRegistryVersion = version),
        )
        assertEquals(
            VerifiedMatchResult.Matched(record()),
            lookup(registry = oldRegistry, currentRegistryVersion = oldVersion),
        )
    }

    @Test
    fun twoEncoderRecordsProduceAmbiguousWithStableOrder() {
        val hardwareRecord = record(encoder = encoderA, evidenceRef = "evidence-a")
        val softwareRecord = record(encoder = encoderB, evidenceRef = "evidence-b")
        val forward = registry(hardwareRecord, softwareRecord)
        val reversed = registry(softwareRecord, hardwareRecord)

        val expected = VerifiedMatchResult.Ambiguous(listOf(hardwareRecord, softwareRecord))
        assertEquals(expected, lookup(registry = forward))
        assertEquals(expected, lookup(registry = reversed))
    }

    @Test
    fun supportedEncoderListFiltersCandidates() {
        val hardwareRecord = record(encoder = encoderA, evidenceRef = "evidence-a")
        val softwareRecord = record(encoder = encoderB, evidenceRef = "evidence-b")
        val both = registry(hardwareRecord, softwareRecord)

        val onlyHardware = lookup(
            registry = both,
            query = CapabilityQueryResult.Supported(listOf(encoderA)),
        )
        val onlySoftware = lookup(
            registry = both,
            query = CapabilityQueryResult.Supported(listOf(encoderB)),
        )
        val bothSupported = lookup(
            registry = both,
            query = CapabilityQueryResult.Supported(listOf(encoderA, encoderB)),
        )
        val noneSupported = lookup(
            registry = both,
            query = CapabilityQueryResult.Supported(emptyList()),
        )

        assertEquals(VerifiedMatchResult.Matched(hardwareRecord), onlyHardware)
        assertEquals(VerifiedMatchResult.Matched(softwareRecord), onlySoftware)
        assertEquals(VerifiedMatchResult.Ambiguous(listOf(hardwareRecord, softwareRecord)), bothSupported)
        assertEquals(VerifiedMatchResult.NotMatched, noneSupported)
    }

    @Test
    fun queryFailedDoesNotPretendToHaveAnEncoderList() {
        val hardwareRecord = record(encoder = encoderA, evidenceRef = "evidence-a")
        val softwareRecord = record(encoder = encoderB, evidenceRef = "evidence-b")

        // QueryFailed / NotQueried：不做编码器过滤；单条→Matched，多条→Ambiguous（§4.6.4）。
        assertEquals(
            VerifiedMatchResult.Matched(hardwareRecord),
            lookup(registry = registry(hardwareRecord), query = CapabilityQueryResult.QueryFailed),
        )
        assertEquals(
            VerifiedMatchResult.Ambiguous(listOf(hardwareRecord, softwareRecord)),
            lookup(registry = registry(softwareRecord, hardwareRecord), query = CapabilityQueryResult.QueryFailed),
        )
        assertEquals(
            VerifiedMatchResult.Ambiguous(listOf(hardwareRecord, softwareRecord)),
            lookup(registry = registry(softwareRecord, hardwareRecord), query = CapabilityQueryResult.NotQueried),
        )
    }

    @Test
    fun ambiguityNeverReturnsMatchedEvenWithDifferentInputOrder() {
        val first = record(encoder = encoderA, evidenceRef = "evidence-a")
        val second = record(encoder = encoderB, evidenceRef = "evidence-b")

        val forward = lookup(registry = registry(first, second))
        val reversed = lookup(registry = registry(second, first))

        assertTrue(forward is VerifiedMatchResult.Ambiguous)
        assertEquals(forward, reversed)
        assertNotEquals(VerifiedMatchResult.Matched(first), forward)
        assertNotEquals(VerifiedMatchResult.Matched(second), forward)
    }
}
