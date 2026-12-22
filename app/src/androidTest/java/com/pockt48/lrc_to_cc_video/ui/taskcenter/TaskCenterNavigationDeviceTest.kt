package com.pockt48.lrc_to_cc_video.ui.taskcenter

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实 MainActivity 路由：作品页常驻任务中心入口、三个底栏保持不变、返回恢复作品页。 */
@RunWith(AndroidJUnit4::class)
class TaskCenterNavigationDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun worksEntryOpensTaskCenterAndBackReturnsToWorks() {
        compose.waitForIdle()
        compose.onNodeWithText("作品").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed()
        compose.onNodeWithTag("works-task-center").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertIsDisplayed()
        // 保持创作/作品/设置三个底部导航，不新增第四个入口。
        compose.onNodeWithText("创作").assertExists()
        compose.onNodeWithText("作品").assertExists()
        compose.onNodeWithText("设置").assertExists()
        // 系统返回与顶部返回一致，回到作品页。
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("works-task-center").assertIsDisplayed()
        compose.onNodeWithText("仅显示本机仍有记录的任务").assertDoesNotExist()
    }

    @Test
    fun seededStoppedBatchOpensDetailFromRealListAndReturnsWithBack() {
        val store = FileProjectExportQueueStore(File(context.noBackupFilesDir, "project-exports"))
        val suffix = UUID.randomUUID().toString().take(8)
        val projectId = "d3-nav-project-$suffix"
        val batchId = "d3-nav-batch-$suffix"
        val title = "任务中心联调项目-$suffix"
        try {
            runBlocking { store.save(queueRecord(projectId, batchId, title)) }
            compose.waitForIdle()
            compose.onNodeWithText("作品").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("works-task-center").performClick()
            compose.waitForIdle()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(title).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("taskcenter.detail").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("任务详情").assertIsDisplayed()
            compose.onNodeWithText("项目批量导出记录").assertExists()
            compose.onNodeWithText("任务中心联调片段").assertExists()
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("任务中心联调片段").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("taskcenter.detail").assertIsDisplayed()
            compose.onNodeWithTag("taskcenter.detail")
                .performScrollToNode(hasTestTag("taskcenter.detail.back"))
            compose.onNodeWithTag("taskcenter.detail.back").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("taskcenter.list").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("taskcenter.list").assertIsDisplayed()
            Espresso.pressBack()
            compose.waitForIdle()
            compose.onNodeWithTag("works-task-center").assertIsDisplayed()
        } finally {
            runBlocking {
                runCatching { store.clear(projectId) }
            }
        }
    }

    private fun queueRecord(projectId: String, batchId: String, projectName: String): ProjectExportQueueRecord {
        val spec = ProjectExportBatchSpec(
            batchId = batchId,
            projectId = projectId,
            projectName = projectName,
            sourceName = "联调源.mp4",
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
                    title = "任务中心联调片段",
                    range = ExportRange(0L, 1_000_000L, true),
                    durationUs = 1_000_000L,
                    outputName = "d3-nav-$batchId.mp4",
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
                    title = "任务中心联调片段",
                    startUs = 0L,
                    endUs = 1_000_000L,
                    durationUs = 1_000_000L,
                    outputName = "d3-nav-$batchId.mp4",
                    status = ProjectExportItemStatus.Succeeded,
                    progress = 100,
                    outputUri = "content://media/external/video/media/0",
                    filename = "d3-nav-$batchId.mp4",
                    updatedAtMs = 2L,
                ),
            ),
            updatedAtMs = 3L,
        )
        return ProjectExportQueueRecord(spec, batch)
    }
}
