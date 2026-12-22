package com.pockt48.lrc_to_cc_video.ui.evidence

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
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
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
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
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.editor.EditorPlayback
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.EditorWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewFrame
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.editor.RenderTaskScreen
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceOutput
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterAccountUi
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterRules
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D3-03/04 真机截图证据：在设备上渲染真实生产 Composable，并用系统截图保存 PNG 到应用外部目录；
 * 仅测试夹具提供状态，不向生产代码写入示例数据。
 */
@RunWith(AndroidJUnit4::class)
class D3UiEvidenceCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = AiAccountScope.of(
        requireNotNull(AiServiceAddress.parse("https://api.example.com")),
        "alice",
    )

    private fun capture(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(300)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("无法截取设备屏幕：$name")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            // 重复执行同一截图时先按文件名与目录清理旧文件，避免 MediaStore 自动生成 “(1)” 副本。
            runCatching {
                val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.RELATIVE_PATH,
                )
                resolver.query(
                    collection,
                    projection,
                    "${MediaStore.Images.Media.DISPLAY_NAME}=?",
                    arrayOf("$name.png"),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val relative = cursor.getString(1).orEmpty()
                        if (relative.contains("D3Evidence", ignoreCase = true)) {
                            val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                            resolver.delete(uri, null, null)
                        }
                    }
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/D3Evidence")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建截图文件：$name")
            resolver.openOutputStream(uri)?.use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            } ?: error("无法写入截图文件：$name")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            val dir = context.getExternalFilesDir("d3-evidence")
                ?: File(context.filesDir, "d3-evidence")
            dir.mkdirs()
            val file = File(dir, "$name.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("截图文件为空：$name", file.length() > 0L)
        }
    }

    private fun workingState(progress: Int = 42) = ExportState.Working(
        id = "single-task-1",
        progress = progress,
        stage = ExportStage.Encoding,
        size = VideoSize.LANDSCAPE_MEDIUM,
        durationMs = 185_000,
        frameRateFps = 30,
        startedAtMs = SystemClock.elapsedRealtime() - 65_000L,
        projectName = "晚间直播高光回放",
    )

    @Test
    fun singleExportProgress() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                RenderTaskScreen(
                    state = EditorUiState(export = workingState()),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        capture("01_single_export_progress")
    }

    @Test
    fun cancelConfirm() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                RenderTaskScreen(
                    state = EditorUiState(export = workingState()),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        compose.onNodeWithTag("export.cancel").performClick()
        compose.waitForIdle()
        capture("04_cancel_confirm")
    }

    @Test
    fun projectBatchProgress() {
        val batch = ProjectExportBatch(
            batchId = "batch-evidence",
            projectId = "project-1",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    "c1", "c1", 1, "海边日落开场", 0L, 30_000_000L, 30_000_000L, "01.mp4",
                    ProjectExportItemStatus.Succeeded, 100,
                    outputUri = "content://saved/1", filename = "海边日落开场.mp4", updatedAtMs = 1_700_000_000_000L,
                ),
                ProjectExportItem(
                    "c2", "c2", 2, "和大家聊旅行", 30_000_000L, 60_000_000L, 30_000_000L, "02.mp4",
                    ProjectExportItemStatus.Running, 38,
                    stage = ExportStage.Encoding, updatedAtMs = 1_700_000_000_000L,
                ),
                ProjectExportItem(
                    "c3", "c3", 3, "晚风里的合唱", 60_000_000L, 90_000_000L, 30_000_000L, "03.mp4",
                    ProjectExportItemStatus.Pending, 0, updatedAtMs = 1_700_000_000_000L,
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val video = VideoAsset(
            id = "video-1",
            fingerprint = "fp-1",
            access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
            metadata = VideoMetadata(
                displayName = "海边日落.mp4",
                durationUs = 90_000_000L,
                rotationDegrees = 0,
                displayWidth = 1920,
                displayHeight = 1080,
                frameRate = 30f,
                containerMime = "video/mp4",
                videoMime = "video/avc",
                audioMime = "audio/mp4a-latm",
                hasAudio = true,
                sizeBytes = 123_456L,
                hdr = false,
                seekable = true,
                modifiedMs = 0L,
            ),
        )
        val comments = listOf(
            Comment(1_000L, "小满", "今天的天空好温柔"),
            Comment(4_000L, "阿梨", "好想去海边吹吹风"),
        )
        val state = EditorUiState(
            ready = true,
            projectId = "project-1",
            sourceName = "海边的傍晚",
            timeline = comments,
            document = LrcDocument(comments, emptyList()),
            style = VideoStyle(durationMs = 90_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportRange = ExportRange(0L, 90_000_000L),
            offsetInput = "0",
            video = video,
            exportMode = ExportMode.Composition,
            frameRateFps = 30,
            panel = Panel.Video,
            projectExport = batch,
            projectExportVisible = true,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val playback = remember { EditorPlayback(mutableLongStateOf(0L)) }
                Box(Modifier.fillMaxSize()) {
                    EditorWorkspaceScreen(
                        state = state,
                        createPreview = { _, _ ->
                            PreviewPainter {
                                object : PreviewFrame {
                                    override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                                }
                            }
                        },
                        playback = playback,
                        onEvent = {},
                        onBack = {},
                        onTemplate = {},
                        onLibrary = {},
                        loadImage = { _, _ -> error("unexpected") },
                        loadVideoThumbnail = { _, _ -> null },
                        outputChoices = WorkspaceOutput(
                            null,
                            VideoSize.LANDSCAPE_MEDIUM,
                            emptyList(),
                            setOf(VideoSize.LANDSCAPE_MEDIUM),
                        ),
                        onOutputRequest = {},
                        onGenerate = {},
                        onExportRequest = {},
                        onFullscreen = {},
                    )
                }
            }
        }
        capture("02_project_batch_progress")
    }

    @Test
    fun aiClipExportProgress() {
        val clip1 = AiTestStates.clipSnapshot(id = "h1", title = "回应观众")
        val clip2 = AiTestStates.clipSnapshot(id = "h2", title = "翻唱高潮")
        val clip3 = AiTestStates.clipSnapshot(id = "h3", title = "分享日常")
        val queue = AiClipExportQueue(
            jobId = "job_demo",
            items = listOf(
                AiClipExportItem(
                    clip = clip1, status = AiClipExportStatus.Succeeded, progress = 100,
                    outputUri = "content://media/1", filename = "回应观众.mp4",
                    updatedAtMs = 1_700_000_000_000L,
                ),
                AiClipExportItem(
                    clip = clip2, status = AiClipExportStatus.Running, progress = 38,
                    stage = ExportStage.Encoding, exportTaskId = "task-2",
                    updatedAtMs = 1_700_000_000_000L,
                ),
                AiClipExportItem(
                    clip = clip3, status = AiClipExportStatus.Pending,
                    updatedAtMs = 1_700_000_000_000L,
                ),
            ),
            updatedAtMs = 1_700_000_000_000L,
        )
        val state = AiTestStates.batchQueueState(queue).copy(screen = AiScreen.Batch)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state,
                    onEvent = {},
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        capture("03_ai_clip_export_progress")
    }

    @Test
    fun exportInterrupted() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                RenderTaskScreen(
                    state = EditorUiState(
                        ready = true,
                        export = ExportState.Interrupted("single-task-interrupted"),
                    ),
                    onBack = {},
                    onHome = {},
                    onRetry = {},
                    onCancel = {},
                )
            }
        }
        capture("05_export_interrupted")
    }

    private fun listRow(
        kind: TaskKind,
        id: String,
        bucket: TaskBucket,
        title: String? = null,
        owner: TaskOwner = TaskOwner.Device,
        stageCode: String = "export.saved",
        progress: TaskProgress? = TaskProgress.Unknown,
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

    private fun evidenceRows(): List<TaskRow> {
        val unknown = listRow(
            TaskKind.SingleExport, "single-unknown", TaskBucket.Pending,
            title = "昨晚直播切片.mp4", stageCode = "export.reconciling",
            progress = TaskProgress.Unknown,
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.Recheck, TaskAction.OpenSource),
            updatedAtMs = 1_700_000_000_000L,
        )
        val active = listRow(
            TaskKind.ReplayDownload, "replay-1", TaskBucket.Active,
            title = "周末直播回放", stageCode = "replay.downloading",
            progress = TaskProgress.Determinate(63, estimated = true),
            updatedAtMs = 1_699_999_900_000L,
        )
        val aiPending = listRow(
            TaskKind.AiCloudAnalysis, "binding:op-2", TaskBucket.Pending,
            title = "云端 AI 分析 · 直播回放", owner = TaskOwner.Ai(scope),
            stageCode = "ai.upload.needs_verification",
            reason = TaskReason("create_outcome_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.VerifyRequest),
            updatedAtMs = 1_699_999_800_000L,
        )
        val batch = listRow(
            TaskKind.ProjectBatchExport, "batch:project-1:batch-1", TaskBucket.Pending,
            title = "海边的傍晚", stageCode = "project.batch.separate",
            progress = TaskProgress.Determinate(67),
            reason = TaskReason("batch_partial_failure", retryable = true),
            actions = setOf(TaskAction.OpenSource, TaskAction.OpenProject, TaskAction.Retry),
            updatedAtMs = 1_699_999_700_000L,
        )
        val finished = listRow(
            TaskKind.SingleExport, "single-1", TaskBucket.Finished,
            title = "周末片段.mp4", stageCode = "export.saved",
            progress = TaskProgress.Determinate(100),
            target = TaskResultRef(TaskResultKind.VideoFile, "single-1", uri = "content://saved/1"),
            actions = setOf(TaskAction.OpenResult),
            updatedAtMs = 1_699_999_600_000L,
        )
        val clip = listRow(
            TaskKind.AiClipExport, "clip:job-3", TaskBucket.Finished,
            title = "高光片段导出", owner = TaskOwner.Ai(scope),
            stageCode = "ai.clips.stopped",
            progress = TaskProgress.Determinate(100),
            updatedAtMs = 1_699_999_500_000L,
        )
        return TaskCenterRules.order(listOf(finished, active, aiPending, unknown, batch, clip))
    }

    @Test
    fun taskCenterList() {
        val rows = evidenceRows()
        val state = TaskCenterUiState(
            allRows = rows,
            rows = rows,
            loading = false,
            account = TaskCenterAccountUi.Active,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
            }
        }
        capture("06_task_center_list")
    }

    @Test
    fun taskDetail() {
        val row = listRow(
            TaskKind.ProjectBatchExport, "batch:project-1:batch-1", TaskBucket.Pending,
            title = "海边的傍晚", stageCode = "project.batch.separate",
            progress = TaskProgress.Determinate(67),
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.OpenProject, TaskAction.Recheck),
            updatedAtMs = 1_700_000_000_000L,
            children = listOf(
                TaskChild(
                    itemId = "item-1",
                    title = "海边日落开场",
                    stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.succeeded"),
                    bucket = TaskBucket.Finished,
                    progress = TaskProgress.Determinate(100),
                    target = TaskResultRef(TaskResultKind.VideoFile, "item-1", uri = "content://saved/1", available = true),
                    actions = setOf(TaskAction.OpenResult),
                ),
                TaskChild(
                    itemId = "item-2",
                    title = "和大家聊旅行",
                    stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.unknown"),
                    bucket = TaskBucket.Pending,
                    progress = TaskProgress.Unknown,
                    reason = TaskReason("export_result_unknown", retryable = false),
                    actions = setOf(TaskAction.Recheck),
                ),
                TaskChild(
                    itemId = "item-3",
                    title = "晚风里的合唱",
                    stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.failed"),
                    bucket = TaskBucket.Pending,
                    progress = TaskProgress.Unknown,
                    reason = TaskReason("clip_failed", "存储空间不足", retryable = true),
                    actions = setOf(TaskAction.Retry),
                ),
            ),
        )
        val state = TaskCenterUiState(
            allRows = listOf(row),
            rows = listOf(row),
            loading = false,
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskDetailScreen(state = state, onBack = {})
            }
        }
        capture("07_task_detail")
    }

    @Test
    fun emptyState() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskCenterScreen(
                    state = TaskCenterUiState(loading = false, account = TaskCenterAccountUi.Active),
                    onEvent = {},
                    onBack = {},
                    onOpenTask = {},
                )
            }
        }
        capture("08_empty_state")
    }

    @Test
    fun errorState() {
        val offlineRow = listRow(
            TaskKind.SingleExport, "single-1", TaskBucket.Finished,
            title = "离线缓存记录.mp4", stageCode = "export.saved",
            progress = TaskProgress.Determinate(100),
            freshness = TaskFreshness.Offline,
            target = TaskResultRef(TaskResultKind.VideoFile, "single-1", uri = "content://saved/1"),
        )
        val state = TaskCenterUiState(
            allRows = listOf(offlineRow),
            rows = listOf(offlineRow),
            loading = false,
            offline = true,
            account = TaskCenterAccountUi.Expired,
            sourceErrors = listOf(
                TaskSourceFailure(TaskSourceId.SingleExport, "journal_unreadable", "导出日志损坏"),
                TaskSourceFailure(TaskSourceId.ProjectBatches, "batch_record_corrupt", "一条项目队列记录损坏"),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskCenterScreen(state = state, onEvent = {}, onBack = {}, onOpenTask = {})
            }
        }
        capture("09_error_state")
    }

    @Test
    fun lightNarrowListAndDetail() {
        val rows = evidenceRows()
        val row = rows.first { it.key.kind == TaskKind.ProjectBatchExport }
        val listState = TaskCenterUiState(
            allRows = rows,
            rows = rows,
            loading = false,
            account = TaskCenterAccountUi.Active,
        )
        val detailState = listState.copy(selectedKey = row.key, selectedTask = row)
        val showDetail = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.2f)) {
                LrcToCcVideoTheme(darkTheme = false) {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        Surface(Modifier.fillMaxSize()) {
                            Box(Modifier.size(360.dp, 760.dp)) {
                                if (showDetail.value) {
                                    TaskDetailScreen(state = detailState, onBack = {})
                                } else {
                                    TaskCenterScreen(state = listState, onEvent = {}, onBack = {}, onOpenTask = {})
                                }
                            }
                        }
                    }
                }
            }
        }
        capture("10_light_narrow_list")
        compose.runOnIdle { showDetail.value = true }
        compose.waitForIdle()
        capture("10_light_narrow_detail")
    }
}
