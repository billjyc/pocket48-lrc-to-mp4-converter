package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportTaskReconciliation
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportActionResult
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectExportCoordinatorTest {
    private val planner = ProjectExportPlanner(PrepareExportUseCase())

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

    private fun inputFor(
        projectId: String = "project-1",
        clipCount: Int = 3,
        projectName: String = "海边的傍晚",
    ): ProjectExportInput {
        val allClips = listOf(
            ProjectClip("c1", "第一段", ExportRange(10_000_000L, 13_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c2", "第二段", ExportRange(2_000_000L, 5_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c3", "第三段", ExportRange(4_000_000L, 6_000_000L, true), true, video.id, video.fingerprint),
        )
        return ProjectExportInput(
            projectId = projectId,
            projectName = projectName,
            style = VideoStyle(),
            exportRange = ExportRange(),
            timeline = listOf(Comment(1_000L, "甲", "第一"), Comment(12_000L, "乙", "第二")),
            video = video,
            clips = allClips.take(clipCount),
            output = OutputPreferences(),
            frameRateFps = 30,
            frameRateAuthorized = true,
            accessibleDurationUs = 60_000_000L,
        )
    }

    private fun spec(
        projectId: String = "project-1",
        batchId: String = "batch-1",
        clipCount: Int = 3,
        projectName: String = "海边的傍晚",
    ): com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec {
        // 规划器要求分别为导出至少 2 段；协调器单段夹具直接裁剪已冻结快照项。
        val built = planner.buildBatchSpec(
            inputFor(projectId, maxOf(clipCount, 2), projectName),
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
            batchId,
            1_000L,
        )
        return if (clipCount >= 2) built else built.copy(items = built.items.take(clipCount))
    }

    private fun failedRecord(
        projectId: String = "project-2",
        batchId: String = "batch-b",
        clipCount: Int = 2,
        message: String = "存储空间不足",
    ): ProjectExportQueueRecord {
        val spec = spec(projectId = projectId, batchId = batchId, clipCount = clipCount, projectName = "项目B")
        val batch = ProjectExportBatch(
            batchId = batchId,
            projectId = projectId,
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = spec.items.mapIndexed { index, item ->
                ProjectExportItem(
                    itemId = item.itemId,
                    clipId = item.clipId,
                    index = item.index,
                    title = item.title,
                    startUs = item.range.startUs,
                    endUs = item.range.endUs,
                    durationUs = item.durationUs,
                    outputName = item.outputName,
                    status = ProjectExportItemStatus.Failed,
                    message = message,
                    retryable = true,
                    updatedAtMs = 100L + index,
                )
            },
        )
        return ProjectExportQueueRecord(spec, batch)
    }

    private fun runningRecord(
        projectId: String = "project-1",
        batchId: String = "batch-1",
        taskId: String = "task-running",
        clipCount: Int = 1,
    ): ProjectExportQueueRecord {
        val spec = spec(projectId = projectId, batchId = batchId, clipCount = clipCount)
        val batch = ProjectExportBatch(
            batchId = batchId,
            projectId = projectId,
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = spec.items.mapIndexed { index, item ->
                ProjectExportItem(
                    itemId = item.itemId,
                    clipId = item.clipId,
                    index = item.index,
                    title = item.title,
                    startUs = item.range.startUs,
                    endUs = item.range.endUs,
                    durationUs = item.durationUs,
                    outputName = item.outputName,
                    status = if (index == 0) ProjectExportItemStatus.Running else ProjectExportItemStatus.Pending,
                    exportTaskId = if (index == 0) taskId else null,
                    updatedAtMs = 100L + index,
                )
            },
        )
        return ProjectExportQueueRecord(spec, batch)
    }

    private class FakeExports : ExportRepository {
        private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
        override val state: StateFlow<ExportState> = _state
        val submitted = mutableListOf<ExportPlan>()
        val cancelled = mutableListOf<String>()
        val clearedTasks = mutableListOf<String>()
        val taskStates = mutableMapOf<String, ExportState>()
        var reconcileFailure: ((String) -> Boolean)? = null
        var reconcileOverride: ((String) -> ExportTaskReconciliation?)? = null
        var nextBehavior: (ExportPlan, String) -> ExportState = { plan, id ->
            ExportState.Saved(id, "content://saved/${plan.outputName ?: id}", plan.outputName ?: "$id.mp4")
        }
        var submitGate: CompletableDeferred<Unit>? = null
        var submitEntered: CompletableDeferred<Unit>? = null
        var cancelStateFactory: ((String) -> ExportState)? = null
        private var counter = 0

        fun completeTask(id: String, result: ExportState) {
            taskStates[id] = result
            _state.value = result
        }

        fun publishProgress(id: String, progress: Int) {
            _state.value = ExportState.Working(id, progress = progress)
        }

        override suspend fun restore() = Unit

        override suspend fun submit(plan: ExportPlan) {
            submitted += plan
            val id = plan.requestId ?: "task-${++counter}"
            val initial = ExportState.Working(id, projectName = plan.projectName)
            _state.value = initial
            taskStates[id] = initial
            submitEntered?.complete(Unit)
            submitGate?.await()
            val current = _state.value
            if (current is ExportState.Cancelled && current.id == id) return
            val terminal = nextBehavior(plan, id)
            if (terminal !is ExportState.Working) {
                _state.value = terminal
                taskStates[id] = terminal
            }
        }

        override fun cancel(id: String) {
            cancelled += id
            val current = _state.value
            if (current is ExportState.Working && current.id == id) {
                val cancelled = cancelStateFactory?.invoke(id) ?: ExportState.Cancelled(id)
                _state.value = cancelled
                taskStates[id] = cancelled
            }
        }

        override suspend fun reconcileTaskStatus(taskId: String): ExportTaskReconciliation {
            if (reconcileFailure?.invoke(taskId) == true) throw IOException("模拟读取任务日志失败")
            reconcileOverride?.invoke(taskId)?.let { return it }
            return when (val state = taskStates[taskId]) {
                is ExportState.Saved -> ExportTaskReconciliation.Published(state)
                is ExportState.Failed,
                is ExportState.Cancelled,
                is ExportState.Interrupted -> ExportTaskReconciliation.NotPublished(state)
                else -> ExportTaskReconciliation.Unknown
            }
        }

        override suspend fun clearTaskRecord(taskId: String) {
            clearedTasks += taskId
            taskStates.remove(taskId)
        }
    }

    private class FakeVideos(private val asset: VideoAsset) : VideoAssets {
        var verifyGate: CompletableDeferred<Unit>? = null
        var verifyEntered: CompletableDeferred<Unit>? = null

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun verify(id: String): VideoAsset? {
            verifyEntered?.complete(Unit)
            verifyGate?.await()
            return asset.takeIf { it.id == id }
        }
        override suspend fun remove(id: String) = Unit
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("unused")
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String): VideoLease? = null
    }

    private class FaultyStore(initial: List<ProjectExportQueueRecord> = emptyList()) : ProjectExportQueueStore {
        private val records = mutableMapOf<String?, ProjectExportQueueRecord>()
        var failSave: ((ProjectExportQueueRecord) -> Boolean)? = null
        var saveCount = 0

        init {
            initial.forEach { records[it.spec.projectId] = it }
        }

        override suspend fun load(projectId: String?): ProjectExportQueueRecord? = records[projectId]

        override suspend fun save(record: ProjectExportQueueRecord) {
            if (failSave?.invoke(record) == true) throw IOException("模拟写盘失败")
            records[record.spec.projectId] = record
            saveCount++
        }

        override suspend fun clear(projectId: String?) {
            records.remove(projectId)
        }

        fun peek(projectId: String?): ProjectExportQueueRecord? = records[projectId]
    }

    private class Harness(
        val coordinator: ProjectExportCoordinator,
        val scope: CoroutineScope,
    )

    private fun TestScope.harness(
        exports: FakeExports,
        store: ProjectExportQueueStore,
        videos: FakeVideos = FakeVideos(video),
    ): Harness {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val coordinator = ProjectExportCoordinator(
            exports = exports,
            assets = videos,
            planner = planner,
            store = store,
            taskScope = scope,
            clock = { 5_000L },
        )
        return Harness(coordinator, scope)
    }

    private fun savedResult(plan: ExportPlan, id: String): ExportState.Saved {
        val name = plan.outputName ?: "$id.mp4"
        return ExportState.Saved(id, "content://saved/$name", name)
    }

    @Test
    fun separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure() = runTest {
        val exports = FakeExports()
        val store = FaultyStore()
        val h = harness(exports, store)
        var calls = 0
        exports.nextBehavior = { plan, id ->
            calls++
            if (calls == 2) {
                ExportState.Failed(id, "存储空间不足", ExportFailureKind.StorageFull)
            } else {
                savedResult(plan, id)
            }
        }
        val batch = h.coordinator.start(spec())
        advanceUntilIdle()
        assertTrue(exports.submitted.all { it.source is com.pockt48.lrc_to_cc_video.domain.model.ExportSource.ProjectBatch })
        assertEquals(listOf("c1", "c2", "c3"), batch.items.map { it.itemId })
        assertEquals(3, exports.submitted.size)
        assertEquals(
            listOf(10_000_000L, 2_000_000L, 4_000_000L),
            exports.submitted.map { it.clip.startUs },
        )
        assertEquals(3, exports.submitted.mapNotNull { it.requestId }.distinct().size)
        assertEquals(3, exports.submitted.mapNotNull { it.outputName }.distinct().size)
        assertTrue(exports.submitted.all { it.batchId == "batch-1" && it.projectId == "project-1" })
        val result = h.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, result.items[0].status)
        assertEquals(ProjectExportItemStatus.Failed, result.items[1].status)
        assertEquals("存储空间不足", result.items[1].message)
        assertTrue(result.items[1].retryable)
        assertEquals(ProjectExportItemStatus.Succeeded, result.items[2].status)
        assertEquals(2, result.succeededCount)
        assertEquals(1, result.failedCount)
        assertTrue(result.overallProgress in 1..100)

        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", "c2"))
        advanceUntilIdle()
        assertEquals(4, exports.submitted.size)
        assertEquals(2_000_000L, exports.submitted.last().clip.startUs)
        val retried = h.coordinator.state.value!!
        assertEquals(3, retried.succeededCount)
        assertEquals(0, retried.failedCount)
        assertFalse(retried.active)
        assertEquals(100, retried.overallProgress)
        h.scope.cancel()
    }

    @Test
    fun cancelStopsRemainingItemsAndLateTaskIdIsCancelled() = runTest {
        val exports = FakeExports()
        val h = harness(exports, FaultyStore())
        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        h.coordinator.start(spec())
        advanceUntilIdle()
        assertEquals(1, exports.submitted.size)
        val taskId = exports.submitted.single().requestId!!
        assertEquals(ProjectExportItemStatus.Running, h.coordinator.state.value!!.items[0].status)
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.cancel("project-1", "batch-1"))
        advanceUntilIdle()
        assertTrue(exports.cancelled.contains(taskId))
        val result = h.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[0].status)
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[1].status)
        assertEquals(ProjectExportItemStatus.Cancelled, result.items[2].status)
        assertEquals(1, exports.submitted.size)
        h.scope.cancel()
    }

    @Test
    fun restoreReconcilesInterruptedAndPendingItemsToRetryableWithoutDuplicates() = runTest {
        val store = FaultyStore()
        val initialSpec = spec()
        val items = initialSpec.items.mapIndexed { index, item ->
            ProjectExportItem(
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
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "project-1",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = items,
        )
        store.save(ProjectExportQueueRecord(initialSpec, batch))

        val exports = FakeExports().apply {
            taskStates["task-crashed"] = ExportState.Interrupted("task-crashed")
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        val restored = h.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, restored.items[0].status)
        assertEquals("content://saved/c1", restored.items[0].outputUri)
        assertEquals(ProjectExportItemStatus.Failed, restored.items[1].status)
        assertTrue(restored.items[1].retryable)
        assertTrue(restored.items[1].message!!.contains("中断"))
        assertEquals(ProjectExportItemStatus.Failed, restored.items[2].status)
        assertTrue(restored.items[2].retryable)
        assertTrue(exports.submitted.isEmpty())

        h.coordinator.restore("project-1")
        assertEquals(restored.items.map { it.status }, h.coordinator.state.value!!.items.map { it.status })
        assertEquals(0, exports.submitted.size)

        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        assertEquals(2, exports.submitted.size)
        assertEquals(3, h.coordinator.state.value!!.succeededCount)
        h.scope.cancel()
    }

    @Test
    fun cancelOtherProjectDoesNotAffectRunningBatch() = runTest {
        val exports = FakeExports()
        val store = FaultyStore(listOf(failedRecord(projectId = "project-2", batchId = "batch-b")))
        val h = harness(exports, store)
        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        h.coordinator.start(spec(projectId = "project-1", batchId = "batch-a", clipCount = 1))
        advanceUntilIdle()
        val runningId = exports.submitted.single().requestId!!

        h.coordinator.restore("project-2")
        assertEquals("batch-b", h.coordinator.state.value?.batchId)
        h.coordinator.cancel("project-2", "batch-b")
        advanceUntilIdle()
        assertTrue("取消 B 项目不得取消 A 项目的底层任务", exports.cancelled.isEmpty())
        assertEquals(runningId, (exports.state.value as? ExportState.Working)?.id)
        assertEquals(1, exports.submitted.size)

        exports.completeTask(runningId, savedResult(exports.submitted.single(), runningId))
        advanceUntilIdle()
        // 当前查看项目为 B，A 的完成不污染 B 的显示状态。
        assertEquals("batch-b", h.coordinator.state.value?.batchId)
        h.coordinator.restore("project-1")
        val finishedA = h.coordinator.state.value!!
        assertEquals("batch-a", finishedA.batchId)
        assertEquals(ProjectExportItemStatus.Succeeded, finishedA.items.single().status)
        assertEquals("content://saved/${exports.submitted.single().outputName}", finishedA.items.single().outputUri)
        h.scope.cancel()
    }

    @Test
    fun retryOtherProjectWhileRunningRejectedWithoutOrphanPending() = runTest {
        val exports = FakeExports()
        val store = FaultyStore(listOf(failedRecord(projectId = "project-2", batchId = "batch-b")))
        val h = harness(exports, store)
        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        h.coordinator.start(spec(projectId = "project-1", batchId = "batch-a", clipCount = 1))
        advanceUntilIdle()
        val runningId = exports.submitted.single().requestId!!

        h.coordinator.restore("project-2")
        val result = h.coordinator.retry("project-2", "batch-b", null)
        assertTrue(result is ProjectExportActionResult.Rejected)
        val b = h.coordinator.state.value!!
        assertTrue("被拒绝时 B 失败项仍保持 Failed，不得出现孤立 Pending", b.items.all { it.status == ProjectExportItemStatus.Failed })
        assertEquals(1, exports.submitted.size)

        exports.completeTask(runningId, savedResult(exports.submitted.single(), runningId))
        advanceUntilIdle()
        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-2", "batch-b", null))
        advanceUntilIdle()
        val bDone = h.coordinator.state.value!!
        assertEquals("batch-b", bDone.batchId)
        assertEquals(2, bDone.succeededCount)
        assertEquals(3, exports.submitted.size)
        h.scope.cancel()
    }

    @Test
    fun switchBackToProjectRestoresLatestProgressAndOwnership() = runTest {
        val exports = FakeExports()
        val store = FaultyStore(listOf(failedRecord(projectId = "project-2", batchId = "batch-b")))
        val h = harness(exports, store)
        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        h.coordinator.start(spec(projectId = "project-1", batchId = "batch-a", clipCount = 2))
        advanceUntilIdle()
        val taskId = exports.submitted.single().requestId!!
        exports.publishProgress(taskId, 40)
        advanceUntilIdle()
        assertEquals("batch-a", h.coordinator.state.value?.batchId)
        assertEquals(40, h.coordinator.state.value?.items?.first()?.progress)

        h.coordinator.restore("project-2")
        exports.publishProgress(taskId, 70)
        advanceUntilIdle()
        assertEquals("batch-b", h.coordinator.state.value?.batchId)
        assertEquals(1, exports.submitted.size)

        h.coordinator.restore("project-1")
        val a = h.coordinator.state.value!!
        assertEquals("batch-a", a.batchId)
        assertEquals(taskId, a.items.first().exportTaskId)
        assertEquals(70, a.items.first().progress)
        assertTrue(exports.cancelled.isEmpty())

        exports.completeTask(taskId, savedResult(exports.submitted.single(), taskId))
        advanceUntilIdle()
        val doneA = h.coordinator.state.value!!
        assertEquals("batch-a", doneA.batchId)
        assertEquals(ProjectExportItemStatus.Succeeded, doneA.items[0].status)
        h.scope.cancel()
    }

    @Test
    fun staleBatchCancelAndRetryCallbacksDoNotAffectNewBatch() = runTest {
        val exports = FakeExports()
        val store = FaultyStore()
        val h = harness(exports, store)
        var failedOnce = false
        exports.nextBehavior = { plan, id ->
            if (plan.itemId == "c1" && !failedOnce) {
                failedOnce = true
                ExportState.Failed(id, "存储空间不足", ExportFailureKind.StorageFull)
            } else {
                savedResult(plan, id)
            }
        }
        h.coordinator.start(spec(batchId = "batch-old", clipCount = 1))
        advanceUntilIdle()
        assertEquals(ProjectExportItemStatus.Failed, h.coordinator.state.value!!.items.single().status)

        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        h.coordinator.start(spec(batchId = "batch-new", clipCount = 1))
        advanceUntilIdle()
        val newTaskId = exports.submitted.last().requestId!!
        assertEquals("batch-new", h.coordinator.state.value?.batchId)

        assertEquals(
            ProjectExportActionResult.Ignored,
            h.coordinator.cancel("project-1", "batch-old"),
        )
        assertEquals(
            ProjectExportActionResult.Ignored,
            h.coordinator.retry("project-1", "batch-old", "c1"),
        )
        advanceUntilIdle()
        assertEquals("batch-new", h.coordinator.state.value?.batchId)
        assertEquals(ProjectExportItemStatus.Running, h.coordinator.state.value!!.items.single().status)
        assertEquals(newTaskId, h.coordinator.state.value!!.items.single().exportTaskId)
        assertTrue(exports.cancelled.isEmpty())
        assertEquals(2, exports.submitted.size)

        exports.completeTask(newTaskId, savedResult(exports.submitted.last(), newTaskId))
        advanceUntilIdle()
        assertEquals(ProjectExportItemStatus.Succeeded, h.coordinator.state.value!!.items.single().status)
        h.scope.cancel()
    }

    @Test
    fun cancelDuringAssetVerificationAbortsBeforeSubmit() = runTest {
        val exports = FakeExports()
        val store = FaultyStore()
        val videos = FakeVideos(video).apply {
            verifyGate = CompletableDeferred()
            verifyEntered = CompletableDeferred()
        }
        val h = harness(exports, store, videos)
        h.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        assertTrue(videos.verifyEntered!!.isCompleted)
        assertEquals(0, exports.submitted.size)

        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.cancel("project-1", "batch-1"))
        advanceUntilIdle()
        videos.verifyGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue("素材校验期间取消不得再提交导出", exports.submitted.isEmpty())
        assertEquals(ProjectExportItemStatus.Cancelled, h.coordinator.state.value!!.items.single().status)
        h.scope.cancel()
    }

    @Test
    fun cancelDuringSubmitSuspensionCancelsLateTaskAndDoesNotPublish() = runTest {
        val exports = FakeExports().apply {
            submitGate = CompletableDeferred()
            submitEntered = CompletableDeferred()
            nextBehavior = { plan, id -> savedResult(plan, id) }
        }
        val store = FaultyStore()
        val h = harness(exports, store)
        h.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        assertTrue(exports.submitEntered!!.isCompleted)
        assertEquals(1, exports.submitted.size)
        val taskId = exports.submitted.single().requestId!!
        // 任务 ID 已在 submit 前持久化，取消可立即针对该迟到任务生效。
        assertEquals(taskId, store.peek("project-1")!!.batch.items.single().exportTaskId)

        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.cancel("project-1", "batch-1"))
        advanceUntilIdle()
        assertTrue(exports.cancelled.contains(taskId))
        exports.submitGate!!.complete(Unit)
        advanceUntilIdle()
        val item = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Cancelled, item.status)
        assertNull(item.outputUri)
        assertTrue(exports.cancelled.count { it == taskId } >= 1)
        assertEquals(1, exports.submitted.size)
        h.scope.cancel()
    }

    @Test
    fun persistentBindingFailureBeforeSubmitProducesNoExport() = runTest {
        val exports = FakeExports()
        val store = FaultyStore().apply {
            failSave = { record -> record.batch.items.any { it.status == ProjectExportItemStatus.Running && it.exportTaskId != null } }
        }
        val h = harness(exports, store)
        h.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        assertTrue("关键任务绑定持久化失败时不得启动底层导出", exports.submitted.isEmpty())
        val item = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Failed, item.status)
        assertTrue(item.message!!.contains("无法保存导出任务记录"))
        assertTrue(item.retryable)

        store.failSave = null
        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        assertEquals(1, exports.submitted.size)
        assertEquals(ProjectExportItemStatus.Succeeded, h.coordinator.state.value!!.items.single().status)
        h.scope.cancel()
    }

    @Test
    fun restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate() = runTest {
        val exports = FakeExports()
        val store = FaultyStore()
        val first = harness(exports, store)
        exports.nextBehavior = { _, id -> ExportState.Working(id) }
        first.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        val taskId = exports.submitted.single().requestId!!
        assertEquals(taskId, store.peek("project-1")!!.batch.items.single().exportTaskId)
        // 模拟：底层已发布并写入任务日志，但批次仍为 Running，进程在此之前退出。
        exports.taskStates[taskId] = savedResult(exports.submitted.single(), taskId)
        first.scope.cancel()
        advanceUntilIdle()
        assertEquals(ProjectExportItemStatus.Running, store.peek("project-1")!!.batch.items.single().status)
        val submittedBefore = exports.submitted.size

        val second = harness(exports, store)
        second.coordinator.restore("project-1")
        val restored = second.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, restored.items.single().status)
        assertEquals("content://saved/${exports.submitted.single().outputName}", restored.items.single().outputUri)
        assertEquals(restored.items.single().status, store.peek("project-1")!!.batch.items.single().status)
        assertEquals(submittedBefore, exports.submitted.size)
        assertEquals(ProjectExportActionResult.Ignored, second.coordinator.retry("project-1", "batch-1", null))

        second.coordinator.restore("project-1")
        assertEquals(ProjectExportItemStatus.Succeeded, second.coordinator.state.value!!.items.single().status)
        assertEquals(submittedBefore, exports.submitted.size)
        second.scope.cancel()
    }

    @Test
    fun terminalPersistFailureKeepsPublishedSuccessTraceableWithoutDuplicate() = runTest {
        val exports = FakeExports()
        var failTerminal = true
        val store = FaultyStore().apply {
            failSave = { record -> failTerminal && record.batch.items.any { it.status == ProjectExportItemStatus.Succeeded } }
        }
        val first = harness(exports, store)
        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        first.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        assertEquals(1, exports.submitted.size)
        val taskId = exports.submitted.single().requestId!!
        // 内存中已成功发布，磁盘批次仍停留在 Running；任务日志保留供重启对账。
        assertEquals(ProjectExportItemStatus.Succeeded, first.coordinator.state.value!!.items.single().status)
        assertEquals(ProjectExportItemStatus.Running, store.peek("project-1")!!.batch.items.single().status)
        assertFalse("终态未写盘时不得清除任务日志", exports.clearedTasks.contains(taskId))
        first.scope.cancel()
        advanceUntilIdle()

        failTerminal = false
        val second = harness(exports, store)
        second.coordinator.restore("project-1")
        val restored = second.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, restored.items.single().status)
        assertEquals(1, exports.submitted.size)
        assertEquals(ProjectExportItemStatus.Succeeded, store.peek("project-1")!!.batch.items.single().status)
        second.scope.cancel()
    }

    @Test
    fun criticalPersistFailureOnSecondItemStopsBeforeSubmitAndRetryOnlyThatItem() = runTest {
        val exports = FakeExports()
        var failBindingSecond = true
        val store = FaultyStore().apply {
            failSave = { record ->
                failBindingSecond && record.batch.items.any {
                    it.itemId == "c2" && it.status == ProjectExportItemStatus.Running && it.exportTaskId != null
                }
            }
        }
        val h = harness(exports, store)
        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        h.coordinator.start(spec(clipCount = 2))
        advanceUntilIdle()
        assertEquals("第二段关键持久化失败时不得启动其导出", 1, exports.submitted.size)
        val state = h.coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, state.items[0].status)
        assertEquals(ProjectExportItemStatus.Failed, state.items[1].status)
        assertTrue(state.items[1].message!!.contains("无法保存导出任务记录"))

        failBindingSecond = false
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        assertEquals(2, exports.submitted.size)
        assertEquals(listOf("c1", "c2"), exports.submitted.map { it.itemId })
        assertEquals(2, h.coordinator.state.value!!.succeededCount)
        h.scope.cancel()
    }

    @Test
    fun restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent() = runTest {
        val store = FaultyStore()
        val spec = spec(clipCount = 3)
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "project-1",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = spec.items.mapIndexed { index, item ->
                ProjectExportItem(
                    itemId = item.itemId,
                    clipId = item.clipId,
                    index = item.index,
                    title = item.title,
                    startUs = item.range.startUs,
                    endUs = item.range.endUs,
                    durationUs = item.durationUs,
                    outputName = item.outputName,
                    status = if (index == 0) ProjectExportItemStatus.Succeeded else ProjectExportItemStatus.Running,
                    exportTaskId = if (index == 0) null else "old-task-$index",
                    outputUri = if (index == 0) "content://saved/already" else null,
                    filename = if (index == 0) "already.mp4" else null,
                )
            },
        )
        store.save(ProjectExportQueueRecord(spec, batch))
        val exports = FakeExports().apply {
            taskStates["old-task-1"] = ExportState.Failed("old-task-1", "存储空间不足", ExportFailureKind.StorageFull)
            // old-task-2 无持久记录：状态未知，禁止重试，保留任务 ID 供后续核对。
            nextBehavior = { plan, id -> savedResult(plan, id) }
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        val restored = h.coordinator.state.value!!
        assertEquals(
            listOf(ProjectExportItemStatus.Succeeded, ProjectExportItemStatus.Failed, ProjectExportItemStatus.Unknown),
            restored.items.map { it.status },
        )
        assertTrue(restored.items[2].message!!.contains("结果未知"))
        assertFalse(restored.items[2].retryable)
        assertEquals("old-task-2", restored.items[2].exportTaskId)
        assertEquals(0, exports.submitted.size)

        h.coordinator.restore("project-1")
        assertEquals(0, exports.submitted.size)
        val second = harness(exports, store)
        second.coordinator.restore("project-1")
        assertEquals(0, exports.submitted.size)
        assertEquals(
            listOf(ProjectExportItemStatus.Succeeded, ProjectExportItemStatus.Failed, ProjectExportItemStatus.Unknown),
            second.coordinator.state.value!!.items.map { it.status },
        )

        assertEquals(ProjectExportActionResult.Accepted, second.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        assertEquals(1, exports.submitted.size)
        assertEquals(listOf("c2"), exports.submitted.map { it.itemId })
        assertEquals(2, second.coordinator.state.value!!.succeededCount)
        assertEquals(ProjectExportItemStatus.Unknown, second.coordinator.state.value!!.items[2].status)
        // 重复重试不得再次提交状态未知项。
        assertTrue(second.coordinator.retry("project-1", "batch-1", "c3") is ProjectExportActionResult.Rejected)
        assertEquals(1, exports.submitted.size)

        // 后续任务日志可读后重新核对：恢复 Succeeded，不产生新导出。
        exports.taskStates["old-task-2"] = ExportState.Saved("old-task-2", "content://saved/c3", "c3.mp4")
        assertEquals(ProjectExportActionResult.Accepted, second.coordinator.recheck("project-1", "batch-1", "c3"))
        assertEquals(3, second.coordinator.state.value!!.succeededCount)
        assertEquals("content://saved/c3", second.coordinator.state.value!!.items[2].outputUri)
        assertEquals(1, exports.submitted.size)
        // 再次恢复幂等：全部已成功，不产生新导出。
        val third = harness(exports, store)
        third.coordinator.restore("project-1")
        assertEquals(3, third.coordinator.state.value!!.succeededCount)
        assertEquals(1, exports.submitted.size)
        h.scope.cancel(); second.scope.cancel(); third.scope.cancel()
    }

    @Test
    fun concurrentNormalExportDoesNotCrossTaskIdOrTerminal() = runTest {
        val exports = FakeExports()
        val store = FaultyStore()
        val h = harness(exports, store)
        // 普通导出占用全局导出状态。
        exports.completeTask("normal-task", ExportState.Working("normal-task"))
        h.coordinator.start(spec(clipCount = 1))
        advanceUntilIdle()
        assertEquals(0, exports.submitted.size)
        val blocked = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Failed, blocked.status)
        assertTrue(blocked.retryable)
        assertTrue(blocked.message!!.contains("已有其他导出任务正在进行"))

        exports.completeTask("normal-task", ExportState.Saved("normal-task", "content://normal/video.mp4", "normal.mp4"))
        exports.nextBehavior = { plan, id -> savedResult(plan, id) }
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        val plan = exports.submitted.single()
        val batchTaskId = plan.requestId!!
        assertTrue(batchTaskId != "normal-task")
        val item = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Succeeded, item.status)
        assertEquals(batchTaskId, item.exportTaskId)
        assertEquals("content://saved/${plan.outputName}", item.outputUri)
        assertFalse("不得清除普通导出的任务记录", exports.clearedTasks.contains("normal-task"))
        h.scope.cancel()
    }

    @Test
    fun journalReadFailureAfterPublishBlocksRetryAndKeepsTaskLog() = runTest {
        val initialSpec = spec(clipCount = 1)
        val taskId = "published-task-1"
        val store = FaultyStore(listOf(runningRecord(taskId = taskId)))
        val exports = FakeExports().apply {
            taskStates[taskId] = ExportState.Saved(taskId, "content://saved/published.mp4", "published.mp4")
            reconcileFailure = { it == taskId }
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        val item = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Unknown, item.status)
        assertFalse(item.retryable)
        assertTrue(item.message!!.contains("结果未知"))
        assertEquals(taskId, item.exportTaskId)
        assertEquals(initialSpec.items.single().itemId, item.itemId)
        assertTrue(exports.submitted.isEmpty())
        assertTrue(exports.clearedTasks.isEmpty())
        assertEquals(taskId, exports.taskStates.keys.singleOrNull())

        val stored = store.peek("project-1")!!
        assertEquals("batch-1", stored.batch.batchId)
        assertEquals(ProjectExportItemStatus.Unknown, stored.batch.items.single().status)
        assertEquals(taskId, stored.batch.items.single().exportTaskId)
        assertEquals(initialSpec.items.single().itemId, stored.batch.items.single().itemId)

        assertTrue(h.coordinator.retry("project-1", "batch-1", null) is ProjectExportActionResult.Rejected)
        assertTrue(h.coordinator.retry("project-1", "batch-1", item.itemId) is ProjectExportActionResult.Rejected)
        val startFailure = try {
            h.coordinator.start(spec(batchId = "batch-2", clipCount = 1))
            null
        } catch (error: IllegalStateException) {
            error
        }
        assertNotNull("状态未知时不得直接启动新导出", startFailure)
        assertTrue(startFailure!!.message!!.contains("尚未确认"))
        assertTrue(exports.submitted.isEmpty())

        // 日志恢复可读后重新核对：恢复 Succeeded 与原 URI，不提交新导出。
        exports.reconcileFailure = null
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.recheck("project-1", "batch-1", null))
        val recovered = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Succeeded, recovered.status)
        assertEquals("content://saved/published.mp4", recovered.outputUri)
        assertEquals(taskId, recovered.exportTaskId)
        assertTrue(exports.submitted.isEmpty())
        h.scope.cancel()
    }

    @Test
    fun temporaryJournalUnreadableThenRecoveredByRestoreMapsSucceededWithoutNewExport() = runTest {
        val taskId = "temporarily-unreadable-1"
        val store = FaultyStore(listOf(runningRecord(taskId = taskId)))
        val exports = FakeExports().apply {
            taskStates[taskId] = ExportState.Saved(taskId, "content://saved/recovered.mp4", "recovered.mp4")
            reconcileFailure = { it == taskId }
        }
        val first = harness(exports, store)
        first.coordinator.restore("project-1")
        assertEquals(ProjectExportItemStatus.Unknown, first.coordinator.state.value!!.items.single().status)
        assertEquals(ProjectExportItemStatus.Unknown, store.peek("project-1")!!.batch.items.single().status)
        assertEquals(taskId, store.peek("project-1")!!.batch.items.single().exportTaskId)
        first.scope.cancel()
        advanceUntilIdle()

        exports.reconcileFailure = null
        val second = harness(exports, store)
        second.coordinator.restore("project-1")
        val recovered = second.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Succeeded, recovered.status)
        assertEquals("content://saved/recovered.mp4", recovered.outputUri)
        assertEquals("recovered.mp4", recovered.filename)
        assertEquals(taskId, recovered.exportTaskId)
        assertEquals(ProjectExportItemStatus.Succeeded, store.peek("project-1")!!.batch.items.single().status)
        assertTrue(exports.submitted.isEmpty())
        assertEquals(ProjectExportActionResult.Ignored, second.coordinator.recheck("project-1", "batch-1", null))
        second.scope.cancel()
    }

    @Test
    fun underlyingTerminalWriteFailureKeepsUnknownStateNotRetryable() = runTest {
        val taskId = "terminal-write-failed-1"
        val store = FaultyStore(listOf(runningRecord(taskId = taskId)))
        val exports = FakeExports().apply {
            // 底层已发布，但终态日志写入失败时对账只能返回未知。
            taskStates[taskId] = ExportState.Saved(taskId, "content://saved/terminal.mp4", "terminal.mp4")
            reconcileOverride = { if (it == taskId) ExportTaskReconciliation.Unknown else null }
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        val item = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Unknown, item.status)
        assertFalse(item.retryable)
        assertTrue(item.message!!.contains("结果未知"))
        assertEquals(taskId, item.exportTaskId)
        assertTrue(exports.clearedTasks.isEmpty())
        assertTrue(h.coordinator.retry("project-1", "batch-1", null) is ProjectExportActionResult.Rejected)
        assertTrue(h.coordinator.retry("project-1", "batch-1", item.itemId) is ProjectExportActionResult.Rejected)
        assertTrue(exports.submitted.isEmpty())

        exports.reconcileOverride = null
        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.recheck("project-1", "batch-1", item.itemId))
        val recovered = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Succeeded, recovered.status)
        assertEquals("content://saved/terminal.mp4", recovered.outputUri)
        assertTrue(exports.submitted.isEmpty())
        h.scope.cancel()
    }

    @Test
    fun confirmedNotPublishedTaskRemainsRetryable() = runTest {
        val taskId = "confirmed-failed-1"
        val store = FaultyStore(listOf(runningRecord(taskId = taskId)))
        val exports = FakeExports().apply {
            taskStates[taskId] = ExportState.Failed(taskId, "存储空间不足", ExportFailureKind.StorageFull)
            nextBehavior = { plan, id -> savedResult(plan, id) }
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        val restored = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Failed, restored.status)
        assertTrue(restored.retryable)
        assertEquals("存储空间不足", restored.message)

        assertEquals(ProjectExportActionResult.Accepted, h.coordinator.retry("project-1", "batch-1", restored.itemId))
        advanceUntilIdle()
        assertEquals(1, exports.submitted.size)
        assertEquals(restored.itemId, exports.submitted.single().itemId)
        val done = h.coordinator.state.value!!.items.single()
        assertEquals(ProjectExportItemStatus.Succeeded, done.status)
        assertEquals("content://saved/${exports.submitted.single().outputName}", done.outputUri)
        h.scope.cancel()
    }

    @Test
    fun repeatedRestoreAndRetryDoNotRepublishPublishedWork() = runTest {
        val taskId = "published-repeat-1"
        val store = FaultyStore(listOf(runningRecord(taskId = taskId)))
        val exports = FakeExports().apply {
            taskStates[taskId] = ExportState.Saved(taskId, "content://saved/repeat.mp4", "repeat.mp4")
        }
        val h = harness(exports, store)
        h.coordinator.restore("project-1")
        assertEquals(ProjectExportItemStatus.Succeeded, h.coordinator.state.value!!.items.single().status)
        h.coordinator.restore("project-1")
        assertEquals(ProjectExportActionResult.Ignored, h.coordinator.recheck("project-1", "batch-1", null))
        assertEquals(ProjectExportActionResult.Ignored, h.coordinator.retry("project-1", "batch-1", null))
        advanceUntilIdle()
        assertTrue(exports.submitted.isEmpty())
        val second = harness(exports, store)
        second.coordinator.restore("project-1")
        assertEquals(ProjectExportItemStatus.Succeeded, second.coordinator.state.value!!.items.single().status)
        assertTrue(exports.submitted.isEmpty())

        val retryExports = FakeExports().apply { nextBehavior = { plan, id -> savedResult(plan, id) } }
        val retryStore = FaultyStore(listOf(failedRecord(projectId = "project-2", batchId = "batch-b", clipCount = 1)))
        val retryHarness = harness(retryExports, retryStore)
        retryHarness.coordinator.restore("project-2")
        assertEquals(ProjectExportActionResult.Accepted, retryHarness.coordinator.retry("project-2", "batch-b", null))
        assertTrue(retryHarness.coordinator.retry("project-2", "batch-b", null) is ProjectExportActionResult.Rejected)
        advanceUntilIdle()
        assertEquals(1, retryExports.submitted.size)
        assertEquals(ProjectExportItemStatus.Succeeded, retryHarness.coordinator.state.value!!.items.single().status)
        assertEquals(ProjectExportActionResult.Ignored, retryHarness.coordinator.retry("project-2", "batch-b", null))
        advanceUntilIdle()
        assertEquals(1, retryExports.submitted.size)
        h.scope.cancel(); second.scope.cancel(); retryHarness.scope.cancel()
    }

    @Test
    fun queueCodecRoundTripPreservesUnknownStatusAndTaskId() {
        val initialSpec = spec(clipCount = 1)
        val record = ProjectExportQueueRecord(
            spec = initialSpec,
            batch = ProjectExportBatch(
                batchId = "batch-unknown",
                projectId = "project-1",
                content = ExportContent.Composition,
                delivery = Delivery.Separate,
                items = initialSpec.items.map { item ->
                    ProjectExportItem(
                        itemId = item.itemId,
                        clipId = item.clipId,
                        index = item.index,
                        title = item.title,
                        startUs = item.range.startUs,
                        endUs = item.range.endUs,
                        durationUs = item.durationUs,
                        outputName = item.outputName,
                        status = ProjectExportItemStatus.Unknown,
                        message = "上次导出结果未知，请重新核对状态",
                        retryable = false,
                        exportTaskId = "task-unknown-1",
                    )
                },
            ),
        )
        val decoded = ProjectExportQueueCodec.decode(ProjectExportQueueCodec.encode(record))
        assertNotNull(decoded)
        val item = decoded!!.batch.items.single()
        assertEquals(ProjectExportItemStatus.Unknown, item.status)
        assertEquals("task-unknown-1", item.exportTaskId)
        assertEquals("上次导出结果未知，请重新核对状态", item.message)
        assertFalse(item.retryable)
        assertEquals("batch-unknown", decoded.batch.batchId)
    }

    @Test
    fun queueCodecRoundTripKeepsFrozenStyleTimelineAndItemState() {
        val record = ProjectExportQueueRecord(
            spec = spec().copy(style = VideoStyle(textScaleByLongEdge = false)),
            batch = ProjectExportBatch(
                batchId = "batch-1",
                projectId = "project-1",
                content = ExportContent.Composition,
                delivery = Delivery.Separate,
                items = spec().items.mapIndexed { index, item ->
                    ProjectExportItem(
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
        assertEquals(record.spec.timeline, decoded.spec.timeline)
    }

    @Test
    fun systemInterruptionStopsQueueKeepsPublishedItemAndBlocksNextItem() = runTest {
        val session = ExportForegroundSession().apply {
            attachHost()
            onActivityResumed()
            setProgressUiReady(true)
        }
        val exports = FakeExports()
        val store = FaultyStore()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val coordinator = ProjectExportCoordinator(
            exports = exports,
            assets = FakeVideos(video),
            planner = planner,
            store = store,
            taskScope = scope,
            clock = { 5_000L },
            foreground = session,
        )
        var calls = 0
        exports.nextBehavior = { plan, id ->
            calls++
            if (calls == 1) savedResult(plan, id) else ExportState.Working(id)
        }
        exports.cancelStateFactory = { id -> ExportState.Interrupted(id) }

        coordinator.start(spec())
        val runId = requireNotNull(session.currentRunId())
        repeat(10) { runCurrent() }
        assertEquals(2, exports.submitted.size)
        val state = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, state.items[0].status)
        assertEquals(ProjectExportItemStatus.Running, state.items[1].status)
        val publishedFile = state.items[0].filename

        // 切后台：系统中断当前项并停止调度后续片段，不把系统中断落成用户取消。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = false)
        repeat(20) { runCurrent() }

        assertEquals(2, exports.submitted.size)
        val stopped = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Succeeded, stopped.items[0].status)
        assertEquals(publishedFile, stopped.items[0].filename)
        assertEquals(ProjectExportItemStatus.Failed, stopped.items[1].status)
        assertTrue(stopped.items[1].retryable)
        assertEquals("导出被中断，可重试", stopped.items[1].message)
        assertEquals(ProjectExportItemStatus.Failed, stopped.items[2].status)
        assertTrue(stopped.items[2].retryable)
        assertTrue(stopped.items[2].message.orEmpty().contains("中断"))
        assertFalse(stopped.active)
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(runId))
        assertNull(session.currentRunId())
        scope.cancel()
    }

    @Test
    fun backgroundSessionDeniesStartingProjectBatch() = runTest {
        val session = ExportForegroundSession().apply { attachHost() }
        val exports = FakeExports()
        val coordinator = ProjectExportCoordinator(
            exports = exports,
            assets = FakeVideos(video),
            planner = planner,
            store = FaultyStore(),
            taskScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
            foreground = session,
        )
        val error = runCatching { coordinator.start(spec()) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("前台"))
        assertTrue(exports.submitted.isEmpty())
    }

    @Test
    fun backgroundSessionDeniesRetryAndKeepsFailedQueueWithoutOrphanPending() = runTest {
        val session = ExportForegroundSession().apply { attachHost() }
        val exports = FakeExports()
        val store = FaultyStore(listOf(failedRecord(projectId = "project-r", batchId = "batch-r")))
        val coordinator = ProjectExportCoordinator(
            exports = exports,
            assets = FakeVideos(video),
            planner = planner,
            store = store,
            taskScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
            foreground = session,
        )
        coordinator.restore("project-r")
        val result = coordinator.retry("project-r", "batch-r", null)
        assertTrue(result is ProjectExportActionResult.Rejected)
        assertTrue((result as ProjectExportActionResult.Rejected).message.contains("前台"))
        val state = coordinator.state.value!!
        assertEquals(ProjectExportItemStatus.Failed, state.items.first().status)
        assertEquals(listOf(false, false), state.items.map { it.status == ProjectExportItemStatus.Pending })
        assertFalse(state.active)
        assertTrue(exports.submitted.isEmpty())
        assertNull(session.currentRunId())
        assertEquals(ProjectExportItemStatus.Failed, store.peek("project-r")?.batch?.items?.first()?.status)
    }
}
