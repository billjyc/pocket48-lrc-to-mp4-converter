package com.pockt48.lrc_to_cc_video.domain.ai.model

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiReanalysisGuardTest {
    private val examples = AiTestFixtures.examples()
    private val guard = AiReanalysisGuard(
        jobId = "job_demo",
        operationId = "op-1",
        request = AiReanalysisRequest(2L, AiPreferences(), AiDanmaku.None, false),
        reasonCode = "remote_may_bill",
    )
    private val statusV3 = examples.statusV2.copy(status = AiJobState.Completed, resultVersion = 3L)
    private val resultV3 = examples.resultV2.copy(resultVersion = 3L)

    @Test
    fun resolvesOnlyWithCompleteConsistentTerminalNonPendingNewerResult() {
        assertTrue(guard.isResolvedBy(statusV3, resultV3, resultSyncPending = false))
    }

    @Test
    fun oldFullResultWithNewTerminalStatusDoesNotResolve() {
        assertFalse(guard.isResolvedBy(statusV3, examples.resultV2, resultSyncPending = true))
        assertFalse(guard.isResolvedBy(statusV3, examples.resultV2, resultSyncPending = false))
    }

    @Test
    fun pendingMissingMismatchedNonTerminalOrOtherJobDoNotResolve() {
        assertFalse(guard.isResolvedBy(statusV3, resultV3, resultSyncPending = true))
        assertFalse(guard.isResolvedBy(statusV3, null, resultSyncPending = false))
        assertFalse(guard.isResolvedBy(statusV3.copy(resultVersion = 4L), resultV3, resultSyncPending = false))
        assertFalse(
            guard.isResolvedBy(statusV3.copy(status = AiJobState.Highlighting), resultV3, resultSyncPending = false),
        )
        assertFalse(guard.isResolvedBy(statusV3.copy(jobId = "job_other"), resultV3, resultSyncPending = false))
        assertFalse(guard.isResolvedBy(statusV3, resultV3.copy(jobId = "job_other"), resultSyncPending = false))
        // 版本不高于保护记录基线。
        assertFalse(guard.isResolvedBy(statusV3.copy(resultVersion = 2L), examples.resultV2, resultSyncPending = false))
    }

    @Test
    fun resolvedGuardMustStillBeUncertainToApply() {
        assertFalse(guard.copy(uncertain = false).isResolvedBy(statusV3, resultV3, resultSyncPending = false))
    }
}
