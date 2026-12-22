package com.pockt48.lrc_to_cc_video.data.export

import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportActionResult
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportTaskReconciliation
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * UE-07 项目片段批量分别导出协调器：
 * - 每个片段按冻结快照构建独立 ExportPlan，串行复用现有 ExportRepository / 单编码器入口；
 * - 队列以 projectId 持久化，记录每项状态、失败原因、重试与已发布 URI；
 * - 取消/重试显式绑定 projectId + batchId，查看项目与实际执行项目分离，跨项目操作互不影响；
 * - 提交前先持久化稳定 taskId 与 batchId/itemId 绑定，导出日志保存独立任务记录，
 *   发布后中断可通过任务 ID 对账恢复，避免批次记录滞后导致重复生成；
 * - 关键持久化失败在产生不可追踪输出前中止，已发布作品不因本地记录滞后而重复生成。
 */
internal class ProjectExportCoordinator(
    private val exports: ExportRepository,
    private val assets: VideoAssets,
    private val planner: ProjectExportPlanner,
    private val store: ProjectExportQueueStore,
    private val taskScope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val taskIdFactory: () -> String = { "ue100b-${UUID.randomUUID()}" },
    private val foreground: ExportForegroundSession = ExportForegroundSession(),
) {
    private data class BatchKey(val projectKey: String, val batchId: String)

    private val mutex = Mutex()
    private val records = mutableMapOf<String, ProjectExportQueueRecord>()
    private val activeKey = AtomicReference<String?>(null)
    private val _state = MutableStateFlow<ProjectExportBatch?>(null)
    val state: StateFlow<ProjectExportBatch?> = _state.asStateFlow()
    private var worker: Job? = null
    private var workerBatch: BatchKey? = null
    private var workerRunId: String? = null
    private var cancelRequested = false

    private fun key(projectId: String?): String = projectId?.takeIf { it.isNotBlank() } ?: "default"

    /** 恢复某项目最近一批导出队列；不改变其他项目的执行中批次。 */
    suspend fun restore(projectId: String?) {
        val projectKey = key(projectId)
        activeKey.set(projectKey)
        val live = mutex.withLock {
            val existing = records[projectKey]
            if (existing != null) _state.value = existing.batch
            existing
        }
        if (live != null) return
        runCatching { exports.restore() }
        val loaded = store.load(projectId) ?: run {
            mutex.withLock {
                if (activeKey.get() == projectKey) _state.value = records[projectKey]?.batch
            }
            return
        }
        val reconciled = reconcileRecord(loaded)
        val applied = mutex.withLock {
            val existing = records[projectKey]
            if (existing == null) {
                records[projectKey] = reconciled
                true
            } else false
        }
        if (applied && reconciled != loaded) {
            val persisted = try {
                store.save(reconciled)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not persist reconciled project export queue", error)
                false
            }
            // 仅在批次终态成功落盘后清理已确认终态的任务关联；状态未知项保留相关日志供继续对账。
            if (persisted) clearResolvedTaskRecords(reconciled)
        }
        mutex.withLock {
            if (activeKey.get() == projectKey) _state.value = records[projectKey]?.batch
        }
    }

    /** 启动一批分别导出；全局同时只允许一个批次执行，运行中重复启动明确拒绝。 */
    suspend fun start(spec: ProjectExportBatchSpec): ProjectExportBatch {
        if (spec.items.isEmpty()) throw IllegalArgumentException("没有可导出的片段")
        val projectKey = key(spec.projectId)
        val batchKey = BatchKey(projectKey, spec.batchId)
        mutex.withLock {
            check(worker?.isActive != true) { "已有导出任务正在进行，请等待完成后再开始" }
            val existing = records[projectKey] ?: store.load(projectKey)
            check(existing?.batch?.items?.any { it.status == ProjectExportItemStatus.Unknown } != true) {
                UNKNOWN_RESULT_BLOCK_MESSAGE
            }
            val now = clock()
            val items = spec.items.map { item ->
                ProjectExportItem(
                    itemId = item.itemId,
                    clipId = item.clipId,
                    index = item.index,
                    title = item.title,
                    startUs = item.range.startUs,
                    endUs = item.range.endUs,
                    durationUs = item.durationUs,
                    outputName = item.outputName,
                    updatedAtMs = now,
                )
            }
            val batch = ProjectExportBatch(
                batchId = spec.batchId,
                projectId = spec.projectId,
                content = spec.content,
                delivery = com.pockt48.lrc_to_cc_video.domain.model.Delivery.Separate,
                items = items,
                updatedAtMs = now,
            )
            val record = ProjectExportQueueRecord(spec, batch)
            val runId = when (val start = foreground.beginRun(ExportRunKind.ProjectBatch, ownerId = "$projectKey:${spec.batchId}")) {
                is ExportRunStart.Started -> start.runId
                is ExportRunStart.Denied -> throw IllegalStateException(ExportForegroundSession.denialMessage(start.reason))
            }
            try {
                // 先可靠落盘再发布状态/启动执行，写盘失败不产生任何导出。
                store.save(record)
            } catch (error: Exception) {
                foreground.finishRun(runId)
                throw error
            }
            records[projectKey] = record
            activeKey.set(projectKey)
            _state.value = batch
            cancelRequested = false
            workerBatch = batchKey
            workerRunId = runId
            worker = taskScope.launch { runQueue(batchKey, runId) }
            return batch
        }
    }

    /**
     * 取消指定项目批次：未开始项标记取消，运行中项立即取消并清理临时文件。
     * 仅当执行中的 worker 正属于该批次时才设置取消标记并取消底层任务，其他项目批次不受影响。
     */
    suspend fun cancel(projectId: String?, batchId: String?): ProjectExportActionResult {
        val projectKey = key(projectId)
        val requestedBatch = batchId?.takeIf { it.isNotBlank() }
            ?: return ProjectExportActionResult.Ignored
        val batchKey = BatchKey(projectKey, requestedBatch)
        var runningId: String? = null
        var accepted = false
        mutex.withLock {
            val record = records[projectKey]
            if (record == null || record.batch.batchId != requestedBatch) return ProjectExportActionResult.Ignored
            accepted = true
            val sameWorker = worker?.isActive == true && workerBatch == batchKey
            if (sameWorker) {
                cancelRequested = true
                workerRunId?.let { foreground.markUserCancelled(it) }
            }
            val now = clock()
            val updated = record.batch.copy(
                items = record.batch.items.map { item ->
                    if (item.status == ProjectExportItemStatus.Pending) {
                        item.copy(status = ProjectExportItemStatus.Cancelled, message = null, retryable = false, updatedAtMs = now)
                    } else item
                },
                updatedAtMs = now,
            )
            if (sameWorker) {
                runningId = updated.items.firstOrNull { it.status == ProjectExportItemStatus.Running }?.exportTaskId
            }
            if (updated != record.batch) {
                val saved = record.copy(batch = updated)
                records[projectKey] = saved
                publish(projectKey)
                persistQuietly(saved)
            }
        }
        if (runningId != null) exports.cancel(runningId)
        return if (accepted) ProjectExportActionResult.Accepted else ProjectExportActionResult.Ignored
    }

    /**
     * 重试指定项目批次的可重试失败项；执行器被其他批次占用时明确拒绝，不把失败项改为无人执行的 Pending。
     */
    suspend fun retry(projectId: String?, batchId: String?, itemId: String? = null): ProjectExportActionResult {
        val projectKey = key(projectId)
        val requestedBatch = batchId?.takeIf { it.isNotBlank() }
            ?: return ProjectExportActionResult.Ignored
        val batchKey = BatchKey(projectKey, requestedBatch)
        mutex.withLock {
            val record = records[projectKey]
            if (record == null || record.batch.batchId != requestedBatch) return ProjectExportActionResult.Ignored
            val unknownTarget = if (itemId != null) {
                record.batch.items.any { it.itemId == itemId && it.status == ProjectExportItemStatus.Unknown }
            } else {
                record.batch.items.any { it.status == ProjectExportItemStatus.Unknown } &&
                    record.batch.items.none { it.status == ProjectExportItemStatus.Failed && it.retryable }
            }
            if (unknownTarget) return ProjectExportActionResult.Rejected(UNKNOWN_RESULT_BLOCK_MESSAGE)
            if (worker?.isActive == true) {
                return ProjectExportActionResult.Rejected("已有导出任务正在进行，请等待完成后再重试")
            }
            val now = clock()
            var changed = false
            val items = record.batch.items.map { item ->
                val matches = item.status == ProjectExportItemStatus.Failed && item.retryable &&
                    (itemId == null || item.itemId == itemId)
                if (!matches) return@map item
                changed = true
                item.copy(
                    status = ProjectExportItemStatus.Pending,
                    progress = 0,
                    stage = null,
                    message = null,
                    exportTaskId = null,
                    filename = null,
                    outputUri = null,
                    updatedAtMs = now,
                )
            }
            if (!changed) return ProjectExportActionResult.Ignored
            val runId = when (val start = foreground.beginRun(ExportRunKind.ProjectBatch, ownerId = "$projectKey:${requestedBatch}")) {
                is ExportRunStart.Started -> start.runId
                is ExportRunStart.Denied -> return ProjectExportActionResult.Rejected(ExportForegroundSession.denialMessage(start.reason))
            }
            val updated = record.batch.copy(items = items, updatedAtMs = now)
            val saved = record.copy(batch = updated)
            // 关键状态先落盘，失败则不启动 worker，避免产生孤立 Pending。
            try {
                store.save(saved)
            } catch (cancelled: CancellationException) {
                foreground.finishRun(runId)
                throw cancelled
            } catch (error: Exception) {
                foreground.finishRun(runId)
                Log.e(TAG, "Could not persist retry state", error)
                return ProjectExportActionResult.Rejected("无法保存重试状态，请稍后重试")
            }
            records[projectKey] = saved
            publish(projectKey)
            cancelRequested = false
            workerBatch = batchKey
            workerRunId = runId
            worker = taskScope.launch { runQueue(batchKey, runId) }
            return ProjectExportActionResult.Accepted
        }
    }

    /**
     * 重新核对状态未知的片段：只读任务日志与发布记录，不提交新导出；
     * 确认已发布恢复 Succeeded 与原 URI，确认未发布才转为可按失败原因重试的 Failed。
     */
    suspend fun recheck(
        projectId: String?,
        batchId: String?,
        itemId: String? = null,
    ): ProjectExportActionResult {
        val projectKey = key(projectId)
        val requestedBatch = batchId?.takeIf { it.isNotBlank() }
            ?: return ProjectExportActionResult.Ignored
        mutex.withLock {
            val record = records[projectKey]
            if (record == null || record.batch.batchId != requestedBatch) return ProjectExportActionResult.Ignored
            val targets = record.batch.items
                .filter { it.status == ProjectExportItemStatus.Unknown && (itemId == null || it.itemId == itemId) }
                .map { it.itemId }
                .toSet()
            if (targets.isEmpty()) return ProjectExportActionResult.Ignored
            val now = clock()
            var changed = false
            var stillUnknown = false
            val items = record.batch.items.map { item ->
                if (item.itemId !in targets) return@map item
                val taskId = item.exportTaskId
                if (taskId == null) {
                    stillUnknown = true
                    return@map item
                }
                val result = reconcileTaskResult(taskId)
                val updated = applyReconciliation(item, result, now)
                if (updated.status == ProjectExportItemStatus.Unknown) stillUnknown = true
                if (updated != item) changed = true
                updated
            }
            if (!changed) {
                return if (stillUnknown) {
                    ProjectExportActionResult.Rejected(STILL_UNKNOWN_MESSAGE)
                } else {
                    ProjectExportActionResult.Accepted
                }
            }
            val updatedRecord = record.copy(batch = record.batch.copy(items = items, updatedAtMs = now))
            records[projectKey] = updatedRecord
            publish(projectKey)
            val persisted = try {
                store.save(updatedRecord)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not persist reconciled project export queue", error)
                false
            }
            if (!persisted) return ProjectExportActionResult.Rejected("无法保存核对结果，请稍后重试")
            // 仅清理已确认终态项的任务日志；仍为 Unknown 的项继续保留对账依据。
            clearResolvedTaskRecords(updatedRecord)
            return if (stillUnknown) {
                ProjectExportActionResult.Rejected(STILL_UNKNOWN_MESSAGE)
            } else {
                ProjectExportActionResult.Accepted
            }
        }
    }

    private suspend fun reconcileRecord(record: ProjectExportQueueRecord): ProjectExportQueueRecord {
        val now = clock()
        var changed = false
        val items = record.batch.items.map { item ->
            when (item.status) {
                ProjectExportItemStatus.Running -> {
                    changed = true
                    val taskId = item.exportTaskId
                    if (taskId == null) {
                        // 提交前中断：尚未创建底层任务，可直接重试。
                        item.copy(
                            status = ProjectExportItemStatus.Failed,
                            stage = null,
                            message = "上次导出未完成，可重试",
                            retryable = true,
                            progress = 0,
                            updatedAtMs = now,
                        )
                    } else {
                        applyReconciliation(item, reconcileTaskResult(taskId), now)
                    }
                }
                ProjectExportItemStatus.Pending -> {
                    changed = true
                    item.copy(
                        status = ProjectExportItemStatus.Failed,
                        stage = null,
                        message = "上次导出未完成，可重试",
                        retryable = true,
                        updatedAtMs = now,
                    )
                }
                ProjectExportItemStatus.Unknown -> {
                    val taskId = item.exportTaskId
                    if (taskId == null) {
                        item
                    } else {
                        val updated = applyReconciliation(item, reconcileTaskResult(taskId), now)
                        if (updated != item) changed = true
                        updated
                    }
                }
                else -> item
            }
        }
        if (!changed) return record
        return record.copy(batch = record.batch.copy(items = items, updatedAtMs = now))
    }

    private suspend fun reconcileTaskResult(taskId: String): ExportTaskReconciliation =
        try {
            exports.reconcileTaskStatus(taskId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not reconcile export task $taskId", error)
            ExportTaskReconciliation.Unknown
        }

    private fun applyReconciliation(
        item: ProjectExportItem,
        result: ExportTaskReconciliation,
        now: Long,
    ): ProjectExportItem = when (result) {
        is ExportTaskReconciliation.Published -> {
            val saved = result.state
            item.copy(
                status = ProjectExportItemStatus.Succeeded,
                progress = 100,
                stage = null,
                message = null,
                retryable = false,
                filename = saved.filename,
                outputUri = saved.uri,
                updatedAtMs = now,
            )
        }
        is ExportTaskReconciliation.NotPublished -> when (val state = result.state) {
            is ExportState.Saved -> item.copy(
                status = ProjectExportItemStatus.Succeeded,
                progress = 100,
                stage = null,
                message = null,
                retryable = false,
                filename = state.filename,
                outputUri = state.uri,
                updatedAtMs = now,
            )
            is ExportState.Failed -> item.copy(
                status = ProjectExportItemStatus.Failed,
                stage = null,
                message = state.message,
                retryable = state.kind.retryable,
                progress = 0,
                updatedAtMs = now,
            )
            is ExportState.Cancelled -> item.copy(
                status = ProjectExportItemStatus.Cancelled,
                stage = null,
                message = null,
                retryable = false,
                updatedAtMs = now,
            )
            is ExportState.Interrupted -> item.copy(
                status = ProjectExportItemStatus.Failed,
                stage = null,
                message = "上次导出被中断，可重试",
                retryable = true,
                progress = 0,
                updatedAtMs = now,
            )
            else -> unknownItem(item, now)
        }
        ExportTaskReconciliation.Unknown -> unknownItem(item, now)
    }

    private fun unknownItem(item: ProjectExportItem, now: Long): ProjectExportItem {
        if (item.status == ProjectExportItemStatus.Unknown &&
            item.message == UNKNOWN_RESULT_MESSAGE &&
            !item.retryable &&
            item.stage == null &&
            item.progress == 0
        ) {
            return item
        }
        return item.copy(
            status = ProjectExportItemStatus.Unknown,
            stage = null,
            message = UNKNOWN_RESULT_MESSAGE,
            retryable = false,
            progress = 0,
            updatedAtMs = now,
        )
    }

    private suspend fun clearResolvedTaskRecords(record: ProjectExportQueueRecord) {
        record.batch.items
            .filter {
                it.status == ProjectExportItemStatus.Succeeded ||
                    it.status == ProjectExportItemStatus.Cancelled ||
                    it.status == ProjectExportItemStatus.Failed
            }
            .mapNotNull { it.exportTaskId }
            .forEach { taskId -> clearTaskRecordQuietly(taskId) }
    }

    private fun publish(projectKey: String) {
        if (activeKey.get() == projectKey) _state.value = records[projectKey]?.batch
    }

    private suspend fun runQueue(batchKey: BatchKey, runId: String) {
        val projectKey = batchKey.projectKey
        val selfJob = currentCoroutineContext()[Job]
        try {
            while (true) {
                if (isCancelling(batchKey)) break
                if (foreground.stopReasonFor(runId) != null) break
                // 首项/后续项都需保持交互前台且进度界面就绪；被撤销则不再启动下一项。
                if (!foreground.awaitContinue(runId)) break
                val next = mutex.withLock {
                    val record = records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId }
                        ?: return@withLock null
                    val pending = record.batch.items.firstOrNull { it.status == ProjectExportItemStatus.Pending }
                        ?: return@withLock null
                    val running = pending.copy(
                        status = ProjectExportItemStatus.Running,
                        progress = 0,
                        stage = null,
                        message = null,
                        exportTaskId = null,
                        updatedAtMs = clock(),
                    )
                    val updatedRecord = record.copy(
                        batch = record.batch.copy(
                            items = record.batch.items.map { if (it.itemId == running.itemId) running else it },
                            updatedAtMs = clock(),
                        ),
                    )
                    records[projectKey] = updatedRecord
                    persistQuietly(updatedRecord)
                    publish(projectKey)
                    running
                } ?: break
                val finished = exportOne(batchKey, next, runId)
                finishItem(batchKey, finished)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            val stopReason = foreground.stopReasonFor(runId)
            mutex.withLock {
                val record = records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId }
                if (record != null && record.batch.items.any { it.status == ProjectExportItemStatus.Pending }) {
                    val userCancelled = isCancellingLocked(batchKey) || stopReason == ExportStopReason.UserCancelled
                    if (userCancelled || stopReason != null) {
                        val cleared = record.batch.copy(
                            items = record.batch.items.map { item ->
                                when {
                                    item.status != ProjectExportItemStatus.Pending -> item
                                    userCancelled -> item.copy(
                                        status = ProjectExportItemStatus.Cancelled,
                                        retryable = false,
                                        message = null,
                                        updatedAtMs = clock(),
                                    )
                                    else -> item.copy(
                                        status = ProjectExportItemStatus.Failed,
                                        stage = null,
                                        message = "因离开应用或锁屏中断，未执行，可重试",
                                        retryable = true,
                                        progress = 0,
                                        updatedAtMs = clock(),
                                    )
                                }
                            },
                            updatedAtMs = clock(),
                        )
                        val saved = record.copy(batch = cleared)
                        records[projectKey] = saved
                        persistQuietly(saved)
                        publish(projectKey)
                    }
                }
                if (worker === selfJob) {
                    worker = null
                    workerBatch = null
                    workerRunId = null
                    cancelRequested = false
                }
            }
            foreground.finishRun(runId)
        }
    }

    private suspend fun persistQuietly(record: ProjectExportQueueRecord) {
        try {
            store.save(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not persist project export queue", error)
        }
    }

    private suspend fun exportOne(batchKey: BatchKey, item: ProjectExportItem, runId: String): ProjectExportItem {
        val projectKey = batchKey.projectKey
        if (isCancelling(batchKey) || foreground.stopReasonFor(runId) != null) return interrupted(item)
        val record = mutex.withLock {
            records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId }
        } ?: return failed(item, "导出队列已丢失，请重新开始导出", retryable = false)
        val spec = record.spec
        val itemSpec = spec.items.firstOrNull { it.itemId == item.itemId }
            ?: return failed(item, "找不到片段导出快照，请重新开始导出", retryable = false)
        val asset = spec.videoAssetId?.let { verifyAsset(it) }
        if (isCancelling(batchKey)) return cancelled(item)
        val plan = try {
            planner.buildPlanForSpec(spec, itemSpec, asset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalArgumentException) {
            return failed(item, error.message ?: "无法生成导出计划", retryable = false)
        } catch (error: Exception) {
            return failed(item, error.localizedMessage ?: "无法生成导出计划", retryable = false)
        }
        if (isCancelling(batchKey)) return cancelled(item)
        val before = exports.state.value
        if (before is ExportState.Working) {
            return failed(item, "已有其他导出任务正在进行，请等待完成后重试", retryable = true)
        }
        val taskId = taskIdFactory()
        val boundPlan = plan.copy(
            requestId = taskId,
            batchId = batchKey.batchId,
            itemId = item.itemId,
            projectId = record.batch.projectId,
            foregroundRunId = runId,
            source = com.pockt48.lrc_to_cc_video.domain.model.ExportSource.ProjectBatch(
                batchId = batchKey.batchId,
                itemId = item.itemId,
                projectId = record.batch.projectId,
            ),
        )
        // 提交前关键持久化：稳定 taskId 与 batchId/itemId 关联必须先落盘；失败则不提交导出。
        val boundPersisted = mutex.withLock {
            val current = records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId }
                ?: return@withLock false
            val currentItem = current.batch.items.firstOrNull { it.itemId == item.itemId }
                ?: return@withLock false
            val bound = currentItem.copy(
                status = ProjectExportItemStatus.Running,
                progress = 0,
                stage = null,
                message = null,
                exportTaskId = taskId,
                updatedAtMs = clock(),
            )
            val updatedRecord = current.copy(
                batch = current.batch.copy(
                    items = current.batch.items.map { if (it.itemId == bound.itemId) bound else it },
                    updatedAtMs = clock(),
                ),
            )
            try {
                store.save(updatedRecord)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not persist task binding before submit", error)
                return@withLock false
            }
            records[projectKey] = updatedRecord
            publish(projectKey)
            true
        }
        if (!boundPersisted) {
            return failed(item, "无法保存导出任务记录，未提交导出", retryable = true)
        }
        if (isCancelling(batchKey)) return cancelled(item.copy(exportTaskId = taskId))
        try {
            exports.submit(boundPlan)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            clearTaskRecordQuietly(taskId)
            return failed(item.copy(exportTaskId = taskId), error.localizedMessage ?: "无法启动导出任务", retryable = true)
        }
        val afterSubmit = exports.state.value
        val startedId = afterSubmit.taskIdOrNull()
        if (startedId != taskId) {
            if (startedId != null) exports.cancel(startedId)
            return failed(
                item.copy(exportTaskId = taskId),
                "导出任务标识不一致，已中止",
                retryable = false,
            )
        }
        if (isCancelling(batchKey)) exports.cancel(taskId)
        val terminal: ExportState = if (afterSubmit is ExportState.Working) {
            coroutineScope {
                val stopWatchJob = launch {
                    foreground.stopReason.collect { stop ->
                        if (stop?.first == runId && stop.second != ExportStopReason.UserCancelled &&
                            foreground.stopReasonFor(runId) != null
                        ) {
                            exports.cancel(taskId)
                        }
                    }
                }
                val progressJob = launch {
                    exports.state.collect { state ->
                        if (state is ExportState.Working && state.id == taskId) {
                            mutex.withLock {
                                val current = records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId }
                                    ?: return@collect
                                val updated = current.batch.copy(
                                    items = current.batch.items.map { existing ->
                                        if (existing.itemId == item.itemId) {
                                            existing.copy(progress = state.progress.coerceIn(0, 100), stage = state.stage)
                                        } else existing
                                    },
                                )
                                if (updated != current.batch) {
                                    records[projectKey] = current.copy(batch = updated)
                                    publish(projectKey)
                                }
                            }
                        }
                    }
                }
                try {
                    exports.state.first { it.isTerminal && it.taskIdOrNull() == taskId }
                } finally {
                    progressJob.cancel()
                    stopWatchJob.cancel()
                }
            }
        } else {
            afterSubmit
        }
        return terminalItem(item.copy(exportTaskId = taskId), terminal)
            ?: failed(item.copy(exportTaskId = taskId), "导出结果状态无法识别，请重试", retryable = true)
    }

    /** 写入单项终态；成功发布已写盘时清理任务关联旁路日志，写盘失败则保留以便重启对账。 */
    private suspend fun finishItem(batchKey: BatchKey, finished: ProjectExportItem) {
        val projectKey = batchKey.projectKey
        var clearTaskId: String? = null
        mutex.withLock {
            val record = records[projectKey]?.takeIf { it.batch.batchId == batchKey.batchId } ?: return
            val existing = record.batch.items.firstOrNull { it.itemId == finished.itemId }
            if (existing?.status == ProjectExportItemStatus.Succeeded) return
            val updatedRecord = record.copy(
                batch = record.batch.copy(
                    items = record.batch.items.map {
                        if (it.itemId == finished.itemId) finished.copy(updatedAtMs = clock()) else it
                    },
                    updatedAtMs = clock(),
                ),
            )
            val persisted = try {
                store.save(updatedRecord)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not persist terminal state for ${finished.itemId}", error)
                false
            }
            records[projectKey] = updatedRecord
            publish(projectKey)
            if (persisted) clearTaskId = finished.exportTaskId
        }
        if (clearTaskId != null) clearTaskRecordQuietly(clearTaskId!!)
    }

    private suspend fun clearTaskRecordQuietly(taskId: String) {
        try {
            exports.clearTaskRecord(taskId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not clear task record $taskId", error)
        }
    }

    private fun terminalItem(item: ProjectExportItem, state: ExportState): ProjectExportItem? {
        val taskId = item.exportTaskId ?: return null
        return when (state) {
            is ExportState.Saved -> if (state.id == taskId) item.copy(
                status = ProjectExportItemStatus.Succeeded,
                progress = 100,
                stage = null,
                message = null,
                retryable = false,
                filename = state.filename,
                outputUri = state.uri,
            ) else null
            is ExportState.Failed -> if (state.id == taskId) item.copy(
                status = ProjectExportItemStatus.Failed,
                stage = null,
                message = state.message,
                retryable = state.kind.retryable,
            ) else null
            is ExportState.Cancelled -> if (state.id == taskId) item.copy(
                status = ProjectExportItemStatus.Cancelled,
                stage = null,
                message = null,
                retryable = false,
            ) else null
            is ExportState.Interrupted -> if (state.id == taskId) item.copy(
                status = ProjectExportItemStatus.Failed,
                stage = null,
                message = "导出被中断，可重试",
                retryable = true,
            ) else null
            else -> null
        }
    }

    private fun failed(item: ProjectExportItem, message: String, retryable: Boolean): ProjectExportItem =
        item.copy(
            status = ProjectExportItemStatus.Failed,
            stage = null,
            message = message,
            retryable = retryable,
            progress = 0,
        )

    private fun cancelled(item: ProjectExportItem): ProjectExportItem =
        item.copy(
            status = ProjectExportItemStatus.Cancelled,
            stage = null,
            message = null,
            retryable = false,
        )

    private fun interrupted(item: ProjectExportItem): ProjectExportItem =
        item.copy(
            status = ProjectExportItemStatus.Failed,
            stage = null,
            message = "因离开应用或锁屏中断，可重试",
            retryable = true,
            progress = 0,
        )

    private fun isCancellingLocked(batchKey: BatchKey): Boolean =
        workerBatch == batchKey && cancelRequested

    private suspend fun isCancelling(batchKey: BatchKey): Boolean =
        mutex.withLock { isCancellingLocked(batchKey) }

    private suspend fun verifyAsset(assetId: String) = try {
        assets.verify(assetId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Could not verify asset $assetId", error)
        null
    }

    private fun ExportState.taskIdOrNull(): String? = when (this) {
        is ExportState.Working -> id
        is ExportState.Saved -> id
        is ExportState.Failed -> id
        is ExportState.Cancelled -> id
        is ExportState.Interrupted -> id
        ExportState.Idle -> null
    }

    private val ExportState.isTerminal: Boolean
        get() = this !is ExportState.Working && this !is ExportState.Idle

    private companion object {
        const val TAG = "ProjectExportCoordinator"
        const val UNKNOWN_RESULT_MESSAGE = "上次导出结果未知，请重新核对状态"
        const val UNKNOWN_RESULT_BLOCK_MESSAGE = "上次导出结果尚未确认，请先重新核对状态"
        const val STILL_UNKNOWN_MESSAGE = "仍无法确认上次导出结果，请稍后重新核对"
    }
}
