package com.pockt48.lrc_to_cc_video.ui.gallery

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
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
        compose.onNodeWithTag("works-clear-search").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("周末直播片段").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun initialEmptyHistoryHidesSearchAndFiltersAndKeepsCreationEntry() {
        val model = GalleryViewModel(FakeGallery(emptyList()))
        var starts = 0
        compose.setContent {
            ExportHistoryScreen(model, onOpen = {}, navigation = {}, onStart = { starts++ }, task = ExportState.Idle, onTask = {})
        }
        compose.waitUntil(5_000) { !model.history.value.loading }
        compose.waitForIdle()
        compose.onNodeWithText("搜索作品").assertDoesNotExist()
        compose.onNodeWithText("生成中").assertDoesNotExist()
        compose.onNodeWithText("已完成").assertDoesNotExist()
        compose.onNodeWithText("还没有生成记录").assertExists()
        compose.onNodeWithText("保存到相册的弹幕视频会出现在这里。").assertExists()
        compose.onNodeWithTag("works-start-creation").performClick()
        assertEquals(1, starts)
    }

    @Test
    fun activeOrFailedTaskIsVisibleWithActionInsteadOfEmptyState() {
        val model = GalleryViewModel(FakeGallery(emptyList()))
        val task = mutableStateOf<ExportState>(
            ExportState.Working(
                id = "running",
                progress = 42,
                stage = com.pockt48.lrc_to_cc_video.domain.model.ExportStage.Encoding,
                size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM,
                durationMs = 10_000,
                frameRateFps = 30,
                startedAtMs = 0L,
                projectName = "进行中的直播",
            ),
        )
        var taskClicks = 0
        compose.setContent {
            ExportHistoryScreen(model, onOpen = {}, navigation = {}, onStart = {}, task = task.value, onTask = { taskClicks++ })
        }
        compose.waitUntil(5_000) { !model.history.value.loading }
        compose.onNodeWithText("进行中的直播").assertExists()
        compose.onNodeWithText("正在渲染并写入 MP4").assertExists()
        compose.onNodeWithText("进行中的直播").performClick()
        assertEquals(1, taskClicks)

        compose.runOnIdle { task.value = ExportState.Failed("running", "编码器不可用") }
        compose.waitForIdle()
        compose.onNodeWithText("生成失败").assertExists()
        compose.onNodeWithText("编码器不可用").assertExists()
        compose.onNodeWithText("生成失败").performClick()
        assertEquals(2, taskClicks)
    }

    @Test
    fun filteredEmptyRecordsOfferViewAllAndPreserveMissingRecords() {
        val model = GalleryViewModel(FakeGallery(listOf(missing)))
        compose.setContent {
            ExportHistoryScreen(model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {})
        }
        compose.waitUntil(5_000) { model.history.value.videos.isNotEmpty() }
        compose.onNodeWithText("已完成").performClick()
        compose.onNodeWithText("失效的回放").assertDoesNotExist()
        compose.onNodeWithText("当前筛选下没有作品").assertExists()
        compose.onNodeWithTag("works-view-all").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("失效的回放").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("全部").assertExists()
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
