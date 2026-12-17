package com.pockt48.lrc_to_cc_video.ui.gallery

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExportHistoryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = GalleryVideo("content://done", "done.mp4", 10_000, 1_000, 1280, 720, "Movies", 2_000,
        displayName = "周末直播片段")
    private val missing = GalleryVideo("content://missing", "missing.mp4", 10_000, 1_000, 1280, 720, "Movies", 1_000,
        displayName = "失效的回放", available = false)

    @Test
    fun missingFilesAreGroupedAsIncompleteRecordsAndNeverSilentlyRemoved() {
        val gallery = FakeGallery(listOf(done, missing))
        val model = GalleryViewModel(gallery)
        compose.setContent {
            ExportHistoryScreen(model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {})
        }
        compose.waitUntil(5_000) { model.history.value.videos.size == 2 }
        compose.onNodeWithText("已完成作品").assertExists()
        compose.onNodeWithTag("works-incomplete-section").performScrollTo().assertExists()
        compose.onNodeWithText("失效的回放").performScrollTo().assertExists()
        // 文件失效的记录只有“移除记录”，没有删除文件。
        compose.onAllNodesWithContentDescription("作品操作")[1].performClick()
        compose.onNodeWithText("删除视频").assertDoesNotExist()
        compose.onNodeWithText("仅移出历史").assertExists()
        // “已完成”筛选只显示可用作品，失效记录保留在仓库中。
        compose.onNodeWithText("已完成").performClick()
        compose.onNodeWithText("失效的回放").assertDoesNotExist()
        compose.onNodeWithTag("works-incomplete-section").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(gallery.removed.isEmpty())
            assertEquals(2, model.history.value.videos.size)
        }
    }

    @Test
    fun searchWithoutMatchesShowsTheEmptyResult() {
        val model = GalleryViewModel(FakeGallery(listOf(done)))
        compose.setContent {
            ExportHistoryScreen(model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {})
        }
        compose.waitUntil(5_000) { model.history.value.videos.isNotEmpty() }
        compose.onNodeWithText("搜索作品").performTextInput("不存在")
        compose.onNodeWithText("周末直播片段").assertDoesNotExist()
        compose.onNodeWithText("没有匹配的作品", substring = true).assertExists()
    }

    private class FakeGallery(private val videos: List<GalleryVideo>) : GalleryVideos {
        private val signal = MutableSharedFlow<Unit>()
        val removed = mutableListOf<String>()
        override val changes = signal.onSubscription { emit(Unit) }
        override suspend fun list() = videos
        override suspend fun delete(uri: String): Boolean { removed += uri; return true }
        override suspend fun hide(uri: String) { removed += uri }
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun find(uri: String) = videos.firstOrNull { it.uri == uri }
    }
}
