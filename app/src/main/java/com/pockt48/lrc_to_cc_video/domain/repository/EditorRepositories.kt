package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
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
     * 按任务 ID 核对持久化导出日志与发布记录，返回确定终态或 null（未知/未启动）。
     * 批量队列恢复使用该接口避免仅依赖全局 StateFlow 的最新状态。
     */
    suspend fun reconcileTask(taskId: String): com.pockt48.lrc_to_cc_video.domain.model.ExportState? = null

    /** 清理解析完成的任务关联记录；默认无操作。 */
    suspend fun clearTaskRecord(taskId: String) {}
}
