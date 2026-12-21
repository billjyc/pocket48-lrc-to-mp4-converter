package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportTaskReconciliation
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlinx.coroutines.flow.StateFlow

internal sealed interface CommentSource {
    data class Link(val address: String) : CommentSource
    data class File(val uri: String) : CommentSource
    data class VideoProject(val projectId: String) : CommentSource
}

internal data class ImportedComments(val name: String, val document: LrcDocument, val sourceText: String? = null)

internal sealed interface ImportProgress {
    data class Reading(val percent: Int? = null) : ImportProgress
    data object Parsing : ImportProgress
}

internal interface CommentRepository {
    suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit = {}): ImportedComments
}

internal interface StyleRepository {
    /** 旧版最后一次使用的样式；从未保存过旧设置时返回 null。 */
    suspend fun read(): VideoStyle?
}

internal interface ExportRepository {
    val state: StateFlow<ExportState>
    suspend fun restore()
    suspend fun submit(plan: ExportPlan)
    fun cancel(id: String)

    /**
     * 按任务 ID 核对持久化导出日志与发布记录，返回确定终态或 null（无法确认/未启动）。
     * 保留该兼容入口；需要区分「确定未发布」与「状态未知」时使用 [reconcileTaskStatus]。
     */
    suspend fun reconcileTask(taskId: String): ExportState? = null

    /**
     * 显式对账结果：区分已发布、确定未发布与状态未知；状态未知时禁止开放重试。
     * 默认兼容仅实现 [reconcileTask] 的数据源，null 映射为 [ExportTaskReconciliation.Unknown]。
     */
    suspend fun reconcileTaskStatus(taskId: String): ExportTaskReconciliation =
        when (val state = reconcileTask(taskId)) {
            is ExportState.Saved -> ExportTaskReconciliation.Published(state)
            is ExportState.Failed,
            is ExportState.Cancelled,
            is ExportState.Interrupted -> ExportTaskReconciliation.NotPublished(state)
            else -> ExportTaskReconciliation.Unknown
        }

    /** 清理解析完成的任务关联记录；默认无操作。 */
    suspend fun clearTaskRecord(taskId: String) {}
}
