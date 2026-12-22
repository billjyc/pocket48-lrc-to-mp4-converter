package com.pockt48.lrc_to_cc_video.ui.taskcenter

import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow

/**
 * D3-05/06/07 跨页面动作：任务中心只描述并校验动作，真正执行交由各业务宿主。
 * 不包含可执行命令、媒体内容或账号令牌，只保留重新校验所需的真实任务引用。
 */
internal enum class TaskDetailAction {
    OpenResult,
    OpenProject,
    OpenSource,
    VerifyRequest,
    Recheck,
    Retry,
    ResumeDownload,
}

internal data class TaskActionRequest(
    val key: TaskKey,
    val action: TaskDetailAction,
    val version: Long,
    val target: TaskResultRef? = null,
    val childItemId: String? = null,
)

internal object TaskActionRules {
    private val unknownCodes = setOf("export_result_unknown", "create_outcome_unknown")

    fun detailActionOf(action: TaskAction): TaskDetailAction? = when (action) {
        TaskAction.OpenResult -> TaskDetailAction.OpenResult
        TaskAction.OpenProject -> TaskDetailAction.OpenProject
        TaskAction.OpenSource -> TaskDetailAction.OpenSource
        TaskAction.VerifyRequest -> TaskDetailAction.VerifyRequest
        TaskAction.Recheck -> TaskDetailAction.Recheck
        TaskAction.Retry -> TaskDetailAction.Retry
        TaskAction.Resume -> TaskDetailAction.ResumeDownload
        TaskAction.Cancel -> null
    }

    private fun taskActionOf(action: TaskDetailAction): TaskAction = when (action) {
        TaskDetailAction.OpenResult -> TaskAction.OpenResult
        TaskDetailAction.OpenProject -> TaskAction.OpenProject
        TaskDetailAction.OpenSource -> TaskAction.OpenSource
        TaskDetailAction.VerifyRequest -> TaskAction.VerifyRequest
        TaskDetailAction.Recheck -> TaskAction.Recheck
        TaskDetailAction.Retry -> TaskAction.Retry
        TaskDetailAction.ResumeDownload -> TaskAction.Resume
    }

    /**
     * 执行前按当前权威行重新校验：任务仍存在、版本未回退、动作仍被来源允许。
     * 未知发布结果只允许核对，禁止通过旧快照直接重试或重做。
     */
    fun allows(current: TaskRow?, request: TaskActionRequest): Boolean {
        if (current == null || current.key != request.key) return false
        if (current.version < request.version) return false
        val action = taskActionOf(request.action)
        val reasonCode = current.reason?.code
        if (request.action == TaskDetailAction.Retry && reasonCode in unknownCodes) return false
        if (request.action == TaskDetailAction.Retry && current.bucket == TaskBucket.Finished) return false
        if (request.childItemId != null) {
            val child = current.children.firstOrNull { it.itemId == request.childItemId } ?: return false
            if (request.action == TaskDetailAction.Retry && child.reason?.code in unknownCodes) return false
            return action in child.actions
        }
        return action in current.actions
    }

    /** 首页最多两条需要关注的任务动态：仅活动/待处理，按中心排序规则去重。 */
    fun homeHighlights(rows: List<TaskRow>, limit: Int = 2): List<TaskRow> =
        TaskCenterRules.order(
            rows.filter { it.bucket == TaskBucket.Active || it.bucket == TaskBucket.Pending },
        ).distinctBy { it.key }.take(limit)
}
