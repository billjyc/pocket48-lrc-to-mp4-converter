package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.ui.Ux05EvidenceFiles
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewFrame
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DefaultStyleScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show(
        model: AppSettingsViewModel,
        darkTheme: Boolean = true,
        width: Dp? = null,
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val state by model.uiState.collectAsState()
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(
                        (if (width != null) Modifier.requiredWidth(width) else Modifier)
                            .fillMaxHeight()
                            .testTag("evidence-root"),
                    ) {
                        DefaultStyleScreen(
                            model = model,
                            state = state,
                            createStyleSample = { _, _ ->
                                PreviewPainter {
                                    object : PreviewFrame {
                                        override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                                    }
                                }
                            },
                            onBack = {},
                        )
                    }
                }
            }
        }
    }

    private fun assertSizeControls() {
        compose.onNodeWithTag("style-size-slider").performScrollTo().assertIsDisplayed()
        listOf("小", "标准", "大", "无衬线", "衬线", "等宽").forEach { label ->
            compose.onNodeWithText(label).assertDoesNotExist()
        }
    }

    @Test
    fun tabsKeepPresetFontAndColorChangesConsistentUntilExplicitSave() {
        val repository = FakePreferencesRepository().apply {
            saved = saved.copy(text = saved.text.copy(family = CommentFont.Serif))
        }
        val model = AppSettingsViewModel(repository, FakeGallery())
        show(model)
        compose.waitUntil(5_000) { model.uiState.value.status == PreferencesStatus.Ready }
        compose.waitForIdle()

        // 预设 Tab：选择蜜桃暖橙。
        compose.onNodeWithTag("editor-preset-Peach").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(0xFFFFB78A.toInt(), model.uiState.value.defaults.text.nicknameColor)
        assertEquals(0xFFFFF5E6.toInt(), model.uiState.value.defaults.text.messageColor)

        // 调整字号并精确输入，保留旧版设置中保存的字体。
        compose.onNodeWithTag("editor-secondary-tab-字号").performClick()
        assertSizeControls()
        compose.onNodeWithTag("style-size-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        compose.onNodeWithText("30 px").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("34")
        compose.onNodeWithText("应用").performClick()
        compose.waitForIdle()
        assertEquals(34, model.uiState.value.defaults.text.fontSizePx)
        assertEquals(CommentFont.Serif, model.uiState.value.defaults.text.family)

        // 颜色 Tab：只修改正文颜色，昵称保持预设色。
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithTag("editor-target-Message").performScrollTo().performClick()
        compose.onNodeWithTag("style-custom-color").performScrollTo().performClick()
        compose.onNodeWithTag("color-picker-hex").performTextReplacement("#00C8FF")
        compose.onNodeWithText("应用").performClick()
        compose.waitForIdle()
        val edited = model.uiState.value.defaults.text
        assertEquals(0xFF00C8FF.toInt(), edited.messageColor)
        assertEquals(0xFFFFB78A.toInt(), edited.nicknameColor)
        assertEquals(34, edited.fontSizePx)
        assertEquals(CommentFont.Serif, edited.family)

        // 切回字体与预设 Tab 后配置仍在，且尚未触发保存。
        compose.onNodeWithTag("editor-secondary-tab-字号").performClick()
        assertSizeControls()
        compose.onNodeWithText("34 px").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-配色").performClick()
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithTag("editor-target-Message").performScrollTo().assertIsDisplayed().assertIsSelected()
        compose.waitForIdle()
        assertEquals(edited, model.uiState.value.defaults.text)
        assertEquals(0, repository.updateCount)
        assertTrue(model.uiState.value.isDirty(DefaultsScope.Text))

        // 顶栏显式保存后才写入仓库。
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(5_000) { repository.updateCount == 1 && model.uiState.value.status == PreferencesStatus.Saved }
        compose.runOnIdle {
            assertEquals(edited, repository.saved.text)
            assertEquals(edited, model.uiState.value.savedDefaults?.text)
            assertFalse(model.uiState.value.isDirty(DefaultsScope.Text))
        }
    }

    @Test
    fun lightThemeNarrowScreenKeepsTabsAndControlsReachable() {
        val repository = FakePreferencesRepository()
        val model = AppSettingsViewModel(repository, FakeGallery())
        show(model, darkTheme = false, width = 360.dp, fontScale = 1.3f)
        compose.waitUntil(5_000) { model.uiState.value.status == PreferencesStatus.Ready }
        compose.waitForIdle()

        compose.onNodeWithTag("editor-secondary-tab-配色").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-字号").assertIsDisplayed().performClick()
        assertSizeControls()
        val sizePanel = compose.onNodeWithTag("evidence-root").captureToImage().asAndroidBitmap()
        Ux05EvidenceFiles.write(context, "default-size-360dp-light.png", sizePanel)
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithTag("style-custom-color").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-格式").performScrollTo().performClick()
        compose.onNodeWithTag("editor-format-Bold").performScrollTo().assertIsDisplayed()
        compose.waitForIdle()

        val bitmap = compose.onNodeWithTag("evidence-root").captureToImage().asAndroidBitmap()
        Ux05EvidenceFiles.write(context, "default-style-360dp-light-fixture.png", bitmap)
    }

    private class FakePreferencesRepository : AppPreferencesRepository {
        private val prefs = MutableStateFlow(AppPreferences())
        var saved = ProjectDefaults()
        var updateCount = 0
        override val preferences: Flow<AppPreferences> = prefs
        override suspend fun saveAppearance(appearance: Appearance) {
            prefs.value = prefs.value.copy(appearance = appearance)
        }
        override suspend fun saveExportFolder(folder: String) {
            prefs.value = prefs.value.copy(output = prefs.value.output.copy(folder = folder))
        }
        override suspend fun loadDefaults(): ProjectDefaults = saved
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults {
            updateCount++
            saved = update(saved)
            return saved
        }
        override suspend fun legacyFrameRateFps(): Int? = null
    }

    private class FakeGallery : GalleryVideos {
        override val changes: Flow<Unit> = emptyFlow()
        override suspend fun list(): List<GalleryVideo> = emptyList()
        override suspend fun delete(uri: String): Boolean = false
        override suspend fun hide(uri: String) = Unit
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun find(uri: String): GalleryVideo? = null
    }
}
