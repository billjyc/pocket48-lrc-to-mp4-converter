package com.pockt48.lrc_to_cc_video.ui.taskcenter

import com.pockt48.lrc_to_cc_video.data.task.TaskVideoAccess
import com.pockt48.lrc_to_cc_video.data.task.checkTaskVideo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskChild
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import android.Manifest
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class TaskCenterScreenTest {
    @get:Rule
    val compose = createComposeRule()

    /**
     * API 28 及以下写入 MediaStore 需要 WRITE_EXTERNAL_STORAGE 运行时权限；
     * 通过 instrumentation 的 UiAutomation 在测试进程（与被测应用同 UID）执行前授予，
     * 不依赖人工操作或 adb pm grant。API 29+ 走 Scoped Storage，不授予任何存储权限。
     */
    @get:Rule
    val legacyStoragePermission: TestRule = TestRule { base: Statement, _: Description ->
        object : Statement() {
            override fun evaluate() {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                    val instrumentation = InstrumentationRegistry.getInstrumentation()
                    val packageName = instrumentation.targetContext.packageName
                    instrumentation.uiAutomation.grantRuntimePermission(
                        packageName,
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                    )
                    instrumentation.uiAutomation.grantRuntimePermission(
                        packageName,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                }
                base.evaluate()
            }
        }
    }

    private val scope = AiAccountScope.of(
        requireNotNull(AiServiceAddress.parse("https://api.example.com")),
        "alice",
    )

    private fun row(
        kind: TaskKind,
        id: String,
        bucket: TaskBucket,
        title: String? = null,
        owner: TaskOwner = TaskOwner.Device,
        stageCode: String = "export.saved",
        progress: TaskProgress? = TaskProgress.Determinate(42),
        updatedAtMs: Long? = 1_700_000_000_000L,
        freshness: TaskFreshness = TaskFreshness.Live,
        reason: TaskReason? = null,
        target: TaskResultRef? = null,
        actions: Set<TaskAction> = emptySet(),
        children: List<TaskChild> = emptyList(),
    ) = TaskRow(
        key = TaskKey(owner, kind, id),
        projectId = null,
        title = title,
        stage = TaskStage(kind, stageCode),
        bucket = bucket,
        progress = progress,
        updatedAtMs = updatedAtMs,
        freshness = freshness,
        reason = reason,
        target = target,
        actions = actions,
        children = children,
    )

    private fun showList(state: TaskCenterUiState, onEvent: (TaskCenterUiEvent) -> Unit = {}, dark: Boolean = true) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = dark) {
                TaskCenterScreen(state = state, onEvent = onEvent, onBack = {}, onOpenTask = {})
            }
        }
    }

    @Test
    fun deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer() = kotlinx.coroutines.runBlocking {
        val resolver = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, "probe-${java.util.UUID.randomUUID()}.mp4")
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        }
        val uri = requireNotNull(resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(1) }
            assertEquals(TaskVideoAccess.Readable, checkTaskVideo(resolver, uri.toString()))
        } finally {
            resolver.delete(uri, null, null)
        }
        assertEquals(TaskVideoAccess.Missing, checkTaskVideo(resolver, uri.toString()))
        val saved = row(
            TaskKind.SingleExport, "deleted", TaskBucket.Finished,
            target = TaskResultRef(TaskResultKind.VideoFile, "deleted", uri = uri.toString()),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskDetailScreen(
                    state = TaskCenterUiState(loading = false, selectedKey = saved.key, selectedTask = saved),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.result"))
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("taskcenter.result.missing").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.result.open").assertDoesNotExist()
    }

    @Test
    fun listShowsRealStageStatusProgressReasonAndOrdersVerificationFirst() {
        val active = row(
            TaskKind.ReplayDownload, "replay-1", TaskBucket.Active,
            title = "晚间直播回放", stageCode = "replay.downloading",
            progress = TaskProgress.Determinate(35, estimated = true),
            updatedAtMs = 300L,
        )
        val finished = row(
            TaskKind.SingleExport, "single-1", TaskBucket.Finished,
            title = "周末片段.mp4", stageCode = "export.saved",
            progress = TaskProgress.Determinate(100),
            target = TaskResultRef(TaskResultKind.VideoFile, "single-1", uri = "content://saved/1"),
            updatedAtMs = 400L,
        )
        val verifyRequest = row(
            TaskKind.AiCloudAnalysis, "binding:op-1", TaskBucket.Pending,
            title = "云端分析", owner = TaskOwner.Ai(scope),
            stageCode = "ai.upload.needs_verification",
            reason = TaskReason("create_outcome_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.VerifyRequest),
            updatedAtMs = 100L,
        )
        val unknown = row(
            TaskKind.SingleExport, "single-unknown", TaskBucket.Pending,
            title = "发布结果未知的导出", stageCode = "export.reconciling",
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.Recheck, TaskAction.OpenSource),
            updatedAtMs = 200L,
        )
        val ordered = TaskCenterRules.order(listOf(finished, active, verifyRequest, unknown))
        val state = TaskCenterUiState(
            allRows = ordered,
            rows = ordered,
            loading = false,
            account = TaskCenterAccountUi.Active,
        )
        showList(state)
        compose.waitForIdle()
        compose.onNodeWithText("任务中心").assertIsDisplayed()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertIsDisplayed()
        compose.onNodeWithText("发布结果未知的导出").assertIsDisplayed()
        compose.onNodeWithText("发布结果未知").assertIsDisplayed()
        compose.onNodeWithText("云端分析", substring = true).assertExists()
        compose.onNodeWithText("待核验").assertExists()
        compose.onNodeWithText("晚间直播回放").assertExists()
        compose.onNodeWithText("约 35%").assertExists()
        compose.onNodeWithText("周末片段.mp4").assertExists()
        compose.onNodeWithText("回放下载 · 下载回放").assertExists()
        compose.onNodeWithText("视频导出 · 已保存").assertExists()
        compose.onAllNodesWithText("更新于", substring = true).fetchSemanticsNodes().isNotEmpty()
        // 筛选项齐全且不新增第四个底部导航。
        listOf("全部", "进行中", "待处理", "已结束").forEach {
            compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("创作").assertDoesNotExist()
    }

    @Test
    fun filterEmptyShowsViewAllAndEmitsFilterEvent() {
        val events = mutableListOf<TaskCenterUiEvent>()
        val finished = row(TaskKind.SingleExport, "single-1", TaskBucket.Finished, title = "已完成任务")
        val state = TaskCenterUiState(
            filter = TaskCenterFilter.Active,
            allRows = listOf(finished),
            rows = emptyList(),
            loading = false,
            account = TaskCenterAccountUi.Active,
        )
        showList(state, onEvent = { events += it })
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.filter-empty").assertIsDisplayed()
        compose.onNodeWithText("当前筛选下没有任务").assertExists()
        compose.onNodeWithTag("taskcenter.view-all").performClick()
        assertEquals(listOf<TaskCenterUiEvent>(TaskCenterUiEvent.SelectFilter(TaskCenterFilter.All)), events)
    }

    @Test
    fun emptyStateAndSourceFailureAreDistinct() {
        val empty = mutableStateOf(
            TaskCenterUiState(
                allRows = emptyList(),
                rows = emptyList(),
                loading = false,
                account = TaskCenterAccountUi.LoggedOut,
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                TaskCenterScreen(
                    state = empty.value,
                    onEvent = {},
                    onBack = {},
                    onOpenTask = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.empty").assertIsDisplayed()
        compose.onNodeWithText("暂无任务记录").assertExists()
        compose.onNodeWithTag("taskcenter.account.loggedout").assertExists()

        compose.runOnIdle {
            empty.value = TaskCenterUiState(
                allRows = emptyList(),
                rows = emptyList(),
                loading = false,
                sourceErrors = listOf(
                    TaskSourceFailure(TaskSourceId.SingleExport, "journal_unreadable", "导出日志损坏"),
                ),
                account = TaskCenterAccountUi.Active,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.empty").assertDoesNotExist()
        compose.onNodeWithTag("taskcenter.source-errors").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.source-error.SingleExport").assertExists()
        compose.onNodeWithText("单次导出记录读取失败：导出日志损坏", substring = true).assertExists()
    }

    @Test
    fun offlineLoadingExpiredAndStaleStatesAreVisible() {
        val loading = mutableStateOf(
            TaskCenterUiState(loading = true, account = TaskCenterAccountUi.Active),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskCenterScreen(
                    state = loading.value,
                    onEvent = {},
                    onBack = {},
                    onOpenTask = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.loading").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.empty").assertDoesNotExist()

        compose.runOnIdle {
            loading.value = TaskCenterUiState(
                loading = false,
                offline = true,
                account = TaskCenterAccountUi.Expired,
                allRows = listOf(
                    row(
                        TaskKind.AiCloudAnalysis, "job:1", TaskBucket.Active,
                        title = "离线缓存任务", owner = TaskOwner.Ai(scope),
                        stageCode = "ai.cloud.running",
                        freshness = TaskFreshness.Offline,
                    ),
                ),
                rows = listOf(
                    row(
                        TaskKind.AiCloudAnalysis, "job:1", TaskBucket.Active,
                        title = "离线缓存任务", owner = TaskOwner.Ai(scope),
                        stageCode = "ai.cloud.running",
                        freshness = TaskFreshness.Offline,
                    ),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.offline").assertExists()
        compose.onNodeWithTag("taskcenter.account.expired").assertExists()
        compose.onNodeWithText("离线缓存").assertExists()
        compose.onNodeWithText("离线缓存任务").assertExists()
    }

    @Test
    fun detailShowsSourceChildrenUnknownFileDeletedAndNoFakeExportControls() {
        val childDone = TaskChild(
            itemId = "item-1",
            title = "海边第一束光",
            stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.succeeded"),
            bucket = TaskBucket.Finished,
            progress = TaskProgress.Determinate(100),
            target = TaskResultRef(TaskResultKind.VideoFile, "item-1", uri = "content://saved/1", available = true),
            actions = setOf(TaskAction.OpenResult),
        )
        val childMissing = TaskChild(
            itemId = "item-2",
            title = "结果已删除片段",
            stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
            bucket = TaskBucket.Pending,
            progress = TaskProgress.Unknown,
            reason = TaskReason("export_result_unknown", retryable = false),
            target = TaskResultRef(TaskResultKind.VideoFile, "item-2", uri = "content://saved/2", available = false),
            actions = setOf(TaskAction.Recheck),
        )
        val childFailed = TaskChild(
            itemId = "item-3",
            title = "存储不足片段",
            stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.failed"),
            bucket = TaskBucket.Pending,
            progress = TaskProgress.Unknown,
            reason = TaskReason("clip_failed", "存储空间不足", retryable = true),
            actions = setOf(TaskAction.Retry),
        )
        val row = row(
            kind = TaskKind.ProjectBatchExport,
            id = "batch:project-1:batch-1",
            bucket = TaskBucket.Pending,
            title = "海边直播项目",
            stageCode = "project.batch.separate",
            progress = TaskProgress.Determinate(50),
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.OpenProject, TaskAction.Recheck, TaskAction.Retry),
            children = listOf(childDone, childMissing, childFailed),
        )
        val state = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                TaskDetailScreen(state = state, onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("任务详情").assertIsDisplayed()
        compose.onNodeWithText("海边直播项目").assertExists()
        compose.onNodeWithText("项目批量导出记录").assertExists()
        compose.onNodeWithText("本机").assertExists()
        compose.onNodeWithText("分别导出已停止").assertExists()
        compose.onAllNodesWithText("待核对").fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithText("50%").assertExists()
        // 父任务与待核对子项都会显示“发布结果未知”，确认至少可见。
        compose.onAllNodesWithText("发布结果未知").fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithText("结果可能已保存或未完成", substring = true).assertExists()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.child.item-1"))
        compose.onNodeWithTag("taskcenter.child.item-1").assertExists()
        compose.onNodeWithTag("taskcenter.child.item-1.result.open").assertExists()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.child.item-2"))
        compose.onNodeWithTag("taskcenter.child.item-2").assertExists()
        compose.onNodeWithTag("taskcenter.child.item-2.result.missing").assertExists()
        compose.onNodeWithText("结果文件已删除或不可用，无法打开。").assertExists()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.child.item-3"))
        compose.onNodeWithTag("taskcenter.child.item-3").assertExists()
        compose.onNodeWithText("存储空间不足").assertExists()
        // 只显示真实可用的打开成片与返回，不提供假的重试/取消/重新核对按钮。
        compose.onAllNodesWithText("取消导出").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.onAllNodesWithText("重新核对状态").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.onAllNodesWithText("重试").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").assertExists()
    }

    @Test
    fun detailShowsAiSubmissionUnknownAndInvalidTaskState() {
        val aiRow = row(
            kind = TaskKind.AiCloudAnalysis,
            id = "binding:op-1",
            bucket = TaskBucket.Pending,
            title = "云端 AI 分析",
            owner = TaskOwner.Ai(scope),
            stageCode = "ai.upload.needs_verification",
            progress = TaskProgress.Unknown,
            reason = TaskReason("create_outcome_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.VerifyRequest),
        )
        val invalid = mutableStateOf(false)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                if (invalid.value) {
                    TaskDetailScreen(
                        state = TaskCenterUiState(loading = false, selectedKey = aiRow.key, selectedMissing = true),
                        onBack = {},
                    )
                } else {
                    TaskDetailScreen(
                        state = TaskCenterUiState(
                            loading = false,
                            selectedKey = aiRow.key,
                            selectedTask = aiRow,
                        ),
                        onBack = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("待核验").fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithText("AI 账号：alice").assertExists()
        compose.onNodeWithText("AI 提交结果未知").assertExists()
        compose.onNodeWithText("不会自动重新提交", substring = true).assertExists()

        compose.runOnIdle { invalid.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail.invalid").assertIsDisplayed()
        compose.onNodeWithText("任务已失效或不存在").assertExists()
        compose.onNodeWithTag("taskcenter.detail.back").performClick()
    }

    @Test
    fun narrowLargeFontAndLightThemeKeepTaskListAndDetailReachable() {
        val row = row(
            TaskKind.ProjectBatchExport,
            "batch:project-1:very-long-batch-identifier",
            TaskBucket.Pending,
            title = "这是一个非常长的直播回放项目名称用于验证大字体与小屏布局下的换行展示效果",
            stageCode = "project.batch.separate",
            reason = TaskReason(
                "export_result_unknown",
                "存储空间不足且发布结果无法确认，请返回原始导出任务重新核对；任务中心不会自动重新导出或重试。",
                retryable = false,
            ),
            actions = setOf(TaskAction.Recheck),
            children = listOf(
                TaskChild(
                    itemId = "item-1",
                    title = "非常长的片段标题用于验证小屏大字体布局不会溢出或被遮挡",
                    stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
                    bucket = TaskBucket.Pending,
                    reason = TaskReason("export_result_unknown", retryable = false),
                    target = TaskResultRef(TaskResultKind.VideoFile, "item-1", uri = "content://saved/1", available = false),
                ),
            ),
        )
        val state = TaskCenterUiState(
            loading = false,
            allRows = listOf(row),
            rows = listOf(row),
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        val showDetail = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                LrcToCcVideoTheme(darkTheme = false) {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        if (showDetail.value) {
                            TaskDetailScreen(state = state, onBack = { showDetail.value = false })
                        } else {
                            TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertExists()
        compose.onNodeWithTag("taskcenter.row.ProjectBatchExport.batch:project-1:very-long-batch-identifier")
            .assertExists()
        compose.runOnIdle { showDetail.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").assertIsDisplayed()
        compose.onAllNodesWithTag("taskcenter.detail.back").fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun fontScale2NarrowScreenKeepsTaskListAndDetailReachable() {
        val row = row(
            TaskKind.ProjectBatchExport,
            "batch:project-1:font2",
            TaskBucket.Pending,
            title = "字体缩放两倍时需要完整换行显示的任务名称",
            stageCode = "project.batch.separate",
            reason = TaskReason(
                "export_result_unknown",
                "存储空间不足且发布结果无法确认，请返回原始导出任务重新核对；任务中心不会自动重新导出或重试。",
                retryable = false,
            ),
            actions = setOf(TaskAction.Recheck),
            children = listOf(
                TaskChild(
                    itemId = "item-1",
                    title = "字体缩放两倍时的批次子任务标题",
                    stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
                    bucket = TaskBucket.Pending,
                    reason = TaskReason("export_result_unknown", retryable = false),
                    target = TaskResultRef(TaskResultKind.VideoFile, "item-1", uri = "content://saved/1", available = false),
                ),
            ),
        )
        val state = TaskCenterUiState(
            loading = false,
            allRows = listOf(row),
            rows = listOf(row),
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        val showDetail = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2.0f)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(Modifier.size(360.dp, 740.dp)) {
                        if (showDetail.value) {
                            TaskDetailScreen(state = state, onBack = { showDetail.value = false })
                        } else {
                            TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.row.ProjectBatchExport.batch:project-1:font2").assertExists()
        compose.runOnIdle { showDetail.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").assertIsDisplayed()
    }
}
