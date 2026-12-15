package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.deviceA
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.deviceB
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.fingerprint
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.encoderA
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.encoderB
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.spec720p30
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.spec720p60
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.spec1080p30
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.version1
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.version2
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 两层缓存 Key 的结构化值相等性与隔离性。 */
class CacheKeyTest {

    @Test
    fun declarationKeyIsEqualForEqualFields() {
        assertEquals(
            DeclarationCacheKey.of(deviceA, fingerprint, spec720p30),
            DeclarationCacheKey.of(deviceA, fingerprint, spec720p30),
        )
    }

    @Test
    fun declarationKeyIsIsolatedByDeviceEnvironmentAndSpec() {
        val base = DeclarationCacheKey.of(deviceA, fingerprint, spec720p30)

        assertNotEquals(base, DeclarationCacheKey.of(deviceB, fingerprint, spec720p30))
        assertNotEquals(
            base,
            DeclarationCacheKey.of(deviceA, fingerprint.copy(media3Version = "1.12.0"), spec720p30),
        )
        assertNotEquals(base, DeclarationCacheKey.of(deviceA, fingerprint, spec1080p30))
        // 分辨率与 FPS 变化均属于 OutputSpec 变化，键随之变化。
        assertNotEquals(base, DeclarationCacheKey.of(deviceA, fingerprint, spec720p60))
    }

    @Test
    fun verificationKeyIsEqualForEqualFields() {
        assertEquals(
            VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.Composition, version1),
            VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.Composition, version1),
        )
    }

    @Test
    fun verificationKeyIsIsolatedByEveryField() {
        val base = VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.Composition, version1)

        assertNotEquals(base, VerificationCacheKey.of(deviceB, fingerprint, spec720p30, ExportMode.Composition, version1))
        assertNotEquals(
            base,
            VerificationCacheKey.of(deviceA, fingerprint.copy(media3Version = "1.12.0"), spec720p30, ExportMode.Composition, version1),
        )
        assertNotEquals(base, VerificationCacheKey.of(deviceA, fingerprint, spec1080p30, ExportMode.Composition, version1))
        assertNotEquals(base, VerificationCacheKey.of(deviceA, fingerprint, spec720p60, ExportMode.Composition, version1))
        assertNotEquals(base, VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.PureDanmu, version1))
        assertNotEquals(base, VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.Composition, version2))
    }

    @Test
    fun declarationKeyDoesNotDependOnModeOrRegistryVersion() {
        val key = DeclarationCacheKey.of(deviceA, fingerprint, spec720p30)

        assertEquals(key, DeclarationCacheKey.of(deviceA, fingerprint, spec720p30))
        // DeclarationCacheKey 不包含 mode/version，因此二者不是构造参数；此处仅验证构造与相等语义一致。
        assertEquals(key.hashCode(), key.hashCode())
    }

    @Test
    fun keyDefensivelySnapshotsTheEncoderList() {
        val mutableEncoders = mutableListOf(encoderA, encoderB)
        val sourceFingerprint = DeviceEnvironmentFingerprint("fingerprint", mutableEncoders, "1.11.1", 1)
        val key = DeclarationCacheKey.of(deviceA, sourceFingerprint, spec720p30)

        mutableEncoders.add(encoderA)
        mutableEncoders.clear()

        assertEquals(listOf(encoderA, encoderB), key.environment.avcEncoders)
        assertEquals(
            key,
            DeclarationCacheKey.of(deviceA, fingerprint, spec720p30),
        )
    }

    @Test
    fun verificationKeyDefensivelySnapshotsTheEncoderList() {
        val mutableEncoders = mutableListOf(encoderA)
        val sourceFingerprint = DeviceEnvironmentFingerprint("fingerprint", mutableEncoders, "1.11.1", 1)
        val key = VerificationCacheKey.of(deviceA, sourceFingerprint, spec720p30, ExportMode.Composition, version1)

        mutableEncoders.add(encoderB)

        assertEquals(listOf(encoderA), key.environment.avcEncoders)
    }
}
