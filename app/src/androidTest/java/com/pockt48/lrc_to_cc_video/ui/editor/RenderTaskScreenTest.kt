package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.View
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RenderTaskScreenTest {
    @get:Rule
    val compose = createComposeRule()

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
        val backgroundMessage = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.phase8_background_task)
        compose.onNodeWithText(backgroundMessage).assertExists()
        compose.runOnIdle {
            assertTrue(view.keepScreenOn)
            showing.value = false
        }
        compose.runOnIdle { assertFalse(view.keepScreenOn) }
    }
}
