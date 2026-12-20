package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelinkSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rendersDesignCopyAndDispatchesSelectAndDismiss() {
        var selected = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                RelinkSheet(
                    state = EditorRelinkUi(
                        videoName = "海边日落.mp4",
                        durationMs = 1_816_000L,
                        widthPx = 1920,
                        heightPx = 1080,
                        clipCount = 3,
                    ),
                    onSelectOriginal = { selected += 1 },
                    onDismiss = { dismissed += 1 },
                )
            }
        }

        compose.onNodeWithTag("video-relink-sheet").assertIsDisplayed()
        compose.onNodeWithText("恢复关联").assertIsDisplayed()
        compose.onNodeWithText("原视频的读取权限已失效。重新选择原片后，将核对文件信息，保留已调整的片段。")
            .assertIsDisplayed()
        compose.onNodeWithText("海边日落.mp4").assertIsDisplayed()
        compose.onNodeWithText("30:16 · 1920 × 1080 · 3 个片段").assertIsDisplayed()
        compose.onNodeWithTag("video-relink-select").assertIsEnabled().performClick()
        compose.onNodeWithTag("video-relink-later").assertIsEnabled().performClick()
        compose.onNodeWithTag("video-relink-close").performClick()

        assertEquals(1, selected)
        assertEquals(2, dismissed)
    }

    @Test
    fun showsInlineErrorAndDisablesSelectionWhileVerifying() {
        compose.setContent {
            MaterialTheme {
                RelinkSheet(
                    state = EditorRelinkUi(
                        videoName = "海边日落.mp4",
                        clipCount = 3,
                        busy = true,
                        error = "原片指纹不匹配，无法恢复关联；已保留原关联与编辑内容",
                    ),
                    onSelectOriginal = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("正在校验原片…").assertIsDisplayed()
        compose.onNodeWithTag("video-relink-select").assertIsNotEnabled()
        compose.onNodeWithTag("video-relink-error").assertIsDisplayed()
        compose.onNodeWithText("3 个片段").assertIsDisplayed()
    }
}
