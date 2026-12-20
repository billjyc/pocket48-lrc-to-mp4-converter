package com.pockt48.lrc_to_cc_video.data.ai.export

import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipExportRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipPlanFactory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipPrepared
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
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

/**
 * AI-03 本地批量导出编排器：
 * - 每个高光片段构建独立 ExportPlan，串行调用现有 ExportRepository（ExportCoordinator + 前台服务 + 产物验证 + 相册发布）；
 * - 队列状态按账号/任务持久化，强杀后识别已完成与中断片段，不自动重复导出已成功片段；
 * - 导出执行绑定应用级作用域，离开页面后继续；与普通导出共用同一单任务引擎，提交前检查占用。
 */
internal class AiClipExportCoordinator(
    private val exports: ExportRepository,
    private val assets: VideoAssets,
    private val prepare: PrepareExportUseCase,
    private val authorizer: AiClipExportAuthorizer,
    private val store: AiClipQueueStore,
    private val taskScope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) : AiClipExports {
    private val mutex = Mutex()
    private val queues = mutableMapOf<String, AiClipExportQueue>()
    private val activeKey = AtomicReference<String?>(null)
    private val _state = MutableStateFlow<AiClipExportQueue?>(null)
    override val state: StateFlow<AiClipExportQueue?> = _state.asStateFlow()
    private var worker: Job? = null
    private var workerKey: String? = null
    private var cancelRequested = false

    private fun key(scope: AiAccountScope, jobId: String): String = "${scope.key()}\n$jobId"

    override suspend fun restore(scope: AiAccountScope, jobId: String) {
        val key = key(scope, jobId)
        mutex.withLock {
            scopeByKey[key] = scope
            activeKey.set(key)
            val live = queues[key]
            if (live != null && live.loadError == null) {
                _state.value = live
                return@withLock
            }
            when (val loaded = store.load(scope, jobId)) {
                AiClipQueueLoad.Missing -> {
                    queues.remove(key)
                    _state.value = null
                }
                AiClipQueueLoad.Unreadable -> {
                    val queue = AiClipExportQueue(jobId = jobId, loadError = "无法读取导出记录，请稍后重试")
                    queues[key] = queue
                    _state.value = queue
                }
                is AiClipQueueLoad.Found -> {
                    val reconciled = AiClipExportRules.reconcile(loaded.queue, exports.state.value, clock())
                    queues[key] = reconciled
                    if (reconciled != loaded.queue) store.save(scope, reconciled)
                    _state.value = reconciled
                }
            }
        }
    }

    override suspend fun prepare(
        scope: AiAccountScope,
        jobId: String,
        clips: List<AiClipSnapshot>,
    ): AiClipExportPreparation {
        val prepared = clips.map { clip ->
            val asset = verifyAsset(clip.assetId)
            val invalid = AiClipPlanFactory.validate(clip, asset)
            val spec = clip.style.size
            val audio = when {
                clip.mode == ExportMode.PureDanmu -> ExportAudioTrack.PureDanmu
                asset?.metadata?.hasAudio == true && clip.style.videoKeepAudio -> ExportAudioTrack.Original
                else -> ExportAudioTrack.NoTrack
            }
            val base = AiClipPrepared(
                clip = clip,
                allowed = invalid == null,
                message = invalid,
                durationMs = AiClipPlanFactory.durationMs(clip),
                outputWidth = spec.width,
                outputHeight = spec.height,
                frameRateFps = clip.frameRateFps,
                audio = audio,
                mode = clip.mode,
            )
            if (invalid != null || asset == null) return@map base
            val plan = try {
                AiClipPlanFactory.build(clip, asset, prepare)
            } catch (error: Exception) {
                return@map base.copy(allowed = false, message = error.localizedMessage ?: "无法生成导出计划")
            }
            when (val auth = authorizer.authorize(plan, warningAccepted = false)) {
                is AiClipAuthorizeResult.Denied -> base.copy(allowed = false, message = auth.message)
                is AiClipAuthorizeResult.RequiresWarning ->
                    base.copy(allowed = true, requiresWarning = true, message = auth.message)
                is AiClipAuthorizeResult.Allowed -> base
            }
        }
        val warning = prepared.firstOrNull { it.requiresWarning }
        val blocked = prepared.firstOrNull { !it.allowed }
        return AiClipExportPreparation(
            clips = prepared,
            requiresWarning = warning != null,
            warningMessage = warning?.message,
            blockedReason = if (prepared.none { it.allowed }) blocked?.message ?: "所选片段当前均不可导出" else null,
        )
    }

    override suspend fun start(
        scope: AiAccountScope,
        jobId: String,
        clips: List<AiClipSnapshot>,
        acceptWarning: Boolean,
    ) {
        if (clips.isEmpty()) throw IllegalArgumentException("没有可导出的片段")
        val key = key(scope, jobId)
        mutex.withLock {
            check(worker?.isActive != true) { "已有导出任务正在进行，请等待完成后再开始" }
            val now = clock()
            val items = clips.map { AiClipExportItem(clip = it, updatedAtMs = now) }
            val queue = AiClipExportQueue(
                jobId = jobId,
                warningAccepted = acceptWarning,
                items = items,
                updatedAtMs = now,
            )
            queues[key] = queue
            scopeByKey[key] = scope
            store.save(scope, queue)
            activeKey.set(key)
            _state.value = queue
            cancelRequested = false
            workerKey = key
            worker = taskScope.launch { runQueue(key, scope) }
        }
    }

    override suspend fun cancel() {
        var runningId: String? = null
        val key = activeKey.get() ?: return
        mutex.withLock {
            cancelRequested = true
            val queue = queues[key] ?: return@withLock
            val updated = AiClipExportRules.markPendingCancelled(queue, clock())
            runningId = updated.items.firstOrNull { it.status == AiClipExportStatus.Running }?.exportTaskId
            if (updated != queue) {
                queues[key] = updated
                publish(key)
                persist(key, scope = null)
            }
        }
        if (runningId != null) exports.cancel(runningId)
    }

    override suspend fun retry(clipId: String?) {
        val key = activeKey.get() ?: return
        mutex.withLock {
            val queue = queues[key] ?: return@withLock
            val updated = AiClipExportRules.retry(queue, clipId, clock())
            if (updated != queue) {
                queues[key] = updated
                persist(key, scope = null)
                publish(key)
            }
            if (worker?.isActive != true && updated.items.any { it.status == AiClipExportStatus.Pending }) {
                cancelRequested = false
                workerKey = key
                worker = taskScope.launch { runQueue(key, scopeFor(key)) }
            }
        }
    }

    private val scopeByKey = mutableMapOf<String, AiAccountScope>()

    private fun scopeFor(key: String): AiAccountScope =
        scopeByKey[key] ?: error("找不到导出队列对应的账号作用域")

    private suspend fun publish(key: String) {
        if (activeKey.get() == key) _state.value = queues[key]
    }

    private suspend fun persist(key: String, scope: AiAccountScope?) {
        val target = scope ?: scopeByKey[key] ?: return
        val queue = queues[key] ?: return
        store.save(target, queue)
    }

    private suspend fun updateQueue(
        key: String,
        scope: AiAccountScope,
        transform: (AiClipExportQueue) -> AiClipExportQueue,
        persist: Boolean = true,
    ) {
        mutex.withLock {
            val queue = queues[key] ?: return@withLock
            val updated = transform(queue)
            if (updated == queue) return@withLock
            queues[key] = updated
            if (persist) store.save(scope, updated)
            publish(key)
        }
    }

    private suspend fun runQueue(key: String, scope: AiAccountScope) {
        scopeByKey[key] = scope
        try {
            while (true) {
                if (cancelRequested) break
                val item = mutex.withLock {
                    val queue = queues[key] ?: return@withLock null
                    val pending = AiClipExportRules.nextPending(queue) ?: return@withLock null
                    val running = pending.copy(
                        status = AiClipExportStatus.Running,
                        progress = 0,
                        stage = null,
                        message = null,
                        exportTaskId = null,
                        updatedAtMs = clock(),
                    )
                    val updated = AiClipExportRules.withItem(queue, running, clock())
                    queues[key] = updated
                    store.save(scope, updated)
                    publish(key)
                    running
                } ?: break
                val finished = exportOne(key, scope, item)
                updateQueue(key, scope, { queue ->
                    AiClipExportRules.withItem(queue, finished, clock())
                })
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            mutex.withLock {
                val queue = queues[key]
                if (queue != null && queue.items.any { it.status == AiClipExportStatus.Pending } && cancelRequested) {
                    val cleared = AiClipExportRules.markPendingCancelled(queue, clock())
                    queues[key] = cleared
                    store.save(scope, cleared)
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

    private suspend fun exportOne(key: String, scope: AiAccountScope, item: AiClipExportItem): AiClipExportItem {
        if (isCancelling(key)) return cancelled(item)
        val asset = verifyAsset(item.clip.assetId)
        AiClipPlanFactory.validate(item.clip, asset)?.let { reason ->
            return failed(item, reason, retryable = false)
        }
        val plan = try {
            AiClipPlanFactory.build(item.clip, asset!!, prepare)
        } catch (error: Exception) {
            return failed(item, error.localizedMessage ?: "无法生成导出计划", retryable = false)
        }
        val acceptedWarning = mutex.withLock { queues[key]?.warningAccepted == true }
        val authorizedPlan: ExportPlan = when (val auth = authorizer.authorize(plan, acceptedWarning)) {
            is AiClipAuthorizeResult.Denied -> return failed(item, auth.message, retryable = false)
            is AiClipAuthorizeResult.RequiresWarning -> return failed(item, auth.message, retryable = true)
            is AiClipAuthorizeResult.Allowed -> plan.copy(warningConfirmationToken = auth.warningToken)
        }
        // 授权期间用户已取消：不得再提交新导出，当前片段直接映射为已取消。
        if (isCancelling(key)) return cancelled(item)
        val before = exports.state.value
        if (before is ExportState.Working) {
            return failed(item, "已有其他导出任务正在进行，请等待完成后重试", retryable = true)
        }
        val beforeTaskId = before.taskIdOrNull()
        try {
            exports.submit(authorizedPlan)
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
        val withTask = item.copy(exportTaskId = startedId, status = AiClipExportStatus.Running)
        val cancelStartedTask = mutex.withLock {
            val queue = queues[key]
            if (queue != null) {
                val updated = AiClipExportRules.withItem(queue, withTask, clock())
                queues[key] = updated
                store.save(scope, updated)
                publish(key)
            }
            workerKey == key && cancelRequested
        }
        // 取消请求落在提交窗口内（任务 ID 尚未写回队列）：立即取消刚提交的导出任务。
        if (cancelStartedTask) exports.cancel(startedId)
        val terminal: ExportState = if (afterSubmit is ExportState.Working) {
            coroutineScope {
                val progressJob = launch {
                    exports.state.collect { state ->
                        if (state is ExportState.Working && state.id == startedId) {
                            mutex.withLock {
                                val queue = queues[key] ?: return@collect
                                val updated = AiClipExportRules.applyProgress(queue, state, clock())
                                if (updated != queue) {
                                    queues[key] = updated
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
        return AiClipExportRules.terminalItem(withTask, terminal)
            ?: failed(item.copy(exportTaskId = startedId), "导出结果状态无法识别，请重试", retryable = true)
    }

    private fun failed(item: AiClipExportItem, message: String, retryable: Boolean): AiClipExportItem =
        item.copy(
            status = AiClipExportStatus.Failed,
            stage = null,
            message = message,
            retryable = retryable,
            progress = 0,
        )

    private fun cancelled(item: AiClipExportItem): AiClipExportItem =
        item.copy(
            status = AiClipExportStatus.Cancelled,
            stage = null,
            message = null,
            retryable = false,
        )

    private suspend fun isCancelling(key: String): Boolean =
        mutex.withLock { workerKey == key && cancelRequested }

    private suspend fun verifyAsset(assetId: String): com.pockt48.lrc_to_cc_video.domain.model.VideoAsset? = try {
        assets.verify(assetId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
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
}
