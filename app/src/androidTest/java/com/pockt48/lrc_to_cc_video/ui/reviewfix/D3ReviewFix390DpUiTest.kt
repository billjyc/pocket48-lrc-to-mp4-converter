package com.pockt48.lrc_to_cc_video.ui.reviewfix

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskChild
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.ImportScreen
import com.pockt48.lrc_to_cc_video.ui.editor.ProjectExportBatchContent
import com.pockt48.lrc_to_cc_video.ui.editor.ReplayResumeState
import com.pockt48.lrc_to_cc_video.ui.editor.RenderTaskScreen
import com.pockt48.lrc_to_cc_video.ui.editor.VideoAssetPanel
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportHistoryScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterAccountUi
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.scrollLazyListToNode
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-03 Review Fix 01：390dp 独立 Compose 夹具矩阵。
 *
 * 覆盖 创作首页、作品库、任务中心列表、任务详情、视频素材下载恢复、重新下载确认框、
 * 普通导出进度、项目批量导出、AI 上传核验、AI 批量导出；
 * 每个页面覆盖字体缩放 1.0 / 1.5 / 2.0 与浅色/深色主题，并含长标题/长文件名/异常/空状态。
 * 同时校验主要操作可达、可点击且高度满足触控规范（≥44dp，生产按钮为 ≥48dp）。
 */
@RunWith(AndroidJUnit4::class)
class D3ReviewFix390DpUiTest {
    @get:Rule
    val compose = createComposeRule()

    private data class UiConfig(val fontScale: Float, val dark: Boolean)

    private val configs = listOf(
        UiConfig(fontScale = 1.0f, dark = false),
        UiConfig(fontScale = 1.0f, dark = true),
        UiConfig(fontScale = 1.5f, dark = false),
        UiConfig(fontScale = 1.5f, dark = true),
        UiConfig(fontScale = 2.0f, dark = false),
        UiConfig(fontScale = 2.0f, dark = true),
    )

    @Composable
    private fun Scaled390(config: UiConfig, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        val container = LocalWindowInfo.current.containerSize
        val widthDp = with(density) { container.width.toDp().value }.takeIf { it > 0f } ?: 390f
        val heightDp = with(density) { container.height.toDp().value }.takeIf { it > 0f } ?: 844f
        val scale = minOf(1f, widthDp / 390f, heightDp / 844f).coerceAtLeast(0.45f)
        CompositionLocalProvider(
            LocalDensity provides Density(density.density * scale, config.fontScale),
        ) {
            LrcToCcVideoTheme(darkTheme = config.dark) {
                Box(Modifier.requiredWidth(390.dp).requiredHeight(844.dp)) { content() }
            }
        }
    }

    @Test
    fun creationHomeReachableAt390DpAllFontScalesAndThemes() {
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                ImportScreen(
                    state = EditorUiState(
                        ready = true,
                        recentImports = listOf(
                            RecentImport(
                                "这是一个特别特别长的直播回放项目标题用于验证390dp换行与不裁切",
                                CommentSource.File("content://review/home/long-name-project-demo.mp4"),
                            ),
                        ),
                        sourceName = "超长文件名_2026_12_22_直播回放全场合集_最终版.mp4",
                    ),
                    onEvent = {},
                    onEdit = {},
                    onTask = {},
                    onHelp = {},
                    navigation = {},
                    onTemplates = {},
                    onNewTemplate = {},
                    templates = emptyList(),
                    onApplyTemplate = {},
                    loadImage = { _, _ -> error("unused") },
                )
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithText("开始创作").performScrollTo().assertIsDisplayed()
                .assertHasClickAction().assertHeightIsAtLeast(44.dp)
            compose.onNodeWithText("我的模板").performScrollTo().assertExists()
        }
    }

    @Test
    fun galleryReachableAt390DpAllFontScalesAndThemes() {
        val completedTitle = "非常长的已导出作品文件名_2026年12月22日_直播回放高光合集_最终版.mp4"
        val incompleteTitle = "已失效的超长回放作品名称_需要用户确认后再处理.mp4"
        val model = GalleryViewModel(
            FakeGallery(
                listOf(
                    GalleryVideo(
                        "content://review/done",
                        "done.mp4",
                        30_000,
                        1_234_567,
                        1280,
                        720,
                        "幕刻",
                        2_000,
                        displayName = completedTitle,
                    ),
                    GalleryVideo(
                        "content://review/missing",
                        "missing.mp4",
                        10_000,
                        1_000,
                        1280,
                        720,
                        "幕刻",
                        1_000,
                        displayName = incompleteTitle,
                        available = false,
                    ),
                ),
            ),
        )
        val actionsLabel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.phase8_work_actions)
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                ExportHistoryScreen(
                    model = model,
                    onOpen = {},
                    navigation = {},
                    onStart = {},
                    task = ExportState.Idle,
                    onTask = {},
                    onOpenTaskCenter = {},
                )
            }
        }
        compose.waitUntil(5_000) { model.history.value.videos.size == 2 }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithTag("works-task-center").assertIsDisplayed().assertHasClickAction()
            compose.onNodeWithTag("works-list").assertExists()
            // 每个配置从列表顶部开始，隔离上一配置遗留的滚动位置。
            compose.onNodeWithTag("works-list").performScrollToIndex(0)
            compose.waitForIdle()
            compose.onNodeWithTag("works-search").assertExists().assertIsDisplayed()

            val completedCard = hasTestTag("works-card") and
                hasAnyDescendant(hasText(completedTitle, substring = true))
            compose.scrollLazyListToNode("works-list", completedCard)
            compose.onNodeWithText(completedTitle, substring = true).assertExists().assertIsDisplayed()
            compose.onNode(
                hasContentDescription(actionsLabel) and hasAnyAncestor(completedCard) and hasClickAction(),
            ).assertIsDisplayed()

            compose.scrollLazyListToNode("works-list", hasTestTag("works-incomplete-section"))
            compose.onNodeWithTag("works-incomplete-section").assertExists().assertIsDisplayed()

            val incompleteCard = hasTestTag("works-card") and
                hasAnyDescendant(hasText(incompleteTitle, substring = true))
            compose.scrollLazyListToNode("works-list", incompleteCard)
            compose.onNodeWithText(incompleteTitle, substring = true).assertExists().assertIsDisplayed()
            compose.onNode(
                hasContentDescription(actionsLabel) and hasAnyAncestor(incompleteCard) and hasClickAction(),
            ).assertIsDisplayed()
        }
    }

    @Test
    fun galleryEmptyStateAt390Dp() {
        val model = GalleryViewModel(FakeGallery(emptyList()))
        var config by mutableStateOf(UiConfig(2.0f, true))
        compose.setContent {
            Scaled390(config) {
                ExportHistoryScreen(
                    model = model,
                    onOpen = {},
                    navigation = {},
                    onStart = {},
                    task = ExportState.Idle,
                    onTask = {},
                )
            }
        }
        compose.waitUntil(5_000) { !model.history.value.loading }
        compose.waitForIdle()
        compose.onNodeWithText("还没有生成记录").assertExists()
        compose.onNodeWithTag("works-start-creation")
            .assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(44.dp)
        compose.runOnIdle { config = config.copy(dark = !config.dark, fontScale = 1.5f) }
        compose.waitForIdle()
        compose.onNodeWithTag("works-start-creation").assertHasClickAction()
    }

    private fun taskRow(): TaskRow = TaskRow(
        key = TaskKey(TaskOwner.Device, TaskKind.ProjectBatchExport, "batch:project-1:long"),
        projectId = "project-1",
        title = "这是一个非常长的直播回放项目名称用于验证390dp和大字体下换行且不被裁切",
        stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.separate"),
        bucket = TaskBucket.Pending,
        progress = TaskProgress.Determinate(50),
        updatedAtMs = 1_700_000_000_000L,
        reason = TaskReason(
            "export_result_unknown",
            "存储空间不足且发布结果无法确认，请返回原始导出任务重新核对；任务中心不会自动重新导出或重试。",
            retryable = false,
        ),
        actions = setOf(TaskAction.Recheck),
        children = listOf(
            TaskChild(
                itemId = "item-1",
                title = "超长片段标题用于验证390dp、1.5与2.0字体下的任务详情与按钮可达性",
                stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
                bucket = TaskBucket.Pending,
                reason = TaskReason("export_result_unknown", retryable = false),
                target = TaskResultRef(
                    TaskResultKind.VideoFile,
                    "item-1",
                    uri = "content://saved/1",
                    available = false,
                ),
            ),
        ),
    )

    @Test
    fun taskCenterListReachableAt390DpAllFontScalesAndThemes() {
        val row = taskRow()
        val state = TaskCenterUiState(
            loading = false,
            allRows = listOf(row),
            rows = listOf(row),
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
            compose.onNodeWithTag("taskcenter.row.ProjectBatchExport.batch:project-1:long").assertExists()
            compose.onAllNodesWithText("仅显示本机仍有记录的任务").fetchSemanticsNodes().isNotEmpty()
            listOf("全部", "进行中", "待处理", "已结束").forEach { label ->
                compose.onNodeWithText(label).assertExists().assertHasClickAction()
            }
        }
    }

    @Test
    fun taskCenterEmptyStateAt390Dp() {
        val state = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
        )
        compose.setContent {
            Scaled390(UiConfig(2.0f, true)) {
                TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("taskcenter.empty").assertExists()
        compose.onNodeWithText("暂无任务记录").assertExists()
    }

    @Test
    fun taskDetailReachableAt390DpAllFontScalesAndThemes() {
        val row = taskRow()
        val state = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                TaskDetailScreen(state = state, onBack = {}, onAction = {})
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
            compose.onNodeWithText("任务详情").assertExists()
            compose.onNodeWithTag("taskcenter.detail")
                .performScrollToNode(hasTestTag("taskcenter.detail.back"))
            compose.onNodeWithTag("taskcenter.detail.back").assertIsDisplayed().assertHasClickAction()
            compose.onNodeWithTag("taskcenter.detail")
                .performScrollToNode(hasTestTag("taskcenter.child.item-1"))
            compose.onNodeWithTag("taskcenter.child.item-1").assertExists()
        }
    }

    @Test
    fun replayDownloadRecoveryAndRedownloadDialogAt390DpAllFontsThemes() {
        var config by mutableStateOf(configs.first())
        val events = mutableListOf<Any>()
        compose.setContent {
            Scaled390(config) {
                VideoAssetPanel(
                    state = EditorUiState(
                        replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = false),
                        replayResume = ReplayResumeState.NeedsReparse("truncated_segment"),
                        replayInfo = ReplayMediaSource(
                            liveId = "1",
                            playlistUrl = "https://cdn.example.invalid/very/long/path/index.m3u8?token=abc",
                            title = "超长回放标题用于验证390dp下重新下载操作仍然可达",
                            streamerName = "测试主播",
                            startedAtMs = 0L,
                        ),
                    ),
                    onEvent = { events += it },
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = {},
                )
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithText("重新下载").assertExists().assertHasClickAction()
            compose.onNodeWithText("知道了").assertExists().assertHasClickAction()
            compose.onAllNodesWithText("继续下载").fetchSemanticsNodes().let {
                org.junit.Assert.assertTrue("不可续传时不得显示继续下载", it.isEmpty())
            }
        }
    }

    @Test
    fun redownloadConfirmDialogAt390DpAllFontsThemes() {
        val cancelLabel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(android.R.string.cancel)
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                VideoAssetPanel(
                    state = EditorUiState(
                        replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = false),
                        replayResume = ReplayResumeState.NeedsReparse(),
                        replaySource = ReplayMediaSource(
                            liveId = "1",
                            playlistUrl = "https://cdn.example.invalid/very/long/path/index.m3u8?token=abc",
                            title = "超长回放标题用于验证390dp重新下载确认框文案与按钮",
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
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithText("重新解析并下载？").assertExists()
            compose.onNodeWithText("不会自动替换", substring = true).assertExists()
            compose.onNodeWithTag("replay.redownload.confirm").assertIsDisplayed().assertHasClickAction()
            compose.onNodeWithText(cancelLabel).assertExists().assertHasClickAction()
        }
    }

    @Test
    fun exportProgressAndCancelDialogAt390DpAllFontsThemes() {
        var config by mutableStateOf(configs.first())
        val working = ExportState.Working(
            id = "export-task-1",
            progress = 42,
            stage = ExportStage.Encoding,
            size = VideoSize.LANDSCAPE_MEDIUM,
            durationMs = 185_000,
            frameRateFps = 30,
            startedAtMs = 0L,
            projectName = "超长直播回放项目名称用于验证390dp导出进度页面布局",
        )
        compose.setContent {
            Scaled390(config) {
                RenderTaskScreen(
                    state = EditorUiState(ready = true, export = working),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithTag("export.cancel").assertExists().assertIsEnabled()
                .assertHasClickAction().assertHeightIsAtLeast(44.dp)
            compose.onNodeWithTag("export.stage").assertExists()
        }
        // 取消确认框在最大字体与深色主题下可达。
        compose.runOnIdle { config = UiConfig(2.0f, true) }
        compose.waitForIdle()
        compose.onNodeWithTag("export.cancel").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.cancel.continue").assertHasClickAction()
        compose.onNodeWithTag("export.cancel.confirm").assertHasClickAction()
    }

    @Test
    fun projectBatchExportAt390DpAllFontsThemes() {
        val batch = ProjectExportBatch(
            batchId = "batch-review-390",
            projectId = "project-1",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    "c1", "c1", 1, "超长片段标题用于验证390dp项目批量导出布局不会遮挡",
                    0L, 30_000_000L, 30_000_000L, "01.mp4",
                    ProjectExportItemStatus.Succeeded, 100,
                    outputUri = "content://saved/1",
                    filename = "非常长的已导出文件名_直播回放高光片段_最终版.mp4",
                    updatedAtMs = 1_700_000_000_000L,
                ),
                ProjectExportItem(
                    "c2", "c2", 2, "失败片段",
                    30_000_000L, 60_000_000L, 30_000_000L, "02.mp4",
                    ProjectExportItemStatus.Failed, 0,
                    message = "存储空间不足，无法写入输出文件",
                    retryable = true,
                    updatedAtMs = 1_700_000_000_000L,
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                Surface {
                    Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                        ProjectExportBatchContent(
                            batch = batch,
                            error = null,
                            onRetry = {},
                            onRecheck = {},
                            onCancel = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle { config = cfg }
            compose.waitForIdle()
            compose.onNodeWithTag("export.batch.sheet").assertExists()
            compose.onNodeWithTag("export.batch.item.c2").performScrollTo().assertExists()
            compose.onNodeWithTag("export.batch.item-error.c2").performScrollTo().assertExists()
            compose.onNodeWithText("存储空间不足", substring = true).assertExists()
        }
    }

    @Test
    fun aiUploadVerifyAndBatchExportAt390DpAllFontsThemes() {
        val unknown = AiUploadTaskState.Interrupted(
            taskId = "task-1",
            stage = AiAudioUploadStage.CreatingJob,
            recoverable = true,
            needsVerification = true,
        )
        var verifyState by mutableStateOf(
            AiTestStates.baseState(loggedIn = true).copy(
                screen = AiScreen.Transfer,
                job = AiJobUiForReview.verify(unknown),
            ),
        )
        val queue = AiClipExportQueue(
            jobId = "job_demo",
            items = listOf(
                AiClipExportItem(
                    clip = AiTestStates.clipSnapshot(id = "h1", title = "超长高光片段标题用于验证390dp AI 批量导出列表"),
                    status = AiClipExportStatus.Succeeded,
                    progress = 100,
                    outputUri = "content://media/1",
                    filename = "非常长的高光片段文件名_最终版.mp4",
                    updatedAtMs = 1_700_000_000_000L,
                ),
                AiClipExportItem(
                    clip = AiTestStates.clipSnapshot(id = "h2", title = "失败片段"),
                    status = AiClipExportStatus.Failed,
                    progress = 0,
                    message = "存储空间不足",
                    updatedAtMs = 1_700_000_000_000L,
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val batchState = AiTestStates.batchQueueState(queue).copy(screen = AiScreen.Batch)
        var showBatch by mutableStateOf(false)
        var config by mutableStateOf(configs.first())
        compose.setContent {
            Scaled390(config) {
                AiWorkspaceScreen(
                    state = if (showBatch) batchState else verifyState,
                    onEvent = {},
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        configs.forEach { cfg ->
            compose.runOnIdle {
                config = cfg
                showBatch = false
            }
            compose.waitForIdle()
            compose.onNodeWithText("AI 提交结果未知").assertExists()
            compose.onNodeWithTag("ai-transfer-verify-original").performScrollTo()
                .assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(44.dp)
        }
        compose.runOnIdle {
            config = UiConfig(2.0f, true)
            showBatch = true
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-batch-summary").assertExists()
        compose.onNodeWithTag("ai-batch-retry").assertExists().assertHasClickAction()
        compose.onNodeWithTag("ai-clip-item-h1").performScrollTo().assertExists()
        compose.onNodeWithText("存储空间不足", substring = true).assertExists()
    }

    // 复用生产 AiJobUi 构造（不新增生产字段）。
    private object AiJobUiForReview {
        fun verify(task: AiUploadTaskState): com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi =
            com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi(
                uploadTaskId = "task-1",
                uploadTask = task,
            )
    }

    private class FakeGallery(private val videos: List<GalleryVideo>) : GalleryVideos {
        private val signal = MutableSharedFlow<Unit>()
        override val changes = signal.onSubscription { emit(Unit) }
        override suspend fun list() = videos
        override suspend fun delete(uri: String): Boolean = true
        override suspend fun hide(uri: String) = Unit
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun find(uri: String) = videos.firstOrNull { it.uri == uri }
    }
}
