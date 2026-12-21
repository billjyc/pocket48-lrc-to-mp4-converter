package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import kotlinx.coroutines.flow.StateFlow

internal sealed interface AiClipQueueLoad {
    data class Found(val queue: AiClipExportQueue) : AiClipQueueLoad

    data object Missing : AiClipQueueLoad

    data object Unreadable : AiClipQueueLoad
}

internal data class AiClipQueueListResult(
    val queues: List<AiClipExportQueue> = emptyList(),
    val unreadable: List<String> = emptyList(),
)

/** 高光批量导出队列持久化：按账号作用域隔离，失败/取消/成功状态可跨进程恢复。 */
internal interface AiClipQueueStore {
    suspend fun load(scope: AiAccountScope, jobId: String): AiClipQueueLoad

    suspend fun save(scope: AiAccountScope, queue: AiClipExportQueue)

    /** D3-02 只读枚举当前账号导出队列；不触发恢复、重试或导出。 */
    suspend fun listReadOnly(scope: AiAccountScope): AiClipQueueListResult = AiClipQueueListResult()
}

/**
 * AI-03 批量本地导出契约：复用现有 ExportRepository（ExportCoordinator/ExportService/产物验证/相册发布），
 * 串行提交每个片段的独立 ExportPlan；不并发抢占编码器、不绕过授权与验证门禁。
 */
internal interface AiClipExports {
    /** 当前展示作用域的队列状态；null 表示当前账号/任务尚无导出队列。 */
    val state: StateFlow<AiClipExportQueue?>

    suspend fun restore(scope: AiAccountScope, jobId: String)

    /** 构建片段计划并预检授权/警告，用于批量确认页展示；不启动导出。 */
    suspend fun prepare(scope: AiAccountScope, jobId: String, clips: List<AiClipSnapshot>): AiClipExportPreparation

    /** 持久化队列并串行启动导出；[acceptWarning] 表示用户已确认 AllowWithWarning 警告。 */
    suspend fun start(scope: AiAccountScope, jobId: String, clips: List<AiClipSnapshot>, acceptWarning: Boolean)

    /** 取消当前正在导出的片段并取消剩余待导出片段；已成功片段不受影响。 */
    suspend fun cancel()

    /** 重试失败片段（null 表示全部可重试失败项）；已成功片段永不重复导出。 */
    suspend fun retry(clipId: String?)
}
