package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.geometry.Offset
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

    private fun verifyReadOnlyPreview(size: VideoFrameSize, label: String) {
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
        val canvas = compose.onNodeWithContentDescription("弹幕视频输出区域")
        val before = canvas.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("editor-preview-zoom").assertDoesNotExist()
        compose.onNodeWithTag("workspace.timeline").assertDoesNotExist()
        compose.onNodeWithText("恢复全画面").assertDoesNotExist()

        viewport.performTouchInput {
            pinch(
                start0 = center - Offset(60f, 0f),
                end0 = center - Offset(140f, 0f),
                start1 = center + Offset(60f, 0f),
                end1 = center + Offset(140f, 0f),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        viewport.performTouchInput { swipe(center, center + Offset(width * .15f, height * .05f)) }
        assertEquals(before, canvas.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        viewport.performClick()
        compose.onNodeWithTag("fullscreen.controls").assertDoesNotExist()
        viewport.performClick()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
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
    fun previewUsesPendingAspectAndPlayingControlsHideAfterInactivity() {
        val timeline = listOf(Comment(0L, "甲", "示例"))
        val base = VideoStyle(size = VideoSize.PORTRAIT_MEDIUM, durationMs = 10_000)
        val candidate = base.copy(size = VideoSize.LANDSCAPE_MEDIUM)
        val state = EditorUiState(
            ready = true,
            projectId = "trial",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = base,
            trial = TemplateTrial(
                "trial", 1L, "template", 30, com.pockt48.lrc_to_cc_video.domain.model.ExportMode.PureDanmu,
                base, style = candidate, loading = false,
            ),
        )
        val playback = EditorPlayback(mutableLongStateOf(1_500_000L))
        playback.toggle(10_000_000L)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FullscreenEditorPreview(
                state = state,
                createPreview = { _, style ->
                    assertEquals(candidate, style)
                    previewPainter()
                },
                playback = playback,
                onBack = {},
                onEvent = { error("Fullscreen must be read-only") },
            )
        }
        compose.mainClock.advanceTimeBy(100L)
        val canvas = compose.onNodeWithContentDescription("弹幕视频输出区域").fetchSemanticsNode().boundsInRoot
        assertEquals(16f / 9f, canvas.width / canvas.height, .02f)
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(3_100L)
        compose.onNodeWithTag("fullscreen.controls").assertDoesNotExist()
        compose.onNodeWithTag("editor-preview-viewport").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        assertTrue(playback.playing)
        assertEquals(1_500_000L, playback.timeUs())
        assertEquals(base, state.style)
    }

    @Test
    fun landscapeCanvasIgnoresLayoutGesturesWithoutChangingPlaybackState() {
        verifyReadOnlyPreview(VideoSize.LANDSCAPE_MEDIUM, "16:9")
    }

    @Test
    fun portraitCanvasIgnoresLayoutGesturesWithoutChangingPlaybackState() {
        verifyReadOnlyPreview(VideoSize.PORTRAIT_MEDIUM, "9:16")
    }
}
