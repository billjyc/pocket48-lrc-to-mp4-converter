package com.pockt48.lrc_to_cc_video.data.task

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueReadResult
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueRecord
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.AiJobSnapshotRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotListResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiUploadTaskRecordsResult
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportSource
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterReadModel
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceSlice
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCenterDataSourcesReviewFixTest {
    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private class FakeExports(initial: ExportState = ExportState.Idle) : ExportRepository {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<ExportState> = flow
        override suspend fun restore() = Unit
        override suspend fun submit(plan: ExportPlan) = error("read-only")
        override fun cancel(id: String) = error("read-only")
    }

    private fun aiRecord(id: String, outputName: String = "ai-$id.mp4") = ExportJournal.Record(
        id = id,
        status = "saved",
        uri = "content://saved/$id",
        outputName = outputName,
        source = ExportSource.AiClip("scopeHash", "job-1", "clip-1"),
    )

    private fun batchRecord(id: String) = ExportJournal.Record(
        id = id,
        status = "saved",
        uri = "content://saved/$id",
        outputName = "batch-$id.mp4",
        batchId = "batch-1",
        itemId = "item-1",
        source = ExportSource.ProjectBatch("batch-1", "item-1"),
    )

    private fun singleRecord(id: String, outputName: String = "single-$id.mp4") = ExportJournal.Record(
        id = id,
        status = "saved",
        uri = "content://saved/$id",
        outputName = outputName,
        source = ExportSource.Single,
    )

    @Test
    fun exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown() {
        assertEquals(ExportSource.Single, ExportSource.decode(null, null, null, null, null, null, null))
        assertEquals(
            ExportSource.ProjectBatch("batch", "item", "project"),
            ExportSource.decode(null, "batch", "item", "project", null, null, null),
        )
        assertEquals(
            ExportSource.AiClip("hash", "job", "clip"),
            ExportSource.decode("ai_clip", null, null, null, "hash", "job", "clip"),
        )
        assertEquals(ExportSource.Unknown, ExportSource.decode("future-source", null, null, null, null, null, null))
    }

    @Test
    fun singleExportSourceUsesPersistedIdentityAndFailsClosedWithoutAuthoritativeJournal() = runBlocking {
        val exports = FakeExports()
        var record: ExportJournal.Record? = aiRecord("ai-1")
        val source = SingleExportTaskSource(exports, kotlinx.coroutines.Dispatchers.Unconfined) { record }

        // AI / 批量 / Unknown 来源不作为设备级单次导出展示。
        assertTrue(source.observe(TaskOwner.Device, 1L).first().rows.isEmpty())
        record = batchRecord("batch-1")
        assertTrue(source.observe(TaskOwner.Device, 2L).first().rows.isEmpty())
        record = ExportJournal.Record(
            id = "unknown-1", status = "saved", outputName = "u.mp4", source = ExportSource.Unknown,
        )
        assertTrue(source.observe(TaskOwner.Device, 3L).first().rows.isEmpty())

        // 旧版本无 sourceKind 的普通导出保持兼容；旧批量标记仍识别为批量子任务。
        record = ExportJournal.Record(
            id = "legacy-1", status = "saved", uri = "content://legacy", outputName = "legacy.mp4",
        )
        assertEquals("legacy-1", source.observe(TaskOwner.Device, 4L).first().rows.single().key.sourceId)
        record = ExportJournal.Record(
            id = "legacy-batch", status = "saved", outputName = "lb.mp4", batchId = "b", itemId = "i",
        )
        assertTrue(source.observe(TaskOwner.Device, 5L).first().rows.isEmpty())

        // 普通单次导出只出现一次；实时终态必须与持久化 ID 及来源一致。
        record = singleRecord("single-1")
        val savedRow = source.observe(TaskOwner.Device, 6L).first().rows.single()
        assertEquals("single-1", savedRow.key.sourceId)
        exports.flow.value = ExportState.Saved("single-1", "content://saved/single-1", "single-single-1.mp4")
        val liveRow = source.observe(TaskOwner.Device, 7L).first().rows.single()
        assertEquals(TaskFreshness.Live, liveRow.freshness)

        exports.flow.value = ExportState.Saved("other-task", "content://leak", "secret.mp4")
        assertTrue(source.observe(TaskOwner.Device, 8L).first().rows.isEmpty())

        // Journal 缺失、损坏或与实时 ID 不匹配均禁止回退展示实时任务。
        val missing = SingleExportTaskSource(exports, kotlinx.coroutines.Dispatchers.Unconfined) { null }
        assertTrue(missing.observe(TaskOwner.Device, 9L).first().rows.isEmpty())
        val corrupt = SingleExportTaskSource(exports, kotlinx.coroutines.Dispatchers.Unconfined) {
            throw IllegalStateException("损坏")
        }
        val failed = corrupt.observe(TaskOwner.Device, 10L).first()
        assertTrue(failed.rows.isEmpty())
        assertTrue(failed.failures.any { it.source == TaskSourceId.SingleExport })

        // 模拟重启（新 Source 实例读取持久化记录）仍按来源区分。
        val restarted = SingleExportTaskSource(
            FakeExports(),
            kotlinx.coroutines.Dispatchers.Unconfined,
        ) { aiRecord("ai-restart") }
        assertTrue(restarted.observe(TaskOwner.Device, 11L).first().rows.isEmpty())
    }

    @Test
    fun aiClipSourceIsAccountScopedAndDoesNotDuplicateDeviceSingleExport() = runBlocking {
        val clip = AiClipSnapshot(
            clipId = "clip-1",
            jobId = "job-1",
            highlightId = "h1",
            title = "账号A片段",
            category = "emotion",
            score = 90,
            reason = "理由",
            evidenceExcerpt = null,
            source = AiSourceIdentity("s", "fp", 1_000L),
            assetId = "a",
            sourceName = "source.mp4",
            range = AiTimeRange(10L, 20L),
            original = AiTimeRange(10L, 20L),
            edited = false,
            sourceResultVersion = 1L,
            danmaku = AiClipDanmaku(),
            style = VideoStyle(),
            frameRateFps = 30,
            mode = ExportMode.PureDanmu,
            outputFolder = "直播弹幕",
            createdAtMs = 1L,
        )
        val queueA = AiClipExportQueue(
            jobId = "job-1",
            items = listOf(
                AiClipExportItem(clip, status = AiClipExportStatus.Succeeded, outputUri = "content://saved/a", updatedAtMs = 10L),
            ),
            updatedAtMs = 20L,
        )
        val store = object : AiClipQueueStore {
            override suspend fun load(scope: AiAccountScope, jobId: String): AiClipQueueLoad = AiClipQueueLoad.Missing
            override suspend fun save(scope: AiAccountScope, queue: AiClipExportQueue) = error("read-only")
            override suspend fun listReadOnly(scope: AiAccountScope): AiClipQueueListResult =
                if (scope == scopeA) AiClipQueueListResult(listOf(queueA)) else AiClipQueueListResult()
        }
        val source = AiClipExportTaskSource(store, null, kotlinx.coroutines.Dispatchers.Unconfined)
        val rowA = source.observe(TaskOwner.Ai(scopeA), 1L).first().rows.single()
        assertEquals("账号A片段", rowA.children.single().title)
        assertEquals("content://saved/a", rowA.children.single().target?.uri)
        assertEquals(TaskOwner.Ai(scopeA), rowA.key.owner)
        assertTrue(source.observe(TaskOwner.Ai(scopeB), 2L).first().rows.isEmpty())

        // 设备级来源面对同一 AI Journal 记录不暴露任何名称/URI。
        val exports = FakeExports()
        val deviceSource = SingleExportTaskSource(
            exports,
            kotlinx.coroutines.Dispatchers.Unconfined,
        ) { aiRecord("ai-task", "账号A片段.mp4") }
        exports.flow.value = ExportState.Saved("ai-task", "content://saved/a", "账号A片段.mp4")
        val deviceSlice = deviceSource.observe(TaskOwner.Device, 3L).first()
        assertTrue(deviceSlice.rows.isEmpty())
    }

    private fun snapshot(
        jobId: String,
        state: AiJobState,
        revision: Long,
        resultVersion: Long = 0L,
        result: AiAnalysisResult? = null,
        syncPending: Boolean = false,
        error: AiErrorInfo? = null,
    ) = AiJobSnapshot(
        jobId = jobId,
        status = AiJobStatus(
            schemaVersion = 1,
            jobId = jobId,
            status = state,
            revision = revision,
            resultVersion = resultVersion,
            progress = 50,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
            warnings = emptyList(),
            error = error,
        ),
        source = null,
        result = result,
        resultVersion = resultVersion,
        resultSyncPending = syncPending,
        updatedAtMs = revision,
    )

    private class FakeUploads(
        private val records: AiUploadTaskRecordsResult = AiUploadTaskRecordsResult(),
        private val live: Map<String, AiUploadTaskState> = emptyMap(),
        private val onlyScope: AiAccountScope? = null,
    ) : AiAudioUploads {
        val stateFlow = MutableStateFlow(live)
        override val states: StateFlow<Map<String, AiUploadTaskState>> = stateFlow
        override fun observe(taskId: String): StateFlow<AiUploadTaskState?> = MutableStateFlow(live[taskId])
        override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean) = error("read-only")
        override suspend fun restore(): List<AiUploadTaskState> = error("read-only")
        override suspend fun resume(taskId: String): Boolean = error("read-only")
        override suspend fun cancel(taskId: String) = error("read-only")
        override suspend fun taskRecords(scope: AiAccountScope): AiUploadTaskRecordsResult =
            if (onlyScope != null && scope != onlyScope) AiUploadTaskRecordsResult() else records
        override fun liveTaskStates(scope: AiAccountScope): Map<String, AiUploadTaskState> =
            if (onlyScope != null && scope != onlyScope) emptyMap() else live
    }

    @Test
    fun aiAnalysisRefreshesOnSnapshotChangesWithoutUploadStateChanges() = runTest {
        val snapshots = InMemoryAiSnapshotStore()
        val bindings = InMemoryAiProjectBindingStore()
        val uploads = FakeUploads(onlyScope = scopeA)
        val source = AiAnalysisTaskSource(
            uploads, bindings, snapshots, UnconfinedTestDispatcher(testScheduler),
        )
        val slices = mutableListOf<TaskSourceSlice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe(TaskOwner.Ai(scopeA), 1L).collect { slices += it }
        }
        runCurrent()

        snapshots.save(scopeA, snapshot("job-1", AiJobState.Transcribing, 1L))
        runCurrent()
        var row = slices.last().rows.single()
        assertEquals(TaskBucket.Active, row.bucket)
        assertEquals("ai.cloud.transcribing", row.stage.code)

        // 上传状态保持不变，仅云端快照 Running -> Completed。
        snapshots.save(scopeA, snapshot("job-1", AiJobState.Completed, 2L, resultVersion = 1L, syncPending = true))
        runCurrent()
        row = slices.last().rows.single()
        assertEquals(TaskBucket.Finished, row.bucket)
        assertEquals("ai.cloud.completed", row.stage.code)
        assertEquals(false, row.target?.available)
        assertEquals(TaskFreshness.Stale, row.freshness)

        // resultSyncPending 清除并具备完整结果。
        val result = AiTestFixtures.examples().result.copy(jobId = "job-1", resultVersion = 1L)
        snapshots.save(scopeA, snapshot("job-1", AiJobState.Completed, 2L, resultVersion = 1L, result = result))
        runCurrent()
        row = slices.last().rows.single()
        assertEquals(true, row.target?.available)
        assertNull(row.reason)
        assertEquals(TaskFreshness.Cached, row.freshness)

        // 云端 Running/Failed 变化继续刷新（保留已有结果，不倒退结果版本）。
        snapshots.save(
            scopeA,
            snapshot(
                "job-1",
                AiJobState.Failed,
                3L,
                resultVersion = 1L,
                result = result,
                error = AiErrorInfo("cloud", "云端失败", true, "req-1"),
            ),
        )
        runCurrent()
        row = slices.last().rows.single()
        assertEquals(TaskBucket.Pending, row.bucket)
        assertEquals("ai.cloud.failed", row.stage.code)
        assertEquals("云端失败", row.reason?.message)

        // 旧 revision / 旧结果版本不能覆盖新状态。
        snapshots.save(scopeA, snapshot("job-1", AiJobState.Transcribing, 2L))
        assertEquals(3L, snapshots.load(scopeA, "job-1")?.status?.revision)
        assertFalse(
            AiJobSnapshotRules.acceptsSnapshotWrite(
                snapshots.load(scopeA, "job-1"),
                snapshot("job-1", AiJobState.Transcribing, 2L),
            ),
        )
        job.cancel()
    }

    @Test
    fun aiAnalysisMergesBindingUpdateAndDeleteWithoutDuplicateRows() = runTest {
        val record = AiUploadTaskRecord(
            taskId = "task-1",
            assetId = "a1",
            sourceId = "local",
            sourceFingerprint = "fp",
            sourceDurationMs = 1_000L,
            sourceUri = null,
            request = AiAudioUploadRequest(assetId = "a1"),
            phase = AiUploadTaskPhase.Completed,
            jobId = "job-1",
            updatedAtMs = 100L,
        )
        val snapshots = InMemoryAiSnapshotStore()
        snapshots.save(scopeA, snapshot("job-1", AiJobState.Transcribing, 1L))
        val bindings = InMemoryAiProjectBindingStore()
        val uploads = FakeUploads(AiUploadTaskRecordsResult(listOf(record)), onlyScope = scopeA)
        val source = AiAnalysisTaskSource(
            uploads, bindings, snapshots, UnconfinedTestDispatcher(testScheduler),
        )
        val slices = mutableListOf<TaskSourceSlice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe(TaskOwner.Ai(scopeA), 1L).collect { slices += it }
        }
        runCurrent()
        assertEquals(1, slices.last().rows.size)

        bindings.save(
            scopeA,
            AiProjectBinding(
                operationId = "op-1",
                projectId = "project-1",
                assetId = "a1",
                fingerprint = "fp",
                taskId = "task-1",
                jobId = "job-1",
                updatedAtMs = 200L,
            ),
        )
        runCurrent()
        assertEquals(1, slices.last().rows.size)
        assertEquals("binding:op-1", slices.last().rows.single().key.sourceId)

        bindings.deleteByTask(scopeA, "task-1")
        runCurrent()
        assertEquals(1, slices.last().rows.size)
        assertTrue(slices.last().rows.single().key.sourceId != "binding:op-1")
        job.cancel()
    }

    @Test
    fun singleExportFirstSubscriptionUpdateDuringReadIsNotLost() = runTest {
        val exports = FakeExports()
        val gate = CompletableDeferred<Unit>()
        var reads = AtomicInteger(0)
        val record = singleRecord("single-1")
        val source = SingleExportTaskSource(exports, UnconfinedTestDispatcher(testScheduler)) {
            if (reads.incrementAndGet() == 1) gate.await()
            record
        }
        val slices = mutableListOf<TaskSourceSlice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe(TaskOwner.Device, 1L).collect { slices += it }
        }
        runCurrent()
        assertTrue(slices.isEmpty())

        // 首次读取尚未完成时任务变为 Saved。
        exports.flow.value = ExportState.Saved("single-1", "content://saved/single-1", "single-single-1.mp4")
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        val last = slices.last().rows.single()
        assertEquals("single-1", last.key.sourceId)
        assertEquals(TaskFreshness.Live, last.freshness)
        job.cancel()
    }

    private class GatedProjectStore(
        private val gate: CompletableDeferred<Unit>,
    ) : ProjectExportQueueStore {
        private val reads = AtomicInteger(0)
        val record = projectRecord()
        override suspend fun load(projectId: String?): ProjectExportQueueRecord? = error("unused")
        override suspend fun save(record: ProjectExportQueueRecord) = error("read-only")
        override suspend fun clear(projectId: String?) = error("read-only")
        override suspend fun readAll(): ProjectExportQueueReadResult {
            val snapshot = ProjectExportQueueReadResult(listOf(record))
            if (reads.incrementAndGet() == 1) {
                // 模拟旧读取在取消后仍晚完成。
                withContext(NonCancellable) { gate.await() }
            }
            return snapshot
        }

        companion object {
            fun projectRecord(): ProjectExportQueueRecord {
                val spec = ProjectExportBatchSpec(
                    batchId = "batch-1",
                    projectId = "project-1",
                    projectName = "项目名称",
                    sourceName = "source.mp4",
                    content = ExportContent.Composition,
                    scope = ExportScope.Selected,
                    style = VideoStyle(),
                    timeline = emptyList(),
                    videoAssetId = null,
                    videoFingerprint = null,
                    frameRateFps = 30,
                    outputFolder = "直播弹幕",
                    items = listOf(
                        ProjectExportItemSpec("item-1", "clip-1", 1, "片段一", com.pockt48.lrc_to_cc_video.domain.model.ExportRange(0L, 1_000_000L, true), 1_000_000L, "out.mp4"),
                    ),
                    createdAtMs = 1_000L,
                )
                val batch = ProjectExportBatch(
                    batchId = "batch-1",
                    projectId = "project-1",
                    content = ExportContent.Composition,
                    delivery = Delivery.Separate,
                    items = listOf(
                        ProjectExportItem(
                            "item-1", "clip-1", 1, "片段一", 0L, 1_000_000L, 1_000_000L, "out.mp4",
                            ProjectExportItemStatus.Succeeded, 100, outputUri = "content://saved/1",
                            filename = "out.mp4", updatedAtMs = 2_000L,
                        ),
                    ),
                    updatedAtMs = 3_000L,
                )
                return ProjectExportQueueRecord(spec, batch)
            }
        }
    }

    @Test
    fun projectBatchFirstSubscriptionTerminalUpdateDuringReadIsNotLost() = runTest {
        val gate = CompletableDeferred<Unit>()
        val store = GatedProjectStore(gate)
        val active = ProjectExportBatch(batchId = "batch-1", projectId = "project-1", content = ExportContent.Composition, delivery = Delivery.Separate)
        val stopped = store.record.batch
        val live = MutableStateFlow<ProjectExportBatch?>(active)
        val source = ProjectBatchTaskSource(
            store = store,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            liveState = live,
        )
        val slices = mutableListOf<TaskSourceSlice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe(TaskOwner.Device, 1L).collect { slices += it }
        }
        runCurrent()

        // 首次读取挂起期间批次由 active 变为停止终态。
        live.value = stopped
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(slices.isNotEmpty())
        val row = slices.last().rows.single()
        assertEquals(TaskBucket.Finished, row.bucket)
        assertEquals("项目名称", row.title)
        job.cancel()
    }

    private class GatedSnapshotStore(
        private val gate: CompletableDeferred<Unit>,
        private val initialScope: AiAccountScope,
        initial: AiJobSnapshot,
    ) : AiSnapshotStore {
        private val revisions = MutableStateFlow(0L)
        override val changes: Flow<Unit> = revisions.drop(1).map { }
        private val data = mutableMapOf(scopeKey(initialScope) to listOf(initial))
        private val reads = AtomicInteger(0)

        private fun scopeKey(scope: AiAccountScope): String = "${scope.server.baseUrl}\n${scope.account}"

        override suspend fun load(scope: AiAccountScope, jobId: String): AiJobSnapshot? =
            data[scopeKey(scope)]?.firstOrNull { it.jobId == jobId }

        override suspend fun save(scope: AiAccountScope, snapshot: AiJobSnapshot) {
            val key = scopeKey(scope)
            val existing = data[key].orEmpty().filter { it.jobId != snapshot.jobId }
            data[key] = existing + snapshot
            revisions.value++
        }

        override suspend fun listReadOnly(scope: AiAccountScope): AiSnapshotListResult {
            // 在挂起前捕获旧数据，模拟旧读取晚于新保存完成。
            val result = AiSnapshotListResult(data[scopeKey(scope)].orEmpty())
            if (reads.incrementAndGet() == 1) {
                withContext(NonCancellable) { gate.await() }
            }
            return result
        }
    }

    @Test
    fun aiSnapshotFirstSubscriptionUpdateDuringReadIsNotLost() = runTest {
        val gate = CompletableDeferred<Unit>()
        val initial = snapshot("job-1", AiJobState.Transcribing, 1L)
        val snapshots = GatedSnapshotStore(gate, scopeA, initial)
        val uploads = FakeUploads(onlyScope = scopeA)
        val source = AiAnalysisTaskSource(
            uploads, InMemoryAiProjectBindingStore(), snapshots,
            UnconfinedTestDispatcher(testScheduler),
        )
        val slices = mutableListOf<TaskSourceSlice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.observe(TaskOwner.Ai(scopeA), 1L).collect { slices += it }
        }
        runCurrent()

        // 首次磁盘读取期间写入更新后的 Completed 快照。
        snapshots.save(scopeA, snapshot("job-1", AiJobState.Completed, 2L, resultVersion = 1L, syncPending = true))
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(slices.isNotEmpty())
        val row = slices.last().rows.single()
        assertEquals("ai.cloud.completed", row.stage.code)
        job.cancel()
    }

    @Test
    fun singleJournalReadsOnInjectedIoAndIgnoresExportProgressHeartbeats() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "taskcenter-io-test").apply { isDaemon = true }
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val exports = FakeExports(
                ExportState.Working("task-1", progress = 1, stage = ExportStage.Encoding),
            )
            val reads = AtomicInteger(0)
            var readThread: String? = null
            val firstRead = CompletableDeferred<Unit>()
            val secondRead = CompletableDeferred<Unit>()
            val firstSlice = CompletableDeferred<Unit>()
            val savedSlice = CompletableDeferred<Unit>()
            val record = singleRecord("task-1")
            val source = SingleExportTaskSource(exports, dispatcher) {
                val count = reads.incrementAndGet()
                readThread = Thread.currentThread().name
                if (count == 1) firstRead.complete(Unit)
                if (count == 2) secondRead.complete(Unit)
                record
            }
            val slices = java.util.concurrent.CopyOnWriteArrayList<TaskSourceSlice>()
            val job = launch(Dispatchers.Default) {
                source.observe(TaskOwner.Device, 1L).collect {
                    slices += it
                    firstSlice.complete(Unit)
                    if (it.rows.any { row -> row.key.sourceId == "task-1" && row.freshness == TaskFreshness.Live }) {
                        savedSlice.complete(Unit)
                    }
                }
            }
            withTimeout(5_000) {
                firstRead.await()
                firstSlice.await()
            }
            assertEquals(1, reads.get())
            assertTrue(readThread.orEmpty().startsWith("taskcenter-io-test"))
            assertNotEquals(Thread.currentThread().name, readThread)
            assertTrue(slices.last().rows.isEmpty())

            repeat(100) { index ->
                exports.flow.value = ExportState.Working(
                    "task-1", progress = index.coerceAtMost(99), stage = ExportStage.Encoding,
                )
            }
            // 后续终态变化到来时读取总数必须恰为 2，证明 100 次进度心跳未触发全量 Journal 扫描。
            exports.flow.value = ExportState.Saved("task-1", "content://saved/single-task-1", "single-task-1.mp4")
            withTimeout(5_000) {
                secondRead.await()
                savedSlice.await()
            }
            assertEquals("进度心跳不得重复读取完整 Journal", 2, reads.get())
            assertEquals("task-1", slices.last().rows.single().key.sourceId)

            // 取消订阅后停止后续读取。
            job.cancelAndJoin()
            exports.flow.value = ExportState.Idle
            assertEquals(2, reads.get())
        } finally {
            dispatcher.close()
        }
    }

    @Test
    fun oldAccountSnapshotUpdatesDoNotPolluteCurrentAccountReadModel() = runTest {
        val snapshots = InMemoryAiSnapshotStore()
        val bindings = InMemoryAiProjectBindingStore()
        val uploads = FakeUploads()
        snapshots.save(scopeA, snapshot("job-a", AiJobState.Completed, 1L))
        snapshots.save(scopeB, snapshot("job-b", AiJobState.Completed, 1L))
        val activeScope = MutableStateFlow<AiAccountScope?>(scopeA)
        val session = object : TaskCenterSession {
            override val activeScope: Flow<AiAccountScope?> = activeScope
        }
        val readModel = TaskCenterReadModel(
            session = session,
            deviceSources = emptyList(),
            aiSources = listOf(
                AiAnalysisTaskSource(
                    uploads, bindings, snapshots, UnconfinedTestDispatcher(testScheduler),
                ),
            ),
        )
        val collected = mutableListOf<List<com.pockt48.lrc_to_cc_video.domain.task.TaskRow>>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            readModel.observe().collect { collected += it.rows }
        }
        runCurrent()
        assertTrue(collected.last().any { it.key.sourceId == "job:job-a" })

        activeScope.value = scopeB
        runCurrent()
        // 当前为账号 B 时更新账号 A 的快照，不得污染 B 的任务列表。
        snapshots.save(scopeA, snapshot("job-a", AiJobState.Failed, 2L, resultVersion = 1L))
        runCurrent()
        val afterB = collected.last()
        assertTrue(afterB.any { it.key.sourceId == "job:job-b" })
        assertFalse(afterB.any { it.key.sourceId == "job:job-a" })
        assertFalse(afterB.any { it.key.owner is TaskOwner.Ai && it.key.owner.scope != scopeB })
        job.cancel()
    }
}
