package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        var starts = 0
        compose.setContent {
            EditorWorkspaceScreen(
                state = editor.value,
                createPreview = { _, _ ->
                    PreviewPainter {
                        object : PreviewFrame {
                            override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                        }
                    }
                },
                playback = playback,
                onEvent = { event ->
                    val old = editor.value
                    when (event) {
                        is EditorUiEvent.TextStyleChanged -> editor.value = old.copy(style = old.style.copy(text = event.value))
                        is EditorUiEvent.StyleChanged -> editor.value = old.copy(style = event.value)
                        else -> Unit
                    }
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> error("Unexpected image request") },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), setOf(VideoSize.MEDIUM)),
                onOutputRequest = {},
                onGenerate = { starts++ },
                onFullscreen = {},
            )
        }

        compose.onNodeWithText("暖金奶油").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(0xffffd477.toInt(), editor.value.style.nickname)
            assertEquals(0xfffff3de.toInt(), editor.value.style.bodyColor)
            assertEquals(1_700_000L, playback.timeUs())
        }
        compose.onNodeWithText("字体").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()

        compose.onNodeWithContentDescription("导出设置").performClick()
        // 帧率同时出现在分辨率区与最终输出汇总，两处都要可见。
        assertEquals(2, compose.onAllNodesWithText("帧率").fetchSemanticsNodes().size)
        compose.onAllNodesWithText("帧率")[0].performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("导出模式").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("最终输出").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, starts) }
        // 无视频时默认纯弹幕，主按钮文案随模式变化。
        compose.onNodeWithContentDescription("导出弹幕视频").performClick()
        compose.runOnIdle { assertEquals(1, starts) }

        compose.onNodeWithText("画面").performClick()
        compose.onNodeWithText("布局").assertDoesNotExist()
        compose.onNodeWithText("绿幕").assertDoesNotExist()
        compose.onNodeWithText("蓝幕").assertDoesNotExist()
        compose.onNodeWithText("纯色").assertExists()
        compose.onNodeWithText("图片").assertExists()
        compose.onNodeWithText("弹幕展示区域").performScrollTo().performClick()
        compose.onNodeWithContentDescription("纯色画面与弹幕选区", substring = true).performTouchInput {
            swipe(center + Offset(-width * .22f, -width * .10f), center + Offset(width * .22f, width * .10f))
        }
        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle { assertNotEquals(NormalizedRect.Full, editor.value.style.solidRegion) }
        compose.onNodeWithContentDescription("调整参数面板高度").performClick().performClick()
        compose.onNodeWithTag("editor-parameters").assertDoesNotExist()
        compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()
        compose.onNodeWithText("样式").performClick()
        compose.onNodeWithText("字体").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1_700_000L, playback.timeUs()) }
    }
}
