package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** D3-07：创建结果未知时，AI 页面必须先展示说明并等待用户确认，不能把核验做成自动重提。 */
class D3AiRecoveryUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun transferScreenShowsVerifyActionAndExplicitCostConfirmationDialog() {
        val events = mutableListOf<AiEvent>()
        val unknown = AiUploadTaskState.Interrupted(
            taskId = "task-1",
            stage = AiAudioUploadStage.CreatingJob,
            recoverable = true,
            needsVerification = true,
        )
        var state by mutableStateOf(
            AiTestStates.baseState(loggedIn = true).copy(
                screen = AiScreen.Transfer,
                job = AiJobUi(uploadTaskId = "task-1", uploadTask = unknown),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithText("AI 提交结果未知").assertExists()
        compose.onNodeWithTag("ai-transfer-verify-original").performScrollTo().performClick()
        assertTrue(events.lastOrNull() == AiEvent.RetryLocalUpload)
        // 点击后仅请求确认；确认前没有产生任何核验或提交事件。
        assertFalse(events.contains(AiEvent.ConfirmVerifyOriginalRequest))

        compose.runOnIdle {
            state = state.copy(job = state.job.copy(showVerifyOriginalDialog = true))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-verify-confirm").assertExists()
        compose.onNodeWithText("可能完成一次分析并产生费用", substring = true).assertExists()
        compose.onNodeWithTag("ai-verify-confirm").performClick()
        assertTrue(events.lastOrNull() == AiEvent.ConfirmVerifyOriginalRequest)

        compose.runOnIdle {
            state = state.copy(job = state.job.copy(verifyingOriginal = true, showVerifyOriginalDialog = false))
        }
        compose.waitForIdle()
        compose.onNodeWithText("正在核验原请求…").assertExists()
    }

    @Test
    fun transferScreenPendingCreateUsesCostConfirmationBeforeContinuing() {
        val events = mutableListOf<AiEvent>()
        val pendingCreate = AiUploadTaskState.Interrupted(
            taskId = "task-2",
            stage = AiAudioUploadStage.CreatingJob,
            recoverable = true,
            needsVerification = false,
        )
        var state by mutableStateOf(
            AiTestStates.baseState(loggedIn = true).copy(
                screen = AiScreen.Transfer,
                job = AiJobUi(uploadTaskId = "task-2", uploadTask = pendingCreate),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithText("继续创建分析任务").assertExists()
        compose.onNodeWithTag("ai-transfer-pending-create").performScrollTo().performClick()
        assertTrue(events.lastOrNull() == AiEvent.RetryLocalUpload)
        // 仅点击不直接恢复或提交，弹窗确认后才允许继续。
        assertFalse(events.contains(AiEvent.ConfirmVerifyOriginalRequest))

        compose.runOnIdle {
            state = state.copy(job = state.job.copy(showVerifyOriginalDialog = true))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-verify-confirm").assertExists()
        assertTrue(
            compose.onAllNodesWithText("可能产生分析费用", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithTag("ai-verify-confirm").performClick()
        assertTrue(events.lastOrNull() == AiEvent.ConfirmVerifyOriginalRequest)
    }
}
