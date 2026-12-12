package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 视频区域编辑页：默认值、适配切换与回传。 */
@RunWith(AndroidJUnit4::class)
class VideoRegionScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun applyingKeepsTheRegionAndTheChosenFitMode() {
        var applied: Pair<NormalizedRect, VideoFitMode>? = null
        compose.setContent {
            VideoRegionScreen(VideoStyle(), onBack = {}, onApply = { region, fit -> applied = region to fit })
        }

        compose.onNodeWithText("视频展示区域").assertIsDisplayed()
        compose.onNodeWithText("拖动手柄调整视频区域，双指缩放可放大画面辅助对齐。蓝色框为视频区域，绿色框为弹幕区域，辅助框不会出现在导出的视频里。")
            .assertIsDisplayed()
        compose.onNodeWithText("裁剪填满").performClick()
        compose.onNodeWithText("应用").performClick()

        assertEquals(NormalizedRect.Full, applied?.first)
        assertEquals(VideoFitMode.Crop, applied?.second)
    }
}
