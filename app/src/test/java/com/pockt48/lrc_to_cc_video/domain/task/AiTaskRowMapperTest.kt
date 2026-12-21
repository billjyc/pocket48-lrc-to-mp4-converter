package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTaskRowMapperTest {
    private val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val owner = TaskOwner.Ai(scope)

    private fun record(
        taskId: String = "task-1",
        phase: AiUploadTaskPhase = AiUploadTaskPhase.Completed,
        jobId: String? = null,
        createOutcomeUnknown: Boolean = false,
        errorRetryable: Boolean = true,
        updatedAtMs: Long = 100L,
    ) = AiUploadTaskRecord(
        taskId = taskId,
        assetId = "asset-1",
        sourceId = "local",
        sourceFingerprint = "fp-1",
        sourceDurationMs = 10_000L,
        sourceUri = null,
        request = AiAudioUploadRequest(assetId = "asset-1"),
        phase = phase,
        jobId = jobId,
        createOutcomeUnknown = createOutcomeUnknown,
        errorRetryable = errorRetryable,
        updatedAtMs = updatedAtMs,
    )

    private fun binding(
        operationId: String = "op-1",
        taskId: String? = "task-1",
        jobId: String? = "job-1",
        updatedAtMs: Long = 200L,
    ) = AiProjectBinding(
        operationId = operationId,
        projectId = "project-1",
        assetId = "asset-1",
        fingerprint = "fp-1",
        taskId = taskId,
        jobId = jobId,
        updatedAtMs = updatedAtMs,
    )

    private fun status(
        jobId: String = "job-1",
        state: AiJobState = AiJobState.Completed,
        revision: Long = 3L,
        resultVersion: Long = 2L,
        progress: Int? = 100,
        error: com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo? = null,
    ) = AiJobStatus(
        schemaVersion = 1,
        jobId = jobId,
        status = state,
        revision = revision,
        resultVersion = resultVersion,
        progress = progress,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        error = error,
    )

    private fun snapshot(
        jobId: String = "job-1",
        state: AiJobState = AiJobState.Completed,
        revision: Long = 3L,
        resultVersion: Long = 2L,
        syncPending: Boolean = true,
        progress: Int? = 100,
        updatedAtMs: Long = 500L,
    ) = AiJobSnapshot(
        jobId = jobId,
        status = status(jobId, state, revision, resultVersion, progress),
        source = null,
        result = null,
        resultVersion = 0L,
        resultSyncPending = syncPending,
        updatedAtMs = updatedAtMs,
    )

    @Test
    fun uploadAndCloudAnalysisMergeIntoSingleStableRowByBinding() {
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record(taskId = "task-1", phase = AiUploadTaskPhase.Completed, jobId = "job-1")),
            liveStates = mapOf("task-1" to AiUploadTaskState.Completed("task-1", "job-1")),
            bindings = listOf(binding(operationId = "op-1", taskId = "task-1", jobId = "job-1")),
            snapshots = listOf(snapshot(syncPending = true)),
            clipQueues = emptyList(),
        )
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(TaskKey(owner, TaskKind.AiCloudAnalysis, "binding:op-1"), row.key)
        assertEquals("project-1", row.projectId)
        assertEquals(TaskBucket.Finished, row.bucket)
        assertEquals("ai.cloud.completed", row.stage.code)
        assertEquals(TaskFreshness.Stale, row.freshness)
        assertEquals("result_sync_pending", row.reason?.code)
        assertEquals(3L, row.version)
        val target = requireNotNull(row.target)
        assertEquals(TaskResultKind.AiResult, target.kind)
        assertEquals(2L, target.version)
        assertEquals(false, target.available)
        assertTrue(row.actions.contains(TaskAction.OpenSource))
    }

    @Test
    fun uploadCompletedWithoutCloudSnapshotShowsWaitingSyncNotSuccess() {
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record(taskId = "task-1", phase = AiUploadTaskPhase.Completed)),
            liveStates = mapOf("task-1" to AiUploadTaskState.Completed("task-1", "job-1")),
            bindings = listOf(binding(taskId = "task-1", jobId = null)),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        )
        val row = rows.single()
        assertEquals(TaskBucket.Pending, row.bucket)
        assertEquals("ai.await_cloud_snapshot", row.stage.code)
        assertEquals("awaiting_cloud_snapshot", row.reason?.code)
        assertFalse(row.target != null)
        assertEquals(TaskProgress.Unknown, row.progress)
    }

    @Test
    fun needsVerificationMapsToPendingActionWithoutAutoRetryOrFakeSuccess() {
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(
                record(
                    taskId = "task-2",
                    phase = AiUploadTaskPhase.NeedsVerification,
                    createOutcomeUnknown = true,
                ),
            ),
            liveStates = mapOf(
                "task-2" to AiUploadTaskState.Interrupted("task-2", AiAudioUploadStage.CreatingJob, recoverable = true),
            ),
            bindings = listOf(binding(operationId = "op-2", taskId = "task-2", jobId = null)),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        )
        val row = rows.single()
        assertEquals(TaskBucket.Pending, row.bucket)
        assertEquals("create_outcome_unknown", row.reason?.code)
        assertTrue(row.actions.contains(TaskAction.VerifyRequest))
        assertFalse(row.actions.contains(TaskAction.Retry))
    }

    @Test
    fun liveUploadProgressUnknownUnlessExactTotalKnownAndPersistedCacheIsNotLive() {
        val workingUnknown = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record(taskId = "t1", phase = AiUploadTaskPhase.Uploading)),
            liveStates = mapOf(
                "t1" to AiUploadTaskState.Working("t1", AiAudioUploadStage.Uploading, processedBytes = 50L, totalBytes = null),
            ),
            bindings = emptyList(),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        ).single()
        assertEquals(TaskProgress.Unknown, workingUnknown.progress)
        assertEquals(TaskFreshness.Live, workingUnknown.freshness)
        assertEquals(TaskBucket.Active, workingUnknown.bucket)

        val workingExact = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record(taskId = "t2", phase = AiUploadTaskPhase.Uploading)),
            liveStates = mapOf(
                "t2" to AiUploadTaskState.Working("t2", AiAudioUploadStage.Uploading, processedBytes = 50L, totalBytes = 200L),
            ),
            bindings = emptyList(),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        ).single()
        assertEquals(TaskProgress.Determinate(25), workingExact.progress)

        val cached = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = listOf(record(taskId = "t3", phase = AiUploadTaskPhase.Uploading)),
            liveStates = emptyMap(),
            bindings = emptyList(),
            snapshots = emptyList(),
            clipQueues = emptyList(),
        ).single()
        assertEquals(TaskFreshness.Cached, cached.freshness)
        assertEquals(TaskBucket.Pending, cached.bucket)
        assertEquals(TaskProgress.Unknown, cached.progress)
    }

    @Test
    fun clipQueuesHideActiveExportsAndExposeStoppedBatchWithChildren() {
        val clip = AiClipSnapshot(
            clipId = "clip-1",
            jobId = "job-1",
            highlightId = "h1",
            title = "高光片段",
            category = "emotion",
            score = 90,
            reason = "理由",
            evidenceExcerpt = null,
            source = AiSourceIdentity("s", "fp", 1_000L),
            assetId = "a",
            sourceName = "source.mp4",
            range = AiTimeRange(100L, 200L),
            original = AiTimeRange(100L, 200L),
            edited = false,
            sourceResultVersion = 1L,
            danmaku = AiClipDanmaku(),
            style = VideoStyle(),
            frameRateFps = 30,
            mode = ExportMode.PureDanmu,
            outputFolder = "直播弹幕",
            createdAtMs = 1L,
        )
        val active = AiClipExportQueue(
            jobId = "job-active",
            items = listOf(AiClipExportItem(clip.copy(jobId = "job-active"), status = AiClipExportStatus.Running, progress = 50)),
            updatedAtMs = 10L,
        )
        val stopped = AiClipExportQueue(
            jobId = "job-stopped",
            items = listOf(
                AiClipExportItem(clip, status = AiClipExportStatus.Succeeded, outputUri = "content://saved/1", updatedAtMs = 20L),
                AiClipExportItem(clip.copy(clipId = "clip-2"), status = AiClipExportStatus.Failed, retryable = true, message = "失败", updatedAtMs = 30L),
            ),
            updatedAtMs = 40L,
        )
        val rows = AiTaskRowMapper.map(
            scope = scope,
            uploadRecords = emptyList(),
            liveStates = emptyMap(),
            bindings = emptyList(),
            snapshots = emptyList(),
            clipQueues = listOf(active, stopped),
        )
        val row = rows.single()
        assertEquals(TaskKey(owner, TaskKind.AiClipExport, "clip:job-stopped"), row.key)
        assertEquals(TaskBucket.Pending, row.bucket)
        assertEquals(2, row.children.size)
        assertEquals(TaskBucket.Finished, row.children[0].bucket)
        assertEquals(TaskBucket.Pending, row.children[1].bucket)
        assertTrue(row.children[1].actions.contains(TaskAction.Retry))
        assertTrue(row.children[0].actions.contains(TaskAction.OpenResult))
    }
}
