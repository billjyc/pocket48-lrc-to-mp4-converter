package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

class CustomTemplateEditorScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun movingTheRegionUpdatesStateAndPreviewHidesSelectionControls() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720))
        val state = mutableStateOf(CustomTemplateUiState(
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, customBackground = picture),
            sizes = listOf(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE),
        ))
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state.value, EditorUiState(),
                createPreview = { _, _ ->
                    PreviewPainter {
                        object : PreviewFrame {
                            override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                        }
                    }
                },
                loadImage = { _, _ -> image },
                onEvent = { event ->
                    if (event is CustomTemplateEvent.RegionChanged) {
                        val old = state.value
                        state.value = old.copy(style = old.style.copy(customBackground = picture.copy(region = event.region)))
                    }
                },
                onPick = {},
                onClose = {},
            )
        }
        val selection = compose.onNodeWithContentDescription("背景图片与弹幕选区", substring = true)
        selection.assertIsDisplayed()
        selection.performTouchInput { swipe(center, center + Offset(width * .07f, 0f)) }
        compose.runOnIdle { assertNotEquals(NormalizedRect.Default, state.value.background?.region) }

        compose.onNodeWithText("效果预览").performScrollTo().performClick()
        selection.assertDoesNotExist()
        compose.onNodeWithText("播放").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("导入 LRC 后即可预览真实弹幕。").assertExists()
    }
}
