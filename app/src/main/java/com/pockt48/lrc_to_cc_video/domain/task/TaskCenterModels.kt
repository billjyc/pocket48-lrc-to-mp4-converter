package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import kotlinx.coroutines.flow.Flow

/** D3-02 统一任务只读模型：仅描述真实来源状态，不创建/重试/提交任何业务任务。 */
internal sealed interface TaskOwner {
    data object Device : TaskOwner
    data class Ai(val scope: AiAccountScope) : TaskOwner
}

internal enum class TaskKind {
    ReplayDownload,
    SingleExport,
    ProjectBatchExport,
    AiAudioUpload,
    AiCloudAnalysis,
    AiClipExport,
}

internal data class TaskKey(
    val owner: TaskOwner,
    val kind: TaskKind,
    val sourceId: String,
)

internal data class TaskStage(
    val kind: TaskKind,
    val code: String,
)

internal enum class TaskBucket { Active, Pending, Finished }

internal sealed interface TaskProgress {
    data class Determinate(val percent: Int, val estimated: Boolean = false) : TaskProgress
    data class Count(val current: Long, val total: Long) : TaskProgress
    data object Unknown : TaskProgress
}

internal enum class TaskFreshness { Live, Cached, Stale, Offline }

internal data class TaskReason(
    val code: String,
    val message: String? = null,
    val retryable: Boolean? = null,
)

internal enum class TaskResultKind { ReplayAsset, VideoFile, AiResult, ClipFile }

internal data class TaskResultRef(
    val kind: TaskResultKind,
    val id: String,
    val uri: String? = null,
    val version: Long? = null,
    val available: Boolean? = null,
)

/** 只读动作描述；真正执行始终回到各业务宿主，任务中心不直接触发导出/上传/付费重试。 */
internal enum class TaskAction {
    OpenSource,
    OpenProject,
    OpenResult,
    Cancel,
    Resume,
    Recheck,
    Retry,
    VerifyRequest,
}

internal data class TaskChild(
    val itemId: String,
    val title: String,
    val stage: TaskStage,
    val bucket: TaskBucket,
    val progress: TaskProgress? = null,
    val updatedAtMs: Long? = null,
    val reason: TaskReason? = null,
    val target: TaskResultRef? = null,
    val actions: Set<TaskAction> = emptySet(),
    val version: Long = 0L,
)

internal data class TaskRow(
    val key: TaskKey,
    val projectId: String?,
    val title: String?,
    val stage: TaskStage,
    val bucket: TaskBucket,
    val progress: TaskProgress? = null,
    val updatedAtMs: Long? = null,
    val freshness: TaskFreshness = TaskFreshness.Live,
    val reason: TaskReason? = null,
    val target: TaskResultRef? = null,
    val actions: Set<TaskAction> = emptySet(),
    val version: Long = 0L,
    val children: List<TaskChild> = emptyList(),
    /** 仅用于跨页定位原业务任务；来自真实来源字段，不参与去重键。 */
    val sourceTaskId: String? = null,
    /** 云端 AI 分析或片段导出绑定的真实 jobId；无绑定为 null。 */
    val sourceJobId: String? = null,
)

internal enum class TaskSourceId { ReplayDownloads, SingleExport, ProjectBatches, AiTasks, AiClipExports }

internal data class TaskSourceFailure(
    val source: TaskSourceId,
    val code: String,
    val message: String? = null,
)

internal data class TaskSourceSlice(
    val source: TaskSourceId,
    val owner: TaskOwner,
    val generation: Long,
    val rows: List<TaskRow> = emptyList(),
    val failures: List<TaskSourceFailure> = emptyList(),
    val loading: Boolean = false,
    val offline: Boolean = false,
    val version: Long = 0L,
)

internal data class TaskCenterSnapshot(
    val aiScope: AiAccountScope? = null,
    val rows: List<TaskRow> = emptyList(),
    val sourceErrors: List<TaskSourceFailure> = emptyList(),
    val loading: Boolean = false,
    val offline: Boolean = false,
    val generation: Long = 0L,
) {
    val activeRows: List<TaskRow> get() = rows.filter { it.bucket == TaskBucket.Active }
    val pendingRows: List<TaskRow> get() = rows.filter { it.bucket == TaskBucket.Pending }
    val finishedRows: List<TaskRow> get() = rows.filter { it.bucket == TaskBucket.Finished }
}

/** 账号会话只读视图：仅在 Active 时暴露当前作用域；退出/过期/未登录均为 null。 */
internal interface TaskCenterSession {
    val activeScope: Flow<AiAccountScope?>
}

/** D3-04 任务中心只读账号会话状态：仅用于账号提示与旧账号派生状态清理，不触发任何账号操作。 */
internal interface TaskCenterAccountSession {
    val state: Flow<AiSessionState>
}

/** 单个来源的只读订阅；实现不得调用 submit/restore/retry/upload/encode。 */
internal interface TaskCenterSource {
    val id: TaskSourceId
    fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice>
}
