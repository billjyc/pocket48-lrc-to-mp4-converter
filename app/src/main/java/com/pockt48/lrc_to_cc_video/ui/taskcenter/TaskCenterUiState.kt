package com.pockt48.lrc_to_cc_video.ui.taskcenter

import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure

internal enum class TaskCenterFilter { All, Active, Pending, Finished }

internal enum class TaskCenterAccountUi { Unknown, Active, Expired, LoggedOut }

internal enum class TaskCenterRowStatus { Verification, VerifyRequest, Active, Pending, Finished }

internal enum class TaskSortGroup { Verification, Active, Pending, Finished }

internal data class TaskCenterUiState(
    val filter: TaskCenterFilter = TaskCenterFilter.All,
    val allRows: List<TaskRow> = emptyList(),
    val rows: List<TaskRow> = emptyList(),
    val loading: Boolean = true,
    val offline: Boolean = false,
    val sourceErrors: List<TaskSourceFailure> = emptyList(),
    val account: TaskCenterAccountUi = TaskCenterAccountUi.Unknown,
    val selectedKey: TaskKey? = null,
    val selectedTask: TaskRow? = null,
    val selectedMissing: Boolean = false,
) {
    val hasSourceFailure: Boolean get() = sourceErrors.isNotEmpty()
    val showInitialLoading: Boolean get() = loading && allRows.isEmpty()
    val showEmpty: Boolean get() = !loading && allRows.isEmpty() && sourceErrors.isEmpty() && !offline
    val showFilterEmpty: Boolean get() = !loading && allRows.isNotEmpty() && rows.isEmpty()
}

/**
 * D3-04 纯展示规则：
 * - 待核对/待核验优先，其次进行中、其他待处理、已结束；
 * - 同组仅按任务有效更新时间倒序，不使用实时进度心跳作为排序依据；
 * - 筛选只按真实任务分组过滤，不改写业务状态。
 */
internal object TaskCenterRules {
    fun statusOf(row: TaskRow): TaskCenterRowStatus {
        val code = row.reason?.code
        return when {
            row.bucket == TaskBucket.Active -> TaskCenterRowStatus.Active
            row.bucket == TaskBucket.Finished -> TaskCenterRowStatus.Finished
            TaskAction.VerifyRequest in row.actions || code == "create_outcome_unknown" ||
                code?.contains("verif", ignoreCase = true) == true -> TaskCenterRowStatus.VerifyRequest
            TaskAction.Recheck in row.actions || code == "export_result_unknown" ->
                TaskCenterRowStatus.Verification
            else -> TaskCenterRowStatus.Pending
        }
    }

    fun isVerification(row: TaskRow): Boolean = when (statusOf(row)) {
        TaskCenterRowStatus.Verification, TaskCenterRowStatus.VerifyRequest -> true
        else -> false
    }

    fun sortGroup(row: TaskRow): TaskSortGroup = when {
        row.bucket == TaskBucket.Pending && isVerification(row) -> TaskSortGroup.Verification
        row.bucket == TaskBucket.Active -> TaskSortGroup.Active
        row.bucket == TaskBucket.Pending -> TaskSortGroup.Pending
        else -> TaskSortGroup.Finished
    }

    fun order(rows: List<TaskRow>): List<TaskRow> = rows.sortedWith(
        compareBy<TaskRow> { sortGroup(it).ordinal }
            .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
            .thenBy { it.key.owner.toString() }
            .thenBy { it.key.kind.ordinal }
            .thenBy { it.key.sourceId },
    )

    fun filter(rows: List<TaskRow>, filter: TaskCenterFilter): List<TaskRow> = when (filter) {
        TaskCenterFilter.All -> rows
        TaskCenterFilter.Active -> rows.filter { it.bucket == TaskBucket.Active }
        TaskCenterFilter.Pending -> rows.filter { it.bucket == TaskBucket.Pending }
        TaskCenterFilter.Finished -> rows.filter { it.bucket == TaskBucket.Finished }
    }
}

internal val TaskCenterUiState.shouldLeaveDetail: Boolean
    get() = !loading && selectedKey == null
