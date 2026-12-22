package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRequest
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRules
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskActionRulesTest {
    private fun row(
        id: String,
        kind: TaskKind = TaskKind.SingleExport,
        bucket: TaskBucket = TaskBucket.Pending,
        actions: Set<TaskAction> = setOf(TaskAction.OpenSource),
        version: Long = 1L,
        updatedAtMs: Long? = 1_000L,
        reason: TaskReason? = null,
        children: List<TaskChild> = emptyList(),
    ): TaskRow = TaskRow(
        key = TaskKey(TaskOwner.Device, kind, id),
        projectId = "project-$id",
        title = id,
        stage = TaskStage(kind, "export.failed"),
        bucket = bucket,
        updatedAtMs = updatedAtMs,
        reason = reason,
        actions = actions,
        version = version,
        children = children,
    )

    @Test
    fun homeHighlightsKeepOnlyActionableRowsOrdersByCenterRulesAndLimitsTwo() {
        val finished = row("done", bucket = TaskBucket.Finished, actions = setOf(TaskAction.OpenResult))
        val active = row("active", bucket = TaskBucket.Active, updatedAtMs = 500L)
        val pendingOld = row("pending-old", bucket = TaskBucket.Pending, updatedAtMs = 100L)
        val pendingNew = row("pending-new", bucket = TaskBucket.Pending, updatedAtMs = 900L)
        val verify = row(
            "verify",
            bucket = TaskBucket.Pending,
            updatedAtMs = 200L,
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.Recheck),
        )
        val highlights = TaskActionRules.homeHighlights(
            listOf(finished, active, pendingOld, pendingNew, verify, pendingNew.copy(title = "dup")),
        )
        assertEquals(2, highlights.size)
        // 待核对优先，其次进行中；已结束任务不占据首页。
        assertEquals("verify", highlights[0].title)
        assertEquals("active", highlights[1].title)
        assertFalse(highlights.any { it.key == finished.key })
    }

    @Test
    fun actionRevalidationRejectsStaleMissingAndUnknownRetryRequests() {
        val unknown = row(
            "unknown",
            version = 5L,
            reason = TaskReason("export_result_unknown", retryable = false),
            actions = setOf(TaskAction.OpenSource, TaskAction.Recheck, TaskAction.Retry),
        )
        val key = unknown.key
        assertTrue(
            TaskActionRules.allows(unknown, TaskActionRequest(key, TaskDetailAction.Recheck, version = 5L)),
        )
        // 版本回退、任务不存在、动作不再被来源允许时都拒绝执行。
        assertFalse(
            TaskActionRules.allows(unknown.copy(version = 4L), TaskActionRequest(key, TaskDetailAction.OpenSource, 5L)),
        )
        assertFalse(
            TaskActionRules.allows(
                unknown.copy(actions = setOf(TaskAction.OpenSource)),
                TaskActionRequest(key, TaskDetailAction.Recheck, 5L),
            ),
        )
        assertFalse(TaskActionRules.allows(null, TaskActionRequest(key, TaskDetailAction.OpenSource, 5L)))
        // 未知发布结果即便来源误带 Retry，也禁止直接重试。
        assertFalse(TaskActionRules.allows(unknown, TaskActionRequest(key, TaskDetailAction.Retry, 5L)))
        // 已结束任务禁止重试。
        val finished = row("finished", bucket = TaskBucket.Finished, actions = setOf(TaskAction.Retry))
        assertFalse(
            TaskActionRules.allows(finished, TaskActionRequest(finished.key, TaskDetailAction.Retry, 1L)),
        )
    }

    @Test
    fun childActionRequiresChildIdentityAndAllowedChildAction() {
        val child = TaskChild(
            itemId = "item-1",
            title = "片段 1",
            stage = TaskStage(TaskKind.ProjectBatchExport, "project.batch.failed"),
            bucket = TaskBucket.Pending,
            actions = setOf(TaskAction.Retry),
        )
        val parent = row(
            "batch",
            kind = TaskKind.ProjectBatchExport,
            actions = setOf(TaskAction.OpenProject, TaskAction.Retry),
            children = listOf(child),
        )
        assertTrue(
            TaskActionRules.allows(
                parent,
                TaskActionRequest(parent.key, TaskDetailAction.Retry, 1L, childItemId = "item-1"),
            ),
        )
        assertFalse(
            TaskActionRules.allows(
                parent,
                TaskActionRequest(parent.key, TaskDetailAction.Retry, 1L, childItemId = "missing"),
            ),
        )
        assertFalse(
            TaskActionRules.allows(
                parent,
                TaskActionRequest(parent.key, TaskDetailAction.Recheck, 1L, childItemId = "item-1"),
            ),
        )
    }
}
