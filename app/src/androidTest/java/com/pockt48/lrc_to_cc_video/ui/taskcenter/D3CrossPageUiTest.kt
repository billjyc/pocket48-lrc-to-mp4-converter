package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportResultScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.gallery.ResultOrigin
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class D3CrossPageUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun row(
        id: String = "single-1",
        kind: TaskKind = TaskKind.SingleExport,
        bucket: TaskBucket = TaskBucket.Pending,
        actions: Set<TaskAction> = setOf(TaskAction.OpenSource, TaskAction.OpenProject),
        reason: TaskReason? = null,
        version: Long = 1L,
    ) = TaskRow(
        key = TaskKey(TaskOwner.Device, kind, id),
        projectId = "project-1",
        title = "失败导出 $id",
        stage = TaskStage(kind, "export.failed"),
        bucket = bucket,
        reason = reason,
        actions = actions,
        version = version,
    )

    @Test
    fun taskDetailEmitsRevalidatedActionAndShowsHostError() {
        val current = row(
            actions = setOf(TaskAction.OpenSource, TaskAction.OpenProject, TaskAction.Recheck),
            reason = TaskReason("export_result_unknown", retryable = false),
        )
        val events = mutableListOf<TaskActionRequest>()
        var error by mutableStateOf<String?>(null)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskDetailScreen(
                    state = TaskCenterUiState(
                        loading = false,
                        selectedKey = current.key,
                        selectedTask = current,
                    ),
                    onBack = {},
                    onAction = { events += it },
                    actionError = error,
                )
            }
        }
        compose.onNodeWithTag("taskcenter.action.Recheck").performScrollTo().performClick()
        assertEquals(TaskDetailAction.Recheck, events.single().action)
        assertEquals(current.key, events.single().key)
        assertEquals(current.version, events.single().version)
        // 未知发布结果不提供直接重试动作。
        assertTrue(compose.onAllNodesWithTag("taskcenter.action.Retry").fetchSemanticsNodes().isEmpty())

        compose.runOnIdle { error = "任务状态已更新，请刷新后重新操作。" }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.action-error").assertExists()
    }

    @Test
    fun homeDynamicsShowsOnlyTwoRowsAndOpensDetail() {
        val rows = listOf(
            row("a", bucket = TaskBucket.Pending, actions = setOf(TaskAction.OpenSource)),
            row("b", bucket = TaskBucket.Active, actions = setOf(TaskAction.OpenSource)),
            row("c", bucket = TaskBucket.Pending, actions = setOf(TaskAction.OpenSource)),
        ).map { it.copy(updatedAtMs = 1_000L) }
        val opened = mutableListOf<TaskKey>()
        var all = 0
        val highlights = TaskActionRules.homeHighlights(rows)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                HomeTaskDynamicsSection(
                    rows = highlights,
                    onOpenTask = { opened += it.key },
                    onOpenTaskCenter = { all++ },
                )
            }
        }
        assertEquals(2, highlights.size)
        compose.onNodeWithText("任务动态").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("失败导出", substring = true).fetchSemanticsNodes().size)
        compose.onAllNodesWithText("失败导出", substring = true)[0].performClick()
        assertEquals(1, opened.size)
        compose.onNodeWithTag("home.task.view-all").performClick()
        assertEquals(1, all)
    }

    @Test
    fun taskOriginResultDoesNotAutoPlayOrShowNewExportSuccess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val video = GalleryVideo(
            uri = "content://fixture-task-result",
            name = "result.mp4",
            durationMs = 10_000,
            sizeBytes = 1_000,
            width = 1280,
            height = 720,
            folder = "Movies",
            createdAtMs = 1_000,
            displayName = "任务成片",
        )
        val model = GalleryViewModel(object : GalleryVideos {
            private val signal = MutableSharedFlow<Unit>()
            override val changes = signal.onSubscription { emit(Unit) }
            override suspend fun list() = listOf(video)
            override suspend fun delete(uri: String) = true
            override suspend fun hide(uri: String) = Unit
            override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
            override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
            override suspend fun clearThumbnails() = Unit
            override suspend fun find(uri: String) = video
        })
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                ExportResultScreen(
                    uri = video.uri,
                    model = model,
                    onBack = {},
                    origin = ResultOrigin.TaskDetail,
                )
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("任务成片").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("result.task-origin-hint").assertExists()
        compose.onNodeWithText(context.getString(R.string.d3_task_back_to_detail)).assertExists()
        // 任务来源不显示“刚导出成功”的提示文案，也不自动开始播放。
        assertTrue(compose.onAllNodesWithText(context.getString(R.string.editor_saved)).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText(context.getString(R.string.workspace_home)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun homeDynamicsHidesWithoutTasksAndShowsSingleTaskOnly() {
        val opened = mutableListOf<TaskKey>()
        var current by mutableStateOf(emptyList<TaskRow>())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                HomeTaskDynamicsSection(
                    rows = current,
                    onOpenTask = { opened += it.key },
                    onOpenTaskCenter = {},
                )
            }
        }
        // 无活动/待处理任务：不显示动态区域。
        assertTrue(compose.onAllNodesWithTag("home.task-dynamics").fetchSemanticsNodes().isEmpty())

        val single = row("only", actions = setOf(TaskAction.OpenSource))
        compose.runOnIdle { current = listOf(single) }
        compose.waitForIdle()
        compose.onNodeWithTag("home.task-dynamics").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("失败导出", substring = true).fetchSemanticsNodes().size)
        compose.onAllNodesWithText("失败导出", substring = true)[0].performClick()
        assertEquals(listOf(single.key), opened)
    }
}
