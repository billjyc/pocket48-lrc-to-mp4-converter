package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * D3-04 Compose 导航与会话隔离回归：
 * - 直接进入详情返回来源页面、快速连续进入/返回；
 * - 详情展示期间账号退出/过期立即清除旧账号内容并回到任务中心；
 * - A -> B -> A 快速切换与迟到回调不串账号；
 * - 选中任务被删除/失效时展示失效页；
 * - 配置重建后筛选、选中详情与返回目标保持。
 */
class TaskCenterNavigationStateTest {
    @get:Rule
    val compose = createComposeRule()

    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private class FakeSession(initial: AiAccountScope?) : TaskCenterSession {
        val flow = MutableStateFlow(initial)
        override val activeScope: Flow<AiAccountScope?> = flow
    }

    private class FakeAccount(initial: AiSessionState) : TaskCenterAccountSession {
        val flow = MutableStateFlow(initial)
        override val state: Flow<AiSessionState> = flow
    }

    private class StaticSource(
        override val id: TaskSourceId,
        private val rows: MutableStateFlow<List<TaskRow>>,
    ) : TaskCenterSource {
        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> =
            rows.map { TaskSourceSlice(id, owner, generation, rows = it) }
    }

    private class ScriptedAiSource : TaskCenterSource {
        override val id = TaskSourceId.AiTasks
        data class Call(val owner: TaskOwner, val generation: Long, val response: CompletableDeferred<TaskSourceSlice>)
        private val calls = mutableListOf<Call>()

        fun callCount(): Int = synchronized(calls) { calls.size }

        fun latestFor(scope: AiAccountScope): Call? = synchronized(calls) {
            calls.lastOrNull {
                val owner = it.owner
                owner is TaskOwner.Ai && owner.scope == scope
            }
        }

        fun complete(scope: AiAccountScope, rows: List<TaskRow>) {
            val call = latestFor(scope) ?: error("没有找到账号 $scope 的来源调用")
            call.response.complete(TaskSourceSlice(id, call.owner, call.generation, rows = rows))
        }

        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> = flow {
            val deferred = CompletableDeferred<TaskSourceSlice>()
            synchronized(calls) { calls += Call(owner, generation, deferred) }
            emit(deferred.await())
        }
    }

    private fun row(
        kind: TaskKind,
        id: String,
        bucket: TaskBucket,
        title: String? = null,
        owner: TaskOwner = TaskOwner.Device,
        updatedAtMs: Long = 1_000L,
    ): TaskRow = TaskRow(
        key = TaskKey(owner, kind, id),
        projectId = null,
        title = title ?: id,
        stage = TaskStage(kind, "export.saved"),
        bucket = bucket,
        progress = TaskProgress.Determinate(100),
        updatedAtMs = updatedAtMs,
        freshness = TaskFreshness.Live,
    )

    @Composable
    private fun TestHost(
        viewModel: TaskCenterViewModel,
        sourceKey: TaskKey?,
        initialPage: String = "source",
        onPage: (String) -> Unit = {},
    ) {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        var page by rememberSaveable { mutableStateOf(initialPage) }
        var pendingTaskDetail by rememberSaveable { mutableStateOf(false) }
        var taskDetailReturn by rememberSaveable { mutableStateOf("taskcenter") }
        val openTask: (TaskKey) -> Unit = { key ->
            if (page != "detail") {
                taskDetailReturn = if (page == "taskcenter") "taskcenter" else page
                viewModel.onEvent(TaskCenterUiEvent.OpenTask(key))
                pendingTaskDetail = true
            }
        }
        LaunchedEffect(state.selectedKey, state.loading, pendingTaskDetail, page) {
            when {
                pendingTaskDetail && state.selectedKey != null -> {
                    pendingTaskDetail = false
                    page = "detail"
                }
                page == "detail" && state.shouldLeaveDetail -> {
                    pendingTaskDetail = false
                    taskDetailReturn = "taskcenter"
                    page = "taskcenter"
                }
            }
        }
        val back: () -> Unit = {
            when (page) {
                "detail" -> {
                    pendingTaskDetail = false
                    viewModel.onEvent(TaskCenterUiEvent.CloseTask)
                    page = if (taskDetailReturn == "detail") "taskcenter" else taskDetailReturn
                }
                "taskcenter" -> {
                    pendingTaskDetail = false
                    viewModel.onEvent(TaskCenterUiEvent.CloseTask)
                    page = "source"
                }
                else -> page = "source"
            }
        }
        LaunchedEffect(page) { onPage(page) }
        LrcToCcVideoTheme(darkTheme = true) {
            when (page) {
                "source" -> Column {
                    Text("来源页面")
                    if (sourceKey != null) {
                        Button(
                            onClick = { openTask(sourceKey) },
                            modifier = Modifier.testTag("source.open-detail"),
                        ) { Text("打开任务详情") }
                    }
                    Button(
                        onClick = { page = "taskcenter" },
                        modifier = Modifier.testTag("source.open-taskcenter"),
                    ) { Text("进入任务中心") }
                }
                "taskcenter" -> TaskCenterScreen(
                    state = state,
                    onEvent = viewModel::onEvent,
                    onBack = back,
                    onOpenTask = openTask,
                )
                else -> TaskDetailScreen(state = state, onBack = back)
            }
        }
    }

    @Test
    fun directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent() {
        val deviceRows = MutableStateFlow(listOf(row(TaskKind.SingleExport, "single-1", TaskBucket.Finished, "单次导出成片")))
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                FakeSession(null),
                listOf(StaticSource(TaskSourceId.SingleExport, deviceRows)),
                emptyList(),
            ),
            account = FakeAccount(AiSessionState.LoggedOut),
        )
        val key = deviceRows.value.single().key
        compose.setContent { TestHost(viewModel, sourceKey = key) }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.isNotEmpty() }

        // 直接来源进入任务详情，返回应回到原来源页面而不是任务中心列表。
        compose.onNodeWithTag("source.open-detail").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("单次导出成片").assertExists()
        compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("来源页面").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("来源页面").assertIsDisplayed()

        // 快速连续进入/返回详情多次，最终保持稳定且无残留 pending 抢页。
        repeat(4) {
            compose.onNodeWithTag("source.open-detail").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.detail.back"))
            compose.onNodeWithTag("taskcenter.detail.back").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("来源页面").fetchSemanticsNodes().isNotEmpty() }
        }
        compose.onNodeWithText("来源页面").assertIsDisplayed()
    }

    @Test
    fun logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList() {
        val session = FakeSession(scopeA)
        val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
        val aiSource = ScriptedAiSource()
        val deviceRows = MutableStateFlow(listOf(row(TaskKind.SingleExport, "device-1", TaskBucket.Finished, "设备任务")))
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                session,
                listOf(StaticSource(TaskSourceId.SingleExport, deviceRows)),
                listOf(aiSource),
            ),
            account = account,
        )
        val aiKey = TaskKey(TaskOwner.Ai(scopeA), TaskKind.AiCloudAnalysis, "binding:job-1")
        compose.setContent { TestHost(viewModel, sourceKey = null, initialPage = "taskcenter") }
        compose.waitUntil(5_000) { aiSource.latestFor(scopeA) != null }
        val firstACall = aiSource.latestFor(scopeA)!!
        compose.runOnIdle { aiSource.complete(scopeA, listOf(row(TaskKind.AiCloudAnalysis, "binding:job-1", TaskBucket.Finished, "A 账号云端分析", TaskOwner.Ai(scopeA)))) }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.any { it.key == aiKey } }

        // 打开 AI 详情后退出登录：旧账号详情立即清除并回到任务中心，设备任务保留。
        compose.onNodeWithText("A 账号云端分析").performClick()
        compose.waitUntil(5_000) { viewModel.uiState.value.selectedKey == aiKey }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle {
            session.flow.value = null
            account.flow.value = AiSessionState.LoggedOut
        }
        compose.waitUntil(5_000) { viewModel.uiState.value.selectedKey == null }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("taskcenter.detail").assertDoesNotExist()
        assertEquals(0, compose.onAllNodesWithText("A 账号云端分析").fetchSemanticsNodes().size)
        compose.onNodeWithText("设备任务").assertExists()
        compose.onNodeWithTag("taskcenter.account.loggedout").assertExists()

        // 重新登录 A 后打开详情，再进入过期状态：同样清除旧详情并保留设备任务。
        compose.runOnIdle {
            session.flow.value = scopeA
            account.flow.value = AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE)
        }
        compose.waitUntil(5_000) {
            val latest = aiSource.latestFor(scopeA)
            latest != null && latest !== firstACall
        }
        compose.runOnIdle { aiSource.complete(scopeA, listOf(row(TaskKind.AiCloudAnalysis, "binding:job-1", TaskBucket.Finished, "A 账号云端分析", TaskOwner.Ai(scopeA)))) }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.any { it.key == aiKey } }
        compose.onNodeWithText("A 账号云端分析").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle {
            account.flow.value = AiSessionState.Expired(scopeA, expiresAtMs = 0L)
        }
        compose.waitUntil(5_000) { viewModel.uiState.value.selectedKey == null }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("taskcenter.account.expired").assertExists()
        compose.onNodeWithText("设备任务").assertExists()
        assertEquals(0, compose.onAllNodesWithText("A 账号云端分析").fetchSemanticsNodes().size)
    }

    @Test
    fun rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasksAndKeepsDeviceRows() {
        val session = FakeSession(scopeA)
        val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
        val aiSource = ScriptedAiSource()
        val deviceRows = MutableStateFlow(listOf(row(TaskKind.SingleExport, "device-1", TaskBucket.Finished, "设备任务")))
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                session,
                listOf(StaticSource(TaskSourceId.SingleExport, deviceRows)),
                listOf(aiSource),
            ),
            account = account,
        )
        compose.setContent { TestHost(viewModel, sourceKey = null, initialPage = "taskcenter") }
        compose.waitUntil(5_000) { aiSource.latestFor(scopeA) != null }
        val firstACall = aiSource.latestFor(scopeA)!!
        // A -> B -> A 快速切换，A/B 的旧调用均延迟到切换后才返回。
        compose.runOnIdle {
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
        }
        compose.waitUntil(5_000) { aiSource.latestFor(scopeB) != null }
        val bCall = aiSource.latestFor(scopeB)!!
        compose.runOnIdle {
            session.flow.value = scopeA
            account.flow.value = AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE)
        }
        compose.waitUntil(5_000) {
            val latest = aiSource.latestFor(scopeA)
            latest != null && latest !== firstACall
        }
        val secondACall = aiSource.latestFor(scopeA)!!
        // 迟到的旧 A/B 响应完成后也绝不能显示在当前界面；随后最新 A 响应到达才显示。
        compose.runOnIdle {
            firstACall.response.complete(
                TaskSourceSlice(aiSource.id, firstACall.owner, firstACall.generation, rows = listOf(row(TaskKind.AiCloudAnalysis, "A-old", TaskBucket.Finished, "A 旧任务", TaskOwner.Ai(scopeA)))),
            )
            bCall.response.complete(
                TaskSourceSlice(aiSource.id, bCall.owner, bCall.generation, rows = listOf(row(TaskKind.AiCloudAnalysis, "B-old", TaskBucket.Finished, "B 旧任务", TaskOwner.Ai(scopeB)))),
            )
            secondACall.response.complete(
                TaskSourceSlice(aiSource.id, secondACall.owner, secondACall.generation, rows = listOf(row(TaskKind.AiCloudAnalysis, "A-new", TaskBucket.Finished, "A 新任务", TaskOwner.Ai(scopeA)))),
            )
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("A 新任务").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("A 新任务").assertExists()
        assertEquals(0, compose.onAllNodesWithText("A 旧任务").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("B 旧任务").fetchSemanticsNodes().size)
        compose.onNodeWithText("设备任务").assertExists()
    }

    @Test
    fun deletedSelectedTaskShowsInvalidDetailAndBackReturnsToList() {
        val deviceRows = MutableStateFlow(listOf(row(TaskKind.SingleExport, "single-1", TaskBucket.Pending, "将被删除的任务")))
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                FakeSession(null),
                listOf(StaticSource(TaskSourceId.SingleExport, deviceRows)),
                emptyList(),
            ),
            account = FakeAccount(AiSessionState.LoggedOut),
        )
        compose.setContent { TestHost(viewModel, sourceKey = null, initialPage = "taskcenter") }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.isNotEmpty() }
        compose.onNodeWithText("将被删除的任务").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }

        compose.runOnIdle { deviceRows.value = emptyList() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail.invalid").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("任务已失效或不存在").assertExists()
        compose.onNodeWithTag("taskcenter.detail.back").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
    }

    @Test
    fun stateRestorationKeepsFilterSelectionAndBackTarget() {
        val restoration = StateRestorationTester(compose)
        val deviceRows = MutableStateFlow(
            listOf(
                row(TaskKind.SingleExport, "active-1", TaskBucket.Active, "进行中任务", updatedAtMs = 2L),
                row(TaskKind.SingleExport, "finished-1", TaskBucket.Finished, "已结束任务", updatedAtMs = 1L),
            ),
        )
        val viewModel = TaskCenterViewModel(
            readModel = TaskCenterReadModel(
                FakeSession(null),
                listOf(StaticSource(TaskSourceId.SingleExport, deviceRows)),
                emptyList(),
            ),
            account = FakeAccount(AiSessionState.LoggedOut),
        )
        restoration.setContent { TestHost(viewModel, sourceKey = null, initialPage = "taskcenter") }
        compose.waitUntil(5_000) { viewModel.uiState.value.allRows.size == 2 }
        compose.onAllNodesWithText("进行中")[0].performClick()
        compose.waitUntil(5_000) { viewModel.uiState.value.filter == TaskCenterFilter.Active }
        compose.onNodeWithText("进行中任务").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty() }

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithText("进行中任务").assertExists()
        compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        // 重建后筛选与列表内容保持，不显示已结束记录。
        compose.onNodeWithText("进行中任务").assertExists()
        assertEquals(0, compose.onAllNodesWithText("已结束任务").fetchSemanticsNodes().size)
    }
}
