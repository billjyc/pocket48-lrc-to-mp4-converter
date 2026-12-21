package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectExportCoordinatorTest {
    private val video = VideoAsset(
        id = "asset-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/test/video.mp4"),
        metadata = VideoMetadata(
            displayName = "long.mp4",
            durationUs = 60_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private val input = ProjectExportInput(
        projectId = "project-1",
        projectName = "海边的傍晚",
        style = VideoStyle(),
        exportRange = ExportRange(),
        timeline = listOf(Comment(1_000L, "甲", "第一"), Comment(12_000L, "乙", "第二")),
        video = video,
        clips = listOf(
            ProjectClip("c1", "第一段", ExportRange(10_000_000L, 13_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c2", "第二段", ExportRange(2_000_000L, 5_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c3", "第三段", ExportRange(4_000_000L, 6_000_000L, true), true, video.id, video.fingerprint),
        ),
        output = OutputPreferences(),
        frameRateFps = 30,
        frameRateAuthorized = true,
        accessibleDurationUs = 60_000_000L,
    )

    private class FakeExports(
        private val clock: () -> Long = { 1_000L },
    ) : ExportRepository {
        private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
        override val state: StateFlow<ExportState> = _state
        val submitted = mutableListOf<ExportPlan>()
        val cancelled = mutableListOf<String>()
        var nextBehavior: (ExportPlan, String) -> ExportState = { plan, id ->
            ExportState.Saved(id, "content://saved/${plan.outputName}", plan.outputName ?: "out.mp4")
        }
        private var counter = 0

        fun complete(id: String, result: ExportState) {
            _state.value = result
        }

        override suspend fun restore() = Unit

        override suspend fun submit(plan: ExportPlan) {
            submitted += plan
            val id = "task-${++counter}"
            _state.value = ExportState.Working(id, projectName = plan.projectName)
            val terminal = nextBehavior(plan, id)
            if (terminal !is ExportState.Working) _state.value = terminal
        }

        override fun cancel(id: String) {
            cancelled += id
            if ((_state.value as? ExportState.Working)?.id == id) _state.value = ExportState.Cancelled(id)
        }
    }

    private class FakeVideos(private val asset: VideoAsset) : VideoAssets {
        override suspend fun import(uri: String, onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit) =
            error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit) =
            error("unused")
        override suspend fun verify(id: String): VideoAsset? = asset.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun adopt(file: java.io.File, displayName: String, sourceId: String): VideoAsset = error("unused")
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String): com.pockt48.lrc_to_cc_video.domain.repository.VideoLease? = null
    }

    private fun TestScope.newCoordinator(
        exports: FakeExports,
        store: ProjectExportQueueStore = InMemoryProjectExportQueueStore(),
    ): ProjectExportCoordinator {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return ProjectExportCoordinator(
            exports = exports,
            assets = FakeVideos(video),
            planner = ProjectExportPlanner(PrepareExportUseCase()),
            store = store,
            taskScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + dispatcher),
            clock = { 5_000L },
        )
    }

    private fun spec(planner: ProjectExportPlanner = ProjectExportPlanner(PrepareExportUseCase())) =
        planner.buildBatchSpec(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
            "batch-1",
            1_000L,
        )

    @Test
    fun separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure() = runTest {
        val exports = FakeExports()
        val coordinator = newCoordinator(exports)
        var calls = 0
        exports.nextBehavior = { plan, id ->
            calls++
            if (calls == 2) {
                ExportState.Failed(id, "存储空间不足", ExportFailureKind.StorageFull)
            } else {
                ExportState.Saved(id, "content://saved/${plan.outputName}", plan.outputName ?: "out.mp4")
            }
        }
        val batch = coordinator.start(spec())
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2", "c3"), batch.items.map { it.itemId })
        assertEquals(3, exports.submitted.size)
        assertEquals(
            listOf(10_000_000L, 2_000_000L, 4_000_000L),
            exports.submitted.map { it.clip.startUs },
        )
        assertEquals(3, exports.submitted.mapNotNull { it.outputName }.distinct().size)
        val result = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, result.items[0].status)
        assertEquals(ProjectExportItemStatus.Failed, result.items[1].status)
        assertEquals("存储空间不足", result.items[1].message)
        assertTrue(result.items[1].retryable)
        assertEquals(ProjectExportItemStatus.Succeeded, result.items[2].status)
        assertEquals(2, result.succeededCount)
        assertEquals(1, result.failedCount)
        assertEquals(0, result.items.count { it.outputUri == null && it.status == ProjectExportItemStatus.Succeeded })
        // 已成功项不重复写入，进度按帧加权。
        assertTrue(result.overallProgress in 1..100)

        // 仅重试失败项，复用冻结快照；已成功文件不再提交。
        exports.nextBehavior = { plan, id ->
            ExportState.Saved(id, "content://saved/${plan.outputName}", plan.outputName ?: "out.mp4")
        }
        coordinator.retry("c2")
        advanceUntilIdle()
        assertEquals(4, exports.submitted.size)
        assertEquals(2_000_000L, exports.submitted.last().clip.startUs)
        val retried = coordinator.state.value!!
        assertEquals(3, retried.succeededCount)
        assertEquals(0, retried.failedCount)
        assertFalse(retried.active)
        assertEquals(100, retried.overallProgress)
    }

    @Test
    fun cancelStopsRemainingItemsAndLateTaskIdIsCancelled() = runTest {
        val exports = FakeExports()
        val coordinator = newCoordinator(exports)
        exports.nextBehavior = { _, id -> ExportState.Working(id, projectName = "p") }
        coordinator.start(spec())
        advanceUntilIdle()
        // 第一段进入 Working 等待终态。
        assertEquals(1, exports.submitted.size)
        assertEquals(ProjectExportItemStatus.Running, coordinator.state.value!!.items[0].status)
        coordinator.cancel()
        advanceUntilIdle()
        assertEquals(listOf("task-1"), exports.cancelled)
        val result = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[0].status)
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[1].status)
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[2].status)
        assertEquals(1, exports.submitted.size)
    }

    @Test
    fun restoreReconcilesInterruptedAndPendingItemsToRetryableWithoutDuplicates() = runTest {
        val store = InMemoryProjectExportQueueStore()
        val planner = ProjectExportPlanner(PrepareExportUseCase())
        val initialSpec = spec(planner)
        val items = initialSpec.items.mapIndexed { index, item ->
            com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem(
                itemId = item.itemId,
                clipId = item.clipId,
                index = item.index,
                title = item.title,
                startUs = item.range.startUs,
                endUs = item.range.endUs,
                durationUs = item.durationUs,
                outputName = item.outputName,
                status = when (index) {
                    0 -> ProjectExportItemStatus.Succeeded
                    1 -> ProjectExportItemStatus.Running
                    else -> ProjectExportItemStatus.Pending
                },
                exportTaskId = if (index == 1) "task-crashed" else null,
                outputUri = if (index == 0) "content://saved/c1" else null,
                filename = if (index == 0) "c1.mp4" else null,
            )
        }
        val batch = com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch(
            batchId = "batch-1",
            projectId = "project-1",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = items,
        )
        kotlinx.coroutines.runBlocking { store.save(ProjectExportQueueRecord(initialSpec, batch)) }

        val exports = FakeExports()
        val coordinator = newCoordinator(exports, store)
        coordinator.restore("project-1")
        val restored = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, restored.items[0].status)
        assertEquals("content://saved/c1", restored.items[0].outputUri)
        assertEquals(ProjectExportItemStatus.Failed, restored.items[1].status)
        assertTrue(restored.items[1].retryable)
        assertTrue(restored.items[1].message!!.contains("中断"))
        assertEquals(ProjectExportItemStatus.Failed, restored.items[2].status)
        assertTrue(restored.items[2].retryable)
        assertTrue(exports.submitted.isEmpty())

        // 重复恢复幂等，不会触发额外任务或重复项目。
        coordinator.restore("project-1")
        assertEquals(restored.items.map { it.status }, coordinator.state.value!!.items.map { it.status })
        assertEquals(0, exports.submitted.size)

        // 重试只重跑失败项。
        exports.nextBehavior = { plan, id ->
            ExportState.Saved(id, "content://saved/${plan.outputName}", plan.outputName ?: "out.mp4")
        }
        coordinator.retry(null)
        advanceUntilIdle()
        assertEquals(2, exports.submitted.size)
        assertEquals(3, coordinator.state.value!!.succeededCount)
    }

    @Test
    fun queueCodecRoundTripKeepsFrozenStyleTimelineAndItemState() {
        val record = ProjectExportQueueRecord(
            spec = spec(),
            batch = com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch(
                batchId = "batch-1",
                projectId = "project-1",
                content = ExportContent.Composition,
                delivery = Delivery.Separate,
                items = spec().items.mapIndexed { index, item ->
                    com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem(
                        itemId = item.itemId,
                        clipId = item.clipId,
                        index = item.index,
                        title = item.title,
                        startUs = item.range.startUs,
                        endUs = item.range.endUs,
                        durationUs = item.durationUs,
                        outputName = item.outputName,
                        status = if (index == 1) ProjectExportItemStatus.Failed else ProjectExportItemStatus.Succeeded,
                        progress = 100,
                        message = if (index == 1) "存储空间不足" else null,
                        retryable = index == 1,
                        outputUri = if (index == 1) null else "content://saved/$index",
                        filename = if (index == 1) null else "file-$index.mp4",
                    )
                },
                updatedAtMs = 9_000L,
            ),
        )
        val encoded = ProjectExportQueueCodec.encode(record)
        val decoded = ProjectExportQueueCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(record.spec, decoded!!.spec)
        assertEquals(record.batch.items.map { it.itemId to it.status }, decoded.batch.items.map { it.itemId to it.status })
        assertEquals("存储空间不足", decoded.batch.items[1].message)
        assertEquals("file-0.mp4", decoded.batch.items[0].filename)
        // 冻结时间线保留偏移后时间与评论内容。
        assertEquals(record.spec.timeline, decoded.spec.timeline)
    }
}
