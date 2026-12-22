package com.pockt48.lrc_to_cc_video.ui.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
    fun runningExportIsNotShownInGalleryAndFailedShortcutRemainsAvailable() {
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
        // 前台导出运行中不在作品页展示进度卡，避免形成后台导出入口。
        compose.onNodeWithText("进行中的直播").assertDoesNotExist()
        compose.onNodeWithText("正在渲染并写入 MP4").assertDoesNotExist()
        assertEquals(0, taskClicks)

        compose.runOnIdle { task.value = ExportState.Failed("running", "编码器不可用") }
        compose.waitForIdle()
        compose.onNodeWithText("生成失败").assertExists()
        compose.onNodeWithText("编码器不可用").assertExists()
        compose.onNodeWithText("生成失败").performClick()
        assertEquals(1, taskClicks)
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

    @Test
    fun taskCenterEntryIsVisibleEvenWhenWorksIsEmptyAndDisabledDuringExport() {
        val model = GalleryViewModel(FakeGallery(emptyList()))
        val enabled = mutableStateOf(true)
        var opened = 0
        compose.setContent {
            ExportHistoryScreen(
                model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {},
                onOpenTaskCenter = { opened++ },
                taskCenterEnabled = enabled.value,
            )
        }
        compose.waitUntil(5_000) { !model.history.value.loading }
        compose.waitForIdle()
        // 空作品状态仍常驻任务中心入口，且不会新增第四个底部导航。
        compose.onNodeWithText("还没有生成记录").assertExists()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        compose.runOnIdle { enabled.value = false }
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsNotEnabled()
    }

    @Test
    fun taskCenterRoundTripPreservesSearchFilterAndListAnchor() {
        val videos = (1..20).map { index ->
            val label = index.toString().padStart(2, '0')
            GalleryVideo(
                "content://v$label", "v$label.mp4", 10_000, 1_000, 1280, 720, "Movies",
                createdAtMs = index.toLong() * 1_000,
                displayName = "作品-$label",
            )
        }
        val model = GalleryViewModel(FakeGallery(videos))
        val page = mutableStateOf("history")
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            if (page.value == "history") {
                holder.SaveableStateProvider("history") {
                    ExportHistoryScreen(
                        model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {},
                        onOpenTaskCenter = { page.value = "taskcenter" },
                        taskCenterEnabled = true,
                    )
                }
            } else {
                holder.SaveableStateProvider("taskcenter") {
                    Column {
                        Text("任务中心页")
                        Button(onClick = { page.value = "history" }) { Text("返回作品") }
                    }
                }
            }
        }
        compose.waitUntil(5_000) { model.history.value.videos.size == 20 }
        compose.waitForIdle()
        compose.onNodeWithTag("works-search").performTextInput("作品-1")
        compose.onNodeWithText("已完成").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("works-list").performScrollToNode(hasText("作品-10"))
        compose.onNodeWithText("作品-10").assertExists()

        compose.onNodeWithTag("works-task-center").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("任务中心页").assertExists()
        compose.onNodeWithText("返回作品").performClick()
        compose.waitForIdle()
        // 返回作品页后保留搜索词、筛选与列表锚点。
        compose.onNodeWithTag("works-search").assertTextContains("作品-1")
        compose.onNodeWithText("作品-10").assertExists()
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
