package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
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
 * AI-02 阶段使用的离线模拟上传实现，仅在 Debug/Fake 装配下绑定。
 *
 * 与生产 [com.pockt48.lrc_to_cc_video.data.ai.upload.AiAudioUploadCoordinator] 保持同一契约语义：
 * 默认按「账号 + 素材 + 请求快照」去重，只有显式 [forceNew] 才创建新任务；状态按账号隔离，
 * 退出或切换账号后旧账号任务不可见且不再发布更新。不进行真实提取、网络或 OSS 调用。
 */
internal class FakeAiAudioUploads(
    private val repository: AiRepository,
    private val scope: CoroutineScope,
    private val stepDelayMs: Long = DEFAULT_STEP_DELAY_MS,
    private val jobId: String = "job_demo",
    private val simulatedAudioBytes: Long = DEFAULT_AUDIO_BYTES,
    private val keyGenerator: () -> String = { UUID.randomUUID().toString() },
) : AiAudioUploads {
    private data class TaskRecord(
        val taskId: String,
        val owner: AiAccountScope,
        val request: AiAudioUploadRequest,
        var state: AiUploadTaskState,
        var job: Job? = null,
    )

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
        val record = mutex.withLock {
            if (!forceNew) {
                val reusable = records.values.firstOrNull { existing ->
                    existing.owner == active &&
                        existing.request == request &&
                        (existing.state is AiUploadTaskState.Working ||
                            existing.state is AiUploadTaskState.Completed ||
                            existing.state is AiUploadTaskState.Interrupted)
                }
                if (reusable != null) {
                    publishLocked()
                    return@withLock reusable to false
                }
            }
            val taskId = keyGenerator()
            val created = TaskRecord(
                taskId = taskId,
                owner = active,
                request = request,
                state = AiUploadTaskState.Working(taskId, AiAudioUploadStage.Extracting),
            )
            records[taskId] = created
            publishLocked()
            created to true
        }
        val (task, created) = record
        if (created) launchPipeline(task.taskId)
        val current = mutex.withLock { records[task.taskId]?.state } ?: task.state
        return AiUploadTaskStart.Started(task.taskId, current)
    }

    override suspend fun restore(): List<AiUploadTaskState> {
        syncVisibleScope()
        return mutex.withLock {
            publishLocked()
            records.values.filter { it.owner == activeScope() }.map { it.state }
        }
    }

    override suspend fun resume(taskId: String): Boolean {
        val record = mutex.withLock {
            val active = activeScope() ?: return@withLock null
            val existing = records[taskId] ?: return@withLock null
            if (existing.owner != active || existing.state !is AiUploadTaskState.Interrupted) return@withLock null
            existing.state = AiUploadTaskState.Working(taskId, AiAudioUploadStage.Extracting)
            publishLocked()
            existing
        } ?: return false
        launchPipeline(record.taskId)
        return true
    }

    override suspend fun cancel(taskId: String) {
        mutex.withLock {
            val active = activeScope() ?: return@withLock
            val existing = records[taskId] ?: return@withLock
            if (existing.owner != active) return@withLock
            if (existing.state is AiUploadTaskState.Working) {
                existing.job?.cancel()
                existing.job = null
                existing.state = AiUploadTaskState.Cancelled(taskId)
            }
            publishLocked()
        }
    }

    /** 仅测试或 Fake 控制使用：返回当前账号可见的全部任务状态。 */
    internal suspend fun visibleTasks(): List<AiUploadTaskState> = restore()

    private fun activeScope(): AiAccountScope? =
        (repository.session.value as? AiSessionState.Active)?.scope

    private suspend fun syncVisibleScope() {
        mutex.withLock {
            val active = activeScope()
            for (record in records.values) {
                if (record.owner != active && record.state is AiUploadTaskState.Working) {
                    record.job?.cancel()
                    record.job = null
                    record.state = AiUploadTaskState.Cancelled(record.taskId)
                }
            }
            publishLocked()
        }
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
                val stillActive = mutex.withLock {
                    val record = records[taskId] ?: return@withLock false
                    if (record.owner != activeScope() || record.state !is AiUploadTaskState.Working) return@withLock false
                    record.state = AiUploadTaskState.Working(
                        taskId = taskId,
                        stage = step.stage,
                        processedBytes = step.processedBytes ?: 0L,
                        totalBytes = if (step.stage == AiAudioUploadStage.Uploading ||
                            step.stage == AiAudioUploadStage.Verifying ||
                            step.stage == AiAudioUploadStage.CreatingJob
                        ) totalBytes else null,
                    )
                    publishLocked()
                    true
                }
                if (!stillActive) return@launch
            }
            delay(stepDelayMs)
            mutex.withLock {
                val record = records[taskId] ?: return@withLock
                if (record.owner != activeScope() || record.state !is AiUploadTaskState.Working) return@withLock
                record.job = null
                record.state = AiUploadTaskState.Completed(taskId, jobId)
                publishLocked()
            }
        }
    }

    private data class StageStep(val stage: AiAudioUploadStage, val processedBytes: Long?)

    companion object {
        const val ERROR_NOT_AUTHENTICATED = "not_authenticated"
        const val DEFAULT_AUDIO_BYTES = 12_000_000L
        const val DEFAULT_STEP_DELAY_MS = 120L
    }
}
