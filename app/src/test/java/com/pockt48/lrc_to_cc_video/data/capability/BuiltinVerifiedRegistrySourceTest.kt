package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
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

/** 正式内置 Registry 数据源：合法空 Registry、无 VERIFIED 记录、构建失败不伪造成功。 */
class BuiltinVerifiedRegistrySourceTest {

    @Test
    fun builtInSourceIsValidEmptyRegistryWithApprovedEmptyHash() {
        val source = BuiltinVerifiedRegistrySource.builtIn()

        assertEquals(1, source.currentSnapshot.version.schemaVersion)
        assertEquals(
            "dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8",
            source.currentSnapshot.version.contentHash,
        )
        assertTrue(source.currentSnapshot.records.isEmpty())
        assertEquals(source.currentSnapshot.version, source.current)
    }

    @Test
    fun emptyRegistryNeverProducesVerifiedMatch() {
        val source: RegistryVersionSource = BuiltinVerifiedRegistrySource.builtIn()
        val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
        val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", true)
        val environment = EnvironmentResolution.Ready(
            DeviceEnvironmentFingerprint("fingerprint", listOf(encoder), "1.11.1", 1),
        )

        val match = VerifiedRecordLookup.lookup(
            device = device,
            spec = OutputSpec(1280, 720, 30),
            mode = ExportMode.Composition,
            environmentResolution = environment,
            capabilityQueryResult = com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult.Supported(listOf(encoder)),
            registry = source.currentSnapshot,
            currentRegistryVersion = source.current,
        )

        assertEquals(VerifiedMatchResult.NotMatched, match)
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
