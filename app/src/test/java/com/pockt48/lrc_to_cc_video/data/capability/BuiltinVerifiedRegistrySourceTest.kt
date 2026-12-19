package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.policy.VerifiedRecordLookup
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 正式内置 Registry 数据源：仅含已批准记录、其余规格不匹配、构建失败不伪造成功。 */
class BuiltinVerifiedRegistrySourceTest {

    private val v2463aDevice = DeviceIdentity("vivo", "V2463A", 37)
    private val nohAn00Device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val approvedSpec = OutputSpec(1280, 720, 30)

    private fun lookupOn(
        source: RegistryVersionSource,
        device: DeviceIdentity,
        spec: OutputSpec,
        mode: ExportMode,
        environment: DeviceEnvironmentFingerprint,
    ): VerifiedMatchResult = VerifiedRecordLookup.lookup(
        device = device,
        spec = spec,
        mode = mode,
        environmentResolution = EnvironmentResolution.Ready(environment),
        capabilityQueryResult = CapabilityQueryResult.Supported(environment.avcEncoders),
        registry = source.currentSnapshot,
        currentRegistryVersion = source.current,
    )

    @Test
    fun builtInSourceContainsOnlyApproved720p30Records() {
        val source = BuiltinVerifiedRegistrySource.builtIn()
        val records = source.currentSnapshot.records
        assertEquals(1, source.currentSnapshot.version.schemaVersion)
        assertEquals(4, records.size)
        assertEquals(setOf(v2463aDevice, nohAn00Device), records.map { it.device }.toSet())
        assertTrue(records.all { it.spec == approvedSpec })
        for (device in listOf(v2463aDevice, nohAn00Device)) {
            assertEquals(
                setOf(ExportMode.PureDanmu, ExportMode.Composition),
                records.filter { it.device == device }.map { it.mode }.toSet(),
            )
        }
        assertEquals(source.currentSnapshot.version, source.current)
    }

    @Test
    fun approvedRecordsMatchApprovedDeviceSpecAndBothModes() {
        val source = BuiltinVerifiedRegistrySource.builtIn()
        for (device in listOf(v2463aDevice, nohAn00Device)) {
            val environment = source.currentSnapshot.records.first { it.device == device }.environment
            for (mode in ExportMode.entries) {
                val match = lookupOn(source, device, approvedSpec, mode, environment)
                assertTrue("device=$device mode=$mode", match is VerifiedMatchResult.Matched)
            }
        }
    }

    @Test
    fun unapprovedSpecOrDeviceIsNotMatched() {
        val source = BuiltinVerifiedRegistrySource.builtIn()
        val v2463aEnvironment = source.currentSnapshot.records.first { it.device == v2463aDevice }.environment
        val nohEnvironment = source.currentSnapshot.records.first { it.device == nohAn00Device }.environment
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(source, v2463aDevice, OutputSpec(1920, 1080, 30), ExportMode.PureDanmu, v2463aEnvironment),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(source, v2463aDevice, OutputSpec(1280, 720, 24), ExportMode.PureDanmu, v2463aEnvironment),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(source, nohAn00Device, OutputSpec(1920, 1080, 30), ExportMode.PureDanmu, nohEnvironment),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(source, nohAn00Device, OutputSpec(1280, 720, 24), ExportMode.PureDanmu, nohEnvironment),
        )
        // Same device/spec but an unapproved fingerprint or encoder must not match.
        val modifiedEncoders = nohEnvironment.avcEncoders.map { encoder ->
            if (encoder.codecName == "OMX.hisi.video.encoder.avc") encoder.copy(hardwareAccelerated = false) else encoder
        }
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(
                source,
                nohAn00Device,
                approvedSpec,
                ExportMode.Composition,
                nohEnvironment.copy(
                    buildFingerprint = "fingerprint",
                    avcEncoders = listOf(EncoderIdentity("OMX.hisi.video.encoder.avc", true)),
                ),
            ),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(
                source,
                nohAn00Device,
                approvedSpec,
                ExportMode.Composition,
                nohEnvironment.copy(avcEncoders = modifiedEncoders),
            ),
        )
        assertEquals(
            VerifiedMatchResult.NotMatched,
            lookupOn(
                source,
                DeviceIdentity("OPPO", "PGFM10", 31),
                approvedSpec,
                ExportMode.Composition,
                nohEnvironment,
            ),
        )
    }

    @Test
    fun buildFailureIsNotMaskedAsEmptyRegistry() {
        val failure = RegistryBuildResult.Failure("broken records")

        assertThrows(IllegalStateException::class.java) {
            BuiltinVerifiedRegistrySource.from(failure)
        }
    }

    @Test
    fun successResultIsWrappedWithoutModification() {
        val registry = (VerifiedOutputRegistry.build(1, emptyList()) as RegistryBuildResult.Success).registry

        val source = BuiltinVerifiedRegistrySource.from(RegistryBuildResult.Success(registry))

        assertEquals(registry, source.currentSnapshot)
    }
}
