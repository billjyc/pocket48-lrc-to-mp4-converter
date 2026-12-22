package com.pockt48.lrc_to_cc_video.ui.evidence

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiEvent
import com.pockt48.lrc_to_cc_video.ui.editor.EditorUiState
import com.pockt48.lrc_to_cc_video.ui.editor.ReplayResumeState
import com.pockt48.lrc_to_cc_video.ui.editor.VideoAssetPanel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.HomeTaskDynamicsSection
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRules
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** D3-05/06/07 真机截图证据：生产 Composable + 测试夹具状态，不写入生产数据。 */
@RunWith(AndroidJUnit4::class)
class D3CrossPageEvidenceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(300)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("无法截取设备屏幕：$name")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            runCatching {
                val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                resolver.query(
                    collection,
                    arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.RELATIVE_PATH),
                    "${MediaStore.Images.Media.DISPLAY_NAME}=?",
                    arrayOf("$name.png"),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        if (cursor.getString(1).orEmpty().contains("D3Evidence", ignoreCase = true)) {
                            resolver.delete(
                                ContentUris.withAppendedId(collection, cursor.getLong(0)),
                                null,
                                null,
                            )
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
            resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ?: error("无法写入截图文件：$name")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            val dir = context.getExternalFilesDir("d3-evidence") ?: File(context.filesDir, "d3-evidence")
            dir.mkdirs()
            val file = File(dir, "$name.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(file.length() > 0L)
        }
    }

    private fun row(
        id: String,
        kind: TaskKind,
        bucket: TaskBucket,
        title: String,
        actions: Set<TaskAction>,
        reason: TaskReason? = null,
    ) = TaskRow(
        key = TaskKey(TaskOwner.Device, kind, id),
        projectId = "project-$id",
        title = title,
        stage = TaskStage(kind, "export.failed"),
        bucket = bucket,
        progress = TaskProgress.Determinate(42, estimated = true),
        updatedAtMs = 1_700_000_000_000L,
        reason = reason,
        actions = actions,
        version = 2L,
    )

    @Test
    fun homeTaskDynamics() {
        val rows = listOf(
            row(
                "single-1", TaskKind.SingleExport, TaskBucket.Pending, "晚间直播 · 导出待核对",
                setOf(TaskAction.OpenSource, TaskAction.Recheck),
                TaskReason("export_result_unknown", retryable = false),
            ),
            row(
                "replay-1", TaskKind.ReplayDownload, TaskBucket.Active, "午间回放",
                setOf(TaskAction.Cancel),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
                    HomeTaskDynamicsSection(
                        rows = TaskActionRules.homeHighlights(rows),
                        onOpenTask = {},
                        onOpenTaskCenter = {},
                    )
                }
            }
        }
        capture("11_home_task_dynamics")
    }

    @Test
    fun taskDetailActions() {
        val current = row(
            "single-1", TaskKind.SingleExport, TaskBucket.Pending, "晚间直播 · 导出待核对",
            setOf(TaskAction.OpenSource, TaskAction.OpenProject, TaskAction.Recheck),
            TaskReason("export_result_unknown", retryable = false),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskDetailScreen(
                    state = TaskCenterUiState(
                        loading = false,
                        selectedKey = current.key,
                        selectedTask = current,
                    ),
                    onBack = {},
                    onAction = {},
                )
            }
        }
        capture("12_task_detail_actions")
    }

    @Test
    fun aiVerifyOriginalDialog() {
        val unknown = AiUploadTaskState.Interrupted(
            taskId = "task-1",
            stage = AiAudioUploadStage.CreatingJob,
            recoverable = true,
            needsVerification = true,
        )
        val state = AiTestStates.baseState(loggedIn = true).copy(
            screen = AiScreen.Transfer,
            job = AiJobUi(
                uploadTaskId = "task-1",
                uploadTask = unknown,
                showVerifyOriginalDialog = true,
            ),
        )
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
        capture("13_ai_verify_original_dialog")
    }

    @Test
    fun replayResumeAndRedownload() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
                        VideoAssetPanel(
                            state = EditorUiState(
                                replayDownload = ReplayDownloadState.Interrupted("replay-1", resumable = true),
                                replayResume = ReplayResumeState.NeedsReparse("truncated_segment"),
                            ),
                            onEvent = { _: EditorUiEvent -> },
                            loadThumbnail = { _, _ -> null },
                            onAdjustRange = {},
                        )
                    }
                }
            }
        }
        capture("14_replay_reparse_required")
    }
}
