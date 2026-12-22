package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRecoveryRulesTest {
    private fun decision(state: AiUploadTaskState?, hasRequest: Boolean = true) =
        AiRecoveryRules.classify(state, hasRequest)

    @Test
    fun createOutcomeUnknownRequiresExplicitVerificationAndNeverAllowsResubmit() {
        val interrupted = AiUploadTaskState.Interrupted(
            taskId = "task-1",
            stage = AiAudioUploadStage.CreatingJob,
            recoverable = true,
            needsVerification = true,
        )
        val verify = decision(interrupted)
        assertEquals(AiRecoveryKind.CreateOutcomeUnknown, verify.kind)
        assertTrue(verify.canVerifyOriginal)
        assertTrue(verify.requiresExplicitConfirmation)
        assertTrue(verify.mayIncurCost)
        assertFalse(verify.canResubmit)
        assertFalse(verify.canResumeUpload)

        val failed = AiUploadTaskState.Failed(
            taskId = "task-2",
            error = AiUploadTaskError("create_pending_verification", "待核验", retryable = true),
            retryable = true,
            stage = AiAudioUploadStage.CreatingJob,
            needsVerification = true,
        )
        assertEquals(AiRecoveryKind.CreateOutcomeUnknown, decision(failed).kind)
    }

    @Test
    fun ordinaryInterruptedUploadResumesWithoutCostConfirmation() {
        val resumed = decision(
            AiUploadTaskState.Interrupted("task-1", AiAudioUploadStage.Uploading, recoverable = true),
        )
        assertEquals(AiRecoveryKind.ResumeUpload, resumed.kind)
        assertTrue(resumed.canResumeUpload)
        assertFalse(resumed.requiresExplicitConfirmation)
        assertFalse(resumed.mayIncurCost)
    }

    @Test
    fun uploadedButNotCreatedTaskRequiresExplicitCostConfirmation() {
        val pending = decision(
            AiUploadTaskState.Interrupted("task-1", AiAudioUploadStage.CreatingJob, recoverable = true),
        )
        assertEquals(AiRecoveryKind.PendingCreate, pending.kind)
        assertTrue(pending.canResumeUpload)
        assertTrue(pending.requiresExplicitConfirmation)
        assertTrue(pending.mayIncurCost)
        assertFalse(pending.canResubmit)
    }

    @Test
    fun failedCancelledAndWorkingStatesAreClassifiedConservatively() {
        val retryable = decision(
            AiUploadTaskState.Failed(
                "t", AiUploadTaskError("network", "失败", retryable = true), true, AiAudioUploadStage.Uploading,
            ),
        )
        assertEquals(AiRecoveryKind.RetryableFailure, retryable.kind)
        assertTrue(retryable.canResumeUpload)
        assertTrue(retryable.hasRecoveryAction)

        val terminal = decision(
            AiUploadTaskState.Failed(
                "t", AiUploadTaskError("invalid", "不可重试", retryable = false), false, AiAudioUploadStage.Verifying,
            ),
        )
        assertEquals(AiRecoveryKind.NotRecoverable, terminal.kind)

        assertEquals(
            AiRecoveryKind.CancelledResubmit,
            decision(AiUploadTaskState.Cancelled("t"), hasRequest = true).kind,
        )
        assertEquals(
            AiRecoveryKind.NotRecoverable,
            decision(AiUploadTaskState.Cancelled("t"), hasRequest = false).kind,
        )
        assertEquals(
            AiRecoveryKind.NotRecoverable,
            decision(AiUploadTaskState.Working("t", AiAudioUploadStage.Uploading)).kind,
        )
        assertEquals(
            AiRecoveryKind.NotRecoverable,
            decision(AiUploadTaskState.Completed("t", "job-1")).kind,
        )
    }

    @Test
    fun recordCreateOutcomeUnknownIsDerivedFromPersistedIdentityNotStageName() {
        fun record(
            phase: AiUploadTaskPhase = AiUploadTaskPhase.Interrupted,
            jobId: String? = null,
            createOutcomeUnknown: Boolean = false,
            createAttempted: Boolean = false,
        ) = AiUploadTaskRecord(
            taskId = "task-1",
            assetId = "asset-1",
            sourceId = "asset-1",
            sourceFingerprint = "fp",
            sourceDurationMs = 10_000L,
            sourceUri = null,
            request = AiAudioUploadRequest("asset-1"),
            phase = phase,
            jobId = jobId,
            createOutcomeUnknown = createOutcomeUnknown,
            createAttempted = createAttempted,
        )

        assertTrue(AiRecoveryRules.isCreateOutcomeUnknown(record(createOutcomeUnknown = true)))
        assertTrue(AiRecoveryRules.isCreateOutcomeUnknown(record(phase = AiUploadTaskPhase.NeedsVerification)))
        assertTrue(AiRecoveryRules.isCreateOutcomeUnknown(record(phase = AiUploadTaskPhase.CreatingJob)))
        assertTrue(
            AiRecoveryRules.isCreateOutcomeUnknown(
                record(phase = AiUploadTaskPhase.Interrupted, createAttempted = true),
            ),
        )
        // 普通上传中断（未尝试创建）不进入核验流程；已有 jobId 永远不算未知。
        assertFalse(
            AiRecoveryRules.isCreateOutcomeUnknown(
                record(phase = AiUploadTaskPhase.Interrupted, createAttempted = false),
            ),
        )
        assertFalse(
            AiRecoveryRules.isCreateOutcomeUnknown(
                record(phase = AiUploadTaskPhase.Completed, jobId = "job-1", createOutcomeUnknown = true),
            ),
        )
    }
}
