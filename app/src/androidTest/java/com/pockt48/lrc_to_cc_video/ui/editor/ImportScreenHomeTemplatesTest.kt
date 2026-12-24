package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ImportScreenHomeTemplatesTest {
    @get:Rule
    val compose = createComposeRule()

    private fun template(id: String, name: String) = CustomVideoTemplate(
        id = id,
        name = name,
        style = VideoStyle(customBackground = CustomBackground(BackgroundImage("fixture-$id", 1280, 720))),
        createdAt = 1L,
        updatedAt = 1L,
    )

    @Test
    fun homeCreationEntryStaysVisibleAndClickableAt360DpWithLargeFont() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    Box(Modifier.requiredWidth(360.dp).fillMaxHeight()) {
                        ImportScreen(
                            state = EditorUiState(ready = true),
                            onEvent = {},
                            onEdit = {},
                            onTask = {},
                            onHelp = {},
                            navigation = {},
                            onTemplates = {},
                            onNewTemplate = {},
                            templates = emptyList(),
                            onApplyTemplate = {},
                            loadImage = { _, _ -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("开始创作").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("进入编辑器").assertExists()
    }

    @Test
    fun solidPresetOnlyRequestsItsIdAndMissingPicturesKeepLibraryAccessible() {
        val templates = mutableStateOf(listOf(template("one", "纯色模版").copy(style = VideoStyle())))
        val selected = mutableListOf<String>()
        var visits = 0
        compose.setContent {
            LrcToCcVideoTheme {
                ImportScreen(
                    state = EditorUiState(ready = true),
                    onEvent = {}, onEdit = {}, onTask = {}, onHelp = {}, navigation = {},
                    onTemplates = { visits++ }, onNewTemplate = {}, templates = templates.value,
                    onApplyTemplate = { selected += it },
                    loadImage = { _, _ -> error("纯色无需图片") },
                )
            }
        }
        compose.onNodeWithText("纯色模版").performScrollTo().performClick()
        compose.onNodeWithText("预选").performClick()
        compose.runOnIdle {
            assertEquals(listOf("one"), selected)
            templates.value = listOf(template("two", "缺图").copy(missingImage = true))
        }
        compose.onNodeWithText("查看全部").performScrollTo().performClick()
        assertEquals(1, visits)
    }

    @Test
    fun emptyTemplateLibraryHidesViewAllAndOffersOneClickCreation() {
        val templates = mutableStateOf(emptyList<CustomVideoTemplate>())
        var newClicks = 0
        var libraryClicks = 0
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                ImportScreen(
                    state = EditorUiState(ready = true),
                    onEvent = {},
                    onEdit = {},
                    onTask = {},
                    onHelp = {},
                    navigation = {},
                    onTemplates = { libraryClicks++ },
                    onNewTemplate = { newClicks++ },
                    templates = templates.value,
                    onApplyTemplate = {},
                    loadImage = { _, _ -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("我的模板").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("查看全部").assertDoesNotExist()
        compose.onNodeWithText("还没有保存的模板").assertExists()
        compose.onNodeWithText("保存常用背景和弹幕布局，下次创作直接使用。").assertExists()
        compose.onNodeWithTag("template-empty-new").performClick()
        assertEquals(1, newClicks)
        assertEquals(0, libraryClicks)

        // 保存第一份模板后可进入完整列表。
        compose.runOnIdle { templates.value = listOf(template("t1", "我的第一份模板")) }
        compose.waitForIdle()
        compose.onNodeWithText("查看全部").performScrollTo().performClick()
        assertEquals(1, libraryClicks)
        compose.onNodeWithText("我的第一份模板").assertExists()

        // 删除最后一份模板后恢复空态与新建入口。
        compose.runOnIdle { templates.value = emptyList() }
        compose.waitForIdle()
        compose.onNodeWithText("查看全部").assertDoesNotExist()
        compose.onNodeWithTag("template-empty-new").performClick()
        assertEquals(2, newClicks)
    }
}
