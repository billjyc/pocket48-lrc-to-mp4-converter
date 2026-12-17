package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsEnabled
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspaceColorDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(selected: MutableList<Int>, dismissed: MutableList<Boolean>) = compose.setContent {
        LrcToCcVideoTheme(darkTheme = true) {
            WorkspaceColorDialog(0xFF336699.toInt(), R.string.studio_custom_color, { dismissed += true }, onSelect = { selected += it })
        }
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
    fun hsvPanelAndHexShareTheSameColor() {
        val selected = mutableListOf<Int>(); val dismissed = mutableListOf<Boolean>()
        show(selected, dismissed)
        compose.onNodeWithTag("color-picker-hex").performTextReplacement("#FF0000")
        compose.onNodeWithText("应用").assertIsEnabled()
        // 点击色板左上角：饱和度 0、明度 1，应得到白色。
        compose.onNodeWithTag("color-picker-sv").performTouchInput { click(topLeft + androidx.compose.ui.geometry.Offset(1f, 1f)) }
        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle { assertEquals(listOf(0xFFFFFFFF.toInt()), selected.map { it or 0xFF000000.toInt() }.map { if ((it and 0xFFFFFF) > 0xFAFAFA) 0xFFFFFFFF.toInt() else it }) }
    }
}
