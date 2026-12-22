package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterAccountSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterReadModel
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSource
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceSlice
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TaskCenterBackNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private class StaticSession : TaskCenterSession {
        override val activeScope: Flow<AiAccountScope?> = flowOf(null)
    }

    private class StaticAccount : TaskCenterAccountSession {
        override val state: Flow<AiSessionState> = flowOf(AiSessionState.LoggedOut)
    }

    private class StaticSource(private val rows: List<TaskRow>) : TaskCenterSource {
        override val id = TaskSourceId.ReplayDownloads
        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> =
            flowOf(
                TaskSourceSlice(
                    source = id,
                    owner = owner,
                    generation = generation,
                    rows = rows,
                ),
            )
    }

    private fun row(id: String, bucket: TaskBucket, updatedAtMs: Long) = TaskRow(
        key = TaskKey(TaskOwner.Device, TaskKind.ReplayDownload, id),
        projectId = null,
        title = id,
        stage = TaskStage(TaskKind.ReplayDownload, "replay.saved"),
        bucket = bucket,
        progress = TaskProgress.Determinate(100),
        updatedAtMs = updatedAtMs,
        freshness = TaskFreshness.Live,
        version = 1L,
    )

    @Test
    fun detailBackRestoresFilterAndListAnchor() {
        val activeRows = (1..20).map { index ->
            row("任务-${index.toString().padStart(2, '0')}", TaskBucket.Active, index.toLong())
        }
        val finishedRows = listOf(
            row("已完成-1", TaskBucket.Finished, 100L),
            row("已完成-2", TaskBucket.Finished, 99L),
        )
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                session = StaticSession(),
                deviceSources = listOf(StaticSource(activeRows + finishedRows)),
                aiSources = emptyList(),
            ),
            account = StaticAccount(),
        )
        var page by mutableStateOf("list")
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val holder = rememberSaveableStateHolder()
                when (page) {
                    "list" -> holder.SaveableStateProvider("taskcenter-list") {
                        TaskCenterScreen(
                            state = state,
                            onEvent = viewModel::onEvent,
                            onBack = {},
                            onOpenTask = { key ->
                                viewModel.onEvent(TaskCenterUiEvent.OpenTask(key))
                                page = "detail"
                            },
                        )
                    }
                    else -> holder.SaveableStateProvider("taskcenter-detail") {
                        TaskDetailScreen(
                            state = state,
                            onBack = {
                                viewModel.onEvent(TaskCenterUiEvent.CloseTask)
                                page = "list"
                            },
                        )
                    }
                }
            }
        }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.size == 22 }
        compose.waitForIdle()

        // 选择“进行中”筛选并滚动到列表底部锚点。
        compose.onAllNodesWithText("进行中")[0].performClick()
        compose.waitForIdle()
        assertEquals(TaskCenterFilter.Active, viewModel.uiState.value.filter)
        compose.onNodeWithTag("taskcenter.list")
            .performScrollToNode(hasTestTag("taskcenter.row.ReplayDownload.任务-01"))
        compose.onNodeWithTag("taskcenter.row.ReplayDownload.任务-01").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithText("任务-01").assertExists()

        // 详情返回列表：筛选保持“进行中”，列表恢复到原锚点，不再显示已结束记录。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
        assertEquals(TaskCenterFilter.Active, viewModel.uiState.value.filter)
        compose.onNodeWithText("任务-01").assertExists()
        compose.onNodeWithText("已完成-1").assertDoesNotExist()
    }
}
