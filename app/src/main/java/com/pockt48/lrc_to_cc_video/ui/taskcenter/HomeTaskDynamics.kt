package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

/**
 * D3-05 首页任务动态：最多两条，直接复用任务中心聚合结果与排序，不另建首页任务状态。
 * 无活动/待处理任务时隐藏该区域，保持首页简洁；点击只进入任务详情，不触发业务提交。
 */
@Composable
internal fun HomeTaskDynamicsSection(
    rows: List<TaskRow>,
    onOpenTask: (TaskRow) -> Unit,
    onOpenTaskCenter: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    Column(
        modifier.fillMaxWidth().testTag("home.task-dynamics"),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.d3_home_task_dynamics),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            if (onOpenTaskCenter != null) {
                TextButton(
                    onClick = onOpenTaskCenter,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch).testTag("home.task.view-all"),
                ) { Text(stringResource(R.string.d3_home_task_view_all)) }
            }
        }
        for (row in rows) {
            HomeTaskCard(row = row, onClick = { onOpenTask(row) })
        }
    }
}

@Composable
private fun HomeTaskCard(row: TaskRow, onClick: () -> Unit) {
    val kindLabel = taskKindLabel(row.key.kind)
    Surface(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = WorkspaceSpacing.touch)
            .testTag("home.task.${row.key.kind.name}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkspaceGlyph(taskKindGlyph(row.key.kind), null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        taskDisplayTitle(row, kindLabel),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TaskStatusPill(TaskCenterRules.statusOf(row))
                }
                Text(
                    "$kindLabel · ${taskStageLabel(row.stage)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (val progress = row.progress) {
                    is TaskProgress.Determinate -> LinearProgressIndicator(
                        progress = { progress.percent.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is TaskProgress.Count -> if (progress.total > 0L) {
                        LinearProgressIndicator(
                            progress = { (progress.current.toFloat() / progress.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    TaskProgress.Unknown, null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.d3_home_task_unknown_progress),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                taskReasonHeadline(row)?.let { reason ->
                    Text(
                        reason,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
