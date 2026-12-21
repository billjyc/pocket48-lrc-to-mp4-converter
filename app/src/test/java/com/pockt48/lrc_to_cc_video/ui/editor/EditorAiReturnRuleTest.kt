package com.pockt48.lrc_to_cc_video.ui.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorAiReturnRuleTest {
    @Test
    fun lateAiResultWhileEditingOtherProjectNeverReturnsOrSwitchesPage() {
        // 用户正在 B 项目编辑，后台 A 任务结果到达（aiScreen 仍存在，page 不是 AI）。
        assertFalse(
            EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = false,
                openedExplicitly = true,
                aiScreenPresent = true,
            ),
        )
        assertFalse(
            EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = false,
                openedExplicitly = false,
                aiScreenPresent = true,
            ),
        )
    }

    @Test
    fun explicitAiPageStaysUntilUserClosesRootScreen() {
        assertFalse(
            EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = true,
                openedExplicitly = true,
                aiScreenPresent = true,
            ),
        )
        assertTrue(
            EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = true,
                openedExplicitly = true,
                aiScreenPresent = false,
            ),
        )
        // 未由用户显式打开的 AI 页面不自动返回。
        assertFalse(
            EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = true,
                openedExplicitly = false,
                aiScreenPresent = false,
            ),
        )
    }
}
