package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCenterAggregatorTest {
    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private fun row(
        owner: TaskOwner = TaskOwner.Device,
        kind: TaskKind = TaskKind.ReplayDownload,
        sourceId: String = "id-1",
        bucket: TaskBucket = TaskBucket.Active,
        projectId: String? = null,
        title: String? = null,
        progress: TaskProgress? = TaskProgress.Unknown,
        freshness: TaskFreshness = TaskFreshness.Live,
        updatedAtMs: Long? = 100L,
        version: Long = 1L,
        children: List<TaskChild> = emptyList(),
    ) = TaskRow(
        key = TaskKey(owner, kind, sourceId),
        projectId = projectId,
        title = title,
        stage = TaskStage(kind, "code"),
        bucket = bucket,
        progress = progress,
        updatedAtMs = updatedAtMs,
        freshness = freshness,
        version = version,
        children = children,
    )

    @Test
    fun aggregatesMultipleSourcesDeduplicatesByStableKeyAndOrdersBuckets() {
        val slices = listOf(
            TaskSourceSlice(TaskSourceId.ReplayDownloads, TaskOwner.Device, 3, rows = listOf(
                row(sourceId = "replay-1", bucket = TaskBucket.Finished, updatedAtMs = 100L, version = 1L),
            )),
            TaskSourceSlice(TaskSourceId.SingleExport, TaskOwner.Device, 3, rows = listOf(
                row(kind = TaskKind.SingleExport, sourceId = "export-1", bucket = TaskBucket.Pending, updatedAtMs = 50L),
            )),
            TaskSourceSlice(TaskSourceId.ProjectBatches, TaskOwner.Device, 3, rows = listOf(
                row(kind = TaskKind.ProjectBatchExport, sourceId = "batch-1", bucket = TaskBucket.Active, updatedAtMs = 400L),
                // 同一键的较新行覆盖较旧版本，不重复展示。
                row(kind = TaskKind.SingleExport, sourceId = "export-1", bucket = TaskBucket.Pending, updatedAtMs = 500L, version = 2L),
            )),
        )
        val snapshot = TaskCenterAggregator.aggregate(aiScope = null, generation = 3L, slices = slices)
        assertEquals(3, snapshot.rows.size)
        assertEquals(listOf(TaskBucket.Pending, TaskBucket.Active, TaskBucket.Finished), snapshot.rows.map { it.bucket })
        assertEquals(500L, snapshot.rows.first().updatedAtMs)
        assertEquals(TaskSourceId.ProjectBatches.ordinal >= 0, true)
    }

    @Test
    fun rejectsStaleGenerationAndForeignAccountSlices() {
        val slices = listOf(
            TaskSourceSlice(
                TaskSourceId.AiTasks,
                TaskOwner.Ai(scopeA),
                generation = 2,
                rows = listOf(row(owner = TaskOwner.Ai(scopeA), kind = TaskKind.AiCloudAnalysis, sourceId = "old")),
            ),
            TaskSourceSlice(
                TaskSourceId.AiTasks,
                TaskOwner.Ai(scopeB),
                generation = 3,
                rows = listOf(row(owner = TaskOwner.Ai(scopeB), kind = TaskKind.AiCloudAnalysis, sourceId = "bob")),
            ),
            TaskSourceSlice(TaskSourceId.AiTasks, TaskOwner.Ai(scopeA), generation = 3, rows = listOf(
                row(owner = TaskOwner.Ai(scopeA), kind = TaskKind.AiCloudAnalysis, sourceId = "alice"),
            )),
        )
        val snapshot = TaskCenterAggregator.aggregate(aiScope = scopeA, generation = 3L, slices = slices)
        assertEquals(1, snapshot.rows.size)
        assertEquals("alice", snapshot.rows.single().key.sourceId)
        assertTrue(TaskCenterAggregator.accepts(slices[2], scopeA, 3L))
        assertFalse(TaskCenterAggregator.accepts(slices[0], scopeA, 3L))
        assertFalse(TaskCenterAggregator.accepts(slices[1], scopeA, 3L))
    }

    @Test
    fun sameTitleDifferentProjectsStayIsolatedAndBatchChildrenDeduplicate() {
        val children = listOf(
            TaskChild("i1", "第一段", TaskStage(TaskKind.ProjectBatchExport, "done"), TaskBucket.Finished, version = 1),
            TaskChild("i1", "第一段", TaskStage(TaskKind.ProjectBatchExport, "done"), TaskBucket.Finished, version = 2),
            TaskChild("i2", "第二段", TaskStage(TaskKind.ProjectBatchExport, "failed"), TaskBucket.Pending, version = 1),
        )
        val slices = listOf(
            TaskSourceSlice(TaskSourceId.ProjectBatches, TaskOwner.Device, 1, rows = listOf(
                row(kind = TaskKind.ProjectBatchExport, sourceId = "batch:p1:b1", projectId = "p1", title = "同名项目", children = children),
                row(kind = TaskKind.ProjectBatchExport, sourceId = "batch:p2:b1", projectId = "p2", title = "同名项目"),
            )),
        )
        val snapshot = TaskCenterAggregator.aggregate(null, 1L, slices)
        assertEquals(2, snapshot.rows.size)
        assertEquals(setOf("p1", "p2"), snapshot.rows.mapNotNull { it.projectId }.toSet())
        val p1 = snapshot.rows.first { it.projectId == "p1" }
        assertEquals(2, p1.children.size)
        assertEquals(2L, p1.children.first().version)
    }

    @Test
    fun unknownAndEstimatedProgressAreRepresentedWithoutFabricatingPercentages() {
        val slices = listOf(
            TaskSourceSlice(TaskSourceId.ReplayDownloads, TaskOwner.Device, 1, rows = listOf(
                row(sourceId = "unknown", progress = TaskProgress.Unknown),
                row(sourceId = "estimated", progress = TaskProgress.Determinate(37, estimated = true)),
                row(sourceId = "exact", progress = TaskProgress.Determinate(60, estimated = false)),
            )),
        )
        val snapshot = TaskCenterAggregator.aggregate(null, 1L, slices)
        assertEquals(TaskProgress.Unknown, snapshot.rows.first { it.key.sourceId == "unknown" }.progress)
        assertEquals(TaskProgress.Determinate(37, estimated = true), snapshot.rows.first { it.key.sourceId == "estimated" }.progress)
        assertEquals(TaskProgress.Determinate(60), snapshot.rows.first { it.key.sourceId == "exact" }.progress)
    }

    @Test
    fun partialSourceFailureAndOfflineKeepOtherRowsVisible() {
        val slices = listOf(
            TaskSourceSlice(
                TaskSourceId.AiTasks,
                TaskOwner.Device,
                generation = 1,
                rows = listOf(row(sourceId = "cached", freshness = TaskFreshness.Offline)),
                failures = listOf(TaskSourceFailure(TaskSourceId.AiTasks, "corrupt", "记录损坏")),
                offline = true,
            ),
            TaskSourceSlice(
                TaskSourceId.ReplayDownloads,
                TaskOwner.Device,
                generation = 1,
                rows = listOf(row(sourceId = "live")),
            ),
        )
        val snapshot = TaskCenterAggregator.aggregate(null, 1L, slices)
        assertEquals(2, snapshot.rows.size)
        assertTrue(snapshot.offline)
        assertEquals(listOf(TaskSourceFailure(TaskSourceId.AiTasks, "corrupt", "记录损坏")), snapshot.sourceErrors)
        assertEquals(TaskFreshness.Offline, snapshot.rows.first { it.key.sourceId == "cached" }.freshness)
    }
}
