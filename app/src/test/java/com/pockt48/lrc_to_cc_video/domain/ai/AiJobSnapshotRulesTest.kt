package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJobSnapshotRulesTest {
    private val examples = AiTestFixtures.examples()
    private val expectedSource = AiSourceIdentity(
        sourceId = "local_demo",
        sourceFingerprint = "demo-fingerprint",
        durationMs = 901000L,
    )

    @Test
    fun acceptsNewStatusAndMarksPendingUntilResultFetched() {
        val applied = AiJobSnapshotRules.applyStatus(
            existing = null,
            status = examples.status,
            expectedSource = expectedSource,
            nowMs = 10L,
        ) as AiStatusApplyResult.Accepted
        assertEquals(8L, applied.snapshot.status.revision)
        assertEquals(0L, applied.snapshot.resultVersion)
        assertNull(applied.snapshot.result)
        assertTrue(applied.snapshot.resultSyncPending)
        assertEquals(expectedSource, applied.snapshot.source)
        assertTrue(AiJobSnapshotRules.needsResultFetch(applied.snapshot))

        val resultApplied = AiJobSnapshotRules.applyResult(
            existing = applied.snapshot,
            result = examples.result,
            nowMs = 20L,
        ) as AiResultApplyResult.Accepted
        assertEquals(1L, resultApplied.snapshot.resultVersion)
        assertEquals("主播与观众互动。", resultApplied.snapshot.result?.summary?.overview)
        assertFalse(resultApplied.snapshot.resultSyncPending)
        assertFalse(AiJobSnapshotRules.needsResultFetch(resultApplied.snapshot))
        assertTrue(AiJobSnapshotRules.isResultConsistentWithStatus(resultApplied.snapshot))
    }

    @Test
    fun rejectsStaleStatusByRevisionOrResultVersion() {
        val initial = applyStatusV1()
        val staleRevision = AiJobSnapshotRules.applyStatus(initial, examples.status.copy(revision = 7), null, 30L)
        assertTrue(staleRevision is AiStatusApplyResult.Stale)
        assertEquals(8L, (staleRevision as AiStatusApplyResult.Stale).snapshot.status.revision)

        val newer = initial.copy(status = examples.statusV2, result = examples.resultV2, resultVersion = 2L, resultSyncPending = false)
        val staleRevisionAfterNew = AiJobSnapshotRules.applyStatus(newer, examples.status, null, 30L)
        assertTrue(staleRevisionAfterNew is AiStatusApplyResult.Stale)
        assertEquals(12L, (staleRevisionAfterNew as AiStatusApplyResult.Stale).snapshot.status.revision)
        assertEquals(2L, staleRevisionAfterNew.snapshot.resultVersion)
        assertEquals("h1", staleRevisionAfterNew.snapshot.result?.highlights?.single()?.id)

        val lowerResultVersion = AiJobSnapshotRules.applyStatus(
            newer,
            examples.statusV2.copy(revision = 13, resultVersion = 1),
            null,
            30L,
        )
        assertTrue(lowerResultVersion is AiStatusApplyResult.Stale)
        assertEquals(12L, (lowerResultVersion as AiStatusApplyResult.Stale).snapshot.status.revision)

        val lowerAtSameRevision = AiJobSnapshotRules.applyStatus(
            newer,
            examples.statusV2.copy(resultVersion = 1),
            null,
            30L,
        )
        assertTrue(lowerAtSameRevision is AiStatusApplyResult.Stale)
    }

    @Test
    fun rejectsOldOrMismatchedResultWithoutOverwritingSummary() {
        val afterV1 = (AiJobSnapshotRules.applyResult(
            applyStatusV1(),
            examples.result,
            20L,
        ) as AiResultApplyResult.Accepted).snapshot

        val staleResult = AiJobSnapshotRules.applyResult(
            afterV1.copy(status = examples.statusV2, resultSyncPending = true),
            examples.result,
            30L,
        )
        assertTrue(staleResult is AiResultApplyResult.Stale)
        assertEquals(1L, (staleResult as AiResultApplyResult.Stale).snapshot.resultVersion)
        assertEquals("主播与观众互动。", staleResult.snapshot.result?.summary?.overview)

        val v2 = (AiJobSnapshotRules.applyResult(
            afterV1.copy(status = examples.statusV2, resultSyncPending = true),
            examples.resultV2,
            30L,
        ) as AiResultApplyResult.Accepted).snapshot
        assertEquals(2L, v2.resultVersion)
        assertEquals("回应观众", v2.result?.highlights?.single()?.title)

        val oldAfterNew = AiJobSnapshotRules.applyResult(v2, examples.result, 40L)
        assertTrue(oldAfterNew is AiResultApplyResult.Stale)

        val duplicateNew = AiJobSnapshotRules.applyResult(v2, examples.resultV2, 40L)
        assertTrue(duplicateNew is AiResultApplyResult.Stale)

        assertTrue(
            AiJobSnapshotRules.applyResult(v2, examples.resultV2.copy(jobId = "other"), 40L)
                is AiResultApplyResult.Rejected,
        )
        assertTrue(
            AiJobSnapshotRules.applyResult(v2, examples.resultV2.copy(sourceFingerprint = "other"), 40L)
                is AiResultApplyResult.Rejected,
        )
        assertTrue(
            AiJobSnapshotRules.applyResult(v2, examples.resultV2.copy(durationMs = 900000L), 40L)
                is AiResultApplyResult.Rejected,
        )
        assertTrue(
            AiJobSnapshotRules.applyResult(v2, examples.resultV2.copy(timeBase = "audio_ms"), 40L)
                is AiResultApplyResult.Rejected,
        )
        assertTrue(
            AiJobSnapshotRules.applyResult(v2, examples.resultV2.copy(schemaVersion = 2), 40L)
                is AiResultApplyResult.Rejected,
        )
    }

    @Test
    fun partialFailureKeepsSummaryAndAllowsPendingRetry() {
        val v1 = (AiJobSnapshotRules.applyResult(applyStatusV1(), examples.result, 20L) as AiResultApplyResult.Accepted).snapshot
        assertEquals("completed", v1.status.modules.summary.wireValue)
        assertEquals("failed", v1.status.modules.highlights.wireValue)
        assertEquals(true, v1.status.error?.retryable)

        val afterRetry = (AiJobSnapshotRules.applyStatus(
            v1,
            examples.statusV2,
            null,
            30L,
        ) as AiStatusApplyResult.Accepted).snapshot
        assertEquals(2L, afterRetry.status.resultVersion)
        assertEquals(1L, afterRetry.resultVersion)
        assertEquals("主播与观众互动。", afterRetry.result?.summary?.overview)
        assertTrue(afterRetry.resultSyncPending)
        assertTrue(AiJobSnapshotRules.needsResultFetch(afterRetry))

        val pendingMarked = AiJobSnapshotRules.markResultPending(
            afterRetry.copy(resultSyncPending = false),
            35L,
        )
        assertTrue(pendingMarked.resultSyncPending)
        assertEquals(35L, pendingMarked.updatedAtMs)
        assertEquals(pendingMarked, AiJobSnapshotRules.markResultPending(pendingMarked, 40L))

        val v2 = (AiJobSnapshotRules.applyResult(afterRetry, examples.resultV2, 40L) as AiResultApplyResult.Accepted).snapshot
        assertEquals(2L, v2.resultVersion)
        assertFalse(v2.resultSyncPending)
        assertEquals("回应观众", v2.result?.highlights?.single()?.title)
        assertFalse(AiJobSnapshotRules.needsResultFetch(v2))
    }

    @Test
    fun applyStatusRejectsSourceMismatchOnExistingSnapshot() {
        val existing = applyStatusV1()
        val otherSource = expectedSource.copy(sourceFingerprint = "other")
        val outcome = AiJobSnapshotRules.applyStatus(
            existing,
            examples.status.copy(revision = 9),
            otherSource,
            50L,
        )
        assertTrue(outcome is AiStatusApplyResult.Rejected)
    }

    private fun applyStatusV1(): AiJobSnapshot = (AiJobSnapshotRules.applyStatus(
        existing = null,
        status = examples.status,
        expectedSource = expectedSource,
        nowMs = 10L,
    ) as AiStatusApplyResult.Accepted).snapshot
}
