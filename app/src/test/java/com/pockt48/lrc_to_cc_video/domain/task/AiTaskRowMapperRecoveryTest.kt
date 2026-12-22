package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRules
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterRowStatus
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTaskRowMapperRecoveryTest {
    private val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")

    private fun record(
        taskId: String = "task-1",
        phase: AiUploadTaskPhase = AiUploadTaskPhase.NeedsVerification,
        createOutcomeUnknown: Boolean = true,
        jobId: String? = null,
    ) = AiUploadTaskRecord(
        taskId = taskId,
        assetId = "asset-1",
        sourceId = "asset-1",
        sourceFingerprint = "fp",
        sourceDurationMs = 10_000L,
        sourceUri = null,
        request = AiAudioUploadRequest("asset-1"),
        phase = phase,
        jobId = jobId,
        createOutcomeUnknown = createOutcomeUnknown,
        updatedAtMs = 10L,
    )

    @Test
    fun unknownCreateRowOffersOnlyVerificationAndCarriesStableTaskIdentity() {
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record()),
            liveStates = mapOf(
                "task-1" to AiUploadTaskState.Interrupted(
                    "task-1",
                    AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = true,
                ),
            ),
            bindings = emptyList(),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        )
        val row = rows.single()
        assertEquals("task-1", row.sourceTaskId)
        assertEquals("create_outcome_unknown", row.reason?.code)
        assertTrue(TaskAction.VerifyRequest in row.actions)
        assertFalse(TaskAction.Retry in row.actions)
        assertEquals(TaskCenterRowStatus.VerifyRequest, TaskCenterRules.statusOf(row))
        assertFalse(
            TaskActionRules.allows(
                row,
                com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRequest(
                    row.key,
                    com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailAction.Retry,
                    row.version,
                ),
            ),
        )
    }

    @Test
    fun knownJobSnapshotMapsToCloudRowWithJobIdentityAndNoNewSubmitAction() {
        val status = AiJobStatus(
            schemaVersion = 1,
            jobId = "job-9",
            status = AiJobState.Completed,
            revision = 3L,
            resultVersion = 2L,
            progress = 100,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            error = null,
        )
        val result = AiAnalysisResult(
            schemaVersion = 1,
            jobId = "job-9",
            resultVersion = 2L,
            sourceId = "asset-1",
            sourceFingerprint = "fp",
            durationMs = 10_000L,
            timeBase = "ms",
            summary = AiSummary("概览", emptyList()),
            highlights = emptyList(),
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            provenance = AiProvenance("asr", "llm", "v1"),
        )
        val snapshot = AiJobSnapshot(
            jobId = "job-9",
            status = status,
            source = AiSourceIdentity("asset-1", "fp", 10_000L),
            result = result,
            resultVersion = 2L,
            resultSyncPending = false,
            updatedAtMs = 50L,
        )
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = emptyList(),
            liveStates = emptyMap(),
            bindings = emptyList(),
            snapshots = listOf(snapshot),
            clipQueues = emptyList(),
        )
        val row = rows.single()
        assertEquals("job-9", row.sourceJobId)
        assertEquals(TaskResultKind.AiResult, row.target?.kind)
        assertEquals("job-9", row.target?.id)
        assertTrue(TaskAction.OpenResult in row.actions)
        assertFalse(TaskAction.Retry in row.actions)
        assertFalse(TaskAction.VerifyRequest in row.actions)
    }
}
