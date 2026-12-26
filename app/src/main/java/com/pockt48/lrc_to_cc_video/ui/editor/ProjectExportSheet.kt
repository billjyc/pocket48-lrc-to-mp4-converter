package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ClipExportContract
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportPreview
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportRules
import com.pockt48.lrc_to_cc_video.domain.usecase.displayText
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.gallery.openVideo
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal fun EditorUiState.quickExportChoice(): ProjectExportChoice {
    val preferred = when (effectiveExportMode) {
        com.pockt48.lrc_to_cc_video.domain.model.ExportMode.Composition -> ExportContent.Composition
        com.pockt48.lrc_to_cc_video.domain.model.ExportMode.PureDanmu -> ExportContent.PureDanmu
    }
    return ProjectExportRules.defaultChoice(projectExportInput(), preferred)
}

@Composable
internal fun SelectedClipsExportButton(
    state: EditorUiState,
    contract: ClipExportContract,
    onExport: (ProjectExportChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    var choosing by rememberSaveable(state.projectId, contract.selectedClips) { mutableStateOf(false) }
    val enabled = contract.hasSelected && !contract.hasInvalidSelected && state.canImport &&
        state.trial == null && state.formValid && !state.preparingTimeline && !state.videoLoading &&
        state.frameRateAuthorizedForExport
    fun start(delivery: Delivery) {
        choosing = false
        onExport(state.quickExportChoice().copy(scope = ExportScope.Selected, delivery = delivery))
    }
    Button(
        onClick = {
            if (contract.selectedCount == 1) start(Delivery.Separate) else choosing = true
        },
        enabled = enabled,
        modifier = modifier.heightIn(min = WorkspaceSpacing.touch).testTag("clips-export-selected"),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(stringResource(R.string.clips_export_selected, contract.selectedCount))
    }
    if (!choosing || !enabled) return
    AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(stringResource(R.string.clips_export_choose)) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(
                        R.string.clips_export_summary, contract.selectedCount,
                        formatExportClock(contract.totalSelectedDurationUs), contentLabel(state.quickExportChoice().content),
                    ),
                )
                ClipDeliveryOption(
                    title = deliveryLabel(Delivery.Separate),
                    detail = stringResource(R.string.clips_export_separate_hint, contract.selectedCount),
                    tag = "clips-export-separate",
                ) { start(Delivery.Separate) }
                ClipDeliveryOption(
                    title = stringResource(R.string.clips_export_merge),
                    detail = stringResource(R.string.clips_export_merge_hint),
                    tag = "clips-export-merge",
                ) { start(Delivery.Concatenate) }
            }
        },
        confirmButton = {
            TextButton(onClick = { choosing = false }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun ClipDeliveryOption(title: String, detail: String, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WorkspaceGlyph(Glyph.Chevron, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** 统一导出设置：内容/范围/交付方式 + 现有输出规格摘要；不重复维护片段选择状态。 */
@Composable
internal fun ProjectExportSettingsContent(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onStart: (ProjectExportChoice) -> Unit,
    onAdjustSpec: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val input = state.projectExportInput()
    val default = state.quickExportChoice()
    var contentName by rememberSaveable(state.projectId) { mutableStateOf(default.content.name) }
    var scopeName by rememberSaveable(state.projectId) { mutableStateOf(default.scope.name) }
    var deliveryName by rememberSaveable(state.projectId) { mutableStateOf(Delivery.Separate.name) }
    var mergeConfirm by rememberSaveable(state.projectId) { mutableStateOf(false) }

    val rawChoice = ProjectExportChoice(
        content = ExportContent.entries.firstOrNull { it.name == contentName } ?: default.content,
        scope = ExportScope.entries.firstOrNull { it.name == scopeName } ?: default.scope,
        delivery = Delivery.entries.firstOrNull { it.name == deliveryName } ?: Delivery.Separate,
    )
    val choice = ProjectExportRules.normalizeChoice(input, rawChoice)
    val preview = ProjectExportRules.preview(input, choice)
    val unknownCount = state.projectExport?.unknownCount ?: 0

    if (mergeConfirm && preview.canSubmit && choice.delivery == Delivery.Concatenate) {
        MergeConfirmContent(
            choice = choice,
            preview = preview,
            state = state,
            onBack = { mergeConfirm = false },
            onConfirm = { mergeConfirm = false; onStart(choice) },
            onDismiss = onDismiss,
            modifier = modifier,
        )
        return
    }

    Column(modifier.testTag("export.settings"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.project_export_title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("export.close").semantics { contentDescription = "关闭导出设置" },
            ) { Text(stringResource(android.R.string.cancel)) }
        }
        val contents = ProjectExportRules.contentOptions(input)
        val scopes = ProjectExportRules.scopeOptions(input)
        val deliveries = ProjectExportRules.deliveryOptions(input, choice.scope)
        if (contents.isEmpty()) {
            WorkspaceMessage("当前项目没有可导出的内容", error = true)
        }
        if (contents.isNotEmpty()) {
            Text(stringResource(R.string.project_export_content_title), style = MaterialTheme.typography.titleMedium)
            Choices(
                R.string.project_export_content_title,
                contents,
                choice.content,
                { contentLabel(it) },
                showLabel = false,
            ) { picked ->
                contentName = picked.name
                if (picked == ExportContent.SourceOnly) {
                    // 原片剪辑不依赖弹幕范围。
                    if (scopeName == ExportScope.Selected.name && state.clips.isEmpty()) scopeName = ExportScope.Full.name
                }
            }
            Text(
                stringResource(contentHelp(choice.content)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.project_export_scope_title), style = MaterialTheme.typography.titleMedium)
            Choices(
                R.string.project_export_scope_title,
                scopes,
                choice.scope,
                { scopeLabel(it) },
                showLabel = false,
            ) { picked ->
                scopeName = picked.name
                if (picked != ExportScope.Selected) deliveryName = Delivery.Separate.name
            }

            if (deliveries.size > 1) {
                Text(stringResource(R.string.project_export_delivery_title), style = MaterialTheme.typography.titleMedium)
                Choices(
                    R.string.project_export_delivery_title,
                    deliveries,
                    choice.delivery,
                    { deliveryLabel(it) },
                    showLabel = false,
                ) { picked ->
                    deliveryName = picked.name
                }
            }
        }

        preview.invalidIssues.forEach { issue ->
            WorkspaceMessage(
                issue.displayText(),
                Modifier.testTag("export.invalid.${issue.clipId}"),
                error = true,
            )
        }
        if (preview.blockedReason != null && preview.invalidIssues.isEmpty()) {
            WorkspaceMessage(preview.blockedReason, Modifier.testTag("export.blocked"), error = true)
        }
        if (unknownCount > 0) {
            WorkspaceMessage(
                stringResource(R.string.project_export_batch_unknown_hint, unknownCount),
                Modifier.testTag("export.unknown-block"),
                error = true,
            )
        }
        state.projectExportError?.let { WorkspaceMessage(it, Modifier.testTag("export.error"), error = true) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val waitingForCaptions = choice.content == ExportContent.Composition && state.captions?.loading == true
        if (waitingForCaptions) {
            Text(stringResource(R.string.caption_loading))
        } else if (choice.content == ExportContent.Composition) {
            state.speechTrack?.let {
                Text(stringResource(R.string.caption_export, it.cues.size), style = MaterialTheme.typography.bodySmall)
            }
        }
        ExportSummaryPanel(state, choice, preview, onAdjustSpec)
        if (choice.content == ExportContent.SourceOnly) {
            WorkspaceMessage(
                stringResource(R.string.project_export_source_only_hint),
                Modifier.testTag("export.source-only-hint"),
            )
        }
        if (state.projectExportError == null && preview.blockedReason == null) {
            // 避免重复显示同一错误。
        }
        if (state.awaitingPermission) {
            WorkspaceMessage(
                stringResource(R.string.project_export_waiting_permission),
                Modifier.testTag("export.waiting-permission"),
            )
        }
        ExportForegroundNotice()
        Button(
            onClick = {
                if (choice.delivery == Delivery.Concatenate) mergeConfirm = true else onStart(choice)
            },
            enabled = preview.canSubmit && !waitingForCaptions && !state.exportInProgress && !state.submitting && unknownCount == 0,
            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action).testTag("export.start"),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                stringResource(R.string.project_export_start),
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ExportSummaryPanel(
    state: EditorUiState,
    choice: ProjectExportChoice,
    preview: ProjectExportPreview,
    onAdjustSpec: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("export.summary"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    R.string.project_export_summary_segments,
                    preview.items.size,
                    formatExportClock(preview.totalDurationUs),
                ),
                Modifier.weight(1f).testTag("export.summary-count"),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(R.string.project_export_files_count, preview.outputCount),
                Modifier.testTag("export.summary-files"),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        SummaryRow(stringResource(R.string.output_spec_summary_label), "${state.style.size.width}×${state.style.size.height} · ${state.effectiveFrameRateFps} FPS") {
            TextButton(
                onClick = onAdjustSpec,
                modifier = Modifier.testTag("export.adjust-spec").heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.project_export_adjust_spec)) }
        }
        SummaryRow(
            stringResource(R.string.project_export_sound),
            stringResource(audioStateOf(choice.content.mode, state.video, state.style.videoKeepAudio).label),
        )
        SummaryRow(stringResource(R.string.project_export_folder), state.output.galleryPath)
        SummaryRow(
            stringResource(R.string.project_export_output_name),
            when {
                preview.choice.scope == ExportScope.Selected && preview.choice.delivery == Delivery.Concatenate ->
                    preview.outputFileName ?: stringResource(R.string.project_export_auto_name)
                preview.choice.scope == ExportScope.Selected && preview.choice.delivery == Delivery.Separate ->
                    stringResource(R.string.project_export_files_count, preview.outputCount)
                else -> stringResource(R.string.project_export_auto_name)
            },
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
        )
        trailing?.invoke()
    }
}

@Composable
private fun MergeConfirmContent(
    choice: ProjectExportChoice,
    preview: ProjectExportPreview,
    state: EditorUiState,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("export.merge"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.project_export_merge_title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = onBack, modifier = Modifier.testTag("export.merge.back")) { Text("返回") }
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("export.close")) { Text(stringResource(android.R.string.cancel)) }
        }
        preview.items.forEach { item ->
            Surface(
                Modifier.fillMaxWidth().testTag("export.merge.item.${item.index}"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        item.index.toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            "${formatExportClock(item.range.startUs)} — ${formatExportClock(item.range.endUs ?: item.range.startUs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Text(
                        formatExportClock(item.durationUs),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SummaryRow(
            stringResource(R.string.project_export_merge_total),
            formatExportClock(preview.totalDurationUs),
        )
        SummaryRow("合成方式", contentLabel(choice.content))
        SummaryRow(
            stringResource(R.string.output_spec_summary_label),
            "${state.style.size.width}×${state.style.size.height} · ${state.effectiveFrameRateFps} FPS",
        )
        SummaryRow(
            stringResource(R.string.project_export_output_name),
            preview.outputFileName ?: stringResource(R.string.project_export_auto_name),
        )
        WorkspaceMessage(stringResource(R.string.project_export_merge_note))
        ExportForegroundNotice()
        Button(
            onClick = onConfirm,
            enabled = preview.canSubmit && !state.exportInProgress && !state.submitting &&
                (state.projectExport?.unknownCount ?: 0) == 0,
            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action)
                .testTag("export.merge.confirm"),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                stringResource(R.string.project_export_merge_confirm),
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** 批量分别导出进度与部分失败恢复面板：失败原因与重试操作在当前视口可见。 */
@Composable
internal fun ProjectExportBatchContent(
    batch: ProjectExportBatch,
    error: String?,
    onRetry: (String?) -> Unit,
    onRecheck: (String?) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    outputSpec: String? = null,
) {
    val context = LocalContext.current
    var openError by remember { mutableStateOf<String?>(null) }
    var confirmCancel by rememberSaveable(batch.batchId) { mutableStateOf(false) }
    var cancelRequested by rememberSaveable(batch.batchId) { mutableStateOf(false) }
    LaunchedEffect(batch.active) {
        if (!batch.active) cancelRequested = false
    }
    KeepScreenOn(batch.active)
    BackHandler(enabled = batch.active) { confirmCancel = true }
    val failedRetryable = batch.items.count { it.status == ProjectExportItemStatus.Failed && it.retryable }
    val done = batch.items.isNotEmpty() && batch.items.all { it.status == ProjectExportItemStatus.Succeeded }
    val runningItem = batch.items.firstOrNull { it.status == ProjectExportItemStatus.Running }
    val title = when {
        batch.failedCount > 0 && !batch.active -> stringResource(R.string.project_export_batch_failed_title)
        batch.unknownCount > 0 && !batch.active -> stringResource(R.string.project_export_batch_unknown_title)
        done -> stringResource(R.string.project_export_batch_done)
        else -> stringResource(R.string.project_export_batch_title)
    }
    Column(modifier.testTag("export.batch.sheet"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (!batch.active) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("export.batch.dismiss")
                        .semantics { contentDescription = "关闭导出任务" },
                ) { Text(stringResource(android.R.string.cancel)) }
            }
        }
        error?.let { WorkspaceMessage(it, Modifier.testTag("export.batch.error"), error = true) }
        batch.loadError?.let { WorkspaceMessage(it, Modifier.testTag("export.batch.load-error"), error = true) }
        if (batch.active) ExportForegroundNotice()
        Surface(
            Modifier.fillMaxWidth().testTag("export.batch.summary"),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (done) stringResource(R.string.project_export_batch_done_summary) else "分别导出",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(
                            R.string.project_export_batch_progress,
                            batch.succeededCount,
                            batch.totalCount,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (batch.active) {
                    runningItem?.let { item ->
                        Text(
                            stringResource(R.string.d3_batch_current_clip, item.index, batch.totalCount, item.title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("export.batch.current"),
                        )
                    }
                    LinearProgressIndicator(
                        progress = { batch.overallProgress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    outputSpec?.takeIf { it.isNotBlank() }?.let { spec ->
                        Text(
                            stringResource(R.string.d3_batch_output_spec, spec),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("export.batch.spec"),
                        )
                    }
                }
                if (batch.failedCount > 0) {
                    Text(
                        "失败 ${batch.failedCount} 个" + if (batch.cancelledCount > 0) " · 已取消 ${batch.cancelledCount} 个" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("export.batch.failed-count"),
                    )
                }
                if (batch.unknownCount > 0) {
                    Text(
                        stringResource(R.string.project_export_batch_unknown_hint, batch.unknownCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("export.batch.unknown-count"),
                    )
                }
            }
        }
        batch.items.forEach { item ->
            Surface(
                Modifier.fillMaxWidth().testTag("export.batch.item.${item.itemId}"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${item.index.toString().padStart(2, '0')} ${item.title}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${formatExportClock(item.startUs)} — ${formatExportClock(item.endUs ?: item.startUs)} · ${formatExportClock(item.durationUs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(
                            when (item.status) {
                                ProjectExportItemStatus.Pending -> stringResource(R.string.project_export_status_pending)
                                ProjectExportItemStatus.Running -> stringResource(R.string.project_export_status_running, item.progress)
                                ProjectExportItemStatus.Succeeded -> stringResource(R.string.project_export_status_succeeded)
                                ProjectExportItemStatus.Failed -> stringResource(R.string.project_export_status_failed)
                                ProjectExportItemStatus.Cancelled -> stringResource(R.string.project_export_status_cancelled)
                                ProjectExportItemStatus.Unknown -> stringResource(R.string.project_export_status_unknown)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when (item.status) {
                                ProjectExportItemStatus.Succeeded -> MaterialTheme.colorScheme.primary
                                ProjectExportItemStatus.Failed,
                                ProjectExportItemStatus.Unknown -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (item.status == ProjectExportItemStatus.Running) {
                        LinearProgressIndicator(
                            progress = { item.progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        item.stage?.let { stage ->
                            Text(stageText(stage), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    when (item.status) {
                        ProjectExportItemStatus.Succeeded -> {
                            val saved = GalleryVideo(
                                uri = item.outputUri.orEmpty(),
                                name = item.filename ?: "${item.title}.mp4",
                                durationMs = item.durationUs / 1_000,
                                sizeBytes = 0L,
                                width = 0,
                                height = 0,
                                folder = "",
                                createdAtMs = item.updatedAtMs,
                            )
                            if (!item.outputUri.isNullOrBlank()) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        item.filename ?: item.outputUri,
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    TextButton(
                                        enabled = !batch.active,
                                        onClick = {
                                            if (!openVideo(context, saved, share = false)) {
                                                openError = "无法打开成片，请确认相册文件可用"
                                            }
                                        },
                                        modifier = Modifier.testTag("export.batch.open.${item.itemId}"),
                                    ) { Text(stringResource(R.string.project_export_open_saved)) }
                                }
                            }
                        }
                        ProjectExportItemStatus.Failed -> {
                            Text(
                                item.message ?: "导出失败",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("export.batch.item-error.${item.itemId}"),
                            )
                            if (item.retryable && !batch.active) {
                                TextButton(
                                    onClick = { onRetry(item.itemId) },
                                    modifier = Modifier.testTag("export.batch.retry.${item.itemId}"),
                                ) { Text(stringResource(R.string.project_export_batch_retry_item)) }
                            }
                        }
                        ProjectExportItemStatus.Cancelled -> Text(
                            "已取消，不会保存残缺产物。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ProjectExportItemStatus.Unknown -> {
                            Text(
                                item.message ?: "上次导出结果未知，请重新核对状态",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("export.batch.item-unknown.${item.itemId}"),
                            )
                            TextButton(
                                enabled = !batch.active,
                                onClick = { onRecheck(item.itemId) },
                                modifier = Modifier.testTag("export.batch.recheck.${item.itemId}"),
                            ) { Text(stringResource(R.string.project_export_batch_recheck_item)) }
                        }
                        else -> Unit
                    }
                }
            }
        }
        openError?.let { WorkspaceMessage(it, error = true) }
        if (batch.active) {
            OutlinedButton(
                enabled = !cancelRequested && !confirmCancel,
                onClick = { confirmCancel = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export.batch.cancel"),
            ) {
                Text(
                    stringResource(
                        if (cancelRequested) R.string.d3_export_cancelling
                        else R.string.project_export_batch_cancel,
                    ),
                    color = if (cancelRequested) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
                )
            }
        }
        if (!batch.active && failedRetryable > 0) {
            Button(
                onClick = { onRetry(null) },
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action)
                    .testTag("export.batch.retry"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.project_export_batch_retry_failed, failedRetryable))
            }
        }
        if (!batch.active) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export.batch.back"),
            ) { Text(stringResource(R.string.project_export_batch_back)) }
        }
    }
    if (batch.active && confirmCancel) {
        ExportCancelDialog(
            title = stringResource(R.string.d3_batch_cancel_title),
            message = stringResource(R.string.d3_batch_cancel_message),
            confirmEnabled = !cancelRequested,
            onConfirm = {
                confirmCancel = false
                cancelRequested = true
                onCancel()
            },
            onContinue = { confirmCancel = false },
            tagPrefix = "export.batch.cancel",
        )
    }
}

private fun stageText(stage: ExportStage): String = when (stage) {
    ExportStage.Waiting -> "等待开始"
    ExportStage.Preparing -> "准备导出"
    ExportStage.Initializing -> "初始化渲染"
    ExportStage.Encoding -> "渲染与编码"
    ExportStage.Finalizing -> "校验产物"
    ExportStage.Saving -> "保存到相册"
}

@Composable
private fun contentLabel(content: ExportContent): String = stringResource(
    when (content) {
        ExportContent.PureDanmu -> R.string.project_export_content_pure
        ExportContent.Composition -> R.string.project_export_content_composition
        ExportContent.SourceOnly -> R.string.project_export_content_source
    },
)

@Composable
private fun scopeLabel(scope: ExportScope): String = stringResource(
    when (scope) {
        ExportScope.Full -> R.string.project_export_scope_full
        ExportScope.Range -> R.string.project_export_scope_range
        ExportScope.Selected -> R.string.project_export_scope_selected
    },
)

@Composable
private fun deliveryLabel(delivery: Delivery): String = stringResource(
    when (delivery) {
        Delivery.Separate -> R.string.project_export_delivery_separate
        Delivery.Concatenate -> R.string.project_export_delivery_concatenate
    },
)

private fun contentHelp(content: ExportContent): Int = when (content) {
    ExportContent.PureDanmu -> R.string.workbench_mode_pure_danmu_help
    ExportContent.Composition -> R.string.workbench_mode_composition_help
    ExportContent.SourceOnly -> R.string.project_export_source_only_hint
}

/** 导出时长展示：不足一小时显示 mm:ss，超过一小时显示 HH:mm:ss。 */
internal fun formatExportClock(us: Long): String {
    val totalSeconds = (us.coerceAtLeast(0L) / 1_000_000L)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
