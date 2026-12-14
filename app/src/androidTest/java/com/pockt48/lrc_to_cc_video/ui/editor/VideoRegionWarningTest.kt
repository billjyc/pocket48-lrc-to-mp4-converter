package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-02-R2：视频区域异常提示的交互验收。
 *
 * 只验证提示与用户选择，不涉及渲染：异常区域在数据层依旧合法（可触达），
 * 因此必须由用户显式决定是否恢复全画面。
 */
@RunWith(AndroidJUnit4::class)
class VideoRegionWarningTest {

    @get:Rule
    val compose = createComposeRule()

    private fun strings() = InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test
    fun thinBottomStripShowsWarningAndKeepDismissesIt() {
        compose.setContent {
            VideoRegionWarning(VideoStyle(videoRegion = NormalizedRect(0f, .92f, 1f, 1f))) {}
        }
        val warning = strings().getString(com.pockt48.lrc_to_cc_video.R.string.video_region_degenerate_warning)
        compose.onNodeWithText(warning).assertIsDisplayed()
        compose.onNodeWithTag("video-region-warning").assertIsDisplayed()

        compose.onNodeWithText(strings().getString(com.pockt48.lrc_to_cc_video.R.string.video_region_keep))
            .performClick()
        compose.onNodeWithTag("video-region-warning").assertDoesNotExist()
    }

    @Test
    fun restoreFullFrameInvokesCallback() {
        var restored = 0
        compose.setContent {
            VideoRegionWarning(VideoStyle(videoRegion = NormalizedRect(.375f, .92f, .583f, 1f))) { restored++ }
        }
        compose.onNodeWithText(strings().getString(com.pockt48.lrc_to_cc_video.R.string.workbench_region_full))
            .performClick()
        assertEquals(1, restored)
    }

    @Test
    fun healthyRegionShowsNoWarning() {
        compose.setContent { VideoRegionWarning(VideoStyle()) {} }
        compose.onNodeWithTag("video-region-warning").assertDoesNotExist()
    }

    @Test
    fun restoreActionResetsRegionAndFitMode() {
        var style by mutableStateOf(VideoStyle(videoRegion = NormalizedRect(0f, .92f, 1f, 1f), videoFitMode = VideoFitMode.Crop))
        var event: EditorUiEvent.StyleChanged? = null
        onRestoreFullFrame(style) { event = it as EditorUiEvent.StyleChanged }
        val applied = event!!.value
        assertEquals(NormalizedRect.Full, applied.videoRegion)
        assertEquals(VideoFitMode.Fit, applied.videoFitMode)
        assertFalse(applied.videoRegion.videoRegionLooksDegenerate)
        assertTrue(style.videoRegion.videoRegionLooksDegenerate)
    }
}
