package com.pockt48.lrc_to_cc_video.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DanmuStyleEditorTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun messageControlsKeepNicknameFormattingAndRejectUnconfirmedHex() {
        val style = mutableStateOf(DanmuTextStyle())
        compose.setContent {
            DanmuStyleEditor(style.value, { style.value = it }, Modifier.verticalScroll(rememberScrollState()))
        }
        compose.onNodeWithText("正文").performScrollTo().performClick()
        compose.onNodeWithText("斜体").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("下划线").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("自定义").performScrollTo().performClick()
        compose.onNodeWithText("HEX 色值").performTextReplacement("nothex")
        compose.onNodeWithText("应用").assertIsNotEnabled()
        val cancel = InstrumentationRegistry.getInstrumentation().targetContext.getString(android.R.string.cancel)
        compose.onNodeWithText(cancel).performClick()

        compose.runOnIdle {
            assertEquals(TextFormat.NicknameDefault, style.value.nicknameFormat)
            assertEquals(TextFormat(italic = true, underline = true), style.value.messageFormat)
            assertEquals(DanmuTextStyle().messageColor, style.value.messageColor)
        }
    }
}
