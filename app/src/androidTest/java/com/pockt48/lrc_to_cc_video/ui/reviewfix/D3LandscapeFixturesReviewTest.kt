package com.pockt48.lrc_to_cc_video.ui.reviewfix

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskChild
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.ReplayResumeState
import com.pockt48.lrc_to_cc_video.ui.editor.RenderTaskScreen
import com.pockt48.lrc_to_cc_video.ui.editor.VideoAssetPanel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterAccountUi
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-03 Review Fix 01：844×390dp 横屏 Compose 矩阵（任务中心列表/详情、下载恢复与重下确认、
 * 导出进度及取消确认、AI 上传核验、AI 批量导出），验证超长内容可滚动到达主操作。
 * 真机真实旋转/重建另由 D3OrientationDeviceTest 覆盖。
 */
@RunWith(AndroidJUnit4::class)
class D3LandscapeFixturesReviewTest {
    @get:Rule
    val compose = createComposeRule()

    private enum class Page { TaskList, TaskDetail, DownloadRecovery, RedownloadConfirm, ExportProgress, CancelConfirm, AiUploadVerify, AiBatch }

    @Composable
    private fun ScaledLandscape(fontScale: Float, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        val container = LocalWindowInfo.current.containerSize
        val widthDp = with(density) { container.width.toDp().value }.takeIf { it > 0f } ?: 844f
        val heightDp = with(density) { container.height.toDp().value }.takeIf { it > 0f } ?: 390f
        val scale = minOf(1f, widthDp / 844f, heightDp / 390f).coerceAtLeast(0.4f)
        CompositionLocalProvider(
            LocalDensity provides Density(density.density * scale, fontScale),
        ) {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.requiredWidth(844.dp).requiredHeight(390.dp)) { content() }
            }
        }
    }

    private fun row(): TaskRow = TaskRow(
        key = TaskKey(TaskOwner.Device, TaskKind.ProjectBatchExport, "landscape-row"),
        projectId = "project-1",
        title = "横屏超长任务标题用于验证滚动与主操作可达",
        stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.separate"),
        bucket = TaskBucket.Pending,
        updatedAtMs = 1_700_000_000_000L,
        reason = TaskReason("export_result_unknown", "发布结果未知，需要返回原始导出任务核对状态。", retryable = false),
        actions = setOf(TaskAction.Recheck),
        children = listOf(
            TaskChild(
                itemId = "child-1",
                title = "横屏子任务",
                stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
                bucket = TaskBucket.Pending,
                reason = TaskReason("export_result_unknown", retryable = false),
                target = TaskResultRef(TaskResultKind.VideoFile, "child-1", uri = "content://saved/1", available = false),
            ),
        ),
    )

    private fun replaySource() = ReplayMediaSource(
        liveId = "1",
        playlistUrl = "https://cdn.example.invalid/index.m3u8",
        title = "横屏回放标题",
        streamerName = "主播",
        startedAtMs = 0L,
    )

    @Test
    fun allD3PagesRemainReachableInLandscapeAtFontScale1And2() {
        var page by mutableStateOf(Page.TaskList)
        var fontScale by mutableStateOf(1f)
        val task = row()
        val taskState = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
            allRows = listOf(task),
            rows = listOf(task),
            selectedKey = task.key,
            selectedTask = task,
        )
        val interruptedSource = replaySource()
        val verifyState = AiTestStates.baseState(loggedIn = true).copy(
            screen = AiScreen.Transfer,
            job = AiJobUi(
                uploadTaskId = "task-1",
                uploadTask = AiUploadTaskState.Interrupted(
                    taskId = "task-1",
                    stage = AiAudioUploadStage.CreatingJob,
                    recoverable = true,
                    needsVerification = true,
                ),
            ),
        )
        val queue = AiClipExportQueue(
            jobId = "job_demo",
            items = listOf(
                AiClipExportItem(
                    clip = AiTestStates.clipSnapshot(id = "h1", title = "横屏高光片段"),
                    status = AiClipExportStatus.Succeeded,
                    progress = 100,
                    outputUri = "content://media/1",
                    filename = "h1.mp4",
                    updatedAtMs = 1L,
                ),
            ),
            updatedAtMs = 2L,
        )
        val batchState = AiTestStates.batchQueueState(queue).copy(screen = AiScreen.Batch)
        var showCancelConfirm by mutableStateOf(false)
        compose.setContent {
            ScaledLandscape(fontScale) {
                when (page) {
                    Page.TaskList -> TaskCenterScreen(taskState, {}, {}, {})
                    Page.TaskDetail -> TaskDetailScreen(taskState, onBack = {}, onAction = {})
                    Page.DownloadRecovery -> androidx.compose.foundation.layout.Column(
                        Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        VideoAssetPanel(
                            state = EditorUiState(
                                replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = false),
                                replayResume = ReplayResumeState.NeedsReparse("truncated_segment"),
                                replayInfo = interruptedSource,
                            ),
                            onEvent = {},
                            loadThumbnail = { _, _ -> null },
                            onAdjustRange = {},
                        )
                    }
                    Page.RedownloadConfirm -> androidx.compose.foundation.layout.Column(
                        Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        VideoAssetPanel(
                            state = EditorUiState(
                                replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = false),
                                replayResume = ReplayResumeState.NeedsReparse(),
                                replaySource = interruptedSource,
                                replayRedownload = true,
                            ),
                            onEvent = {},
                            loadThumbnail = { _, _ -> null },
                            onAdjustRange = {},
                        )
                    }
                    Page.ExportProgress, Page.CancelConfirm -> RenderTaskScreen(
                        state = EditorUiState(
                            ready = true,
                            export = ExportState.Working(
                                id = "export-1",
                                progress = 42,
                                stage = ExportStage.Encoding,
                                size = VideoSize.LANDSCAPE_MEDIUM,
                                durationMs = 30_000,
                                frameRateFps = 30,
                                startedAtMs = 0L,
                                projectName = "横屏导出项目",
                            ),
                        ),
                        onBack = {},
                        onHome = {},
                        onRetry = {},
                        onCancel = {},
                    )
                    Page.AiUploadVerify -> AiWorkspaceScreen(verifyState, {}, {}, {})
                    Page.AiBatch -> AiWorkspaceScreen(batchState, {}, {}, {})
                }
            }
        }
        listOf(1f, 2f).forEach { scale ->
            compose.runOnIdle {
                fontScale = scale
                showCancelConfirm = false
            }
            buildList {
                add(Page.TaskList)
                add(Page.TaskDetail)
                add(Page.DownloadRecovery)
                add(Page.RedownloadConfirm)
                add(Page.ExportProgress)
                add(Page.AiUploadVerify)
                add(Page.AiBatch)
            }.forEach { target ->
                compose.runOnIdle {
                    page = target
                    showCancelConfirm = false
                }
                compose.waitForIdle()
                when (target) {
                    Page.TaskList -> {
                        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
                        compose.onNodeWithTag("taskcenter.row.ProjectBatchExport.landscape-row").assertExists()
                    }
                    Page.TaskDetail -> {
                        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
                        compose.onNodeWithTag("taskcenter.detail")
                            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
                        compose.onNodeWithTag("taskcenter.detail.back").assertIsDisplayed()
                    }
                    Page.DownloadRecovery -> {
                        compose.onNodeWithText("重新下载").performScrollTo()
                            .assertIsDisplayed().assertHasClickAction()
                    }
                    Page.RedownloadConfirm -> {
                        compose.onNodeWithTag("replay.redownload.confirm").assertIsDisplayed().assertHasClickAction()
                    }
                    Page.ExportProgress -> {
                        compose.onNodeWithTag("export.cancel").assertIsDisplayed().assertHasClickAction()
                    }
                    Page.AiUploadVerify -> {
                        compose.onNodeWithTag("ai-transfer-verify-original").performScrollTo()
                            .assertIsDisplayed().assertHasClickAction()
                    }
                    Page.AiBatch -> {
                        compose.onNodeWithTag("ai-clip-item-h1").performScrollTo().assertExists()
                    }
                    else -> Unit
                }
            }
            // 取消确认框横屏可达。
            compose.runOnIdle {
                page = Page.ExportProgress
                showCancelConfirm = false
            }
            compose.waitForIdle()
            compose.onNodeWithTag("export.cancel").assertIsDisplayed().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("export.cancel.dialog").assertExists()
            compose.onNodeWithTag("export.cancel.confirm").assertHasClickAction()
            compose.onNodeWithTag("export.cancel.continue").performClick()
            compose.waitForIdle()
        }
    }
}
