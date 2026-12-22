package com.pockt48.lrc_to_cc_video.data.task

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiClipQueueStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.data.export.FileProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession
import com.pockt48.lrc_to_cc_video.data.export.ExportRunKind
import com.pockt48.lrc_to_cc_video.data.export.ExportRunStart
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueRecord
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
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
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D3 第一批设备侧验证：
 * 1. 真实 MainActivity 生命周期接入 ExportForegroundSession，配置重建保持同一运行身份；
 * 2. 真实文件型 Store 只读枚举能读取有效记录并区分损坏记录，不调用业务恢复/提交。
 */
@RunWith(AndroidJUnit4::class)
class D3TaskFoundationDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }

    @Test
    fun mainActivityLifecycleBindsForegroundSessionAndRecreationKeepsRun() {
        val session = entry.exportForegroundSession()
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            if (session.host.value.attached && session.host.value.resumed) break
            Thread.sleep(50)
        }
        assertTrue("MainActivity 应接入前台会话", session.host.value.attached)
        assertTrue("MainActivity 处于前台时应允许开始导出", session.canRequestStart())

        val started = session.beginRun(ExportRunKind.Single, ownerId = "d3-device")
        assertTrue(started is ExportRunStart.Started)
        val runId = (started as ExportRunStart.Started).runId

        compose.activityRule.scenario.recreate()
        val resumedDeadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < resumedDeadline) {
            if (session.host.value.resumed) break
            Thread.sleep(50)
        }
        assertTrue("重建后 Activity 应重新 resume", session.host.value.resumed)
        assertEquals("配置重建不得撤销同一运行身份", runId, session.currentRunId())
        assertNull("配置重建不得标记为用户取消或系统中断", session.stopReasonFor(runId))
        assertTrue(session.canContinueRun(runId))
        session.finishRun(runId)
    }

    @Test
    fun realFileStoresReadOnlyEnumerationKeepsValidRowsAndReportsCorruption() = runBlocking {
        val root = File(context.cacheDir, "d3-device-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            // 项目批量队列：有效文件 + 损坏文件同时存在时可部分读取并报告来源错误。
            val queueDir = File(root, "project-exports").apply { mkdirs() }
            val projectStore = FileProjectExportQueueStore(queueDir)
            projectStore.save(sampleQueueRecord("project-1", "batch-1"))
            File(queueDir, "corrupt.json").writeText("{bad-json")
            val queueRead = projectStore.readAll()
            assertEquals(listOf("project-1"), queueRead.records.map { it.spec.projectId })
            assertEquals(1, queueRead.errors.size)

            // AI 绑定/快照/片段队列：真实分目录文件 + 损坏条目。
            val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
            val bindingDir = File(root, "bindings").apply { mkdirs() }
            val bindingStore = FileAiProjectBindingStore(bindingDir)
            bindingStore.save(scope, AiProjectBinding("op-1", "p1", "a1", "fp", taskId = "task-1", jobId = "job-1", updatedAtMs = 10L))
            File(File(bindingDir, sha256Hex(scope.key())), "broken.json").writeText("{bad")
            val bindings = bindingStore.listReadOnly(scope)
            assertEquals(listOf("op-1"), bindings.bindings.map { it.operationId })
            assertEquals(1, bindings.unreadable.size)

            val snapshotDir = File(root, "snapshots").apply { mkdirs() }
            val snapshotStore = FileAiSnapshotStore(snapshotDir)
            snapshotStore.save(scope, sampleSnapshot("job-1"))
            File(File(snapshotDir, sha256Hex(scope.key())), "broken.json").writeText("{bad")
            val snapshots = snapshotStore.listReadOnly(scope)
            assertEquals(listOf("job-1"), snapshots.snapshots.map { it.jobId })
            assertEquals(1, snapshots.unreadable.size)

            val clipDir = File(root, "clips").apply { mkdirs() }
            val clipStore = FileAiClipQueueStore(clipDir, Dispatchers.IO)
            clipStore.save(scope, AiClipExportQueue(jobId = "job-clip", updatedAtMs = 20L))
            File(File(clipDir, sha256Hex(scope.key())), "broken.json").writeText("{bad")
            val clips = clipStore.listReadOnly(scope)
            assertEquals(listOf("job-clip"), clips.queues.map { it.jobId })
            assertEquals(1, clips.unreadable.size)
            assertTrue(clips.queues.single().items.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    private fun sampleQueueRecord(projectId: String, batchId: String): ProjectExportQueueRecord {
        val spec = ProjectExportBatchSpec(
            batchId = batchId,
            projectId = projectId,
            projectName = "项目",
            sourceName = "项目.mp4",
            content = ExportContent.Composition,
            scope = ExportScope.Selected,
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
                    title = "片段一",
                    range = ExportRange(0L, 1_000_000L, true),
                    durationUs = 1_000_000L,
                    outputName = "out-1.mp4",
                ),
            ),
            createdAtMs = 1L,
        )
        val batch = ProjectExportBatch(
            batchId = batchId,
            projectId = projectId,
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    itemId = "item-1",
                    clipId = "clip-1",
                    index = 1,
                    title = "片段一",
                    startUs = 0L,
                    endUs = 1_000_000L,
                    durationUs = 1_000_000L,
                    outputName = "out-1.mp4",
                    status = ProjectExportItemStatus.Succeeded,
                    progress = 100,
                    updatedAtMs = 2L,
                ),
            ),
            updatedAtMs = 3L,
        )
        return ProjectExportQueueRecord(spec, batch)
    }

    private fun sampleSnapshot(jobId: String) = AiJobSnapshot(
        jobId = jobId,
        status = AiJobStatus(
            schemaVersion = 1,
            jobId = jobId,
            status = AiJobState.Completed,
            revision = 2L,
            resultVersion = 0L,
            progress = 100,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            error = null,
        ),
        source = null,
        result = null,
        resultVersion = 0L,
        resultSyncPending = false,
        updatedAtMs = 5L,
    )
}
