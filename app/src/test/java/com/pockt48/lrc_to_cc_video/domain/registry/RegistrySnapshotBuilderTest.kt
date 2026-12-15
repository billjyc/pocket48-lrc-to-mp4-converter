package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.encoderB
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.envTwoEncoders
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.historicalSecondRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.singleRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.unicodeNullRecord
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordA
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryTestFixtures.validRecordB
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** §3 拒绝与行为向量 + 正式快照校验/隔离/确定性。 */
class RegistrySnapshotBuilderTest {

    private fun success(schemaVersion: Int, records: List<com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord>): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(schemaVersion, records)
        assertTrue("Expected Success but was $result", result is RegistryBuildResult.Success)
        return (result as RegistryBuildResult.Success).registry
    }

    private fun assertFailure(schemaVersion: Int, records: List<com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord>) {
        val result = VerifiedOutputRegistry.build(schemaVersion, records)
        assertTrue("Expected Failure but was $result", result is RegistryBuildResult.Failure)
    }

    @Test
    fun validEmptyRegistryPublishesVersion() {
        val registry = success(1, emptyList())

        assertEquals(RegistryVersion(1, "dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8"), registry.version)
        assertTrue(registry.records.isEmpty())
    }

    @Test
    fun validSingleRecordPublishesVersionAndNormalizedRecords() {
        val registry = success(1, listOf(singleRecord))

        assertEquals("048225311297eb0079869cf66ad48fc6472a664c9da4df18d31a9fbad0fac848", registry.version.contentHash)
        assertEquals(1, registry.records.size)
    }

    @Test
    fun multiRecordIsSortedAndBothEncodersBelongToEnvironment() {
        val registry = success(1, listOf(validRecordB, validRecordA))

        assertEquals("7a890034193751bbd3322265c9c7bd9bad2c0e7ac17d7ca84545c8986bdddd38", registry.version.contentHash)
        assertEquals(listOf(validRecordA, validRecordB), registry.records)
    }

    // R01
    @Test
    fun duplicateRecordIsRejected() {
        assertFailure(1, listOf(singleRecord, singleRecord))
    }

    // R02
    @Test
    fun duplicateAfterEncoderNormalizationIsRejected() {
        val duplicatedIdentity = singleRecord.copy(
            environment = singleRecord.environment.copy(avcEncoders = listOf(encoderA, encoderA)),
        )
        assertFailure(1, listOf(singleRecord, duplicatedIdentity))
    }

    // R03
    @Test
    fun loneHighSurrogateIsRejected() {
        val record = singleRecord.copy(evidenceRef = "a" + String(charArrayOf(0xD800.toChar())))
        assertFailure(1, listOf(record))
    }

    // R04
    @Test
    fun loneLowSurrogateIsRejected() {
        val record = singleRecord.copy(evidenceRef = "a" + String(charArrayOf(0xDC00.toChar())))
        assertFailure(1, listOf(record))
    }

    // R11
    @Test
    fun reversedSurrogatePairIsRejected() {
        val record = singleRecord.copy(evidenceRef = String(charArrayOf(0xDC00.toChar(), 0xD800.toChar())))
        assertFailure(1, listOf(record))
    }

    // R05
    @Test
    fun encoderIdentityConflictIsRejected() {
        val conflict = singleRecord.copy(
            environment = singleRecord.environment.copy(
                avcEncoders = listOf(encoderA, EncoderIdentity(encoderA.codecName, hardwareAccelerated = false)),
            ),
        )
        assertFailure(1, listOf(conflict))
    }

    // R06（2.3 原始向量：第二条 encoder 不属于其环境）
    @Test
    fun recordEncoderNotInEnvironmentIsRejected() {
        assertFailure(1, listOf(singleRecord, historicalSecondRecord))
    }

    // R07（2.4 原始向量：buildFingerprint 与 media3Version 均 null）
    @Test
    fun nullEnvironmentFingerprintAndVersionIsRejected() {
        assertFailure(1, listOf(unicodeNullRecord))
    }

    // R08
    @Test
    fun incompleteEnvironmentIsRejected() {
        val emptyEncoders = singleRecord.copy(environment = singleRecord.environment.copy(avcEncoders = emptyList()))
        assertFailure(1, listOf(emptyEncoders))

        assertFailure(1, listOf(singleRecord.copy(environment = singleRecord.environment.copy(pipelineVersion = 0))))
        assertFailure(1, listOf(singleRecord.copy(environment = singleRecord.environment.copy(pipelineVersion = -1))))
    }

    // R09
    @Test
    fun reorderedRecordsAndEncodersProduceSameVersion() {
        val canonical = success(1, listOf(validRecordB, validRecordA)).version
        val variants = listOf(
            validRecordA.copy(environment = validRecordA.environment.copy(avcEncoders = listOf(encoderB, encoderA))),
            validRecordB.copy(environment = validRecordB.environment.copy(avcEncoders = listOf(encoderA, encoderA, encoderB))),
        )
        assertEquals(canonical, success(1, variants).version)
    }

    // R10
    @Test
    fun recordsWithDifferentEvidenceAreNotMerged() {
        val other = validRecordA.copy(evidenceRef = "evidence-3")

        val registry = success(1, listOf(validRecordA, other))

        assertEquals(2, registry.records.size)
        assertTrue(registry.records.contains(validRecordA))
        assertTrue(registry.records.contains(other))
    }

    // R12：失败不发布快照，与合法空 Registry 明确区分。
    @Test
    fun invalidInputIsDistinctFromValidEmptyRegistry() {
        val validEmpty = VerifiedOutputRegistry.build(1, emptyList())
        val invalid = VerifiedOutputRegistry.build(1, listOf(unicodeNullRecord))

        assertTrue(validEmpty is RegistryBuildResult.Success)
        assertTrue(invalid is RegistryBuildResult.Failure)
    }

    @Test
    fun publishedSnapshotIsIsolatedFromMutableInput() {
        val mutableEncoders = mutableListOf(encoderA, encoderB)
        val source = validRecordA.copy(environment = envTwoEncoders.copy(avcEncoders = mutableEncoders))

        val registry = success(1, listOf(source))

        mutableEncoders.clear()
        mutableEncoders.add(encoderB)

        assertEquals(listOf(encoderA, encoderB), registry.records.single().environment.avcEncoders)
    }

    @Test
    fun repeatedBuildsProduceIdenticalVersionAndRecords() {
        val first = success(1, listOf(validRecordB, validRecordA))
        val second = success(1, listOf(validRecordA, validRecordB))

        assertEquals(first.version, second.version)
        assertEquals(first.records, second.records)
    }
}
