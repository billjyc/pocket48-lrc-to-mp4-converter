package com.pockt48.lrc_to_cc_video.ui.reviewfix

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.ReplayResumeState
import com.pockt48.lrc_to_cc_video.ui.editor.RenderTaskScreen
import com.pockt48.lrc_to_cc_video.ui.editor.VideoAssetPanel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterAccountUi
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-03 Review Fix 01：Compose 语义与无障碍节点验证（非真实语音听审）。
 * 覆盖控件语义名称、按钮角色/点击行为、筛选选中状态、进度表达、错误提示、弹窗焦点与按钮、
 * 任务列表阅读顺序与主要操作可达；真实 TalkBack 读屏与人工听审另见人工步骤记录。
 */
@RunWith(AndroidJUnit4::class)
class D3AccessibilityReviewTest {
    @get:Rule
    val compose = createComposeRule()

    private fun row(id: String, title: String, bucket: TaskBucket = TaskBucket.Pending) = TaskRow(
        key = TaskKey(TaskOwner.Device, TaskKind.SingleExport, id),
        projectId = "project-1",
        title = title,
        stage = TaskStage(TaskKind.SingleExport, if (bucket == TaskBucket.Active) "export.encoding" else "export.saved"),
        bucket = bucket,
        progress = if (bucket == TaskBucket.Active) {
            com.pockt48.lrc_to_cc_video.domain.task.TaskProgress.Determinate(42)
        } else {
            com.pockt48.lrc_to_cc_video.domain.task.TaskProgress.Unknown
        },
        updatedAtMs = 1_700_000_000_000L,
        actions = setOf(TaskAction.OpenResult),
        target = TaskResultRef(TaskResultKind.VideoFile, id, uri = "content://saved/$id", available = true),
    )

    @Test
    fun taskCenterFiltersExposeSelectedStateAndReadingOrder() {
        val active = row("active-1", "进行中的导出任务", TaskBucket.Active).copy(
            actions = setOf(TaskAction.Cancel),
        )
        val pending = row("pending-1", "待处理的任务")
        val state = TaskCenterUiState(
            filter = com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterFilter.All,
            loading = false,
            allRows = listOf(active, pending),
            rows = listOf(active, pending),
            account = TaskCenterAccountUi.Active,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
            }
        }
        compose.waitForIdle()
        fun chip(label: String) = compose.onNode(
            hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
        )
        chip("全部").assertIsSelected().assertHasClickAction()
        chip("进行中").assertIsNotSelected().assertHasClickAction()
        chip("待处理").assertIsNotSelected().assertHasClickAction()
        chip("已结束").assertIsNotSelected().assertHasClickAction()
        // 列表阅读顺序：进行中优先于待处理。
        val activeY = compose.onNodeWithTag("taskcenter.row.SingleExport.active-1")
            .fetchSemanticsNode().positionInRoot.y
        val pendingY = compose.onNodeWithText("待处理的任务").fetchSemanticsNode().positionInRoot.y
        assertTrue("进行中任务应排在待处理之前", activeY < pendingY)
        // 每个任务行有可读标题与真实操作，不重复描述。
        val titles = compose.onAllNodesWithText("待处理的任务").fetchSemanticsNodes()
        assertTrue("任务标题不应重复出现", titles.size == 1)
    }

    @Test
    fun taskDetailExposesErrorAndDisabledReasonWithoutFakeActions() {
        val missing = TaskRow(
            key = TaskKey(TaskOwner.Device, TaskKind.SingleExport, "missing-1"),
            projectId = "project-1",
            title = "成片已删除任务",
            stage = TaskStage(TaskKind.SingleExport, "export.saved"),
            bucket = TaskBucket.Pending,
            updatedAtMs = 1_700_000_000_000L,
            reason = TaskReason("export_result_missing", "结果文件已删除或不可用，无法打开。", retryable = false),
            actions = setOf(TaskAction.Recheck),
            target = TaskResultRef(
                TaskResultKind.VideoFile,
                "missing-1",
                uri = "content://saved/missing",
                available = false,
            ),
        )
        val state = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
            selectedKey = missing.key,
            selectedTask = missing,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                TaskDetailScreen(state = state, onBack = {}, onAction = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.result"))
        assertTrue(
            compose.onAllNodesWithText("结果文件已删除或不可用，无法打开。", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "不可打开的文件不应显示打开按钮",
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isEmpty(),
        )
        compose.onNodeWithTag("taskcenter.detail").performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").assertHasClickAction()
        assertTrue(
            "任务中心不提供假的重试/取消按钮",
            compose.onAllNodesWithText("重试").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun downloadProgressAndCancelSemanticsExposeDisabledState() {
        val source = ReplayMediaSource(
            liveId = "1",
            playlistUrl = "https://cdn.example.invalid/index.m3u8",
            title = "演示回放",
            streamerName = "主播",
            startedAtMs = 0L,
        )
        val state = mutableStateOf(
            ReplayDownloadState.Working(
                id = "replay-1",
                source = source,
                progress = ReplayDownloadProgress(
                    stage = ReplayDownloadStage.Downloading,
                    downloadedBytes = 3_000_000L,
                    totalBytes = 6_000_000L,
                    completedSegments = 5,
                    segmentCount = 10,
                ),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                VideoAssetPanel(
                    state = EditorUiState(replayDownload = state.value),
                    onEvent = {},
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        ).assertExists()
        compose.onNodeWithText("取消下载").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("正在下载分片 5/10").assertExists()
        // 取消中：取消按钮禁用且仍可读。
        compose.runOnIdle {
            state.value = (state.value as ReplayDownloadState.Working).copy(cancelling = true)
        }
        compose.waitForIdle()
        compose.onNodeWithText("正在取消…").assertExists()
        compose.onNodeWithText("取消下载").assertIsNotEnabled()
    }

    @Test
    fun redownloadDialogHasNamedButtonsAndModalSemantics() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                VideoAssetPanel(
                    state = EditorUiState(
                        replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = false),
                        replayResume = ReplayResumeState.NeedsReparse(),
                        replaySource = ReplayMediaSource(
                            liveId = "1",
                            playlistUrl = "https://cdn.example.invalid/index.m3u8",
                            title = "回放",
                            streamerName = "主播",
                            startedAtMs = 0L,
                        ),
                        replayRedownload = true,
                    ),
                    onEvent = {},
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNode(isDialog()).assertExists()
        compose.onNodeWithTag("replay.redownload.confirm").assertHasClickAction()
        compose.onNodeWithText("取消").assertHasClickAction()
        compose.onNodeWithText("重新解析并下载？").assertExists()
        compose.onNodeWithText("不会自动替换", substring = true).assertExists()
    }

    @Test
    fun exportProgressAndCancelConfirmExposeErrorsAndDisabledReason() {
        val working = ExportState.Working(
            id = "export-1",
            progress = 42,
            stage = ExportStage.Encoding,
            size = VideoSize.LANDSCAPE_MEDIUM,
            durationMs = 30_000,
            frameRateFps = 30,
            startedAtMs = 0L,
            projectName = "演示项目",
        )
        val state = mutableStateOf<ExportState>(working)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                RenderTaskScreen(
                    state = EditorUiState(
                        ready = true,
                        sourceName = "演示项目",
                        document = com.pockt48.lrc_to_cc_video.domain.model.LrcDocument(
                            listOf(com.pockt48.lrc_to_cc_video.domain.model.Comment(500L, "观众", "你好")),
                            emptyList(),
                        ),
                        timeline = listOf(com.pockt48.lrc_to_cc_video.domain.model.Comment(500L, "观众", "你好")),
                        style = com.pockt48.lrc_to_cc_video.domain.model.VideoStyle(durationMs = 30_000),
                        export = state.value,
                    ),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        ).assertExists()
        compose.onNodeWithTag("export.cancel").assertHasClickAction().performClick()
        compose.waitForIdle()
        compose.onNode(isDialog()).assertExists()
        compose.onNodeWithTag("export.cancel.continue").assertHasClickAction()
        compose.onNodeWithTag("export.cancel.confirm").assertHasClickAction().performClick()
        compose.waitForIdle()
        // 等待真实停止期间禁用重复取消，错误/状态文案可读。
        compose.onNodeWithTag("export.cancel").assertIsNotEnabled()
        compose.runOnIdle {
            state.value = ExportState.Failed("export-1", "存储空间不足，导出已安全停止")
        }
        compose.waitForIdle()
        compose.onNodeWithText("存储空间不足，导出已安全停止", substring = true).assertExists()
        compose.onNodeWithText("用当前草稿重新生成").assertExists().assertHasClickAction()
    }
}
