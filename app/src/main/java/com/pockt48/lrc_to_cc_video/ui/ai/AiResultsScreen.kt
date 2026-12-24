package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.AiDanmakuRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiResultsScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: (AiPickPurpose) -> Unit = {},
    onAddHighlight: ((String) -> Unit)? = null,
) {
    val job = state.job
    val result = job.result
    val status = job.status
    val selectedCount = state.review.selectedIds.count { id ->
        result?.highlights?.firstOrNull { it.id == id }?.let { highlight ->
            val review = state.review.reviews[id]
            review?.status == AiReviewStatus.Adopted &&
                AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs) != null
        } == true
    }
    val selectedDurationMs = result?.let { res ->
        res.highlights.filter { it.id in state.review.selectedIds }.sumOf { highlight ->
            AiHighlightReviewRules.effectiveRange(highlight, state.review.reviews[highlight.id], res.durationMs)?.durationMs ?: 0L
        }
    } ?: 0L
    val reviewTargetId = result?.highlights?.firstOrNull { highlight ->
        highlight.id in state.review.selectedIds &&
            state.review.reviews[highlight.id]?.status == AiReviewStatus.Adopted
    }?.id
    val batchError = state.preview.relinkError ?: state.clipExport.error
    WorkspaceScaffold(
        title = "直播分析",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            if (state.results.tab == AiResultTab.Highlights && result != null &&
                (selectedCount > 0 || state.clipExport.queue != null)
            ) {
                AiBottomBar(
                    header = if (batchError != null) {
                        {
                            AiNotice(
                                title = "无法开始批量导出",
                                text = batchError,
                                tone = AiNoticeTone.Error,
                                modifier = Modifier.testTag("ai-batch-error"),
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (state.clipExport.relinkRequired) {
                                        AiSecondaryButton(
                                            if (state.preview.relinking) "正在校验原片…" else "重新关联原片",
                                            { onPickVideo(AiPickPurpose.Relink) },
                                            Modifier.testTag("ai-batch-relink"),
                                            enabled = !state.preview.relinking,
                                        )
                                    }
                                    if (reviewTargetId != null) {
                                        TextButton(
                                            onClick = { onEvent(AiEvent.OpenReview(reviewTargetId)) },
                                            modifier = Modifier.testTag("ai-batch-review"),
                                            enabled = !state.preview.relinking && !state.review.loading && !state.review.saving,
                                        ) { Text("返回审核") }
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val queue = state.clipExport.queue
                        if (queue != null && queue.jobId == job.jobId) {
                            val active = queue.items.any {
                                it.status == AiClipExportStatus.Running || it.status == AiClipExportStatus.Pending
                            }
                            Text(
                                if (active) "导出中：完成 ${queue.succeededCount} / ${queue.totalCount}"
                                else "导出记录：成功 ${queue.succeededCount} · 失败 ${queue.failedCount}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            TextButton(
                                onClick = { onEvent(AiEvent.OpenBatchQueue) },
                                modifier = Modifier.testTag("ai-open-queue"),
                            ) { Text("查看导出任务") }
                        }
                        if (selectedCount > 0) {
                            Text(
                                "已选 $selectedCount 个 · 总时长 ${AiFormat.seconds(selectedDurationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AiPrimaryButton(
                                if (state.clipExport.preparing) "正在准备导出…" else "批量导出设置（$selectedCount）",
                                { onEvent(AiEvent.OpenBatchExport) },
                                Modifier.fillMaxWidth().testTag("ai-open-batch"),
                                enabled = !state.clipExport.preparing && !state.preview.relinking,
                                loading = state.clipExport.preparing,
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                val durationMs = result?.durationMs ?: sourceDurationMs(state)
                val sourceName = state.source.asset?.metadata?.displayName ?: "直播回放"
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(sourceName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "原片 ${AiFormat.time(durationMs)} · 结果版本 ${job.resultVersion}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val pillTone = when {
                        job.offline -> AiNoticeTone.Warning
                        status?.status == AiJobState.PartialFailed -> AiNoticeTone.Warning
                        else -> AiNoticeTone.Accent
                    }
                    AiPill(
                        text = when {
                            job.offline -> "离线缓存"
                            status?.status == AiJobState.PartialFailed -> "部分完成"
                            else -> "已完成"
                        },
                        modifier = Modifier.testTag("ai-result-status"),
                        tone = pillTone,
                    )
                }
                AiResultTabs(state.results.tab, { onEvent(AiEvent.SelectTab(it)) })
                if (job.offline) {
                    AiNotice(
                        title = "离线缓存",
                        text = job.syncError ?: "当前显示上次成功同步的结果；网络恢复后可重新同步。",
                        tone = AiNoticeTone.Warning,
                    ) {
                        if (state.fakeMode) {
                            TextButton(onClick = { onEvent(AiEvent.ToggleSimulatedOffline) }) { Text("恢复在线") }
                        } else {
                            TextButton(onClick = { onEvent(AiEvent.SyncJob) }) { Text("重新同步") }
                        }
                    }
                } else if (job.syncError != null) {
                    AiNotice(job.syncError, tone = AiNoticeTone.Error) {
                        TextButton(onClick = { onEvent(AiEvent.SyncJob) }) { Text("重新同步") }
                    }
                }
                job.actionMessage?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.loadError?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.error?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.message?.let { AiNotice(it, tone = AiNoticeTone.Neutral) }
                when (state.results.tab) {
                    AiResultTab.Highlights -> HighlightsTab(state, result, onEvent, onAddHighlight)
                    AiResultTab.Summary -> SummaryTab(state, result, onEvent)
                    AiResultTab.Danmu -> DanmuTab(state, result, onEvent)
                }
                if (state.fakeMode) {
                    AiNotice(
                        title = "Fake 结果展示",
                        text = "当前结果来自离线样例 phase11-examples，不代表真实直播分析；可用于验证结果边界与异常状态。",
                    ) {
                        if (job.result != null) {
                            TextButton(
                                onClick = { onEvent(AiEvent.ToggleSimulatedOffline) },
                                modifier = Modifier.testTag("ai-toggle-offline"),
                            ) { Text(if (job.simulatedOffline) "Fake：恢复在线" else "Fake：模拟离线缓存") }
                        }
                    }
                }
            }
        }
    }
}

private fun sourceDurationMs(state: AiWorkspaceUiState): Long =
    state.source.asset?.metadata?.durationUs?.div(1_000) ?: 0L

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightsTab(
    state: AiWorkspaceUiState,
    result: AiAnalysisResult?,
    onEvent: (AiEvent) -> Unit,
    onAddHighlight: ((String) -> Unit)?,
) {
    val job = state.job
    val status = job.status
    if (result == null) {
        AiEmptyState(
            symbol = "⋯",
            title = "暂无可展示的结果",
            message = job.syncError ?: "分析结果尚未同步完成。",
        ) {
            if (job.jobId != null) {
                AiSecondaryButton("重试同步", { onEvent(AiEvent.SyncJob) }, Modifier.fillMaxWidth())
            }
        }
        return
    }
    if (state.review.loading) {
        AiCard(Modifier.testTag("ai-review-loading")) {
            Text("正在加载云端审核状态…", style = MaterialTheme.typography.titleMedium)
            Text(
                "正在合并账号云端审核与本机缓存；加载完成前不会先展示未经合并的推荐状态。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val highlightsFailed = result.modules.highlights == AiModuleState.Failed ||
        status?.modules?.highlights == AiModuleState.Failed
    val serverRetryable = status?.error?.retryable == true
    val retryable = serverRetryable && state.gate.canAnalyze
    if (highlightsFailed) {
        AiNotice(
            title = "高光生成失败",
            text = AiFailureText.highlightsUnavailable(serverRetryable, status?.error?.message),
            tone = AiNoticeTone.Warning,
        ) {
            if (retryable) {
                TextButton(
                    onClick = { onEvent(AiEvent.RetryHighlights) },
                    enabled = !job.retrying,
                    modifier = Modifier.testTag("ai-retry-highlights"),
                ) { Text(if (job.retrying) "正在重试…" else "重试高光") }
            }
        }
        if (result.summary.overview.isNotBlank()) {
            AiCard {
                Text("当前可用总结", style = MaterialTheme.typography.titleMedium)
                Text(result.summary.overview, style = MaterialTheme.typography.bodyMedium)
            }
        }
        AiSecondaryButton(
            "查看总结",
            { onEvent(AiEvent.SelectTab(AiResultTab.Summary)) },
            Modifier.fillMaxWidth(),
        )
        return
    }
    val all = result.highlights
    if (all.isEmpty()) {
        val reason = when {
            "no_semantic_events" in result.warnings -> "未识别到值得剪辑的语义事件。"
            "below_threshold" in result.warnings -> "候选推荐分未达到阈值。"
            "review_budget_too_small" in result.warnings -> "审核时长档位过小，可尝试放宽限制后重新推荐。"
            else -> "分析已完成，本次没有生成候选高光。"
        }
        AiEmptyState(
            symbol = "⌕",
            title = "本次没有候选高光",
            message = "$reason 可以查看总结，或在服务支持时调整高光偏好。",
        ) {
            AiPrimaryButton(
                "查看总结",
                { onEvent(AiEvent.SelectTab(AiResultTab.Summary)) },
                Modifier.fillMaxWidth(),
            )
            if (AiResultRules.canReanalyze(state.gate.canReanalyzeHighlights, result)) {
                AiSecondaryButton(
                    "调整高光偏好",
                    { onEvent(AiEvent.OpenReanalysis) },
                    Modifier.fillMaxWidth(),
                )
            } else {
                ReanalysisUnavailableNotice(state)
            }
        }
        AiWarningText.summary(result.warnings)?.let { AiNotice("服务提示：$it") }
        return
    }
    if ("highlights_truncated" in result.warnings) {
        AiNotice("候选高光已按上限截取，展示的是服务端返回的候选子集。", tone = AiNoticeTone.Warning)
    }
    AiCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("高光分布", style = MaterialTheme.typography.titleMedium)
            Text(
                "${all.size} 个候选",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AiTimeline(result.durationMs, all.map { it.startMs to it.endMs }, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("00:00", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                AiFormat.time(result.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val filterKeys = AiHighlightRules.filterKeys(all)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiChip(
                label = "全部类型",
                selected = state.results.filterCategory == null,
                onClick = { onEvent(AiEvent.SelectFilter(null)) },
                modifier = Modifier.testTag("ai-filter-all"),
            )
            for (key in filterKeys) {
                AiChip(
                    label = AiLabels.category(key),
                    selected = state.results.filterCategory == key,
                    onClick = { onEvent(AiEvent.SelectFilter(key)) },
                    modifier = Modifier.testTag("ai-filter-$key"),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiChip(
                label = "推荐排序",
                selected = state.results.sort == com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort.Recommended,
                onClick = {
                    onEvent(AiEvent.SelectSort(com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort.Recommended))
                },
                modifier = Modifier.testTag("ai-sort-recommended"),
            )
            AiChip(
                label = "按开始时间",
                selected = state.results.sort == com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort.StartTime,
                onClick = {
                    onEvent(AiEvent.SelectSort(com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort.StartTime))
                },
                modifier = Modifier.testTag("ai-sort-time"),
            )
        }
    }
    val adoptedCount = all.count { state.review.reviews[it.id]?.status == AiReviewStatus.Adopted }
    if (adoptedCount > 0) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "已采用 $adoptedCount 个片段",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onEvent(AiEvent.SelectAllAdoptedClips) },
                modifier = Modifier.testTag("ai-select-all-adopted"),
            ) { Text("全选已采用") }
            if (state.review.selectedIds.isNotEmpty()) {
                TextButton(
                    onClick = { onEvent(AiEvent.ClearClipSelection) },
                    modifier = Modifier.testTag("ai-clear-selection"),
                ) { Text("取消选择") }
            }
        }
    }
    val filtered = AiHighlightRules.sorted(
        AiHighlightRules.filtered(all, state.results.filterCategory),
        state.results.sort,
    )
    if (filtered.isEmpty()) {
        AiEmptyState(
            symbol = "⌕",
            title = "没有符合筛选条件的高光",
            message = "可清除筛选查看全部候选。",
        ) {
            AiSecondaryButton(
                "清除筛选",
                { onEvent(AiEvent.SelectFilter(null)) },
                Modifier.fillMaxWidth(),
            )
        }
    } else {
        val inlineDanmaku = (job.request?.danmaku as? AiDanmaku.Inline)
        val sourceAvailable = state.canPreviewSource
        for (highlight in filtered) {
            val review = state.review.reviews[highlight.id]
            HighlightCard(
                highlight = highlight,
                review = review,
                selected = highlight.id in state.review.selectedIds,
                sourceDurationMs = result.durationMs,
                inlineDanmaku = inlineDanmaku,
                sourceAvailable = sourceAvailable,
                reviewEditable = !state.review.saving && state.review.loadError == null,
                onAdd = onAddHighlight?.let { add -> { add(highlight.id) } },
                onPreview = { onEvent(AiEvent.PreviewHighlight(highlight.id)) },
                onReview = { onEvent(AiEvent.OpenReview(highlight.id)) },
                onToggleSelect = { onEvent(AiEvent.ToggleClipSelection(highlight.id)) },
                modifier = Modifier.testTag("ai-highlight-${highlight.id}"),
            )
        }
    }
    Text(
        "推荐分为相对推荐值，不代表准确率；AI 内容需人工核对。",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (AiResultRules.canReanalyze(state.gate.canReanalyzeHighlights, result)) {
        AiSecondaryButton(
            "调整高光偏好",
            { onEvent(AiEvent.OpenReanalysis) },
            Modifier.fillMaxWidth(),
        )
    } else {
        ReanalysisUnavailableNotice(state)
    }
}

@Composable
private fun ReanalysisUnavailableNotice(state: AiWorkspaceUiState) {
    if (!state.gate.canRequestHighlights) return
    AiNotice(
        "当前服务或授权策略未开放高光重新推荐；仍可查看、审核并使用现有高光结果。",
        modifier = Modifier.testTag("ai-reanalysis-unavailable"),
        tone = AiNoticeTone.Neutral,
    )
}

internal fun aiReviewStatusLabel(review: AiHighlightReview?, needsReview: Boolean): String = when {
    review == null -> if (needsReview) "待审核" else "AI 推荐"
    review.status == AiReviewStatus.Rejected -> "已拒绝"
    review.status == AiReviewStatus.Adopted && review.modified -> "已采用 · 已修改"
    review.status == AiReviewStatus.Adopted -> "已采用"
    review.modified -> "已修改"
    else -> "待审核"
}

@Composable
private fun HighlightCard(
    highlight: AiHighlight,
    review: AiHighlightReview?,
    selected: Boolean,
    sourceDurationMs: Long,
    inlineDanmaku: AiDanmaku.Inline?,
    sourceAvailable: Boolean,
    reviewEditable: Boolean,
    onAdd: (() -> Unit)?,
    onPreview: (() -> Unit),
    onReview: (() -> Unit),
    onToggleSelect: (() -> Unit),
    modifier: Modifier = Modifier,
) {
    val effective = AiHighlightReviewRules.effectiveRange(highlight, review, sourceDurationMs)
    val playableRange = effective != null && AiHighlightReviewRules.isValidRange(effective, sourceDurationMs)
    val canPreview = playableRange && sourceAvailable
    val category = AiHighlightCategoriesLabel(highlight.category)
    val statusLabel = aiReviewStatusLabel(review, highlight.needsReview)
    val modified = review?.modified == true && effective != null
    AiCard(modifier) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(highlight.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "$category · $statusLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = when (review?.status) {
                        AiReviewStatus.Adopted -> MaterialTheme.colorScheme.primary
                        AiReviewStatus.Rejected -> MaterialTheme.colorScheme.error
                        else -> if (highlight.needsReview) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("ai-review-status-${highlight.id}"),
                )
            }
            AiScoreBadge(highlight.score)
        }
        if (effective != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    AiFormat.range(effective.startMs, effective.endMs),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    "· ${AiFormat.seconds(effective.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (modified) {
                Text(
                    "已修改 · 原推荐 ${AiFormat.range(highlight.startMs, highlight.endMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(highlight.reason, style = MaterialTheme.typography.bodyMedium)
        if (!highlight.evidenceExcerpt.isNullOrBlank()) {
            AiNotice(
                title = "证据摘录",
                text = "${highlight.evidenceExcerpt}\n（ASR 识别可能有误，仅供审核）",
                tone = AiNoticeTone.Neutral,
            )
        }
        if (inlineDanmaku != null && highlight.evidenceDanmakuIds.isNotEmpty()) {
            val matched = inlineDanmaku.items.filter { it.id in highlight.evidenceDanmakuIds }
            for (item in matched) {
                val calibrated = item.timeMs + inlineDanmaku.offsetMs
                AiNotice(
                    title = "关联弹幕 · ${AiFormat.time(calibrated)}",
                    text = "${item.nickname}：${item.text}",
                    tone = AiNoticeTone.Neutral,
                )
            }
        }
        if (!playableRange) {
            Text(
                "时间范围无效（超出原片或结束时间不晚于开始时间），无法定位原片。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (!sourceAvailable) {
            Text(
                "原片不可用，暂时无法定位；仍可阅读分析结果。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (review?.status == AiReviewStatus.Adopted) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch)
                    .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelect() })
                    .testTag("ai-select-${highlight.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = selected, onCheckedChange = null)
                Text("勾选参与批量导出", Modifier.padding(start = 8.dp))
            }
        }
        val stackActions = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
        if (stackActions) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AiSecondaryButton(
                    "审核 / 调整",
                    onReview,
                    Modifier.fillMaxWidth().testTag("ai-review-${highlight.id}"),
                    enabled = reviewEditable && effective != null,
                )
                AiPrimaryButton(
                    "预览原片",
                    onPreview,
                    Modifier.fillMaxWidth().testTag("ai-preview-${highlight.id}"),
                    enabled = canPreview,
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiSecondaryButton(
                    "审核 / 调整",
                    onReview,
                    Modifier.weight(1f).testTag("ai-review-${highlight.id}"),
                    enabled = reviewEditable && effective != null,
                )
                AiPrimaryButton(
                    "预览原片",
                    onPreview,
                    Modifier.weight(1f).testTag("ai-preview-${highlight.id}"),
                    enabled = canPreview,
                )
            }
        }
        if (onAdd != null) {
            AiSecondaryButton(
                stringResource(R.string.ai_panel_add_clip),
                onAdd,
                Modifier.fillMaxWidth().testTag("ai-add-clip-${highlight.id}"),
                enabled = canPreview && reviewEditable && review?.status != AiReviewStatus.Rejected,
            )
        }
    }
}

private fun AiHighlightCategoriesLabel(raw: String): String =
    AiLabels.category(com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightCategories.groupKey(raw))

@Composable
private fun SummaryTab(
    state: AiWorkspaceUiState,
    result: AiAnalysisResult?,
    onEvent: (AiEvent) -> Unit,
) {
    if (result == null) {
        AiEmptyState(
            symbol = "⋯",
            title = "暂无总结",
            message = "分析结果尚未同步完成。",
        )
        return
    }
    if (result.modules.highlights != AiModuleState.Completed) {
        AiNotice(
            "高光未完成；当前总结来自已保存的版本 ${result.resultVersion}。",
            tone = AiNoticeTone.Warning,
        )
    }
    AiCard {
        Text("内容概览", style = MaterialTheme.typography.titleMedium)
        if (result.summary.overview.isBlank()) {
            Text(
                "本次没有返回总结概览。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(result.summary.overview, style = MaterialTheme.typography.bodyLarge)
        }
    }
    AiSectionTitle("直播章节", trailing = "${result.summary.chapters.size} 个章节")
    val chapters = result.summary.chapters
    if (chapters.isEmpty()) {
        AiEmptyState(
            symbol = "¶",
            title = "本次没有生成章节",
            message = "服务端未返回章节结构，不伪造章节内容；仍可查看概览与高光。",
        )
    } else {
        val sourceAvailable = state.canPreviewSource
        chapters.forEachIndexed { index, chapter ->
            val playable = AiHighlightRules.isPlayable(chapter, result.durationMs)
            AiCard(Modifier.testTag("ai-chapter-$index")) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(chapter.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${AiFormat.range(chapter.startMs, chapter.endMs)} · " +
                                AiFormat.seconds(AiHighlightRules.durationMs(chapter.startMs, chapter.endMs)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { onEvent(AiEvent.PreviewChapter(index)) },
                        enabled = playable && sourceAvailable,
                        modifier = Modifier.testTag("ai-chapter-locate-$index"),
                    ) { Text("定位 ›") }
                }
                if (chapter.description.isNotBlank()) {
                    Text(chapter.description, style = MaterialTheme.typography.bodyMedium)
                }
                if (!playable) {
                    Text(
                        "章节时间范围无效，无法定位原片。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (!sourceAvailable) {
                    Text(
                        "原片不可用，暂时无法定位。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
    Text(
        "AI 生成内容，请核对原片。章节时间与原始视频一致。",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DanmuTab(
    state: AiWorkspaceUiState,
    result: AiAnalysisResult?,
    onEvent: (AiEvent) -> Unit,
) {
    val request = state.job.request
    val inline = request?.danmaku as? AiDanmaku.Inline
    if (request == null) {
        AiEmptyState(
            symbol = "⋯",
            title = "暂无可用的弹幕快照",
            message = "本次任务未恢复已提交的弹幕快照，无法生成弹幕统计；不会使用示例数据填充。",
        )
        return
    }
    if (inline == null) {
        AiEmptyState(
            symbol = "⋯",
            title = "未授权上传弹幕",
            message = "本次仅分析音频，未提交弹幕与昵称；已生成的总结和高光仍可查看。",
        )
        AiNotice("弹幕曲线取自本地校准后的提交快照；没有有效数据时不显示模拟热度。")
        return
    }
    val durationMs = result?.durationMs ?: sourceDurationMs(state)
    val stats = AiDanmakuRules.summarize(inline, durationMs)
    if (!stats.hasValidData) {
        AiEmptyState(
            symbol = "⋯",
            title = "没有有效弹幕数据",
            message = when {
                stats.submittedCount == 0 -> "本次提交的弹幕为空，无法生成活跃度与关键词。"
                else -> "提交的 ${stats.submittedCount} 条弹幕均不在原片时间范围内，已过滤，不展示模拟热度。"
            },
        )
        AiNotice("弹幕曲线取自本地校准后的提交快照；没有有效数据时不显示模拟热度。")
        return
    }
    AiCard {
        Text("弹幕活跃度", style = MaterialTheme.typography.titleMedium)
        Text(
            buildString {
                append("${stats.validCount} 条已校准留言 · 已提交快照")
                if (stats.invalidCount > 0) append(" · 已过滤 ${stats.invalidCount} 条无效项")
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AiDanmuChart(stats.buckets, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("00:00", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                AiFormat.time(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    AiCard {
        Text("关键词", style = MaterialTheme.typography.titleMedium)
        if (stats.keywords.isEmpty()) {
            Text(
                "没有可统计的关键词。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            for (keyword in stats.keywords) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(keyword.label, style = MaterialTheme.typography.bodyLarge)
                    Text("${keyword.count} 次", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(
            "本地统计；不表示全直播真实热度。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AiNotice("弹幕曲线取自本地校准后的提交快照；没有有效数据时不显示模拟热度。")
}
