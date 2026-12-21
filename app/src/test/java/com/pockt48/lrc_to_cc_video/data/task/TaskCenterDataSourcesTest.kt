package com.pockt48.lrc_to_cc_video.data.task

import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.export.FileProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueRecord
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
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
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotListResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiUploadTaskRecordsResult
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceSlice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCenterDataSourcesTest {
    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private class FakeReplayDownloads(initial: ReplayDownloadState) : ReplayDownloads {
        val flow = MutableStateFlow(initial)
        var sideEffects = 0
        override fun downloadable(address: String): Boolean = error("unused")
        override fun taskId(address: String): String? = error("unused")
        override suspend fun resolve(address: String): ReplayMediaSource = error("unused")
        override suspend fun submit(source: ReplayMediaSource) { sideEffects++ }
        override fun cancel(id: String) { sideEffects++ }
        override suspend fun discard(id: String) { sideEffects++ }
        override val state: StateFlow<ReplayDownloadState> = flow
        override suspend fun restore() { sideEffects++ }
    }

    private class FakeExports(initial: ExportState = ExportState.Idle) : ExportRepository {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<ExportState> = flow
        override suspend fun restore() = Unit
        override suspend fun submit(plan: ExportPlan) = error("read-only source must not submit")
        override fun cancel(id: String) = error("read-only source must not cancel")
    }

    private fun replaySource() = ReplayMediaSource("live-1", "https://cdn/playlist.m3u8", "回放标题", "主播", 1_000L)

    @Test
    fun replaySourceMapsUnknownAndEstimatedProgressWithoutTriggeringOperations() = runBlocking {
        val downloads = FakeReplayDownloads(
            ReplayDownloadState.Working(
                id = "task-1",
                source = replaySource(),
                progress = ReplayDownloadProgress(
                    stage = ReplayDownloadStage.Downloading,
                    downloadedBytes = 50,
                    totalBytes = null,
                ),
            ),
        )
        val source = ReplayDownloadTaskSource(downloads)
        val slice = source.observe(TaskOwner.Device, 1L).first()
        assertEquals(TaskSourceId.ReplayDownloads, slice.source)
        val unknown = slice.rows.single()
        assertEquals(TaskProgress.Unknown, unknown.progress)
        assertEquals("replay.downloading", unknown.stage.code)
        assertEquals(0, downloads.sideEffects)

        downloads.flow.value = ReplayDownloadState.Working(
            id = "task-1",
            source = replaySource(),
            progress = ReplayDownloadProgress(
                stage = ReplayDownloadStage.Downloading,
                downloadedBytes = 50,
                totalBytes = 100,
                totalBytesEstimated = true,
            ),
        )
        val estimated = source.observe(TaskOwner.Device, 2L).first().rows.single()
        assertEquals(TaskProgress.Determinate(50, estimated = true), estimated.progress)

        downloads.flow.value = ReplayDownloadState.Interrupted("task-1", resumable = true)
        val interrupted = source.observe(TaskOwner.Device, 3L).first().rows.single()
        assertEquals(TaskBucket.Pending, interrupted.bucket)
        assertTrue(interrupted.actions.contains(com.pockt48.lrc_to_cc_video.domain.task.TaskAction.Resume))
        assertEquals(0, downloads.sideEffects)
    }

    @Test
    fun singleExportSourceShowsOnlyStoppedNonBatchRowsAndDistinguishesCorruptJournal() = runBlocking {
        val exports = FakeExports()
        var record: ExportJournal.Record? = ExportJournal.Record(
            id = "batch-task-1",
            status = "saved",
            uri = "content://saved/batch",
            outputName = "batch.mp4",
            batchId = "batch-1",
            itemId = "item-1",
        )
        val source = SingleExportTaskSource(exports) { record }
        assertTrue(source.observe(TaskOwner.Device, 1L).first().rows.isEmpty())

        record = ExportJournal.Record(
            id = "single-1",
            status = "saved",
            uri = "content://saved/single",
            outputName = "single.mp4",
        )
        val saved = source.observe(TaskOwner.Device, 2L).first().rows.single()
        assertEquals(TaskKind.SingleExport, saved.key.kind)
        assertEquals("single-1", saved.key.sourceId)
        assertEquals(TaskBucket.Finished, saved.bucket)
        assertEquals(TaskResultKind.VideoFile, saved.target?.kind)

        // 运行中的单次导出不作为任务中心后台入口/进度行。
        exports.flow.value = ExportState.Working("single-2", progress = 50, stage = ExportStage.Encoding)
        assertTrue(source.observe(TaskOwner.Device, 3L).first().rows.isEmpty())

        val corrupt = SingleExportTaskSource(exports) { throw IllegalStateException("损坏") }
        val failed = corrupt.observe(TaskOwner.Device, 4L).first()
        assertTrue(failed.rows.isEmpty())
        assertEquals(TaskSourceId.SingleExport, failed.failures.single().source)
    }

    private fun batchSpec(projectId: String, batchId: String, projectName: String) = ProjectExportBatchSpec(
        batchId = batchId,
        projectId = projectId,
        projectName = projectName,
        sourceName = "$projectName.mp4",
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
        createdAtMs = 1_000L,
    )

    private fun queueRecord(
        projectId: String,
        batchId: String,
        projectName: String,
        status: ProjectExportItemStatus,
        activeRunning: Boolean = false,
    ): ProjectExportQueueRecord {
        val spec = batchSpec(projectId, batchId, projectName)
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
                    status = if (activeRunning) ProjectExportItemStatus.Running else status,
                    progress = if (status == ProjectExportItemStatus.Succeeded) 100 else 0,
                    outputUri = if (status == ProjectExportItemStatus.Succeeded) "content://saved/$batchId" else null,
                    filename = if (status == ProjectExportItemStatus.Succeeded) "out-1.mp4" else null,
                    updatedAtMs = 2_000L,
                ),
            ),
            updatedAtMs = 3_000L,
        )
        return ProjectExportQueueRecord(spec, batch)
    }

    private class FakeProjectQueueStore(
        private val result: com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueReadResult,
    ) : com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueStore {
        var reads = 0
        var writes = 0
        var loads = 0
        override suspend fun load(projectId: String?): ProjectExportQueueRecord? {
            loads++
            return null
        }
        override suspend fun save(record: ProjectExportQueueRecord) { writes++ }
        override suspend fun clear(projectId: String?) { writes++ }
        override suspend fun readAll(): com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueReadResult {
            reads++
            return result
        }
    }

    @Test
    fun projectBatchSourceEnumeratesAllProjectsReadOnlyAndDistinguishesCorruptRecord() = runBlocking {
        val store = FakeProjectQueueStore(
            com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueReadResult(
                records = listOf(
                    queueRecord("project-1", "batch-1", "同名项目", ProjectExportItemStatus.Succeeded),
                    queueRecord("project-2", "batch-2", "同名项目", ProjectExportItemStatus.Unknown),
                    queueRecord("project-3", "batch-3", "运行中项目", ProjectExportItemStatus.Pending, activeRunning = true),
                ),
                errors = listOf("项目队列记录损坏"),
            ),
        )
        val source = ProjectBatchTaskSource(store)
        val slice = source.observe(TaskOwner.Device, 1L).first()
        assertEquals(TaskSourceId.ProjectBatches, slice.source)
        // 运行中的批次不进入任务中心；其他项目保留且同名项目因 projectId 不同而隔离。
        assertEquals(setOf("project-1", "project-2"), slice.rows.mapNotNull { it.projectId }.toSet())
        val unknown = slice.rows.first { it.projectId == "project-2" }
        assertEquals(TaskBucket.Pending, unknown.bucket)
        assertTrue(unknown.actions.contains(com.pockt48.lrc_to_cc_video.domain.task.TaskAction.Recheck))
        val child = unknown.children.single()
        assertEquals("item-1", child.itemId)
        assertTrue(slice.failures.any { it.source == TaskSourceId.ProjectBatches })
        // 只读枚举不调用 load/restore/save，不切换当前项目。
        assertEquals(1, store.reads)
        assertEquals(0, store.loads)
        assertEquals(0, store.writes)
    }

    private class FakeUploads(
        private val records: AiUploadTaskRecordsResult,
        private val live: Map<String, AiUploadTaskState> = emptyMap(),
        private val unreadableThrow: Boolean = false,
        private val onlyScope: AiAccountScope? = null,
    ) : AiAudioUploads {
        override val states: StateFlow<Map<String, AiUploadTaskState>> = MutableStateFlow(live)
        override fun observe(taskId: String): StateFlow<AiUploadTaskState?> = MutableStateFlow(live[taskId])
        override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean) = error("read-only")
        override suspend fun restore(): List<AiUploadTaskState> = error("read-only")
        override suspend fun resume(taskId: String): Boolean = error("read-only")
        override suspend fun cancel(taskId: String) = error("read-only")
        override suspend fun taskRecords(scope: AiAccountScope): AiUploadTaskRecordsResult {
            if (unreadableThrow) throw IllegalStateException("磁盘离线")
            if (onlyScope != null && scope != onlyScope) return AiUploadTaskRecordsResult()
            return records
        }
        override fun liveTaskStates(scope: AiAccountScope): Map<String, AiUploadTaskState> =
            if (onlyScope != null && scope != onlyScope) emptyMap() else live
    }

    @Test
    fun aiAnalysisSourceMergesBindingAndKeepsAccountIsolationAndReadOnlyFailureFallback() = runBlocking {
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
        val uploads = FakeUploads(
            records = AiUploadTaskRecordsResult(
                records = listOf(record),
                unreadable = listOf("一条上传记录损坏"),
            ),
            live = mapOf("task-1" to AiUploadTaskState.Completed("task-1", "job-1")),
            onlyScope = scopeA,
        )
        val bindings = InMemoryAiProjectBindingStore()
        bindings.save(scopeA, AiProjectBinding("op-1", "p1", "a1", "fp", taskId = "task-1", jobId = "job-1", updatedAtMs = 200L))
        bindings.save(scopeB, AiProjectBinding("op-b", "p2", "ab", "fpb", taskId = "task-b", jobId = "job-b", updatedAtMs = 200L))
        val snapshots = InMemoryAiSnapshotStore()
        snapshots.save(scopeA, AiJobSnapshot(
            "job-1",
            AiJobStatus(
                schemaVersion = 1,
                jobId = "job-1",
                status = AiJobState.Completed,
                revision = 4L,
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
            updatedAtMs = 300L,
        ))
        val source = AiAnalysisTaskSource(uploads, bindings, snapshots)
        val slice = source.observe(TaskOwner.Ai(scopeA), 1L).first()
        val row = slice.rows.single()
        assertEquals(TaskOwner.Ai(scopeA), row.key.owner)
        assertEquals("binding:op-1", row.key.sourceId)
        assertEquals(TaskKind.AiCloudAnalysis, row.key.kind)
        assertEquals(4L, row.version)
        assertTrue(slice.failures.any { it.source == TaskSourceId.AiTasks })

        // 其他账号不可见 A 的绑定/快照。
        val other = source.observe(TaskOwner.Ai(scopeB), 2L).first()
        assertTrue(other.rows.isEmpty())

        // 来源读取异常时保留已确认归属的缓存并标为离线，不伪装实时。
        val offlineSource = AiAnalysisTaskSource(
            FakeUploads(AiUploadTaskRecordsResult(), unreadableThrow = true),
            InMemoryAiProjectBindingStore(),
            InMemoryAiSnapshotStore(),
        )
        val offline = offlineSource.observe(TaskOwner.Ai(scopeA), 3L).first()
        assertTrue(offline.offline)
        assertTrue(offline.failures.any { it.source == TaskSourceId.AiTasks })
    }

    private class FakeClipStore(private val result: AiClipQueueListResult) : AiClipQueueStore {
        var writes = 0
        override suspend fun load(scope: AiAccountScope, jobId: String): AiClipQueueLoad = AiClipQueueLoad.Missing
        override suspend fun save(scope: AiAccountScope, queue: AiClipExportQueue) { writes++ }
        override suspend fun listReadOnly(scope: AiAccountScope): AiClipQueueListResult = result
    }

    @Test
    fun aiClipExportSourceReturnsOnlyStoppedQueuesAsBatchRowsWithChildren() = runBlocking {
        val clip = AiClipSnapshot(
            clipId = "clip-1",
            jobId = "job-1",
            highlightId = "h1",
            title = "片段标题",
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
        val stopped = AiClipExportQueue(
            jobId = "job-1",
            items = listOf(AiClipExportItem(clip, status = AiClipExportStatus.Succeeded, outputUri = "content://saved/1", updatedAtMs = 10L)),
            updatedAtMs = 20L,
        )
        val active = AiClipExportQueue(
            jobId = "job-2",
            items = listOf(AiClipExportItem(clip.copy(jobId = "job-2"), status = AiClipExportStatus.Running, progress = 40)),
            updatedAtMs = 30L,
        )
        val store = FakeClipStore(AiClipQueueListResult(listOf(stopped, active)))
        val clipExports = object : AiClipExports {
            override val state: StateFlow<AiClipExportQueue?> = MutableStateFlow(null)
            override suspend fun restore(scope: AiAccountScope, jobId: String) = error("read-only")
            override suspend fun prepare(scope: AiAccountScope, jobId: String, clips: List<AiClipSnapshot>) = error("read-only")
            override suspend fun start(scope: AiAccountScope, jobId: String, clips: List<AiClipSnapshot>, acceptWarning: Boolean) = error("read-only")
            override suspend fun cancel() = error("read-only")
            override suspend fun retry(clipId: String?) = error("read-only")
        }
        val source = AiClipExportTaskSource(store, clipExports)
        val slice = source.observe(TaskOwner.Ai(scopeA), 1L).first()
        val row = slice.rows.single()
        assertEquals(TaskKind.AiClipExport, row.key.kind)
        assertEquals("clip:job-1", row.key.sourceId)
        assertTrue(row.children.single().actions.contains(com.pockt48.lrc_to_cc_video.domain.task.TaskAction.OpenResult))
        assertEquals(0, store.writes)
        assertNull(slice.rows.firstOrNull { it.key.sourceId == "clip:job-2" })
    }
}
