package com.pockt48.lrc_to_cc_video.ui.editor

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
