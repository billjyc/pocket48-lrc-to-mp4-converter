package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VideoRegionEditorOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    private val tag = "video-region-editor"
    private val outputSize = VideoSize.LANDSCAPE_MEDIUM // 1280×720

    @Test
    fun tappingInsideTheRegionSelectsIt() {
        var selected = false
        var committed: NormalizedRect? = null
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                VideoRegionEditorOverlay(
                    region = NormalizedRect(.2f, .2f, .8f, .8f),
                    selected = false,
                    canvasWidth = 400.dp,
                    outputSize = outputSize,
                    onSelectionChange = { selected = it },
                    onRegionPreview = {},
                    onRegionCommit = { committed = it },
                    modifier = Modifier.fillMaxSize().testTag(tag),
                )
            }
        }
        compose.onNodeWithTag(tag).performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(true, selected) }
    }

    @Test
    fun tappingOutsideTheRegionDeselects() {
        var selected = true
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                VideoRegionEditorOverlay(
                    region = NormalizedRect(.4f, .4f, .6f, .6f),
                    selected = true,
                    canvasWidth = 400.dp,
                    outputSize = outputSize,
                    onSelectionChange = { selected = it },
                    onRegionPreview = {},
                    onRegionCommit = {},
                    modifier = Modifier.fillMaxSize().testTag(tag),
                )
            }
        }
        compose.onNodeWithTag(tag).performTouchInput { click(Offset(20f, 20f)) }
        compose.runOnIdle { assertEquals(false, selected) }
    }
}
