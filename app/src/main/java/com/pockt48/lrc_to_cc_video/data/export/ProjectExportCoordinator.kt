package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log

/**
 * UE-07 项目片段批量分别导出协调器：
 * - 每个片段按冻结快照构建独立 ExportPlan，串行复用现有 ExportRepository / 单编码器入口；
 * - 队列以 projectId 持久化，记录每项状态、失败原因、重试与已发布 URI；
 * - 部分失败不阻断后续片段，已成功项保持终态不重复写入；重启后对账为可重试失败；
 * - 手动片段不构造假账号或假 jobId，不依赖 AI 服务。
 */
internal class ProjectExportCoordinator(
    private val exports: ExportRepository,
    private val assets: VideoAssets,
    private val planner: ProjectExportPlanner,
    private val store: ProjectExportQueueStore,
    private val taskScope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val records = mutableMapOf<String, ProjectExportQueueRecord>()
    private val activeKey = AtomicReference<String?>(null)
    private val _state = MutableStateFlow<ProjectExportBatch?>(null)
    val state: StateFlow<ProjectExportBatch?> = _state.asStateFlow()
    private var worker: Job? = null
    private var workerKey: String? = null
    private var cancelRequested = false
    private var restored = false

    private fun key(projectId: String?): String = projectId?.takeIf { it.isNotBlank() } ?: "default"

    /** 恢复某项目最近一批导出队列；进程重启时先恢复 ExportJournal 再对账中断项。 */
    suspend fun restore(projectId: String?) {
        val key = key(projectId)
        mutex.withLock {
            activeKey.set(key)
            val live = records[key]
            if (live != null) {
                _state.value = live.batch
                return@withLock
            }
            runCatching { exports.restore() }
            val loaded = store.load(projectId)
            if (loaded == null) {
                _state.value = null
                return@withLock
            }
            val reconciled = reconcile(loaded, exports.state.value, clock())
            records[key] = reconciled
            if (reconciled != loaded) {
                runCatching { store.save(reconciled) }
            }
            _state.value = reconciled.batch
        }
    }

    /** 启动或替换当前项目的一批分别导出；已有运行中的任务时拒绝重复启动。 */
    suspend fun start(spec: ProjectExportBatchSpec): ProjectExportBatch {
        if (spec.items.isEmpty()) throw IllegalArgumentException("没有可导出的片段")
        val key = key(spec.projectId)
        mutex.withLock {
            check(worker?.isActive != true) { "已有导出任务正在进行，请等待完成后再开始" }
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
            records[key] = record
            store.save(record)
            activeKey.set(key)
            _state.value = batch
            cancelRequested = false
            workerKey = key
            worker = taskScope.launch { runQueue(key) }
            return batch
        }
    }

    /** 取消：未开始项标记取消，运行中项立即取消并清理临时文件；迟到任务 ID 立即取消。 */
    suspend fun cancel() {
        val key = activeKey.get() ?: return
        var runningId: String? = null
        mutex.withLock {
            cancelRequested = true
            val record = records[key] ?: return@withLock
            val updated = record.batch.copy(
                items = record.batch.items.map { item ->
                    if (item.status == ProjectExportItemStatus.Pending) {
                        item.copy(status = ProjectExportItemStatus.Cancelled, message = null, retryable = false, updatedAtMs = clock())
                    } else item
                },
                updatedAtMs = clock(),
            )
            runningId = updated.items.firstOrNull { it.status == ProjectExportItemStatus.Running }?.exportTaskId
            if (updated != record.batch) {
                val saved = record.copy(batch = updated)
                records[key] = saved
                publish(key)
                persistQuietly(saved)
            }
        }
        if (runningId != null) exports.cancel(runningId)
    }

    /** 仅重试可重试失败项；clipId/itemId 为 null 时重试全部失败项；已成功文件保持终态。 */
    suspend fun retry(itemId: String? = null) {
        val key = activeKey.get() ?: return
        mutex.withLock {
            val record = records[key] ?: return@withLock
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
            if (!changed) return@withLock
            val updated = record.batch.copy(items = items, updatedAtMs = now)
            val saved = record.copy(batch = updated)
            records[key] = saved
            persistQuietly(saved)
            publish(key)
            if (worker?.isActive != true && updated.items.any { it.status == ProjectExportItemStatus.Pending }) {
                cancelRequested = false
                workerKey = key
                worker = taskScope.launch { runQueue(key) }
            }
        }
    }

    private fun reconcile(record: ProjectExportQueueRecord, exportState: ExportState, now: Long): ProjectExportQueueRecord {
        var changed = false
        val items = record.batch.items.map { item ->
            when (item.status) {
                ProjectExportItemStatus.Running -> {
                    changed = true
                    terminalItem(item, exportState)?.copy(updatedAtMs = now) ?: item.copy(
                        status = ProjectExportItemStatus.Failed,
                        stage = null,
                        message = "上次导出被中断，可重试",
                        retryable = true,
                        progress = 0,
                        updatedAtMs = now,
                    )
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
                else -> item
            }
        }
        if (!changed) return record
        return record.copy(batch = record.batch.copy(items = items, updatedAtMs = now))
    }

    private suspend fun publish(key: String) {
        if (activeKey.get() == key) _state.value = records[key]?.batch
    }

    private suspend fun updateBatch(
        key: String,
        persist: Boolean = true,
        transform: (ProjectExportBatch) -> ProjectExportBatch,
    ) {
        mutex.withLock {
            val record = records[key] ?: return@withLock
            val updated = transform(record.batch)
            if (updated == record.batch) return@withLock
            val saved = record.copy(batch = updated)
            records[key] = saved
            if (persist) persistQuietly(saved)
            publish(key)
        }
    }

    private suspend fun runQueue(key: String) {
        try {
            while (true) {
                if (cancelRequested) break
                val next = mutex.withLock {
                    val record = records[key] ?: return@withLock null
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
                    updatedRecord(key, record, record.batch.copy(
                        items = record.batch.items.map { if (it.itemId == running.itemId) running else it },
                        updatedAtMs = clock(),
                    ))
                    running
                } ?: break
                val finished = exportOne(key, next)
                updateBatch(key) { batch ->
                    batch.copy(
                        items = batch.items.map { if (it.itemId == finished.itemId) finished.copy(updatedAtMs = clock()) else it },
                        updatedAtMs = clock(),
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            mutex.withLock {
                val record = records[key]
                if (record != null && cancelRequested && record.batch.items.any { it.status == ProjectExportItemStatus.Pending }) {
                    val cleared = record.batch.copy(
                        items = record.batch.items.map { item ->
                            if (item.status == ProjectExportItemStatus.Pending) {
                                item.copy(status = ProjectExportItemStatus.Cancelled, retryable = false, message = null, updatedAtMs = clock())
                            } else item
                        },
                        updatedAtMs = clock(),
                    )
                    val saved = record.copy(batch = cleared)
                    records[key] = saved
                    runCatching { store.save(saved) }
                    publish(key)
                }
                if (workerKey == key) {
                    worker = null
                    workerKey = null
                    cancelRequested = false
                }
            }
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

    private suspend fun updatedRecord(
        key: String,
        record: ProjectExportQueueRecord,
        batch: ProjectExportBatch,
    ) {
        val saved = record.copy(batch = batch)
        records[key] = saved
        persistQuietly(saved)
        publish(key)
    }

    private suspend fun exportOne(key: String, item: ProjectExportItem): ProjectExportItem {
        if (isCancelling(key)) return cancelled(item)
        val record = mutex.withLock { records[key] } ?: return failed(item, "导出队列已丢失，请重新开始导出", retryable = false)
        val spec = record.spec
        val itemSpec = spec.items.firstOrNull { it.itemId == item.itemId }
            ?: return failed(item, "找不到片段导出快照，请重新开始导出", retryable = false)
        val asset = spec.videoAssetId?.let { verifyAsset(it) }
        val plan = try {
            planner.buildPlanForSpec(spec, itemSpec, asset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalArgumentException) {
            return failed(item, error.message ?: "无法生成导出计划", retryable = false)
        } catch (error: Exception) {
            return failed(item, error.localizedMessage ?: "无法生成导出计划", retryable = false)
        }
        if (isCancelling(key)) return cancelled(item)
        val before = exports.state.value
        if (before is ExportState.Working) {
            return failed(item, "已有其他导出任务正在进行，请等待完成后重试", retryable = true)
        }
        val beforeTaskId = before.taskIdOrNull()
        try {
            exports.submit(plan)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return failed(item, error.localizedMessage ?: "无法启动导出任务", retryable = true)
        }
        val afterSubmit = exports.state.value
        val startedId = afterSubmit.taskIdOrNull()
        if (startedId == null || startedId == beforeTaskId) {
            return failed(item, "导出任务未能启动，请稍后重试", retryable = true)
        }
        val withTask = item.copy(exportTaskId = startedId, status = ProjectExportItemStatus.Running)
        updateBatch(key) { batch ->
            batch.copy(
                items = batch.items.map { if (it.itemId == withTask.itemId) withTask else it },
                updatedAtMs = clock(),
            )
        }
        val cancelStartedTask = mutex.withLock { workerKey == key && cancelRequested }
        if (cancelStartedTask) exports.cancel(startedId)
        val terminal: ExportState = if (afterSubmit is ExportState.Working) {
            coroutineScope {
                val progressJob = launch {
                    exports.state.collect { state ->
                        if (state is ExportState.Working && state.id == startedId) {
                            mutex.withLock {
                                val current = records[key] ?: return@collect
                                val updated = current.batch.copy(
                                    items = current.batch.items.map { existing ->
                                        if (existing.itemId == withTask.itemId) {
                                            existing.copy(progress = state.progress.coerceIn(0, 100), stage = state.stage)
                                        } else existing
                                    },
                                )
                                if (updated != current.batch) {
                                    records[key] = current.copy(batch = updated)
                                    publish(key)
                                }
                            }
                        }
                    }
                }
                try {
                    exports.state.first { it.isTerminal && it.taskIdOrNull() == startedId }
                } finally {
                    progressJob.cancel()
                }
            }
        } else {
            afterSubmit
        }
        return terminalItem(withTask, terminal)
            ?: failed(item.copy(exportTaskId = startedId), "导出结果状态无法识别，请重试", retryable = true)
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

    private suspend fun isCancelling(key: String): Boolean =
        mutex.withLock { workerKey == key && cancelRequested }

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
    }
}
