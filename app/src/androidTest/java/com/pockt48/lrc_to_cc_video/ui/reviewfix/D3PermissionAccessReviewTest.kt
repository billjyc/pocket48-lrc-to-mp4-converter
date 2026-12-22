package com.pockt48.lrc_to_cc_video.ui.reviewfix

import android.content.ContentValues
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.task.TaskVideoAccess
import com.pockt48.lrc_to_cc_video.data.task.checkTaskVideo
import com.pockt48.lrc_to_cc_video.debug.ReviewPermissionProvider
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterAccountUi
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-03 Review Fix 01：真实文件读取权限撤销/恢复验收。
 *
 * 使用仅 Debug 构建的受控 [ReviewPermissionProvider] 在真机上通过真实 ContentResolver
 * 触发 SecurityException 与 FileNotFoundException；同时验证真实 MediaStore 自有文件读取与删除，
 * 以及任务详情页返回前台自动复核、点击打开前再次确认的文案与按钮状态。
 * 不修改正式应用或系统其他应用的权限；测试结束恢复夹具 Provider 授权状态。
 */
@RunWith(AndroidJUnit4::class)
class D3PermissionAccessReviewTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun reviewUri(path: String = "video"): String =
        "content://${context.packageName}.review-permission/$path"

    @Before
    fun grantFixture() {
        ReviewPermissionProvider.allowed = true
    }

    @After
    fun restoreFixture() {
        ReviewPermissionProvider.allowed = true
    }

    @Test
    fun controlledProviderProducesRealUriPermissionRevocationAndRestore() = runBlocking {
        val resolver = context.contentResolver
        ReviewPermissionProvider.allowed = true
        assertEquals("授权有效时应可真实打开", TaskVideoAccess.Readable, checkTaskVideo(resolver, reviewUri()))
        ReviewPermissionProvider.allowed = false
        assertEquals(
            "撤销授权后 ContentResolver 真实抛出 SecurityException 应映射为 Denied",
            TaskVideoAccess.Denied,
            checkTaskVideo(resolver, reviewUri()),
        )
        ReviewPermissionProvider.allowed = true
        assertEquals("恢复授权后应重新可读", TaskVideoAccess.Readable, checkTaskVideo(resolver, reviewUri()))
        assertEquals(
            "不存在的文件应映射为 Missing",
            TaskVideoAccess.Missing,
            checkTaskVideo(resolver, reviewUri("missing")),
        )
    }

    @Test
    fun appOwnedMediaStoreFileIsReadableThenMissingAfterDeletion() = runBlocking {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "review-permission-${System.nanoTime()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(ByteArray(128)) }
            assertEquals(TaskVideoAccess.Readable, checkTaskVideo(resolver, uri.toString()))
        } finally {
            resolver.delete(uri, null, null)
        }
        assertEquals("删除后应检测为 Missing", TaskVideoAccess.Missing, checkTaskVideo(resolver, uri.toString()))
    }

    private fun rowFor(uri: String) = TaskRow(
        key = TaskKey(TaskOwner.Device, TaskKind.SingleExport, "permission-row"),
        projectId = "project-1",
        title = "权限撤销与恢复验证任务",
        stage = TaskStage(TaskKind.SingleExport, "export.saved"),
        bucket = TaskBucket.Finished,
        actions = setOf(TaskAction.OpenResult),
        target = TaskResultRef(TaskResultKind.VideoFile, "permission-row", uri = uri, available = null),
    )

    @Test
    fun taskDetailRechecksOnForegroundAndBeforeOpen() {
        ReviewPermissionProvider.allowed = true
        val row = rowFor(reviewUri())
        val state = TaskCenterUiState(
            loading = false,
            account = TaskCenterAccountUi.Active,
            selectedKey = row.key,
            selectedTask = row,
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                TaskDetailScreen(state = state, onBack = {}, onOpenResult = { _, _, _ -> true })
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.result.open").assertExists()

        // 1) 点击打开前再次确认文件可用性：授权在点击瞬间被撤销。
        ReviewPermissionProvider.allowed = false
        compose.onNodeWithTag("taskcenter.result.open").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("没有读取此视频的权限，请检查相册访问权限。")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.result"))
        assertTrue(
            "拒绝访问时不得保留可打开的按钮",
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isEmpty(),
        )

        // 2) 返回前台自动复核：恢复授权后再撤回，然后触发 STARTED→RESUMED。
        ReviewPermissionProvider.allowed = true
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.result.open").assertExists()

        ReviewPermissionProvider.allowed = false
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("没有读取此视频的权限，请检查相册访问权限。")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "返回前台复核为 Denied 后应隐藏打开按钮",
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isEmpty(),
        )

        // 3) 重新授予后返回前台应恢复可打开状态。
        ReviewPermissionProvider.allowed = true
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.result.open").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
