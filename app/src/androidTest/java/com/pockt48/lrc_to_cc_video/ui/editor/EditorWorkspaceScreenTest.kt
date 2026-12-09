package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EditorWorkspaceScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun monitorStaysVisibleAndToolChangesPreservePlayback() {
        val timeline = listOf(Comment(1_000, "甲", "演示"))
        val editor = mutableStateOf(EditorUiState(
            ready = true,
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
        ))
        val playback = EditorPlayback(mutableFloatStateOf(1700f))
        var starts = 0
        compose.setContent {
            EditorWorkspaceScreen(
                state = editor.value,
                createPreview = { _, _ -> PreviewPainter { PreviewFrame { _, _ -> } } },
                playback = playback,
                onEvent = { event ->
                    if (event is EditorUiEvent.PaletteChanged) {
                        val old = editor.value
                        editor.value = old.copy(style = old.style.copy(nickname = event.nickname, bodyColor = event.body))
                    }
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> error("Unexpected image request") },
                outputChoices = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), setOf(VideoSize.MEDIUM)),
                onOutputRequest = {},
                onGenerate = { starts++ },
                onFullscreen = {},
            )
        }

        compose.onNodeWithText("暖金奶油").performClick()
        compose.runOnIdle {
            assertEquals(0xffffd477.toInt(), editor.value.style.nickname)
            assertEquals(0xfffff3de.toInt(), editor.value.style.bodyColor)
            assertEquals(1700f, playback.timeMs(), 0f)
        }
        compose.onNodeWithText("自定义样式").performScrollTo().performClick()
        compose.onNodeWithText("字体").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()

        compose.onNodeWithContentDescription("导出设置").performClick()
        compose.onNodeWithText("帧率").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, starts) }
        compose.onNodeWithContentDescription("开始导出").performClick()
        compose.runOnIdle { assertEquals(1, starts) }

        compose.onNodeWithText("布局").performClick()
        compose.onNodeWithText("弹幕展示区域").assertIsDisplayed()
        compose.onNodeWithContentDescription("调整参数面板高度").performClick().performClick()
        compose.onNodeWithTag("editor-parameters").assertDoesNotExist()
        compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()
        compose.onNodeWithText("样式").performClick()
        compose.onNodeWithText("字体").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1700f, playback.timeMs(), 0f) }
    }
}
