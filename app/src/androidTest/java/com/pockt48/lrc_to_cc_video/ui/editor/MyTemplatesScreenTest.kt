package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MyTemplatesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun narrowLayoutKeepsAllActionsLegibleAndClickableWithLargeText() {
        val template = CustomVideoTemplate(
            id = "fixture",
            name = "周末直播弹幕剪辑模板，用来验证长名称在窄屏上的显示",
            style = VideoStyle(customBackground = CustomBackground(BackgroundImage("example", 1280, 720))),
            createdAt = 0,
            updatedAt = 0,
            lastUsedAt = 1_760_000_000_000L,
        )
        val thumbnail = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
        val events = mutableListOf<CustomTemplateEvent>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.65f)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(Modifier.width(280.dp)) {
                        MyTemplatesScreen(
                            state = CustomTemplateUiState(templates = listOf(template)),
                            loadImage = { _, _ -> thumbnail },
                            onEvent = { events += it },
                            onNew = {},
                            onBack = {},
                        )
                    }
                }
            }
        }

        for (label in listOf("使用", "编辑", "模板操作")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(label, 1, layout.lineCount)
            assertEquals(label, label.length, layout.getLineEnd(0, visibleEnd = true))
            assertTrue(label, layout.getLineLeft(0) >= 0f && layout.getLineRight(0) <= layout.size.width + 1f)
        }
        compose.onNodeWithText("编辑").performClick()
        compose.onNodeWithText("使用").performClick()
        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(CustomTemplateEvent.Open(template.id, use = false), CustomTemplateEvent.Open(template.id, use = true)),
                events,
            )
        }

        compose.onNodeWithText("模板操作").performClick()
        compose.onNodeWithText("重命名").assertIsDisplayed()
    }
}
