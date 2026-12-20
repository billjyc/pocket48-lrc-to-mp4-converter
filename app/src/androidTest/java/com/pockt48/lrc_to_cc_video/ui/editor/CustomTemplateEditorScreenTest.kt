package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.Ux05EvidenceFiles
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CustomTemplateEditorScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun preview() = PreviewPainter {
        object : PreviewFrame {
            override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
        }
    }

    @Test
    fun precisionDialogKeepsImagePercentLabelWhenSwitchingUnits() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720))
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                CustomTemplateUiState(style = VideoStyle(customBackground = picture)),
                EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = {},
                onPick = {},
                onClose = {},
            )
        }
        compose.onNodeWithText("精确调整").performScrollTo().performClick()
        compose.onNodeWithText("图片百分比").assertIsDisplayed()
        compose.onNodeWithText("输出像素").performClick()
        compose.onNodeWithText("图片百分比").performClick().assertIsDisplayed()
    }

    @Test
    fun movingTheRegionUpdatesStateAndPreviewHidesSelectionControls() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720))
        val state = mutableStateOf(CustomTemplateUiState(
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, customBackground = picture),
            sizes = listOf(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE),
        ))
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state.value, EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = { event ->
                    if (event is CustomTemplateEvent.RegionChanged) {
                        val old = state.value
                        state.value = old.copy(style = old.style.copy(customBackground = picture.copy(region = event.region)))
                    }
                },
                onPick = {},
                onClose = {},
            )
        }
        val selection = compose.onNodeWithContentDescription("背景图片与弹幕选区", substring = true)
        selection.assertIsDisplayed()
        selection.performTouchInput { swipe(center, center + Offset(width * .07f, 0f)) }
        compose.runOnIdle { assertNotEquals(NormalizedRect.Default, state.value.background?.region) }

        compose.onNodeWithText("预览").performClick()
        selection.assertDoesNotExist()
        compose.onNodeWithText("播放").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("template-sample-preview").assertExists()
        compose.onNodeWithText("当前无项目弹幕，以下使用示例弹幕预览；在直播项目中应用模板后使用真实弹幕。").assertExists()
    }

    @Test
    fun emptyProjectPreviewUsesSampleCommentsWithoutEmittingOrSavingThem() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720), name = "夹具模板")
        val state = CustomTemplateUiState(style = VideoStyle(customBackground = picture))
        val events = mutableListOf<CustomTemplateEvent>()
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state, EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = { events += it },
                onPick = {},
                onClose = {},
            )
        }
        compose.onNodeWithTag("editor-secondary-tab-预览").performClick()
        compose.waitForIdle()
        assertTrue(events.any { it is CustomTemplateEvent.PreparePreview })
        assertTrue(
            "示例弹幕只能用于预览，不得写入项目或模板",
            events.all { event ->
                event is CustomTemplateEvent.PreparePreview &&
                    event.comments.isEmpty()
            },
        )
    }

    @Test
    fun switchingTabsKeepsConfiguredRegionSizeAndTiming() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720), name = "夹具模板")
        val state = mutableStateOf(
            CustomTemplateUiState(
                style = VideoStyle(
                    size = VideoSize.LANDSCAPE_MEDIUM,
                    customBackground = picture,
                    offsetMs = 1_200,
                    durationMs = 8_000,
                ),
                editingId = "fixture-template",
                sizes = listOf(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE),
                offsetInput = "1.2",
                durationInput = "8",
            ),
        )
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state.value, EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = { event ->
                    when (event) {
                        is CustomTemplateEvent.RegionChanged -> {
                            val old = state.value
                            state.value = old.copy(
                                style = old.style.copy(customBackground = picture.copy(region = event.region)),
                            )
                        }
                        is CustomTemplateEvent.StyleChanged -> state.value = state.value.copy(style = event.style)
                        else -> Unit
                    }
                },
                onPick = {},
                onClose = {},
            )
        }

        val selection = compose.onNodeWithContentDescription("背景图片与弹幕选区", substring = true)
        selection.assertIsDisplayed()
        selection.performTouchInput { swipe(center, center + Offset(width * .07f, 0f)) }
        compose.waitForIdle()
        val movedRegion = checkNotNull(state.value.background).region
        assertNotEquals(NormalizedRect.Default, movedRegion)

        // 区域 → 规格：切换输出分辨率。
        compose.onNodeWithTag("editor-secondary-tab-规格").performClick()
        compose.onNodeWithText("1920×1080").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(VideoSize.LANDSCAPE_LARGE, state.value.style.size)

        // 规格 → 预览 → 区域：区域、尺寸与时间配置均不丢失。
        compose.onNodeWithTag("editor-secondary-tab-预览").performClick()
        compose.onNodeWithTag("template-sample-preview").assertExists()
        compose.waitForIdle()
        compose.onNodeWithTag("editor-secondary-tab-区域").performClick()
        selection.assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-规格").performClick()
        compose.onNodeWithText("1920×1080").performScrollTo().assertExists()
        compose.runOnIdle {
            assertEquals(VideoSize.LANDSCAPE_LARGE, state.value.style.size)
            assertEquals(movedRegion, state.value.background?.region)
            assertEquals(1_200, state.value.style.offsetMs)
            assertEquals(8_000, state.value.style.durationMs)
        }
    }

    @Test
    fun saveAndSaveAsDialogsEmitRequestedNameAndScope() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720), name = "原模板")
        val state = mutableStateOf(
            CustomTemplateUiState(style = VideoStyle(customBackground = picture), editingId = "original"),
        )
        val events = mutableListOf<CustomTemplateEvent>()
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state.value, EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = { events += it },
                onPick = {},
                onClose = {},
            )
        }

        compose.onNodeWithTag("template-save").performClick()
        compose.onNodeWithText("保存模板").assertExists()
        assertEquals(
            "原模板",
            compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
        compose.onNodeWithText("完成").performClick()
        compose.waitForIdle()
        assertEquals(listOf<CustomTemplateEvent>(CustomTemplateEvent.Save("原模板", asNew = false)), events)

        events.clear()
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithTag("template-save-as").performClick()
        compose.onNodeWithText("另存为新模板").assertExists()
        assertEquals(
            "原模板 副本",
            compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
        compose.onNodeWithText("完成").performClick()
        compose.waitForIdle()
        assertEquals(listOf<CustomTemplateEvent>(CustomTemplateEvent.Save("原模板 副本", asNew = true)), events)
    }

    @Test
    fun applyDialogDefaultsToKeepingProjectTimingAndCancelCommitsNothing() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720), name = "夹具模板")
        val state = mutableStateOf(CustomTemplateUiState(style = VideoStyle(customBackground = picture)))
        val events = mutableListOf<CustomTemplateEvent>()
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            CustomTemplateEditorScreen(
                state.value, EditorUiState(),
                createPreview = { _, _ -> preview() },
                loadImage = { _, _ -> image },
                onEvent = { events += it },
                onPick = {},
                onClose = {},
            )
        }

        compose.onNodeWithTag("template-apply").performClick()
        compose.onNodeWithTag("template-apply-timing").assertIsDisplayed().assertIsOff()
        compose.onNodeWithText("同时应用模板的时间设置").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertTrue(events.isEmpty())
        compose.onNodeWithTag("template-apply-timing").assertDoesNotExist()

        // 再次打开默认仍不勾选；直接确认按「保留项目时间」提交。
        compose.onNodeWithTag("template-apply").performClick()
        compose.onNodeWithTag("template-apply-timing").assertIsOff()
        compose.onNodeWithTag("template-apply-confirm").performClick()
        compose.waitForIdle()
        assertEquals(listOf<CustomTemplateEvent>(CustomTemplateEvent.Apply(applyTiming = false)), events)

        // 主动勾选后才覆盖项目时间设置。
        events.clear()
        compose.onNodeWithTag("template-apply").performClick()
        compose.onNodeWithTag("template-apply-timing").performClick()
        compose.onNodeWithTag("template-apply-timing").assertIsOn()
        compose.onNodeWithTag("template-apply-confirm").performClick()
        compose.waitForIdle()
        assertEquals(listOf<CustomTemplateEvent>(CustomTemplateEvent.Apply(applyTiming = true)), events)
    }

    @Test
    fun lightThemeNarrowScreenKeepsTabsAndPrimaryActionsReachable() {
        val picture = CustomBackground(BackgroundImage("fixture", 1280, 720), name = "夹具模板")
        val state = mutableStateOf(
            CustomTemplateUiState(
                style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, customBackground = picture),
                editingId = "fixture-template",
                sizes = listOf(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE),
            ),
        )
        val image = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                    Box(Modifier.requiredWidth(360.dp).fillMaxHeight().testTag("evidence-root")) {
                        CustomTemplateEditorScreen(
                            state.value, EditorUiState(),
                            createPreview = { _, _ -> preview() },
                            loadImage = { _, _ -> image },
                            onEvent = {},
                            onPick = {},
                            onClose = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("editor-secondary-tab-区域").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-规格").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-预览").assertIsDisplayed()
        compose.onNodeWithTag("template-save").assertIsDisplayed()
        compose.onNodeWithTag("template-apply").assertIsDisplayed()
        compose.waitForIdle()

        val bitmap = compose.onNodeWithTag("evidence-root").captureToImage().asAndroidBitmap()
        Ux05EvidenceFiles.write(context, "template-editor-360dp-light-fixture.png", bitmap)
    }
}
