package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.OpenTarget
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import java.util.UUID

/**
 * AI 页面返回规则：#101 后 AI 结果/进度变化不再自动切换页面或项目。
 * 只有用户显式打开 AI 页面并退出到根节点（AiScreen 为 null）时才回到编辑器。
 */
internal object EditorAiReturnRule {
    fun shouldReturnToWorkspace(
        pageIsAi: Boolean,
        openedExplicitly: Boolean,
        aiScreenPresent: Boolean,
    ): Boolean = pageIsAi && openedExplicitly && !aiScreenPresent
}

/**
 * AI 导航约束：
 * - 仅当存在明确目的页（非空 AiScreen 或可恢复任务）时才进入 AI 工作台，避免无任务时闪退；
 * - 首页每次主动打开历史任务都生成独立 requestId，同一事件跨重建仍由 ViewModel 去重。
 */
internal object EditorAiNavigation {
    fun canEnterWorkspace(state: AiWorkspaceUiState): Boolean =
        state.screen != null || state.hasJobState

    fun newHistoryRequestId(): String = "ai-history:${UUID.randomUUID()}"

    fun historyTarget(state: AiWorkspaceUiState, requestId: String): OpenTarget? {
        val projectId = state.projectId ?: return null
        return OpenTarget(
            projectId = projectId,
            panel = Panel.Ai,
            jobId = state.job.jobId,
            requestId = requestId,
        )
    }
}
