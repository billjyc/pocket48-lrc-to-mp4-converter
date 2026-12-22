package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class RenderTaskScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun projectExportValidationFailureIsVisibleOnRenderPage() {
        compose.setContent {
            RenderTaskScreen(
                state = EditorUiState(
                    ready = true,
                    projectExportError = "项目保存的输出帧率无效，请重新选择帧率后再导出",
                ),
                onBack = {},
                onHome = {},
                onRetry = {},
                onCancel = {},
            )
        }
        compose.onNodeWithText("项目保存的输出帧率无效，请重新选择帧率后再导出").assertExists()
    }

    @Test
    fun renderPageKeepsScreenOnAndRestoresItWhenLeaving() {
        val showing = mutableStateOf(false)
        lateinit var view: View
        compose.setContent {
            val currentView = LocalView.current
            SideEffect { view = currentView }
            if (showing.value) {
                RenderTaskScreen(
                    state = EditorUiState(export = ExportState.Working("test")),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        compose.runOnIdle {
            assertFalse(view.keepScreenOn)
            showing.value = true
        }
        val foregroundNotice = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.d3_export_foreground_notice)
        compose.onNodeWithText(foregroundNotice).assertExists()
        compose.runOnIdle {
            assertTrue(view.keepScreenOn)
            showing.value = false
        }
        compose.runOnIdle { assertFalse(view.keepScreenOn) }
    }

    @Test
    fun runningExportBlocksHomeAndCancelRequiresConfirmationThenWaitsForStop() {
        val cancelled = mutableListOf<String>()
        val state = mutableStateOf<ExportState>(ExportState.Working("task-1", progress = 42))
        var backClicks = 0
        compose.setContent {
            RenderTaskScreen(
                state = EditorUiState(export = state.value),
                onBack = { backClicks++ },
                onHome = { error("运行中不允许直接返回首页") },
                onRetry = {},
                onCancel = { cancelled += it },
            )
        }
        compose.waitForIdle()
        // 运行中不提供返回首页入口，只提供取消导出按钮。
        compose.onNodeWithText("返回首页").assertDoesNotExist()
        // 顶部返回运行中不直接离开，而是打开取消确认；继续导出保留同一任务。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithTag("export.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.cancel.continue").performClick()
        assertTrue(cancelled.isEmpty())
        assertEquals(0, backClicks)
        // 系统返回键与顶部返回一致：打开取消确认而不是退出界面。
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("export.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.cancel.continue").performClick()
        assertEquals(0, backClicks)
        assertTrue(cancelled.isEmpty())
        compose.onNodeWithTag("export.cancel").performClick()
        compose.onNodeWithTag("export.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.cancel.confirm").performClick()
        assertEquals(listOf("task-1"), cancelled)
        // 等待真实停止期间禁用重复取消。
        compose.onNodeWithTag("export.cancel").assertIsNotEnabled()
        assertEquals(listOf("task-1"), cancelled)
        // 真实终态到达后才释放界面，不提前退出。
        compose.runOnIdle { state.value = ExportState.Cancelled("task-1") }
        compose.waitForIdle()
        compose.onNodeWithText("已取消生成").assertExists()
    }

    @Test
    fun finalizingAndSavingStagesKeepCancelConfirmationAndOldCancelStateDoesNotLeak() {
        val cancelled = mutableListOf<String>()
        val state = mutableStateOf<ExportState>(
            ExportState.Working("task-1", progress = 99, stage = ExportStage.Finalizing),
        )
        compose.setContent {
            RenderTaskScreen(
                state = EditorUiState(export = state.value),
                onBack = {},
                onHome = {},
                onRetry = {},
                onCancel = { cancelled += it },
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("export.stage").assertExists()
        compose.onNodeWithTag("export.cancel").performClick()
        compose.onNodeWithTag("export.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.cancel.continue").performClick()
        assertTrue("继续导出不得取消任务", cancelled.isEmpty())

        // 发布阶段（Saving）取消同样走确认与真实停止回执，不提前退出。
        compose.runOnIdle {
            state.value = ExportState.Working("task-1", progress = 99, stage = ExportStage.Saving)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("export.cancel").performClick()
        compose.onNodeWithTag("export.cancel.confirm").performClick()
        assertEquals(listOf("task-1"), cancelled)
        compose.onNodeWithTag("export.cancel").assertIsNotEnabled()

        // 旧任务终态后新任务开始：旧取消请求不得污染新任务的按钮与状态。
        compose.runOnIdle { state.value = ExportState.Cancelled("task-1") }
        compose.waitForIdle()
        compose.runOnIdle {
            state.value = ExportState.Working("task-2", progress = 1, stage = ExportStage.Initializing)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("export.cancel").assertExists()
        compose.onNodeWithText("取消导出").assertExists()
        compose.onNodeWithTag("export.cancel").performClick()
        compose.onNodeWithTag("export.cancel.confirm").performClick()
        assertEquals(listOf("task-1", "task-2"), cancelled)
    }
}
