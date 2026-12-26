package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.ui.Ux05EvidenceFiles
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class Ux06SettingsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(
        model: AppSettingsViewModel,
        initial: SettingsPage? = null,
        darkTheme: Boolean = true,
        width: Dp? = null,
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    Box(
                        (if (width != null) Modifier.requiredWidth(width) else Modifier)
                            .fillMaxHeight()
                            .testTag("ux06-root"),
                    ) {
                        SettingsHost(model, initial)
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsHost(model: AppSettingsViewModel, initial: SettingsPage?) {
        var section by rememberSaveable { mutableStateOf(initial) }
        AppSettingsScreen(
            model = model,
            versionName = "1.0",
            navigation = {},
            onSection = { section = it },
            section = section,
            onBack = { section = null },
        )
    }

    private fun awaitReady(model: AppSettingsViewModel) {
        compose.waitUntil(5_000) { model.uiState.value.status == PreferencesStatus.Ready }
        compose.waitForIdle()
    }

    private fun select(label: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    @Test
    fun settingsHomeShowsSinglePictureSummaryAndOpensEditablePictureInOneClick() {
        val repo = FakePreferencesRepository(
            ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.GREEN),
        )
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model, initial = null)
        awaitReady(model)

        compose.onNodeWithText("默认画面").assertIsDisplayed()
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        assertEquals(
            "设置首页只保留一个分辨率规格摘要",
            1,
            compose.onAllNodesWithText("1920×1080", substring = true).fetchSemanticsNodes().size,
        )
        compose.onNodeWithText("MP4 · H.264 · 无音频").assertDoesNotExist()

        compose.onNodeWithText("默认画面").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("默认画面").assertIsDisplayed()
        compose.onNodeWithText("当前生效尺寸：1920×1080").assertExists()
        compose.onNodeWithText("导出规格（只读）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("MP4 · H.264").assertExists()
        compose.onNodeWithText("纯弹幕无音频").assertExists()
        compose.onNodeWithText("30 FPS（新项目默认；可在工作台顶栏按项目调整）").assertExists()
    }

    @Test
    fun pictureSummaryOpensDirectlyAndChangesBackgroundIndependently() {
        val repo = FakePreferencesRepository(ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.GREEN))
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model)
        awaitReady(model)
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        compose.onNodeWithText("绿幕 · 16:9 · 1920×1080").assertIsDisplayed()
        compose.onNodeWithText("8:3").assertDoesNotExist()
        select("默认画面")
        compose.onNodeWithText("当前生效尺寸：1920×1080").assertExists()
        compose.onNodeWithText("8:3").assertExists()
        select("背景")
        select("蓝色")
        assertEquals(VideoStyle.BLUE, model.uiState.value.defaults.background)
        assertEquals(VideoStyle.GREEN, repo.saved.background)
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(5_000) { model.uiState.value.status == PreferencesStatus.Saved }
        assertEquals(VideoStyle.BLUE, repo.saved.background)
        assertEquals(VideoSize.LANDSCAPE_LARGE, repo.saved.size)
    }

    @Test
    fun pictureCancelDiscardsChangesWithoutWritingRepository() {
        val repo = FakePreferencesRepository(ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE))
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model)
        awaitReady(model)

        select("默认画面")
        compose.waitForIdle()
        select("9:16")
        select("720×1280")
        compose.waitForIdle()
        assertEquals(VideoSize.PORTRAIT_MEDIUM, model.uiState.value.defaults.size)
        assertEquals(VideoSize.LANDSCAPE_LARGE, model.uiState.value.savedDefaults?.size)
        assertEquals(0, repo.updateCount)

        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("放弃本次修改？").assertExists()
        compose.onNodeWithText("放弃修改").performClick()
        compose.waitForIdle()

        assertEquals(0, repo.updateCount)
        assertEquals(VideoSize.LANDSCAPE_LARGE, model.uiState.value.defaults.size)
        // 返回设置首页，摘要保持原值。
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        compose.onNodeWithText("16:9 · 1920×1080", substring = true).assertIsDisplayed()
    }

    @Test
    fun pictureSaveSynchronizesExportSummaryAndReloadReadsSavedCustomSize() {
        val repo = FakePreferencesRepository(ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE))
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model)
        awaitReady(model)

        select("默认画面")
        compose.waitForIdle()
        select("9:16")
        select("720×1280")
        // 自定义尺寸：修改宽高并应用。
        compose.onNodeWithText("自定义宽高 · 720×1280").performScrollTo().performClick()
        compose.waitForIdle()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("1000")
        fields[1].performTextReplacement("500")
        compose.onNodeWithText("应用").performClick()
        compose.waitForIdle()
        assertEquals(VideoFrameSize.Custom(1000, 500), model.uiState.value.defaults.size)
        compose.onNodeWithText("当前生效尺寸：1000×500").performScrollTo().assertExists()
        assertEquals(0, repo.updateCount)

        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(5_000) { repo.updateCount == 1 && model.uiState.value.status == PreferencesStatus.Saved }
        compose.runOnIdle {
            assertEquals(VideoFrameSize.Custom(1000, 500), repo.saved.size)
            assertEquals(VideoFrameSize.Custom(1000, 500), model.uiState.value.savedDefaults?.size)
            assertFalse(model.uiState.value.isDirty(DefaultsScope.Picture))
        }

        // 保存后返回设置首页，摘要立即同步为新规格。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        compose.onNodeWithText("2:1 · 自定义 · 1000×500", substring = true).assertExists()
        compose.onNodeWithText("9:16").assertDoesNotExist()

        // 模拟重新进入页面/App 重启后读取同一保存值。
        val reloaded = AppSettingsViewModel(repo, FakeGallery())
        compose.runOnIdle { assertEquals(VideoFrameSize.Custom(1000, 500), reloaded.uiState.value.defaults.size) }
    }

    @Test
    fun captureUx06EvidenceScreenshots() {
        val repo = FakePreferencesRepository(
            ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.GREEN),
        )
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model, darkTheme = false, width = 360.dp, fontScale = 1.3f)
        awaitReady(model)
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithTag("ux06-root").captureToImage().asAndroidBitmap().let { bitmap ->
            Ux05EvidenceFiles.write(context, "ux06-settings-360dp-light.png", bitmap)
        }
        select("默认画面")
        compose.waitForIdle()
        compose.onNodeWithTag("ux06-root").captureToImage().asAndroidBitmap().let { bitmap ->
            Ux05EvidenceFiles.write(context, "ux06-default-picture-360dp-light.png", bitmap)
        }
    }

    @Test
    fun narrowScreenLightThemeKeepsSummaryAndActionsReachable() {
        val repo = FakePreferencesRepository(ProjectDefaults(size = VideoSize.PORTRAIT_MEDIUM))
        val model = AppSettingsViewModel(repo, FakeGallery())
        show(model, darkTheme = false, width = 360.dp, fontScale = 1.3f)
        awaitReady(model)
        compose.onNodeWithText("9:16 · 720×1280", substring = true).assertExists()
        compose.onNodeWithText("默认画面").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-current-picture-size").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保存").assertExists()
    }

    @Test
    fun helpHasStepByStepInstructionsBackgroundChoicesAndExpandableAnswers() {
        val model = AppSettingsViewModel(FakePreferencesRepository(), FakeGallery())
        show(model, initial = SettingsPage.Guide, width = 360.dp, fontScale = 1.3f)
        awaitReady(model)
        compose.onNodeWithText("导入直播或本地视频").assertIsDisplayed()
        compose.onNodeWithText("预览并导出").performScrollTo().assertIsDisplayed()
        select("剪映合成")
        select("蓝幕")
        compose.onNodeWithText("选择蓝色做色度抠图", substring = true).performScrollTo().assertIsDisplayed()
        select("常见问题")
        select("导出的视频存在哪里？")
        compose.onNodeWithText("已有视频会留在原处", substring = true).assertIsDisplayed()
        select("导出的视频存在哪里？")
        compose.onNodeWithText("已有视频会留在原处", substring = true).assertDoesNotExist()
    }

    private class FakePreferencesRepository(
        var saved: ProjectDefaults = ProjectDefaults(),
    ) : AppPreferencesRepository {
        private val prefs = MutableStateFlow(AppPreferences())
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
