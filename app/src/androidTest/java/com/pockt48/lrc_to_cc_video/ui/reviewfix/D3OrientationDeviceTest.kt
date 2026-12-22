package com.pockt48.lrc_to_cc_video.ui.reviewfix

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.export.FileProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueRecord
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-03 Review Fix 01：真机横屏与重建恢复专项。
 * 真实 MainActivity 路由在任务中心列表/详情间横竖屏切换、Activity 重建后仍保留详情与返回路径，
 * 不重复提交任务、不重复弹出取消确认框。测试结束恢复竖屏。
 */
@RunWith(AndroidJUnit4::class)
class D3OrientationDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store by lazy { FileProjectExportQueueStore(File(context.noBackupFilesDir, "project-exports")) }
    private val projectId = "d304-orient-project-${UUID.randomUUID().toString().take(8)}"
    private val batchId = "d304-orient-batch-${UUID.randomUUID().toString().take(8)}"
    private val title = "横屏恢复验证项目-${UUID.randomUUID().toString().take(6)}"

    @After
    fun cleanup() {
        runCatching {
            compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        runBlocking { runCatching { store.clear(projectId) } }
    }

    @Test
    fun taskListAndDetailSurviveLandscapeRotationAndActivityRecreation() {
        runBlocking { store.save(queueRecord()) }
        compose.waitForIdle()
        compose.onNodeWithText("作品").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(title).performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("任务详情").assertIsDisplayed()
        compose.onNodeWithText("横屏恢复验证片段").assertExists()

        // 横屏：详情内容与主操作仍可滚动到达。
        compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").assertIsDisplayed()

        // 横屏下 Activity 重建：仍停留详情，筛选/选中任务保持，不重复弹窗。
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
        compose.onNodeWithText("横屏恢复验证片段").assertExists()
        checkNoDuplicateDialogs()

        // 恢复竖屏后返回路径仍正确：详情 → 任务中心列表 → 作品页。
        compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.detail")
            .performScrollToNode(hasTestTag("taskcenter.detail.back"))
        compose.onNodeWithTag("taskcenter.detail.back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
        checkNoDuplicateDialogs()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed()
    }

    private fun checkNoDuplicateDialogs() {
        val dialogs = compose.onAllNodes(
            androidx.compose.ui.test.isDialog(),
            useUnmergedTree = false,
        ).fetchSemanticsNodes()
        org.junit.Assert.assertTrue("横屏/重建后不得出现重复弹窗，实际 ${dialogs.size}", dialogs.size <= 1)
    }

    private fun queueRecord(): ProjectExportQueueRecord {
        val spec = ProjectExportBatchSpec(
            batchId = batchId,
            projectId = projectId,
            projectName = title,
            sourceName = "横屏源.mp4",
            content = ExportContent.PureDanmu,
            scope = ExportScope.Full,
            style = VideoStyle(),
            timeline = emptyList(),
            videoAssetId = null,
            videoFingerprint = null,
            frameRateFps = 30,
            outputFolder = "直播弹幕",
            items = listOf(
                ProjectExportItemSpec(
                    itemId = "item-1",
                    clipId = "clip-1",
                    index = 1,
                    title = "横屏恢复验证片段",
                    range = ExportRange(0L, 1_000_000L, true),
                    durationUs = 1_000_000L,
                    outputName = "d3-orient-$batchId.mp4",
                ),
            ),
            createdAtMs = 1L,
        )
        val batch = ProjectExportBatch(
            batchId = batchId,
            projectId = projectId,
            content = ExportContent.PureDanmu,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    itemId = "item-1",
                    clipId = "clip-1",
                    index = 1,
                    title = "横屏恢复验证片段",
                    startUs = 0L,
                    endUs = 1_000_000L,
                    durationUs = 1_000_000L,
                    outputName = "d3-orient-$batchId.mp4",
                    status = ProjectExportItemStatus.Succeeded,
                    progress = 100,
                    outputUri = "content://media/external/video/media/0",
                    filename = "d3-orient-$batchId.mp4",
                    updatedAtMs = 2L,
                ),
            ),
            updatedAtMs = 3L,
        )
        return ProjectExportQueueRecord(spec, batch)
    }
}
