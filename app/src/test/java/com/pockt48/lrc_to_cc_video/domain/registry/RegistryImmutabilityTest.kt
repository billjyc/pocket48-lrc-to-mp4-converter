package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderB
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.envTwoEncoders
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordB
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/** N01：Registry 正式快照不可变性、构建入口唯一性与集合隔离。 */
class RegistryImmutabilityTest {

    private fun build(vararg records: VerifiedOutputRecord): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(1, records.toList())
        assertTrue("Expected Success but was $result", result is RegistryBuildResult.Success)
        return (result as RegistryBuildResult.Success).registry
    }

    @Test
    fun recordsCollectionCannotBeMutatedAfterPublish() {
        val registry = build(validRecordA, validRecordB)

        @Suppress("UNCHECKED_CAST")
        val mutableRecords = registry.records as MutableList<VerifiedOutputRecord>
        assertThrows(UnsupportedOperationException::class.java) { mutableRecords.add(validRecordA) }
        assertThrows(UnsupportedOperationException::class.java) { mutableRecords.clear() }
        assertEquals(2, registry.records.size)
    }

    @Test
    fun nestedAvcEncoderCollectionCannotBeMutatedAfterPublish() {
        val registry = build(validRecordA)

        @Suppress("UNCHECKED_CAST")
        val mutableEncoders = registry.records.single().environment.avcEncoders as MutableList<EncoderIdentity>
        assertThrows(UnsupportedOperationException::class.java) { mutableEncoders.add(encoderA) }
        assertThrows(UnsupportedOperationException::class.java) { mutableEncoders.clear() }
        assertEquals(listOf(encoderA, encoderB), registry.records.single().environment.avcEncoders)
    }

    @Test
    fun mutatingInputRecordListOrNestedEncodersDoesNotAffectSnapshot() {
        val mutableEncoders = mutableListOf(encoderA, encoderB)
        val mutableRecords = mutableListOf(
            validRecordA.copy(environment = envTwoEncoders.copy(avcEncoders = mutableEncoders)),
        )

        val registry = build(*mutableRecords.toTypedArray())
        mutableRecords.clear()
        mutableEncoders.clear()
        mutableEncoders.add(encoderB)

        assertEquals(1, registry.records.size)
        assertEquals(listOf(encoderA, encoderB), registry.records.single().environment.avcEncoders)
    }

    @Test
    fun registryHasNoPublicConstructorOrCopyPathThatBypassesBuild() {
        val constructors = VerifiedOutputRegistry::class.java.declaredConstructors
        assertTrue(constructors.any { Modifier.isPrivate(it.modifiers) })
        // Kotlin 仅为伴生对象生成带 DefaultConstructorMarker 的合成桥接构造器，不构成对外可用旁路。
        val bypassable = constructors.filter { constructor ->
            !Modifier.isPrivate(constructor.modifiers) &&
                constructor.parameterTypes.none { it.name.endsWith("DefaultConstructorMarker") }
        }
        assertTrue("Unexpected constructor path: $bypassable", bypassable.isEmpty())

        val copyMethods = VerifiedOutputRegistry::class.java.declaredMethods
            .filter { it.name == "copy" || it.name == "copy\$default" }
        assertTrue("Unexpected copy path: $copyMethods", copyMethods.isEmpty())
    }

    @Test
    fun invalidRecordsCannotProduceASnapshotWithVersion() {
        val invalid = validRecordA.copy(environment = validRecordA.environment.copy(avcEncoders = emptyList()))
        val result = VerifiedOutputRegistry.build(1, listOf(invalid))

        assertTrue(result is RegistryBuildResult.Failure)
    }

    @Test
    fun versionAlwaysMatchesPublishedRecords() {
        val registry = build(validRecordB, validRecordA)
        val rebuilt = VerifiedOutputRegistry.build(1, registry.records)

        assertTrue(rebuilt is RegistryBuildResult.Success)
        assertEquals(registry.version, (rebuilt as RegistryBuildResult.Success).registry.version)
        assertEquals(registry.records, rebuilt.registry.records)
    }
}
