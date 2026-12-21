package com.pockt48.lrc_to_cc_video.data.task

import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportSource
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.task.AiTaskRowMapper
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSource
import com.pockt48.lrc_to_cc_video.domain.task.TaskChild
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceSlice
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

/** D3-02 设备级回放下载只读来源：复用现有 ReplayDownloads.state，不触发解析/下载/取消。 */
internal class ReplayDownloadTaskSource(
    private val downloads: ReplayDownloads,
) : TaskCenterSource {
    override val id = TaskSourceId.ReplayDownloads

    override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> =
        downloads.state.map { state ->
            TaskSourceSlice(
                source = id,
                owner = TaskOwner.Device,
                generation = generation,
                rows = listOfNotNull(replayRow(state)),
                version = (state as? ReplayDownloadState.Working)?.progress?.completedSegments?.toLong() ?: 0L,
            )
        }

    private fun replayRow(state: ReplayDownloadState): TaskRow? {
        val keyId = when (state) {
            ReplayDownloadState.Idle -> return null
            is ReplayDownloadState.Working -> state.id
            is ReplayDownloadState.Saved -> state.id
            is ReplayDownloadState.Failed -> state.id
            is ReplayDownloadState.Cancelled -> state.id
            is ReplayDownloadState.Interrupted -> state.id
        }
        val key = TaskKey(TaskOwner.Device, TaskKind.ReplayDownload, keyId)
        return when (state) {
            ReplayDownloadState.Idle -> null
            is ReplayDownloadState.Working -> TaskRow(
                key = key,
                projectId = null,
                title = state.source.displayName,
                stage = TaskStage(TaskKind.ReplayDownload, replayStageCode(state.progress.stage)),
                bucket = TaskBucket.Active,
                progress = replayProgress(state.progress),
                updatedAtMs = null,
                freshness = TaskFreshness.Live,
                actions = if (state.cancelling) emptySet() else setOf(TaskAction.Cancel),
                version = state.progress.completedSegments.toLong(),
            )
            is ReplayDownloadState.Saved -> TaskRow(
                key = key,
                projectId = null,
                title = state.displayName,
                stage = TaskStage(TaskKind.ReplayDownload, "replay.saved"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Determinate(100),
                updatedAtMs = null,
                freshness = TaskFreshness.Live,
                target = TaskResultRef(TaskResultKind.ReplayAsset, state.assetId, available = null),
                actions = setOf(TaskAction.OpenResult, TaskAction.OpenSource),
                version = state.bytes,
            )
            is ReplayDownloadState.Failed -> TaskRow(
                key = key,
                projectId = null,
                title = null,
                stage = TaskStage(TaskKind.ReplayDownload, "replay.failed"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                updatedAtMs = null,
                freshness = TaskFreshness.Live,
                reason = TaskReason("replay_failed", state.message, retryable = true),
                actions = setOf(TaskAction.OpenSource),
            )
            is ReplayDownloadState.Cancelled -> TaskRow(
                key = key,
                projectId = null,
                title = null,
                stage = TaskStage(TaskKind.ReplayDownload, "replay.cancelled"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Unknown,
                updatedAtMs = null,
                freshness = TaskFreshness.Live,
                actions = setOf(TaskAction.OpenSource),
            )
            is ReplayDownloadState.Interrupted -> TaskRow(
                key = key,
                projectId = null,
                title = null,
                stage = TaskStage(TaskKind.ReplayDownload, "replay.interrupted"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                updatedAtMs = null,
                freshness = TaskFreshness.Live,
                reason = TaskReason("replay_interrupted", retryable = state.resumable),
                actions = buildSet {
                    add(TaskAction.OpenSource)
                    if (state.resumable) add(TaskAction.Resume)
                },
            )
        }
    }

    private fun replayStageCode(stage: ReplayDownloadStage): String = when (stage) {
        ReplayDownloadStage.Preparing -> "replay.preparing"
        ReplayDownloadStage.Downloading -> "replay.downloading"
        ReplayDownloadStage.Assembling -> "replay.assembling"
        ReplayDownloadStage.Remuxing -> "replay.remuxing"
        ReplayDownloadStage.Verifying -> "replay.verifying"
        ReplayDownloadStage.Publishing -> "replay.publishing"
    }

    private fun replayProgress(progress: ReplayDownloadProgress): TaskProgress {
        val fraction = progress.fraction ?: return TaskProgress.Unknown
        return TaskProgress.Determinate(
            percent = (fraction * 100).toInt().coerceIn(0, 100),
            estimated = progress.totalBytesEstimated,
        )
    }
}

/**
 * 单次导出来源：只在任务停止后展示历史/异常/结果；批量与 AI 片段子任务不在单次列表重复出现。
 * 不调用 restore，不刷新状态，不创建历史记录。
 */
internal class SingleExportTaskSource(
    private val exports: ExportRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val readJournal: suspend () -> ExportJournal.Record?,
) : TaskCenterSource {
    override val id = TaskSourceId.SingleExport

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> =
        exports.state
            // 仅身份/终态变化触发重新读取；编码进度心跳不重复扫描 Journal。
            .map { exportSignal(it) }
            .distinctUntilChanged()
            .conflate()
            .mapLatest { load(generation) }

    private fun exportSignal(state: ExportState): String = when (state) {
        ExportState.Idle -> "idle"
        is ExportState.Working -> "working:${state.id}"
        is ExportState.Saved -> "saved:${state.id}:${state.uri}:${state.filename}"
        is ExportState.Failed -> "failed:${state.id}:${state.message}:${state.kind.name}"
        is ExportState.Cancelled -> "cancelled:${state.id}"
        is ExportState.Interrupted -> "interrupted:${state.id}"
    }

    private suspend fun load(generation: Long): TaskSourceSlice {
        val record = try {
            withContext(ioDispatcher) { readJournal() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 日志损坏时不能凭全局 ExportState 猜测任务归属，返回明确来源失败。
            return TaskSourceSlice(
                source = id,
                owner = TaskOwner.Device,
                generation = generation,
                rows = emptyList(),
                failures = listOf(TaskSourceFailure(id, "journal_unreadable", "导出日志损坏")),
            )
        }
        val live = exports.state.value
        return TaskSourceSlice(
            source = id,
            owner = TaskOwner.Device,
            generation = generation,
            rows = listOfNotNull(singleRow(live, record)),
            offline = false,
        )
    }

    private fun singleRow(
        live: ExportState,
        record: ExportJournal.Record?,
    ): TaskRow? {
        // 只接受明确归属为普通单次导出的持久化来源；批量子任务与 AI 片段由各自来源聚合。
        if (record != null && record.effectiveSource() !is ExportSource.Single) return null
        if (live is ExportState.Working) return null
        val liveTerminalId = live.terminalId()
        if (liveTerminalId != null) {
            // Journal 缺失、损坏或与实时任务 ID 不匹配时，禁止把实时状态直接认定为设备级任务。
            if (record == null || record.id != liveTerminalId) return null
            return terminalLiveRow(live, record)
        }
        val saved = record ?: return null
        return recordRow(saved)
    }

    private fun ExportJournal.Record.effectiveSource(): ExportSource {
        if (source is ExportSource.Single && (!batchId.isNullOrBlank() || !itemId.isNullOrBlank())) {
            return ExportSource.fromLegacy(batchId, itemId, projectId)
        }
        return source
    }

    private fun ExportState.terminalId(): String? = when (this) {
        is ExportState.Saved -> id
        is ExportState.Failed -> id
        is ExportState.Cancelled -> id
        is ExportState.Interrupted -> id
        ExportState.Idle, is ExportState.Working -> null
    }

    private fun recordRow(saved: ExportJournal.Record): TaskRow {
        val key = TaskKey(TaskOwner.Device, TaskKind.SingleExport, saved.id)
        val title = saved.outputName
        return when (saved.status) {
            "saved" -> TaskRow(
                key = key,
                projectId = saved.projectId,
                title = title,
                stage = TaskStage(TaskKind.SingleExport, "export.saved"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Determinate(100),
                updatedAtMs = null,
                freshness = TaskFreshness.Cached,
                target = TaskResultRef(TaskResultKind.VideoFile, saved.id, uri = saved.uri, available = null),
                actions = setOf(TaskAction.OpenResult, TaskAction.OpenSource),
            )
            "failed" -> TaskRow(
                key = key,
                projectId = saved.projectId,
                title = title,
                stage = TaskStage(TaskKind.SingleExport, "export.failed"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Cached,
                reason = TaskReason(
                    code = saved.failure?.name ?: "export_failed",
                    message = saved.message.takeIf { it.isNotBlank() },
                    retryable = saved.failure?.retryable ?: true,
                ),
                actions = buildSet {
                    add(TaskAction.OpenSource)
                    add(TaskAction.Retry)
                },
            )
            "cancelled" -> TaskRow(
                key = key,
                projectId = saved.projectId,
                title = title,
                stage = TaskStage(TaskKind.SingleExport, "export.cancelled"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Cached,
                actions = setOf(TaskAction.OpenSource),
            )
            "interrupted" -> TaskRow(
                key = key,
                projectId = saved.projectId,
                title = title,
                stage = TaskStage(TaskKind.SingleExport, "export.interrupted"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Cached,
                reason = TaskReason("export_interrupted", retryable = false),
                actions = setOf(TaskAction.Recheck, TaskAction.OpenSource),
            )
            else -> TaskRow(
                key = key,
                projectId = saved.projectId,
                title = title,
                stage = TaskStage(TaskKind.SingleExport, "export.reconciling"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Cached,
                reason = TaskReason("export_result_unknown", retryable = false),
                actions = setOf(TaskAction.Recheck, TaskAction.OpenSource),
            )
        }
    }

    private fun terminalLiveRow(live: ExportState, record: ExportJournal.Record): TaskRow? {
        val id = live.terminalId() ?: return null
        val key = TaskKey(TaskOwner.Device, TaskKind.SingleExport, id)
        val fallbackTitle = record.outputName
        return when (live) {
            is ExportState.Saved -> TaskRow(
                key = key,
                projectId = record.projectId,
                title = live.filename,
                stage = TaskStage(TaskKind.SingleExport, "export.saved"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Determinate(100),
                freshness = TaskFreshness.Live,
                target = TaskResultRef(TaskResultKind.VideoFile, live.id, uri = live.uri, available = null),
                actions = setOf(TaskAction.OpenResult, TaskAction.OpenSource),
            )
            is ExportState.Failed -> TaskRow(
                key = key,
                projectId = record.projectId,
                title = fallbackTitle,
                stage = TaskStage(TaskKind.SingleExport, "export.failed"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Live,
                reason = TaskReason(live.kind.name, live.message, live.kind.retryable),
                actions = buildSet {
                    add(TaskAction.OpenSource)
                    if (live.kind.retryable) add(TaskAction.Retry)
                },
            )
            is ExportState.Cancelled -> TaskRow(
                key = key,
                projectId = record.projectId,
                title = fallbackTitle,
                stage = TaskStage(TaskKind.SingleExport, "export.cancelled"),
                bucket = TaskBucket.Finished,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Live,
                actions = setOf(TaskAction.OpenSource),
            )
            is ExportState.Interrupted -> TaskRow(
                key = key,
                projectId = record.projectId,
                title = fallbackTitle,
                stage = TaskStage(TaskKind.SingleExport, "export.interrupted"),
                bucket = TaskBucket.Pending,
                progress = TaskProgress.Unknown,
                freshness = TaskFreshness.Live,
                reason = TaskReason("export_interrupted", retryable = true),
                actions = setOf(TaskAction.OpenSource),
            )
            else -> null
        }
    }
}

/**
 * 项目批量导出来源：只读枚举 Store 全部项目，不调用 coordinator.restore 切换当前项目；
 * 每个批次一行，底层编码子任务只作为 children，不重复显示为单次导出。
 */
internal class ProjectBatchTaskSource(
    private val store: ProjectExportQueueStore,
    coordinator: ProjectExportCoordinator? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val liveState: StateFlow<ProjectExportBatch?>? = coordinator?.state,
) : TaskCenterSource {
    override val id = TaskSourceId.ProjectBatches

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> {
        val trigger = liveState
            ?.map { batchSignal(it) }
            ?.distinctUntilChanged()
            ?: flowOf("initial")
        return trigger.conflate().mapLatest { load(generation) }
    }

    /** 进度心跳保持 active 不变，仅停止/终态或身份变化触发重新读取，避免每个百分点扫描磁盘。 */
    private fun batchSignal(batch: ProjectExportBatch?): String {
        if (batch == null || batch.active) return "active"
        return buildString {
            append("stopped:").append(batch.batchId).append(':').append(batch.updatedAtMs)
            batch.items.forEach { item ->
                append('|').append(item.itemId).append(':').append(item.status.wire)
                    .append(':').append(item.outputUri)
            }
        }
    }

    private suspend fun load(generation: Long): TaskSourceSlice {
        val read = try {
            withContext(ioDispatcher) { store.readAll() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return TaskSourceSlice(
                source = id,
                owner = TaskOwner.Device,
                generation = generation,
                failures = listOf(TaskSourceFailure(id, "batch_store_unreadable", error.localizedMessage)),
            )
        }
        val live = liveState?.value
        val byProject = LinkedHashMap<String, ProjectExportBatch>()
        val titles = HashMap<String, String>()
        read.records.forEach { record ->
            val key = record.spec.projectId.orEmpty()
            byProject[key] = record.batch
            titles[key] = record.spec.projectName.ifBlank { record.spec.sourceName }
        }
        if (live != null) {
            val key = live.projectId.orEmpty()
            val existing = byProject[key]
            if (existing == null || live.updatedAtMs >= existing.updatedAtMs) byProject[key] = live
        }
        val rows = byProject.mapNotNull { (projectKey, batch) -> batchRow(batch, titles[projectKey]) }
        return TaskSourceSlice(
            source = id,
            owner = TaskOwner.Device,
            generation = generation,
            rows = rows,
            failures = read.errors.map { TaskSourceFailure(id, "batch_record_corrupt", it) },
            version = rows.maxOfOrNull { it.version } ?: 0L,
        )
    }

    private fun batchRow(batch: ProjectExportBatch, title: String?): TaskRow? {
        // 仅停止后的批次进入任务中心；运行中不作为后台导出入口。
        if (batch.active) return null
        val projectKey = batch.projectId?.takeIf { it.isNotBlank() } ?: "default"
        val key = TaskKey(TaskOwner.Device, TaskKind.ProjectBatchExport, "batch:$projectKey:${batch.batchId}")
        val children = batch.items.map { item ->
            val bucket = when (item.status) {
                ProjectExportItemStatus.Pending, ProjectExportItemStatus.Running -> TaskBucket.Active
                ProjectExportItemStatus.Failed, ProjectExportItemStatus.Unknown -> TaskBucket.Pending
                ProjectExportItemStatus.Succeeded, ProjectExportItemStatus.Cancelled -> TaskBucket.Finished
            }
            val reason = when (item.status) {
                ProjectExportItemStatus.Unknown -> TaskReason(
                    code = "export_result_unknown",
                    message = item.message,
                    retryable = false,
                )
                ProjectExportItemStatus.Failed -> TaskReason("clip_failed", item.message, item.retryable)
                else -> null
            }
            TaskChild(
                itemId = item.itemId,
                title = item.title,
                stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.${item.status.wire}"),
                bucket = bucket,
                progress = TaskProgress.Determinate(item.progress.coerceIn(0, 100), estimated = false),
                updatedAtMs = item.updatedAtMs.takeIf { it > 0L },
                reason = reason,
                target = item.outputUri?.let {
                    TaskResultRef(TaskResultKind.VideoFile, item.itemId, uri = it, available = null)
                },
                actions = buildSet {
                    when (item.status) {
                        ProjectExportItemStatus.Unknown -> add(TaskAction.Recheck)
                        ProjectExportItemStatus.Failed -> if (item.retryable) add(TaskAction.Retry)
                        ProjectExportItemStatus.Succeeded -> if (item.outputUri != null) add(TaskAction.OpenResult)
                        else -> Unit
                    }
                },
                version = item.updatedAtMs,
            )
        }
        val pending = children.any { it.bucket == TaskBucket.Pending }
        val bucket = when {
            pending -> TaskBucket.Pending
            children.any { it.bucket == TaskBucket.Active } -> TaskBucket.Active
            else -> TaskBucket.Finished
        }
        val unknown = batch.items.any { it.status == ProjectExportItemStatus.Unknown }
        val failed = batch.items.any { it.status == ProjectExportItemStatus.Failed }
        val reason = when {
            unknown -> TaskReason("export_result_unknown", retryable = false)
            failed -> TaskReason("batch_partial_failure", retryable = true)
            else -> null
        }
        return TaskRow(
            key = key,
            projectId = batch.projectId,
            title = title?.takeIf { it.isNotBlank() },
            stage = TaskStage(
                TaskKind.ProjectBatchExport,
                if (batch.delivery == Delivery.Concatenate) "project.batch.concatenate" else "project.batch.separate",
            ),
            bucket = bucket,
            progress = TaskProgress.Determinate(batch.overallProgress.coerceIn(0, 100), estimated = false),
            updatedAtMs = batch.updatedAtMs.takeIf { it > 0L },
            freshness = TaskFreshness.Cached,
            reason = reason,
            actions = buildSet {
                add(TaskAction.OpenSource)
                if (batch.projectId != null) add(TaskAction.OpenProject)
                if (unknown) add(TaskAction.Recheck)
                if (batch.items.any { it.status == ProjectExportItemStatus.Failed && it.retryable }) add(TaskAction.Retry)
            },
            version = batch.updatedAtMs,
            children = children,
        )
    }
}

/**
 * AI 上传/云端分析任务只读来源：按绑定归并，账号作用域严格隔离；
 * 不调用 restore/submit/retry/syncJob；离线或记录损坏时保留已确认归属的缓存并标注来源失败。
 */
internal class AiAnalysisTaskSource(
    private val uploads: AiAudioUploads,
    private val bindings: AiProjectBindingStore,
    private val snapshots: AiSnapshotStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TaskCenterSource {
    override val id = TaskSourceId.AiTasks
    private val cache = HashMap<String, List<TaskRow>>()

    private data class DiskRead(
        val uploadRecords: List<AiUploadTaskRecord> = emptyList(),
        val bindings: List<AiProjectBinding> = emptyList(),
        val snapshots: List<AiJobSnapshot> = emptyList(),
        val failures: List<TaskSourceFailure> = emptyList(),
        val offline: Boolean = false,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> {
        require(owner is TaskOwner.Ai) { "AI 任务来源必须绑定账号作用域" }
        val scope = owner.scope
        val diskTriggers = merge(
            // 上传进度字节变化不改变持久化身份/阶段，避免每次进度刷新都全量扫描磁盘。
            uploads.states.map { uploadDiskSignal(it) }.distinctUntilChanged().map { },
            bindings.changes,
            snapshots.changes,
        )
        val disk = diskTriggers.conflate().mapLatest { readDisk(scope) }
        return combine(disk, uploads.states) { data, _ ->
            if (data.offline) {
                // 读取异常时保留已确认归属的缓存，但标为 Offline/Cached，不伪装成实时状态。
                val cached = cache[scope.key()].orEmpty().map { it.copy(freshness = TaskFreshness.Offline) }
                TaskSourceSlice(
                    source = id,
                    owner = TaskOwner.Ai(scope),
                    generation = generation,
                    rows = cached,
                    failures = data.failures,
                    offline = true,
                )
            } else {
                val rows = AiTaskRowMapper.map(
                    scope = scope,
                    uploadRecords = data.uploadRecords,
                    liveStates = uploads.liveTaskStates(scope),
                    bindings = data.bindings,
                    snapshots = data.snapshots,
                    clipQueues = emptyList(),
                )
                cache[scope.key()] = rows
                TaskSourceSlice(
                    source = id,
                    owner = TaskOwner.Ai(scope),
                    generation = generation,
                    rows = rows,
                    failures = data.failures,
                    offline = false,
                )
            }
        }
    }

    private fun uploadDiskSignal(states: Map<String, AiUploadTaskState>): String =
        states.entries.sortedBy { it.key }.joinToString("|") { (_, state) ->
            when (state) {
                is AiUploadTaskState.Working ->
                    "W:${state.taskId}:${state.stage.name}:${state.cancelling}"
                is AiUploadTaskState.Completed -> "C:${state.taskId}:${state.jobId}"
                is AiUploadTaskState.Failed ->
                    "F:${state.taskId}:${state.error.code}:${state.error.message}:${state.retryable}:${state.stage}"
                is AiUploadTaskState.Cancelled -> "X:${state.taskId}"
                is AiUploadTaskState.Interrupted ->
                    "I:${state.taskId}:${state.stage}:${state.recoverable}"
            }
        }

    private suspend fun readDisk(scope: AiAccountScope): DiskRead = try {
        withContext(ioDispatcher) {
            val failures = ArrayList<TaskSourceFailure>()
            val uploadRecords = uploads.taskRecords(scope)
            uploadRecords.unreadable.forEach { failures += TaskSourceFailure(id, "upload_records_corrupt", it) }
            val bindingRead = bindings.listReadOnly(scope)
            bindingRead.unreadable.forEach { failures += TaskSourceFailure(id, "bindings_corrupt", it) }
            val snapshotRead = snapshots.listReadOnly(scope)
            snapshotRead.unreadable.forEach { failures += TaskSourceFailure(id, "snapshots_corrupt", it) }
            DiskRead(
                uploadRecords = uploadRecords.records,
                bindings = bindingRead.bindings,
                snapshots = snapshotRead.snapshots,
                failures = failures,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        DiskRead(
            failures = listOf(TaskSourceFailure(id, "ai_source_unreadable", error.localizedMessage)),
            offline = true,
        )
    }
}

/** AI 片段导出队列只读来源：仅停止后的队列进入任务中心，底层单次导出不重复展示。 */
internal class AiClipExportTaskSource(
    private val queueStore: AiClipQueueStore,
    private val clipExports: AiClipExports? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TaskCenterSource {
    override val id = TaskSourceId.AiClipExports
    private val cache = HashMap<String, List<TaskRow>>()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> {
        require(owner is TaskOwner.Ai) { "AI 片段导出来源必须绑定账号作用域" }
        val scope = owner.scope
        val trigger = clipExports?.state
            ?.map { queueSignal(it) }
            ?.distinctUntilChanged()
            ?: flowOf("initial")
        return trigger.conflate().mapLatest { load(scope, generation) }
    }

    private fun queueSignal(queue: AiClipExportQueue?): String {
        if (queue == null || queue.active) return "active"
        return buildString {
            append("stopped:").append(queue.jobId).append(':').append(queue.updatedAtMs)
            queue.items.forEach { item ->
                append('|').append(item.clip.clipId).append(':').append(item.status.wire)
                    .append(':').append(item.outputUri)
            }
        }
    }

    private suspend fun load(scope: AiAccountScope, generation: Long): TaskSourceSlice {
        return try {
            val read = withContext(ioDispatcher) { queueStore.listReadOnly(scope) }
            val rows = AiTaskRowMapper.map(
                scope = scope,
                uploadRecords = emptyList(),
                liveStates = emptyMap(),
                bindings = emptyList(),
                snapshots = emptyList(),
                clipQueues = read.queues,
            )
            cache[scope.key()] = rows
            TaskSourceSlice(
                source = id,
                owner = TaskOwner.Ai(scope),
                generation = generation,
                rows = rows,
                failures = read.unreadable.map { TaskSourceFailure(id, "clip_queue_corrupt", it) },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val cached = cache[scope.key()].orEmpty().map { it.copy(freshness = TaskFreshness.Offline) }
            TaskSourceSlice(
                source = id,
                owner = TaskOwner.Ai(scope),
                generation = generation,
                rows = cached,
                failures = listOf(TaskSourceFailure(id, "clip_source_unreadable", error.localizedMessage)),
                offline = true,
            )
        }
    }
}

/** 纯读取，不触发任何 AI 同步或恢复；仅在上传状态流变化时重新读取只读存储。 */
