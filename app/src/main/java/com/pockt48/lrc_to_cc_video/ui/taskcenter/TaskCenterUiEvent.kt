package com.pockt48.lrc_to_cc_video.ui.taskcenter

import com.pockt48.lrc_to_cc_video.domain.task.TaskKey

/** D3-04 任务中心界面事件：仅改变筛选与只读详情选择，不触发导出/AI 业务操作。 */
internal sealed interface TaskCenterUiEvent {
    data class SelectFilter(val filter: TaskCenterFilter) : TaskCenterUiEvent

    data class OpenTask(val key: TaskKey) : TaskCenterUiEvent

    data object CloseTask : TaskCenterUiEvent
}
