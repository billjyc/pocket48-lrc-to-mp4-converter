package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage

/**
 * D3-02 AI 来源只读映射：
 * - 音频提取/上传/创建任务与云端分析按绑定 taskId/operationId/jobId 归并为一行；
 * - 上传 Completed 但无云端快照时只显示等待同步，不伪造成成功；
 * - 云端快照保留 revision/result_version，仅映射展示状态，不修改或同步任何 AI 状态。
 */
internal object AiTaskRowMapper {
    fun map(
        scope: AiAccountScope,
        uploadRecords: List<AiUploadTaskRecord>,
        liveStates: Map<String, AiUploadTaskState>,
        bindings: List<AiProjectBinding>,
        snapshots: List<AiJobSnapshot>,
        clipQueues: List<AiClipExportQueue>,
    ): List<TaskRow> {
        val owner = TaskOwner.Ai(scope)
        val bindingByTask = bindings.mapNotNull { it.taskId?.let { id -> id to it } }.toMap()
        val bindingByJob = bindings.mapNotNull { it.jobId?.let { id -> id to it } }.toMap()
        val snapshotByJob = snapshots.associateBy { it.jobId }
        val rows = LinkedHashMap<TaskKey, TaskRow>()
        val coveredJobs = HashSet<String>()

        fun upsert(key: TaskKey, row: TaskRow) {
            val existing = rows[key]
            rows[key] = when {
                existing == null -> row
                row.version > existing.version -> row
                row.version < existing.version -> existing
                (row.updatedAtMs ?: 0L) >= (existing.updatedAtMs ?: 0L) -> row
                else -> existing
            }
        }

        for (record in uploadRecords) {
            val live = liveStates[record.taskId]
            val binding = bindingByTask[record.taskId]
            val jobId = binding?.jobId ?: (live as? AiUploadTaskState.Completed)?.jobId ?: record.jobId
            val snapshot = jobId?.let(snapshotByJob::get)
            if (jobId != null && snapshot != null) coveredJobs += snapshot.jobId
            val sourceId = when {
                binding != null -> "binding:${binding.operationId}"
                jobId != null -> "job:$jobId"
                else -> "upload:${record.taskId}"
            }
            val kind = if (binding != null || snapshot != null || jobId != null) {
                TaskKind.AiCloudAnalysis
            } else {
                TaskKind.AiAudioUpload
            }
            val key = TaskKey(owner, kind, sourceId)
            upsert(key, uploadOrMergedRow(owner, key, record, live, binding, snapshot, jobId))
        }

        for (snapshot in snapshots) {
            if (snapshot.jobId in coveredJobs) continue
            val binding = bindingByJob[snapshot.jobId]
            val sourceId = if (binding != null) "binding:${binding.operationId}" else "job:${snapshot.jobId}"
            val key = TaskKey(owner, TaskKind.AiCloudAnalysis, sourceId)
            upsert(key, cloudOnlyRow(owner, snapshot, binding))
        }

        for (queue in clipQueues) {
            // 视频导出仅在停止后进入任务中心，运行中不提供后台导出入口。
            if (queue.active) continue
            val key = TaskKey(owner, TaskKind.AiClipExport, "clip:${queue.jobId}")
            upsert(key, clipQueueRow(owner, queue))
        }
        return rows.values.toList()
    }

    private fun uploadOrMergedRow(
        owner: TaskOwner,
        key: TaskKey,
        record: AiUploadTaskRecord,
        live: AiUploadTaskState?,
        binding: AiProjectBinding?,
        snapshot: AiJobSnapshot?,
        jobId: String?,
    ): TaskRow {
        if (snapshot != null) return cloudRow(owner, key, snapshot, binding, live, jobId ?: snapshot.jobId)
        val updatedAt = maxOf(
            live?.let { stateUpdatedAt(record, it) } ?: record.updatedAtMs,
            binding?.updatedAtMs ?: 0L,
        )
        val baseActions = buildSet {
            add(TaskAction.OpenSource)
            if (live is AiUploadTaskState.Working && !live.cancelling) add(TaskAction.Cancel)
        }
        when (live) {
            is AiUploadTaskState.Working -> {
                val progress = live.totalBytes?.takeIf { it > 0L }?.let { total ->
                    TaskProgress.Determinate(
                        percent = ((live.processedBytes.coerceIn(0L, total) * 100) / total).toInt(),
                        estimated = false,
                    )
                } ?: TaskProgress.Unknown
                return TaskRow(
                    key = key,
                    projectId = binding?.projectId,
                    title = null,
                    stage = TaskStage(TaskKind.AiAudioUpload, "ai.upload.${live.stage.name}"),
                    bucket = TaskBucket.Active,
                    progress = progress,
                    updatedAtMs = updatedAt.takeIf { it > 0L },
                    freshness = TaskFreshness.Live,
                    actions = baseActions,
                    version = updatedAt,
                    sourceTaskId = record.taskId,
                    sourceJobId = jobId,
                )
            }
            is AiUploadTaskState.Completed -> {
                return TaskRow(
                    key = key,
                    projectId = binding?.projectId,
                    title = null,
                    stage = TaskStage(TaskKind.AiAudioUpload, "ai.await_cloud_snapshot"),
                    bucket = TaskBucket.Pending,
                    progress = TaskProgress.Unknown,
                    updatedAtMs = updatedAt.takeIf { it > 0L },
                    freshness = TaskFreshness.Live,
                    reason = TaskReason("awaiting_cloud_snapshot", retryable = false),
                    actions = setOf(TaskAction.OpenSource),
                    version = updatedAt,
                    sourceTaskId = record.taskId,
                    sourceJobId = jobId,
                )
            }
            is AiUploadTaskState.Failed -> {
                val needsVerify = live.needsVerification || live.error.code == "create_pending_verification"
                return TaskRow(
                    key = key,
                    projectId = binding?.projectId,
                    title = null,
                    stage = TaskStage(TaskKind.AiAudioUpload, if (needsVerify) "ai.upload.needs_verification" else "ai.upload.failed"),
                    bucket = TaskBucket.Pending,
                    progress = TaskProgress.Unknown,
                    updatedAtMs = updatedAt.takeIf { it > 0L },
                    freshness = TaskFreshness.Live,
                    reason = TaskReason(
                        code = if (needsVerify) "create_outcome_unknown" else live.error.code,
                        message = live.error.message,
                        retryable = if (needsVerify) false else live.retryable,
                    ),
                    actions = buildSet {
                        add(TaskAction.OpenSource)
                        if (needsVerify) {
                            add(TaskAction.VerifyRequest)
                        } else if (live.retryable) {
                            add(TaskAction.Retry)
                        }
                    },
                    version = updatedAt,
                    sourceTaskId = record.taskId,
                    sourceJobId = jobId,
                )
            }
            is AiUploadTaskState.Cancelled -> {
                return TaskRow(
                    key = key,
                    projectId = binding?.projectId,
                    title = null,
                    stage = TaskStage(TaskKind.AiAudioUpload, "ai.upload.cancelled"),
                    bucket = TaskBucket.Finished,
                    progress = TaskProgress.Unknown,
                    updatedAtMs = updatedAt.takeIf { it > 0L },
                    freshness = TaskFreshness.Live,
                    actions = setOf(TaskAction.OpenSource),
                    version = updatedAt,
                    sourceTaskId = record.taskId,
                    sourceJobId = jobId,
                )
            }
            is AiUploadTaskState.Interrupted -> {
                val needsVerify = live.needsVerification || record.createOutcomeUnknown ||
                    live.stage == com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.CreatingJob
                return TaskRow(
                    key = key,
                    projectId = binding?.projectId,
                    title = null,
                    stage = TaskStage(TaskKind.AiAudioUpload, "ai.upload.interrupted"),
                    bucket = TaskBucket.Pending,
                    progress = TaskProgress.Unknown,
                    updatedAtMs = updatedAt.takeIf { it > 0L },
                    freshness = TaskFreshness.Live,
                    reason = TaskReason(
                        code = if (needsVerify) "create_outcome_unknown" else "upload_interrupted",
                        retryable = live.recoverable && !needsVerify,
                    ),
                    actions = buildSet {
                        add(TaskAction.OpenSource)
                        if (needsVerify) add(TaskAction.VerifyRequest) else if (live.recoverable) add(TaskAction.Resume)
                    },
                    version = updatedAt,
                    sourceTaskId = record.taskId,
                    sourceJobId = jobId,
                )
            }
            null -> Unit
        }
        // 仅持久记录（无实时状态/离线）：按保守阶段映射，不把缓存当作实时进度，不伪造成功。
        val phase = record.phase
        val needsVerify = record.createOutcomeUnknown || phase == AiUploadTaskPhase.NeedsVerification
        val cancelled = phase == AiUploadTaskPhase.Cancelled
        val failed = phase == AiUploadTaskPhase.Failed
        val bucket = when {
            cancelled -> TaskBucket.Finished
            needsVerify || failed || phase == AiUploadTaskPhase.Interrupted ||
                phase == AiUploadTaskPhase.Completed || phase == AiUploadTaskPhase.CreatingJob -> TaskBucket.Pending
            else -> TaskBucket.Pending
        }
        val stageCode = when (phase) {
            AiUploadTaskPhase.Completed -> "ai.await_cloud_snapshot"
            AiUploadTaskPhase.Failed -> "ai.upload.failed"
            AiUploadTaskPhase.Cancelled -> "ai.upload.cancelled"
            AiUploadTaskPhase.NeedsVerification -> "ai.upload.needs_verification"
            AiUploadTaskPhase.Interrupted -> "ai.upload.interrupted"
            else -> "ai.upload.recorded_${phase.wireValue}"
        }
        val reason = when {
            needsVerify -> TaskReason("create_outcome_unknown", retryable = false)
            phase == AiUploadTaskPhase.Completed -> TaskReason("awaiting_cloud_snapshot", retryable = false)
            phase == AiUploadTaskPhase.Interrupted -> TaskReason("upload_interrupted", retryable = true)
            failed -> TaskReason(record.errorCode ?: "upload_failed", record.errorMessage, record.errorRetryable)
            else -> null
        }
        return TaskRow(
            key = key,
            projectId = binding?.projectId,
            title = null,
            stage = TaskStage(TaskKind.AiAudioUpload, stageCode),
            bucket = bucket,
            progress = TaskProgress.Unknown,
            updatedAtMs = updatedAt.takeIf { it > 0L },
            freshness = TaskFreshness.Cached,
            reason = reason,
            actions = buildSet {
                add(TaskAction.OpenSource)
                if (needsVerify) add(TaskAction.VerifyRequest)
                else if (failed && record.errorRetryable) add(TaskAction.Retry)
                else if (phase == AiUploadTaskPhase.Interrupted) add(TaskAction.Resume)
            },
            version = updatedAt,
            sourceTaskId = record.taskId,
            sourceJobId = jobId,
        )
    }

    private fun cloudOnlyRow(owner: TaskOwner, snapshot: AiJobSnapshot, binding: AiProjectBinding?): TaskRow =
        cloudRow(
            owner = owner,
            key = TaskKey(
                owner,
                TaskKind.AiCloudAnalysis,
                binding?.let { "binding:${it.operationId}" } ?: "job:${snapshot.jobId}",
            ),
            snapshot = snapshot,
            binding = binding,
            live = null,
            jobId = snapshot.jobId,
        )

    private fun cloudRow(
        owner: TaskOwner,
        key: TaskKey,
        snapshot: AiJobSnapshot,
        binding: AiProjectBinding?,
        live: AiUploadTaskState?,
        jobId: String,
    ): TaskRow {
        val status = snapshot.status
        val state = status.status
        val bucket = when (state) {
            AiJobState.Completed, AiJobState.Cancelled -> TaskBucket.Finished
            AiJobState.Failed, AiJobState.PartialFailed -> TaskBucket.Pending
            else -> TaskBucket.Active
        }
        val progress = status.progress?.let { TaskProgress.Determinate(it.coerceIn(0, 100), estimated = false) }
            ?: TaskProgress.Unknown
        val needsVerify = recordNeedsVerification(live, binding)
        val latest = maxOf(snapshot.latestResultVersion, status.resultVersion)
        val target = if (latest > 0L) {
            TaskResultRef(
                kind = TaskResultKind.AiResult,
                id = jobId,
                version = latest,
                available = snapshot.result != null,
            )
        } else null
        val reason = when {
            snapshot.resultSyncPending -> TaskReason("result_sync_pending", retryable = false)
            status.error != null -> TaskReason(status.error.code, status.error.message, status.error.retryable)
            needsVerify -> TaskReason("create_outcome_unknown", retryable = false)
            else -> null
        }
        val freshness = when {
            live == null -> if (snapshot.resultSyncPending) TaskFreshness.Stale else TaskFreshness.Cached
            snapshot.resultSyncPending -> TaskFreshness.Stale
            else -> TaskFreshness.Live
        }
        val updatedAt = maxOf(
            snapshot.updatedAtMs,
            binding?.updatedAtMs ?: 0L,
            live?.let { 0L } ?: 0L,
        ).takeIf { it > 0L }
        return TaskRow(
            key = if (key.kind == TaskKind.AiCloudAnalysis) key else TaskKey(owner, TaskKind.AiCloudAnalysis, key.sourceId),
            projectId = binding?.projectId,
            title = null,
            stage = TaskStage(TaskKind.AiCloudAnalysis, "ai.cloud.${state.wireValue}"),
            bucket = bucket,
            progress = progress,
            updatedAtMs = updatedAt,
            freshness = freshness,
            reason = reason,
            target = target,
            actions = buildSet {
                add(TaskAction.OpenSource)
                if (needsVerify) add(TaskAction.VerifyRequest)
                if (target?.available == true) add(TaskAction.OpenResult)
                if (bucket == TaskBucket.Pending && status.error?.retryable == true) add(TaskAction.Retry)
            },
            version = status.revision,
            sourceTaskId = binding?.taskId ?: live?.taskId,
            sourceJobId = jobId,
        )
    }

    private fun recordNeedsVerification(live: AiUploadTaskState?, binding: AiProjectBinding?): Boolean =
        live is AiUploadTaskState.Interrupted && live.needsVerification ||
            live is AiUploadTaskState.Failed &&
            (live.needsVerification || live.error.code == "create_pending_verification")

    private fun clipQueueRow(owner: TaskOwner, queue: AiClipExportQueue): TaskRow {
        val children = queue.items.map { item ->
            val bucket = when (item.status) {
                AiClipExportStatus.Succeeded, AiClipExportStatus.Cancelled -> TaskBucket.Finished
                AiClipExportStatus.Failed -> TaskBucket.Pending
                AiClipExportStatus.Running, AiClipExportStatus.Pending -> TaskBucket.Active
            }
            val stageCode = item.stage?.let { "ai.clip.${item.status.wire}.${it.name}" } ?: "ai.clip.${item.status.wire}"
            TaskChild(
                itemId = item.clip.clipId,
                title = item.clip.title,
                stage = TaskStage(TaskKind.AiClipExport, stageCode),
                bucket = bucket,
                progress = when (item.status) {
                    AiClipExportStatus.Running -> TaskProgress.Determinate(item.progress.coerceIn(0, 100), estimated = false)
                    AiClipExportStatus.Succeeded -> TaskProgress.Determinate(100, estimated = false)
                    else -> TaskProgress.Unknown
                },
                updatedAtMs = item.updatedAtMs.takeIf { it > 0L },
                reason = item.message?.let { TaskReason("clip_export_failed", it, item.retryable) },
                target = item.outputUri?.let {
                    TaskResultRef(TaskResultKind.ClipFile, item.clip.clipId, uri = it, available = null)
                },
                actions = buildSet {
                    if (item.outputUri != null) add(TaskAction.OpenResult)
                    if (item.status == AiClipExportStatus.Failed && item.retryable) add(TaskAction.Retry)
                },
                version = item.updatedAtMs,
            )
        }
        val pending = children.any { it.bucket == TaskBucket.Pending }
        val active = children.any { it.bucket == TaskBucket.Active }
        val bucket = when {
            pending -> TaskBucket.Pending
            active -> TaskBucket.Active
            else -> TaskBucket.Finished
        }
        return TaskRow(
            key = TaskKey(owner, TaskKind.AiClipExport, "clip:${queue.jobId}"),
            projectId = null,
            title = null,
            stage = TaskStage(TaskKind.AiClipExport, "ai.clips.${if (pending) "attention" else "stopped"}"),
            bucket = bucket,
            progress = TaskProgress.Determinate(queue.overallProgress.coerceIn(0, 100), estimated = false),
            updatedAtMs = queue.updatedAtMs.takeIf { it > 0L },
            freshness = TaskFreshness.Cached,
            reason = if (pending) TaskReason("clip_export_partial", retryable = true) else null,
            actions = buildSet {
                add(TaskAction.OpenSource)
                if (pending) add(TaskAction.Retry)
            },
            version = queue.updatedAtMs,
            children = children,
            sourceJobId = queue.jobId,
        )
    }

    private fun stateUpdatedAt(record: AiUploadTaskRecord, state: AiUploadTaskState): Long = record.updatedAtMs
}

/** 导出阶段映射到统一阶段码，保留来源类型。 */
internal fun exportStageCode(stage: ExportStage): String = when (stage) {
    ExportStage.Waiting -> "export.waiting"
    ExportStage.Preparing -> "export.preparing"
    ExportStage.Initializing -> "export.initializing"
    ExportStage.Encoding -> "export.encoding"
    ExportStage.Finalizing -> "export.finalizing"
    ExportStage.Saving -> "export.saving"
}
