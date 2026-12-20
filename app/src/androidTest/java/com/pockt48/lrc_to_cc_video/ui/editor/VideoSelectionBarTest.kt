package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 画布视频选中上下文条：恢复全画面、取消选中；适配/裁剪入口统一收敛到画面面板。 */
class VideoSelectionBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun resetsDeselectsAndDoesNotDuplicateFitControls() {
        var fitChanged: VideoFitMode? = null
        var reset = false
        var deselected = false
        compose.setContent {
            VideoSelectionBar(
                style = VideoStyle(),
                onEvent = { event -> if (event is EditorUiEvent.StyleChanged) fitChanged = event.value.videoFitMode },
                onReset = { reset = true },
                onDeselect = { deselected = true },
            )
        }

        compose.onNodeWithText("裁剪填满").assertDoesNotExist()
        compose.onNodeWithText("恢复全画面").performClick()
        compose.runOnIdle { assertTrue(reset) }

        compose.onNodeWithText("取消选中").performClick()
        compose.runOnIdle { assertTrue(deselected) }
        assertEquals(null, fitChanged)
    }
}
