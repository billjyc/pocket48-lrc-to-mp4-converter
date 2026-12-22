package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Fake 上传任务的进程内持久化存储。
 *
 * 测试可在同一 JVM 内用同一 store 构造新的 [FakeAiAudioUploads] 模拟进程重建后的 restore/resume；
 * 生产仅 Debug Fake 装配使用，不落盘。
 */
internal class FakeAiUploadStore {
    internal enum class Phase { Working, Interrupted, Failed, NeedsVerification, Completed, Cancelled }

    internal data class StoredTask(
        val taskId: String,
        val owner: AiAccountScope,
        val request: AiAudioUploadRequest,
        val phase: Phase,
        val state: AiUploadTaskState,
        val jobId: String? = null,
        val createAttempted: Boolean = false,
        val createOutcomeUnknown: Boolean = false,
        val createKey: String? = null,
    )

    private val byScope = LinkedHashMap<AiAccountScope, LinkedHashMap<String, StoredTask>>()

    /** create 请求使用的幂等键记录，用于断言恢复复用同一身份。 */
    val createKeysByTask: MutableMap<String, MutableList<String>> = LinkedHashMap()

    /** 实际创建成功的远端任务 ID 集合。 */
    val createdJobs: MutableSet<String> = LinkedHashSet()

    fun save(task: StoredTask) {
        byScope.getOrPut(task.owner) { LinkedHashMap() }[task.taskId] = task
    }

    fun load(scope: AiAccountScope): List<StoredTask> =
        byScope[scope]?.values?.toList().orEmpty()

    fun clearScope(scope: AiAccountScope) {
        byScope.remove(scope)
    }
}

/**
 * AI-02 阶段使用的离线模拟上传实现，仅在 Debug/Fake 装配下绑定。
 *
 * 与生产 [com.pockt48.lrc_to_cc_video.data.ai.upload.AiAudioUploadCoordinator] 保持同一契约语义：
 * - [submit] 默认按「账号 + 请求快照」去重且不自动启动被复用的失败/中断记录；forceNew 也不能绕过待核验的创建结果；
 * - [restore] 只恢复并发布当前账号的持久任务状态，不自动启动网络任务；
 * - [resume] 仅对可恢复任务（中断或可重试失败/待核验创建）复用同一 taskId 与 create 幂等键继续；
 * - 状态按账号隔离，退出或切换账号后旧账号任务不可见且不再发布更新。
 * 不进行真实提取、网络或 OSS 调用。
 */
internal class FakeAiAudioUploads(
    private val repository: AiRepository,
    private val scope: CoroutineScope,
    private val stepDelayMs: Long = DEFAULT_STEP_DELAY_MS,
    private val jobId: String = "job_demo",
    private val simulatedAudioBytes: Long = DEFAULT_AUDIO_BYTES,
    private val keyGenerator: () -> String = { UUID.randomUUID().toString() },
    private val store: FakeAiUploadStore = FakeAiUploadStore(),
    private val sourceRegistry: FakeAiSourceRegistry = FakeAiSourceRegistry(),
    private val sourceForAsset: (suspend (String) -> AiSourceIdentity?)? = null,
) : AiAudioUploads {
    private data class TaskRecord(
        val taskId: String,
        val owner: AiAccountScope,
        val request: AiAudioUploadRequest,
        var phase: FakeAiUploadStore.Phase,
        var state: AiUploadTaskState,
        var job: Job? = null,
        var jobId: String? = null,
        var createAttempted: Boolean = false,
        var createOutcomeUnknown: Boolean = false,
        var createKey: String? = null,
    )

    /** 测试注入：下一次进入该阶段后以可重试失败结束，用于验证中断/失败恢复。 */
    internal var failOnceAtStage: AiAudioUploadStage? = null

    /** 测试注入：下一次进入该阶段后以不可重试失败结束。 */
    internal var nonRetryableFailOnceAtStage: AiAudioUploadStage? = null

    /** 测试注入：下一次创建任务时返回结果未知（不生成新 jobId），用于验证同键核验与防重复创建。 */
    internal var unknownCreateOnce: Boolean = false

    /** 仅测试：中止当前内存中的运行中协程但保留持久状态，用于模拟进程终止后的恢复。 */
    internal fun abortWorkForTest() {
        scope.launch {
            mutex.withLock {
                for (record in records.values) {
                    if (record.state is AiUploadTaskState.Working) {
                        record.job?.cancel()
                        record.job = null
                    }
                }
            }
        }
    }

    private val mutex = Mutex()
    private val records = LinkedHashMap<String, TaskRecord>()
    private val flows = HashMap<String, MutableStateFlow<AiUploadTaskState?>>()
    private val mutableStates = MutableStateFlow<Map<String, AiUploadTaskState>>(emptyMap())
    override val states: StateFlow<Map<String, AiUploadTaskState>> = mutableStates.asStateFlow()

    init {
        scope.launch {
            repository.session.collect { syncVisibleScope() }
        }
    }

    override fun observe(taskId: String): StateFlow<AiUploadTaskState?> =
        synchronized(flows) {
            flows.getOrPut(taskId) { MutableStateFlow(mutableStates.value[taskId]) }
        }

    override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean): AiUploadTaskStart {
        val active = activeScope()
            ?: return AiUploadTaskStart.Rejected(
                AiUploadTaskError(
                    code = ERROR_NOT_AUTHENTICATED,
                    message = "请先登录 AI 服务",
                    retryable = false,
                ),
            )
        val outcome = mutex.withLock {
            loadScopeLocked(active)
            if (activeScope() != active) {
                return@withLock SubmitOutcome(
                    AiUploadTaskStart.Rejected(
                        AiUploadTaskError("session_changed", "账号或登录状态已变化", retryable = true),
                    ),
                    null,
                )
            }
            val scopeRecords = records.values.filter { it.owner == active }
            val unresolved = scopeRecords.firstOrNull { it.isUnresolvedCreate() }
            if (unresolved != null) {
                if (unresolved.request == request) {
                    publishLocked()
                    return@withLock SubmitOutcome(
                        AiUploadTaskStart.Started(unresolved.taskId, unresolved.state),
                        null,
                    )
                }
                return@withLock SubmitOutcome(
                    AiUploadTaskStart.Rejected(
                        AiUploadTaskError(
                            code = "create_pending_verification",
                            message = "存在等待核验的分析任务，请先恢复核验原任务",
                            retryable = true,
                        ),
                    ),
                    null,
                )
            }
            val sameRequest = scopeRecords.filter { it.request == request }
            val activeSame = sameRequest.firstOrNull { it.state is AiUploadTaskState.Working }
            if (activeSame != null) {
                publishLocked()
                return@withLock SubmitOutcome(
                    AiUploadTaskStart.Started(activeSame.taskId, activeSame.state),
                    null,
                )
            }
            val reusable = if (!forceNew) {
                sameRequest.firstOrNull { it.phase != FakeAiUploadStore.Phase.Cancelled }
            } else {
                sameRequest.firstOrNull { record ->
                    record.phase != FakeAiUploadStore.Phase.Completed &&
                        record.phase != FakeAiUploadStore.Phase.Cancelled &&
                        !(record.phase == FakeAiUploadStore.Phase.Failed && !record.isRetryableFailure())
                }
            }
            if (reusable != null) {
                publishLocked()
                return@withLock SubmitOutcome(
                    AiUploadTaskStart.Started(reusable.taskId, reusable.state),
                    null,
                )
            }
            val taskId = keyGenerator()
            val created = TaskRecord(
                taskId = taskId,
                owner = active,
                request = request,
                phase = FakeAiUploadStore.Phase.Working,
                state = AiUploadTaskState.Working(taskId, AiAudioUploadStage.Extracting),
            )
            records[taskId] = created
            persistLocked(created)
            publishLocked()
            SubmitOutcome(AiUploadTaskStart.Started(taskId, created.state), created)
        }
        outcome.recordToLaunch?.let { launchPipeline(it.taskId) }
        return outcome.result
    }

    override suspend fun restore(): List<AiUploadTaskState> {
        val active = activeScope() ?: return emptyList()
        syncVisibleScope()
        return mutex.withLock {
            if (activeScope() != active) return@withLock emptyList()
            loadScopeLocked(active)
            publishLocked()
            records.values.filter { it.owner == active }.map { it.state }
        }
    }

    override suspend fun assetIdFor(taskId: String): String? {
        val active = activeScope() ?: return null
        return mutex.withLock {
            if (activeScope() != active) return@withLock null
            loadScopeLocked(active)
            records[taskId]?.takeIf { it.owner == active }?.request?.assetId
        }
    }

    override suspend fun taskState(scope: AiAccountScope, taskId: String): AiUploadTaskState? {
        if (activeScope() != scope) return null
        return mutex.withLock {
            if (activeScope() != scope) return@withLock null
            loadScopeLocked(scope)
            records[taskId]?.takeIf { it.owner == scope }?.state
        }
    }

    override suspend fun taskRecord(
        scope: AiAccountScope,
        taskId: String,
    ): com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord? {
        if (activeScope() != scope) return null
        return mutex.withLock {
            if (activeScope() != scope) return@withLock null
            loadScopeLocked(scope)
            val record = records[taskId]?.takeIf { it.owner == scope } ?: return@withLock null
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord(
                taskId = record.taskId,
                assetId = record.request.assetId,
                sourceId = record.request.assetId,
                sourceFingerprint = "",
                sourceDurationMs = 0L,
                sourceUri = null,
                request = record.request,
                phase = when (record.phase) {
                    FakeAiUploadStore.Phase.Working ->
                        if (record.createAttempted) {
                            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.CreatingJob
                        } else {
                            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Uploading
                        }
                    FakeAiUploadStore.Phase.Interrupted ->
                        com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Interrupted
                    FakeAiUploadStore.Phase.Failed ->
                        com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Failed
                    FakeAiUploadStore.Phase.NeedsVerification ->
                        com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.NeedsVerification
                    FakeAiUploadStore.Phase.Completed ->
                        com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Completed
                    FakeAiUploadStore.Phase.Cancelled ->
                        com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase.Cancelled
                },
                createAttempted = record.createAttempted,
                createOutcomeUnknown = record.createOutcomeUnknown,
                jobId = record.jobId,
                updatedAtMs = 0L,
            )
        }
    }

    override suspend fun resume(taskId: String): Boolean {
        val active = activeScope() ?: return false
        var alreadyActive = false
        var launchUnknown = false
        val resumed = mutex.withLock {
            loadScopeLocked(active)
            if (activeScope() != active) return@withLock null
            val existing = records[taskId] ?: return@withLock null
            if (existing.owner != active) return@withLock null
            if (existing.job?.isActive == true) {
                alreadyActive = true
                return@withLock existing
            }
            when (existing.phase) {
                FakeAiUploadStore.Phase.Completed, FakeAiUploadStore.Phase.Cancelled -> return@withLock null
                FakeAiUploadStore.Phase.Failed -> if (!existing.isRetryableFailure()) return@withLock null
                else -> Unit
            }
            if (existing.state is AiUploadTaskState.Working) {
                alreadyActive = true
                return@withLock existing
            }
            val unresolved = existing.isUnresolvedCreate()
            launchUnknown = unresolved
            existing.phase = if (unresolved) {
                FakeAiUploadStore.Phase.NeedsVerification
            } else {
                FakeAiUploadStore.Phase.Working
            }
            existing.state = AiUploadTaskState.Working(
                taskId = taskId,
                stage = if (unresolved) AiAudioUploadStage.CreatingJob else AiAudioUploadStage.Extracting,
            )
            existing.job = null
            persistLocked(existing)
            publishLocked()
            existing
        } ?: return false
        if (!alreadyActive) {
            if (launchUnknown) {
                launchCreateVerification(resumed.taskId)
            } else {
                launchPipeline(resumed.taskId)
            }
        }
        return true
    }

    override suspend fun cancel(taskId: String) {
        val active = activeScope() ?: return
        mutex.withLock {
            loadScopeLocked(active)
            if (activeScope() != active) return@withLock
            val existing = records[taskId] ?: return@withLock
            if (existing.owner != active) return@withLock
            if (existing.phase == FakeAiUploadStore.Phase.Completed ||
                existing.phase == FakeAiUploadStore.Phase.Cancelled
            ) return@withLock
            if (existing.isUnresolvedCreate()) {
                // 与真实协调器一致：创建结果未知时不标记取消，保持待核验中断。
                existing.job?.cancel()
                existing.job = null
                existing.state = AiUploadTaskState.Interrupted(
                    taskId,
                    AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = true,
                )
                existing.phase = FakeAiUploadStore.Phase.NeedsVerification
                persistLocked(existing)
                publishLocked()
                return@withLock
            }
            existing.job?.cancel()
            existing.job = null
            existing.phase = FakeAiUploadStore.Phase.Cancelled
            existing.state = AiUploadTaskState.Cancelled(taskId)
            persistLocked(existing)
            publishLocked()
        }
    }

    /** 仅测试或 Fake 控制使用：返回当前账号可见的全部任务状态。 */
    internal suspend fun visibleTasks(): List<AiUploadTaskState> = restore()

    private data class SubmitOutcome(val result: AiUploadTaskStart, val recordToLaunch: TaskRecord?)

    private fun activeScope(): AiAccountScope? =
        (repository.session.value as? AiSessionState.Active)?.scope

    private suspend fun syncVisibleScope() {
        mutex.withLock {
            val active = activeScope()
            for (record in records.values) {
                if (record.owner != active && record.state is AiUploadTaskState.Working) {
                    record.job?.cancel()
                    record.job = null
                    record.phase = FakeAiUploadStore.Phase.Cancelled
                    record.state = AiUploadTaskState.Cancelled(record.taskId)
                    persistLocked(record)
                }
            }
            publishLocked()
        }
    }

    private fun loadScopeLocked(scope: AiAccountScope) {
        for (stored in store.load(scope)) {
            if (records[stored.taskId]?.owner == scope) continue
            val record = restoreRecord(stored)
            records[record.taskId] = record
        }
    }

    private fun restoreRecord(stored: FakeAiUploadStore.StoredTask): TaskRecord {
        if (stored.phase != FakeAiUploadStore.Phase.Working) {
            return TaskRecord(
                taskId = stored.taskId,
                owner = stored.owner,
                request = stored.request,
                phase = stored.phase,
                state = stored.state,
                jobId = stored.jobId,
                createAttempted = stored.createAttempted,
                createOutcomeUnknown = stored.createOutcomeUnknown,
                createKey = stored.createKey,
            )
        }
        val workingStage = (stored.state as? AiUploadTaskState.Working)?.stage ?: AiAudioUploadStage.Extracting
        val createPending = stored.createAttempted && stored.jobId == null
        val phase = if (createPending) FakeAiUploadStore.Phase.NeedsVerification else FakeAiUploadStore.Phase.Interrupted
        val state = AiUploadTaskState.Interrupted(
            taskId = stored.taskId,
            stage = if (createPending) AiAudioUploadStage.CreatingJob else workingStage,
            recoverable = true,
            needsVerification = createPending,
        )
        val record = TaskRecord(
            taskId = stored.taskId,
            owner = stored.owner,
            request = stored.request,
            phase = phase,
            state = state,
            jobId = stored.jobId,
            createAttempted = stored.createAttempted,
            createOutcomeUnknown = stored.createOutcomeUnknown || createPending,
            createKey = stored.createKey,
        )
        persistLocked(record)
        return record
    }

    private fun TaskRecord.isUnresolvedCreate(): Boolean =
        jobId == null && (
            createOutcomeUnknown ||
                phase == FakeAiUploadStore.Phase.NeedsVerification ||
                (phase == FakeAiUploadStore.Phase.Interrupted && createAttempted)
            )

    private fun TaskRecord.isRetryableFailure(): Boolean =
        (state as? AiUploadTaskState.Failed)?.retryable == true

    private fun persistLocked(record: TaskRecord) {
        store.save(
            FakeAiUploadStore.StoredTask(
                taskId = record.taskId,
                owner = record.owner,
                request = record.request,
                phase = record.phase,
                state = record.state,
                jobId = record.jobId,
                createAttempted = record.createAttempted,
                createOutcomeUnknown = record.createOutcomeUnknown,
                createKey = record.createKey,
            ),
        )
    }

    private fun publishLocked() {
        val active = activeScope()
        val visible = LinkedHashMap<String, AiUploadTaskState>()
        if (active != null) {
            for (record in records.values) {
                if (record.owner == active) visible[record.taskId] = record.state
            }
        }
        mutableStates.value = visible
        synchronized(flows) {
            for ((taskId, flow) in flows) {
                flow.value = visible[taskId]
            }
        }
    }

    private fun launchPipeline(taskId: String) {
        scope.launch {
            val self = kotlin.coroutines.coroutineContext[Job]
            mutex.withLock {
                val record = records[taskId]
                if (record != null && record.state is AiUploadTaskState.Working) record.job = self
            }
            val resolvedSource = resolveSource(taskId)
            val totalBytes = simulatedAudioBytes
            val stages = listOf(
                StageStep(AiAudioUploadStage.Hashing, null),
                StageStep(AiAudioUploadStage.Declaring, null),
                StageStep(AiAudioUploadStage.Uploading, totalBytes * 1 / 4),
                StageStep(AiAudioUploadStage.Uploading, totalBytes * 2 / 4),
                StageStep(AiAudioUploadStage.Uploading, totalBytes * 3 / 4),
                StageStep(AiAudioUploadStage.Uploading, totalBytes),
                StageStep(AiAudioUploadStage.Verifying, totalBytes),
                StageStep(AiAudioUploadStage.CreatingJob, totalBytes),
            )
            for (step in stages) {
                delay(stepDelayMs)
                val proceed = mutex.withLock {
                    val record = records[taskId] ?: return@withLock false
                    if (record.owner != activeScope() || record.state !is AiUploadTaskState.Working) {
                        return@withLock false
                    }
                    record.state = AiUploadTaskState.Working(
                        taskId = taskId,
                        stage = step.stage,
                        processedBytes = step.processedBytes ?: 0L,
                        totalBytes = if (step.stage == AiAudioUploadStage.Uploading ||
                            step.stage == AiAudioUploadStage.Verifying ||
                            step.stage == AiAudioUploadStage.CreatingJob
                        ) totalBytes else null,
                    )
                    if (step.stage == AiAudioUploadStage.CreatingJob) {
                        record.createAttempted = true
                    }
                    val failStage = failOnceAtStage
                    if (failStage != null && failStage == step.stage) {
                        failOnceAtStage = null
                        record.job = null
                        record.phase = FakeAiUploadStore.Phase.Failed
                        record.state = AiUploadTaskState.Failed(
                            taskId = taskId,
                            error = AiUploadTaskError("network", "模拟网络异常", retryable = true),
                            retryable = true,
                            stage = step.stage,
                        )
                        persistLocked(record)
                        publishLocked()
                        return@withLock false
                    }
                    val nonRetryableStage = nonRetryableFailOnceAtStage
                    if (nonRetryableStage != null && nonRetryableStage == step.stage) {
                        nonRetryableFailOnceAtStage = null
                        record.job = null
                        record.phase = FakeAiUploadStore.Phase.Failed
                        record.state = AiUploadTaskState.Failed(
                            taskId = taskId,
                            error = AiUploadTaskError("invalid_source", "模拟不可重试失败", retryable = false),
                            retryable = false,
                            stage = step.stage,
                        )
                        persistLocked(record)
                        publishLocked()
                        return@withLock false
                    }
                    if (step.stage == AiAudioUploadStage.CreatingJob && record.createOutcomeUnknown) {
                        record.job = null
                        record.phase = FakeAiUploadStore.Phase.NeedsVerification
                        record.state = AiUploadTaskState.Interrupted(
                            taskId,
                            AiAudioUploadStage.CreatingJob,
                            recoverable = true,
                            needsVerification = true,
                        )
                        persistLocked(record)
                        publishLocked()
                        return@withLock false
                    }
                    persistLocked(record)
                    publishLocked()
                    true
                }
                if (!proceed) return@launch
            }
            delay(stepDelayMs)
            mutex.withLock {
                val record = records[taskId] ?: return@withLock
                if (record.owner != activeScope() || record.state !is AiUploadTaskState.Working) return@withLock
                val key = record.createKey ?: "fake-create-$taskId".also { record.createKey = it }
                store.createKeysByTask.getOrPut(taskId) { ArrayList() }.add(key)
                if (unknownCreateOnce) {
                    unknownCreateOnce = false
                    record.job = null
                    record.createOutcomeUnknown = true
                    record.phase = FakeAiUploadStore.Phase.NeedsVerification
                    record.state = AiUploadTaskState.Interrupted(
                        taskId,
                        AiAudioUploadStage.CreatingJob,
                        recoverable = true,
                        needsVerification = true,
                    )
                    persistLocked(record)
                    publishLocked()
                    return@withLock
                }
                completeRecordLocked(record, resolvedSource)
            }
        }
    }

    private fun launchCreateVerification(taskId: String) {
        scope.launch {
            val self = kotlin.coroutines.coroutineContext[Job]
            mutex.withLock {
                val record = records[taskId]
                if (record != null && record.state is AiUploadTaskState.Working) record.job = self
            }
            delay(stepDelayMs)
            val resolvedSource = resolveSource(taskId)
            mutex.withLock {
                val record = records[taskId] ?: return@withLock
                if (record.owner != activeScope() ||
                    record.phase == FakeAiUploadStore.Phase.Cancelled ||
                    record.phase == FakeAiUploadStore.Phase.Completed
                ) return@withLock
                val key = record.createKey ?: "fake-create-$taskId".also { record.createKey = it }
                store.createKeysByTask.getOrPut(taskId) { ArrayList() }.add(key)
                completeRecordLocked(record, resolvedSource)
            }
        }
    }

    private suspend fun resolveSource(taskId: String): AiSourceIdentity? {
        val resolver = sourceForAsset ?: return null
        val assetId = mutex.withLock { records[taskId]?.request?.assetId } ?: return null
        return resolver(assetId)
    }

    private fun completeRecordLocked(record: TaskRecord, source: AiSourceIdentity? = null) {
        if (record.jobId == null) {
            val assigned = jobId
            record.jobId = assigned
            store.createdJobs.add(assigned)
            if (source != null) sourceRegistry.record(record.owner, assigned, source)
        }
        record.job = null
        record.createOutcomeUnknown = false
        record.phase = FakeAiUploadStore.Phase.Completed
        record.state = AiUploadTaskState.Completed(record.taskId, record.jobId ?: jobId)
        persistLocked(record)
        publishLocked()
    }

    private data class StageStep(val stage: AiAudioUploadStage, val processedBytes: Long?)

    companion object {
        const val ERROR_NOT_AUTHENTICATED = "not_authenticated"
        const val DEFAULT_AUDIO_BYTES = 12_000_000L
        const val DEFAULT_STEP_DELAY_MS = 120L
    }
}
