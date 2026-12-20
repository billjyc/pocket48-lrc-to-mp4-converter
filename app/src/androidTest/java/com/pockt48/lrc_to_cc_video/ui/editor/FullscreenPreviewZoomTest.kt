package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FullscreenPreviewZoomTest {
    @get:Rule
    val compose = createComposeRule()

    private fun previewPainter() = PreviewPainter {
        object : PreviewFrame {
            override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
        }
    }

    private fun verifyZoomPanAndFitReset(size: VideoFrameSize, label: String) {
        val timeline = listOf(Comment(0L, "甲", "示例"))
        val state = EditorUiState(
            ready = true,
            sourceName = label,
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(size = size, durationMs = 10_000),
        )
        val playback = EditorPlayback(mutableLongStateOf(0L)).apply {
            simulate = true
            seek(2_500_000L)
        }
        var backs = 0
        compose.setContent {
            FullscreenEditorPreview(
                state = state,
                createPreview = { _, _ -> previewPainter() },
                playback = playback,
                onBack = { backs++ },
            )
        }
        compose.waitForIdle()
        val viewport = compose.onNodeWithTag("editor-preview-viewport")
        viewport.assertIsDisplayed()
        viewport.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "适屏"))
        compose.onNodeWithText("放大查看").assertIsDisplayed()
        compose.onNodeWithContentDescription("弹幕视频输出区域").assertIsDisplayed()

        compose.onNodeWithText("放大查看").performClick()
        compose.waitForIdle()
        viewport.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已放大"))
        compose.onNodeWithText("恢复适屏").assertIsDisplayed()

        viewport.performTouchInput {
            pinch(
                start0 = center - Offset(60f, 0f),
                end0 = center - Offset(140f, 0f),
                start1 = center + Offset(60f, 0f),
                end1 = center + Offset(140f, 0f),
            )
        }
        compose.waitForIdle()
        viewport.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已放大"))
        viewport.performTouchInput { swipe(center, center + Offset(30f, 20f)) }
        compose.waitForIdle()

        compose.onNodeWithText("恢复适屏").performClick()
        compose.waitForIdle()
        viewport.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "适屏"))
        compose.onNodeWithText("放大查看").assertIsDisplayed()
        // 缩放、平移与恢复只影响预览视口，不改变播放进度、暂停状态或模拟抠图开关。
        compose.runOnIdle {
            assertEquals(2_500_000L, playback.timeUs())
            assertFalse(playback.playing)
            assertTrue(playback.simulate)
        }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        assertEquals(1, backs)
    }

    @Test
    fun landscapeCanvasZoomsPansAndResetsWithoutChangingPlaybackState() {
        verifyZoomPanAndFitReset(VideoSize.LANDSCAPE_MEDIUM, "16:9")
    }

    @Test
    fun portraitCanvasZoomsPansAndResetsWithoutChangingPlaybackState() {
        verifyZoomPanAndFitReset(VideoSize.PORTRAIT_MEDIUM, "9:16")
    }
}
