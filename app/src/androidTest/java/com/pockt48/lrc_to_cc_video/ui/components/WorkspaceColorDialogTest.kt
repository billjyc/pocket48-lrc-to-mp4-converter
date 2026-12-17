package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspaceColorDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val sliderMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private fun show(
        selected: MutableList<Int>,
        dismissed: MutableList<Boolean> = mutableListOf(),
        initial: Int = 0xFF336699.toInt(),
        darkTheme: Boolean = true,
        fontScale: Float = 1f,
    ) = compose.setContent {
        LrcToCcVideoTheme(darkTheme = darkTheme) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                WorkspaceColorDialog(initial, R.string.studio_custom_color, { dismissed += true }, onSelect = { selected += it })
            }
        }
    }

    private fun hexText(): String = compose.onNodeWithTag("color-picker-hex")
        .fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun hueState(): String = compose.onNodeWithTag("color-picker-hue")
        .fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun svState(): String = compose.onNodeWithTag("color-picker-sv")
        .fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun sliderValues(): List<Float> = compose.onAllNodes(sliderMatcher).fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.ProgressBarRangeInfo].current }

    private fun setChannel(index: Int, value: Float) {
        compose.onAllNodes(sliderMatcher)[index].performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    }

    private fun assertChannels(expected: List<Float>) {
        val actual = sliderValues()
        assertEquals(expected.size, actual.size)
        expected.forEachIndexed { index, value -> assertEquals(value, actual[index], 0.01f) }
    }

    @Test
    fun invalidHexCannotBeAppliedAndCancelCommitsNothing() {
        val selected = mutableListOf<Int>(); val dismissed = mutableListOf<Boolean>()
        show(selected, dismissed)
        compose.onNodeWithTag("color-picker-hex").performTextReplacement("#12")
        compose.onNodeWithText("应用").assertIsNotEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(selected.isEmpty()); assertEquals(1, dismissed.size) }
    }

    @Test
    fun hexInputUpdatesHsvStateAndRgbSliders() {
        val selected = mutableListOf<Int>()
        show(selected)
        compose.onNodeWithTag("color-picker-hex").performTextReplacement("#00FF00")
        compose.waitForIdle()

        assertEquals("#00FF00", hexText())
        assertEquals("120°", hueState())
        assertEquals("饱和度 100%，明度 100%", svState())
        assertChannels(listOf(0f, 255f, 0f))

        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle { assertEquals(listOf(0xFF00FF00.toInt()), selected) }
    }

    @Test
    fun hueBarAndSvPanelUpdateHexRgbSlidersAndAppliedColor() {
        val selected = mutableListOf<Int>()
        show(selected)
        // 色相条中点对应 180°，饱和度/明度沿用初始 #336699。
        compose.onNodeWithTag("color-picker-hue").performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals("180°", hueState())

        // 点击色板中心：饱和度 50%、明度 50%，180° 应为 #408080。
        compose.onNodeWithTag("color-picker-sv").performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals("#408080", hexText())
        assertEquals("饱和度 50%，明度 50%", svState())
        assertChannels(listOf(64f, 128f, 128f))

        compose.onNodeWithText("应用").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(0xFF408080.toInt()), selected) }
    }

    @Test
    fun rgbSlidersUpdateHexAndHsvState() {
        val selected = mutableListOf<Int>()
        show(selected)
        // 绿色通道设为 255：#336699 -> #33FF99，色相 150°、饱和度 80%、明度 100%。
        setChannel(1, 255f)
        compose.waitForIdle()

        assertEquals("#33FF99", hexText())
        assertEquals("150°", hueState())
        assertEquals("饱和度 80%，明度 100%", svState())
        assertChannels(listOf(51f, 255f, 153f))

        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle { assertEquals(listOf(0xFF33FF99.toInt()), selected) }
    }

    @Test
    fun lightThemeLargeFontKeepsHsvRgbAndHexControlsUsable() {
        val selected = mutableListOf<Int>()
        show(selected, darkTheme = false, fontScale = 1.3f)
        compose.onNodeWithTag("color-picker-sv").assertIsDisplayed()
        compose.onNodeWithTag("color-picker-hue").assertIsDisplayed()
        compose.onNodeWithTag("color-picker-hex").assertIsDisplayed()
        assertEquals(3, compose.onAllNodes(sliderMatcher).fetchSemanticsNodes().size)
        compose.onNodeWithText("应用").assertIsEnabled()
    }
}
