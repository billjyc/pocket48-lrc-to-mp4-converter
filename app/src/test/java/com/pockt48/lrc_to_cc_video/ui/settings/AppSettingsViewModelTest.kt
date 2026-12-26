package com.pockt48.lrc_to_cc_video.ui.settings

import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppSettingsViewModelTest {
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

    @Test
    fun loadsSavedDefaultsAndWritesOnlyOnExplicitPictureSave() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo = FakePreferencesRepository(
                ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.BLUE),
            )
            val model = AppSettingsViewModel(repo, FakeGallery())
            advanceUntilIdle()
            val loaded = model.uiState.value
            assertEquals(PreferencesStatus.Ready, loaded.status)
            assertEquals(VideoSize.LANDSCAPE_LARGE, loaded.defaults.size)
            assertEquals(VideoStyle.BLUE, loaded.defaults.background)
            assertEquals(loaded.defaults, loaded.savedDefaults)
            assertEquals(0, repo.updateCount)

            // 修改比例/分辨率/自定义尺寸只进入本地草稿，不提前保存。
            model.changeDefaults { it.copy(size = VideoSize.PORTRAIT_MEDIUM) }
            assertTrue(model.uiState.value.isDirty(DefaultsScope.Picture))
            model.changeDefaults { it.copy(size = VideoFrameSize.Custom(1000, 500)) }
            assertEquals(0, repo.updateCount)

            // 取消/放弃修改不写入仓库。
            model.discardDefaults()
            assertEquals(VideoSize.LANDSCAPE_LARGE, model.uiState.value.defaults.size)
            assertEquals(VideoStyle.BLUE, model.uiState.value.defaults.background)
            assertFalse(model.uiState.value.isDirty(DefaultsScope.Picture))
            assertEquals(0, repo.updateCount)

            // 显式保存写入一次，并同步本地为已保存状态。
            model.changeDefaults { it.copy(size = VideoFrameSize.Custom(1000, 500), background = VideoStyle.BLACK) }
            model.saveDefaults(DefaultsScope.Picture)
            advanceUntilIdle()
            assertEquals(1, repo.updateCount)
            assertEquals(VideoFrameSize.Custom(1000, 500), repo.saved.size)
            assertEquals(VideoStyle.BLACK, repo.saved.background)
            assertEquals(repo.saved, model.uiState.value.savedDefaults)
            assertFalse(model.uiState.value.isDirty(DefaultsScope.Picture))
            assertEquals(PreferencesStatus.Saved, model.uiState.value.status)

            // 重复保存不会重复写入旧数据。
            model.saveDefaults(DefaultsScope.Picture)
            advanceUntilIdle()
            assertEquals(1, repo.updateCount)

            // 重新创建 ViewModel（模拟 App 重启）读取到最新保存值。
            val recreated = AppSettingsViewModel(repo, FakeGallery())
            advanceUntilIdle()
            assertEquals(VideoFrameSize.Custom(1000, 500), recreated.uiState.value.savedDefaults?.size)
            assertEquals(VideoStyle.BLACK, recreated.uiState.value.savedDefaults?.background)
            assertEquals(recreated.uiState.value.defaults, recreated.uiState.value.savedDefaults)

            // 文本保存不覆盖画面尺寸/背景。
            val text = recreated.uiState.value.defaults.text.copy(fontSizePx = 36)
            recreated.changeDefaults { it.copy(text = text) }
            recreated.saveDefaults(DefaultsScope.Text)
            advanceUntilIdle()
            assertEquals(2, repo.updateCount)
            assertEquals(VideoFrameSize.Custom(1000, 500), repo.saved.size)
            assertEquals(VideoStyle.BLACK, repo.saved.background)
            assertEquals(text, repo.saved.text)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun styleLayoutAndScrollAreDraftsUntilSavedAndFolderChangesSurviveReload() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo = FakePreferencesRepository()
            val model = AppSettingsViewModel(repo, FakeGallery())
            advanceUntilIdle()
            model.changeStyle(VideoStyle(row = 48, visible = 6, animationMs = 500))
            assertTrue(model.uiState.value.isDirty(DefaultsScope.Text))
            assertFalse(model.uiState.value.isDirty(DefaultsScope.Picture))
            assertEquals(0, repo.updateCount)
            model.saveDefaults(DefaultsScope.Text)
            advanceUntilIdle()
            assertEquals(ProjectDefaults(row = 48, visible = 6, animationMs = 500), repo.saved)
            model.restoreStyle()
            assertEquals(ProjectDefaults(), model.uiState.value.defaults)
            model.discardDefaults()
            assertEquals(repo.saved, model.uiState.value.defaults)
            model.changeExportFolder("DCIM/直播/高光")
            advanceUntilIdle()
            model.changeExportFolder("Movies/../../bad")
            val second = AppSettingsViewModel(repo, FakeGallery())
            advanceUntilIdle()
            assertEquals("DCIM/直播/高光", second.uiState.value.output.galleryPath)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun gallerySelectionPreservesLegacyFoldersAndRejectsUnsupportedPaths() {
        assertEquals("Movies/直播弹幕", OutputPreferences().galleryPath)
        assertEquals("Movies/DCIM", OutputPreferences.galleryPath("DCIM"))
        assertEquals("DCIM", OutputPreferences.galleryPath("DCIM/"))
        for (id in listOf("primary:Movies/回放/合集", "primary:DCIM/直播", "primary:Movies", "primary:DCIM")) {
            assertEquals(id.substringAfter(':'), OutputPreferences.galleryPath(requireNotNull(OutputPreferences.selectedFolder(id))))
        }
        for (id in listOf("primary:Download", "sdcard:Movies/A", "primary:Movies/../a", "primary:Movies/.hidden",
            "primary:DCIM//a", "primary:MoviesOther/a", "primary:DCIM/.", "primary:Movies/..", "primary:/Movies")) {
            assertNull(id, OutputPreferences.selectedFolder(id))
        }
    }

    @Test
    fun exportPictureSummaryMapsPresetAndCustomSizes() {
        val preset = defaultPictureSummary(ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE))
        assertEquals("16:9", preset.aspectLabel)
        assertEquals("1920×1080", preset.resolutionLabel)
        assertNull(preset.customSizeLabel)

        val portrait = defaultPictureSummary(ProjectDefaults(size = VideoSize.PORTRAIT_MEDIUM))
        assertEquals("9:16", portrait.aspectLabel)
        assertEquals("720×1280", portrait.resolutionLabel)
        assertNull(portrait.customSizeLabel)

        val custom = defaultPictureSummary(ProjectDefaults(size = VideoFrameSize.Custom(1000, 500)))
        assertEquals("2:1", custom.aspectLabel)
        assertEquals("自定义", custom.resolutionLabel)
        assertEquals("1000×500", custom.customSizeLabel)
    }

    @Test
    fun newProjectDefaultsUseLatestSizeWithoutAffectingExistingStyleInstances() {
        val existingStyle = ProjectDefaults(size = VideoSize.PORTRAIT_MEDIUM, background = VideoStyle.GREEN).newStyle()
        val updated = ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.BLUE)
        val nextStyle = updated.newStyle()
        assertEquals(VideoSize.PORTRAIT_MEDIUM, existingStyle.size)
        assertEquals(VideoStyle.GREEN, existingStyle.background)
        assertEquals(VideoSize.LANDSCAPE_LARGE, nextStyle.size)
        assertEquals(VideoStyle.BLUE, nextStyle.background)
    }
}
