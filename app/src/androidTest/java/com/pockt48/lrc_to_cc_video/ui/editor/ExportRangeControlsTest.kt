package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExportRangeControlsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun preciseRangeSupportsValidationAndPreviewsFromItsExactStart() {
        val timeline = listOf(Comment(100, "甲", "一个示例"))
        val state = mutableStateOf(EditorUiState(ready = true, timeline = timeline))
        val playback = EditorPlayback(mutableLongStateOf(1_001_000L))
        compose.setContent {
            Column(Modifier.height(144.dp)) {
                ExportRangeControls(state.value, playback) { state.value = state.value.copy(exportRange = it) }
            }
        }
        compose.onNodeWithText("将当前位置设为起点").performScrollTo().performClick()
        compose.onNodeWithText("终点").performScrollTo().performClick()
        val input = compose.onNodeWithText("项目时间（HH:mm:ss.SSS）")
        input.performTextReplacement("00:00:01.001")
        compose.onNodeWithText("应用").assertIsNotEnabled()
        input.performTextReplacement("00:00:02.002")
        compose.onNodeWithText("应用").performClick()
        compose.onNodeWithText("预览所选片段").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(ExportRange(1_001_000, 2_002_000), state.value.exportRange)
            assertEquals(1_001_000L, playback.timeUs())
            assertEquals(2_001_000L, playback.clip?.previewTimeUs(2_002_000))
        }
        compose.onNodeWithText("选择全部").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ExportRange(), state.value.exportRange) }
    }

    @Test
    fun rangePreviewCanExitAndRestoreTheOriginalPositionWithoutAnotherEdit() {
        val state = EditorUiState(
            ready = true, timeline = listOf(Comment(200, "甲", "示例")),
            exportRange = ExportRange(1_000_000L, 2_000_000L),
        )
        val playback = EditorPlayback(mutableLongStateOf(300_000L))
        compose.setContent { Column { ExportRangeControls(state, playback) {} } }
        compose.onNodeWithText("预览所选片段").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1_000_000L, playback.timeUs()) }
        compose.onNodeWithText("返回项目预览").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(300_000L, playback.timeUs())
            assertEquals(false, playback.previewActive)
        }
    }

    @Test
    fun narrowPanelKeepsEndpointsWithinFixedHeightAtLargeFontScale() {
        val state = EditorUiState(ready = true, timeline = listOf(Comment(200, "甲", "一个示例")))
        val playback = EditorPlayback(mutableLongStateOf(0))
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                Column(Modifier.width(320.dp).height(144.dp)) {
                    ExportRangeControls(state, playback) {}
                }
            }
        }
        val start = compose.onNodeWithText("起点").performScrollTo().fetchSemanticsNode().boundsInRoot
        val end = compose.onNodeWithText("终点").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertTrue(start.height >= with(compose.density) { 48.dp.toPx() })
        assertTrue(end.height >= with(compose.density) { 48.dp.toPx() })
    }
}
