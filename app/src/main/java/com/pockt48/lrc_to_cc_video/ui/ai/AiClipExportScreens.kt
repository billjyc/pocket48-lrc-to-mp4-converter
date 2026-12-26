package com.pockt48.lrc_to_cc_video.ui.ai

import android.os.Build
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipPrepared
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.editor.ExportCancelDialog
import com.pockt48.lrc_to_cc_video.ui.editor.ExportForegroundNotice
import com.pockt48.lrc_to_cc_video.ui.editor.KeepScreenOn
import com.pockt48.lrc_to_cc_video.ui.editor.PauseVideoOnBackground
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import com.pockt48.lrc_to_cc_video.ui.gallery.openVideo
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.flow.MutableStateFlow

/** AI-03：高光审核与片段时间调整（轻量片段编辑，不替代通用剪辑器）。 */
@Composable
internal fun AiReviewScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: (AiPickPurpose) -> Unit,
    modifier: Modifier = Modifier,
    videoPlayer: VideoPlayer? = null,
) {
    val target = state.preview.target
    val result = state.job.result
    val highlight = result?.highlights?.firstOrNull { it.id == state.review.detailHighlightId }
        ?: result?.highlights?.firstOrNull { it.id == target?.highlightId }
    val asset = state.source.asset?.takeIf { it.available }
    val canPlay = videoPlayer != null && asset != null && state.preview.prepared && !state.preview.sourceMissing
    val emptyStatus = remember { MutableStateFlow(VideoPlayerStatus()) }
    val playerStatus by (videoPlayer?.status ?: emptyStatus).collectAsStateWithLifecycle()
    var seeked by remember(videoPlayer, asset?.playbackKey, target?.startMs, canPlay) { mutableStateOf(false) }
    val selectedRange = target?.let { it.startMs to it.endMs }
    val surfaceView = remember { mutableStateOf<TextureView?>(null) }
    PauseVideoOnBackground(videoPlayer)

    LaunchedEffect(videoPlayer, asset?.playbackKey, canPlay) {
        if (videoPlayer == null) return@LaunchedEffect
        if (canPlay && asset != null) {
            videoPlayer.setMuted(false)
            videoPlayer.load(asset)
        } else {
            videoPlayer.pause()
        }
    }
    // 编辑器复用的播放器可能早已就绪，原片校验完成时也必须触发首次定位。
    LaunchedEffect(videoPlayer, playerStatus.canPlay, canPlay, asset?.playbackKey, selectedRange) {
        if (videoPlayer != null && playerStatus.canPlay && !seeked && canPlay && selectedRange != null) {
            videoPlayer.seekTo(AiHighlightRules.seekPositionUs(selectedRange.first))
            videoPlayer.pause()
            seeked = true
        }
    }
    DisposableEffect(videoPlayer) {
        onDispose {
            videoPlayer?.pause()
            surfaceView.value?.let { videoPlayer?.detachSurface(it) } ?: videoPlayer?.detachSurface()
            surfaceView.value = null
        }
    }

    WorkspaceScaffold(
        title = "审核高光",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    "忽略",
                    { onEvent(AiEvent.SaveReviewReject) },
                    Modifier.weight(1f).testTag("ai-review-reject"),
                    enabled = !state.review.loading && !state.review.saving && highlight != null,
                )
                AiPrimaryButton(
                    "保留片段",
                    { onEvent(AiEvent.SaveReviewAdopt) },
                    Modifier.weight(1f).testTag("ai-review-adopt"),
                    enabled = !state.review.loading && !state.review.saving && highlight != null,
                    loading = state.review.saving,
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding).imePadding()) { inset ->
            Column(
                modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                if (highlight == null) {
                    AiNotice("找不到该高光片段，请返回结果页重试。", tone = AiNoticeTone.Error)
                    return@Column
                }
                AiCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(highlight.title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "AI 推荐 · ${highlight.score} 分 · ${AiLabels.category(highlight.category)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AiScoreBadge(highlight.score)
                    }
                    val videoAspect = asset?.let {
                        AiPreviewLayout.videoAspect(it.metadata.displayWidth, it.metadata.displayHeight)
                    }
                    Box(
                        Modifier.padding(top = 10.dp).fillMaxWidth()
                            .aspectRatio(AiPreviewLayout.containerAspect(videoAspect))
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            videoPlayer != null && canPlay -> {
                                val aspect = videoAspect ?: AiPreviewLayout.DEFAULT_ASPECT
                                AndroidView(
                                    factory = { context ->
                                        TextureView(context).also { view ->
                                            surfaceView.value = view
                                            videoPlayer.attachSurface(view)
                                        }
                                    },
                                    update = { view ->
                                        surfaceView.value = view
                                        videoPlayer.attachSurface(view)
                                    },
                                    modifier = Modifier
                                        .aspectRatio(
                                            aspect,
                                            matchHeightConstraintsFirst = AiPreviewLayout.fitsByHeight(
                                                aspect,
                                                AiPreviewLayout.containerAspect(videoAspect),
                                            ),
                                        )
                                        .testTag("ai-review-surface"),
                                )
                            }
                            !state.preview.prepared -> Text(
                                "正在校验原片…",
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            state.preview.sourceMissing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("原片不可用", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "已保留审核与缓存结果，重新关联后可预览和导出",
                                    Modifier.padding(top = 4.dp),
                                    color = Color.White.copy(alpha = .75f),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            else -> Text(
                                "本地原片预览",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                    ) {
                        AiSecondaryButton(
                            if (playerStatus.isPlaying) "暂停" else "播放",
                            {
                                if (videoPlayer != null && canPlay) {
                                    if (playerStatus.isPlaying) videoPlayer.pause() else videoPlayer.play()
                                }
                            },
                            Modifier.weight(1f).testTag("ai-review-play"),
                            enabled = canPlay && playerStatus.canPlay,
                        )
                        AiSecondaryButton(
                            target?.let { "定位起点 ${AiFormat.time(it.startMs)}" } ?: "定位起点",
                            {
                                if (videoPlayer != null && canPlay && target != null) {
                                    videoPlayer.seekTo(AiHighlightRules.seekPositionUs(target.startMs))
                                    videoPlayer.pause()
                                }
                            },
                            Modifier.weight(1f).testTag("ai-review-locate"),
                            enabled = canPlay && playerStatus.canPlay,
                        )
                        AiSecondaryButton(
                            target?.let { "定位终点 ${AiFormat.time(it.endMs)}" } ?: "定位终点",
                            {
                                val endMs = AiHighlightReviewRules.parseSecondsInput(state.review.endInput)
                                    ?: target?.endMs
                                if (videoPlayer != null && canPlay && endMs != null) {
                                    videoPlayer.seekTo(AiHighlightRules.seekPositionUs(endMs))
                                    videoPlayer.pause()
                                }
                            },
                            Modifier.weight(1f).testTag("ai-review-locate-end"),
                            enabled = canPlay && playerStatus.canPlay,
                        )
                    }
                }
                if (state.preview.sourceMissing) {
                    AiNotice(
                        title = "原片暂时不可用",
                        text = state.preview.missingReason ?: "仍可阅读此账号已缓存的分析结果；重新关联后才能导出。",
                        tone = AiNoticeTone.Warning,
                    ) {
                        AiSecondaryButton(
                            if (state.preview.relinking) "正在校验原片…" else "重新关联原片",
                            { onPickVideo(AiPickPurpose.Relink) },
                            enabled = !state.preview.relinking,
                        )
                    }
                }
                state.preview.relinkError?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.loadError?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.error?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                state.review.inputError?.let { AiNotice(it, tone = AiNoticeTone.Error) }

                AiCard {
                    Text("剪辑范围", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "原推荐 ${AiFormat.range(highlight.startMs, highlight.endMs)} · " +
                            "时长 ${AiFormat.seconds(highlight.endMs - highlight.startMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.review.startInput,
                            onValueChange = { onEvent(AiEvent.ReviewStartChanged(it)) },
                            modifier = Modifier.weight(1f).testTag("ai-review-start"),
                            singleLine = true,
                            enabled = !state.review.saving,
                            label = { Text("开始（秒）") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = state.review.inputError != null,
                        )
                        OutlinedTextField(
                            value = state.review.endInput,
                            onValueChange = { onEvent(AiEvent.ReviewEndChanged(it)) },
                            modifier = Modifier.weight(1f).testTag("ai-review-end"),
                            singleLine = true,
                            enabled = !state.review.saving,
                            label = { Text("结束（秒）") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = state.review.inputError != null,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiSecondaryButton(
                            "以当前播放位置为起点",
                            {
                                val ms = (videoPlayer?.currentPositionUs()?.div(1_000L) ?: 0L).coerceAtLeast(0)
                                onEvent(AiEvent.ReviewStartChanged(AiHighlightReviewRules.formatSecondsInput(ms)))
                            },
                            Modifier.weight(1f).testTag("ai-review-set-start"),
                            enabled = canPlay && playerStatus.canPlay && !state.review.saving,
                        )
                        AiSecondaryButton(
                            "以当前播放位置为终点",
                            {
                                val ms = (videoPlayer?.currentPositionUs()?.div(1_000L) ?: 0L).coerceAtLeast(0)
                                onEvent(AiEvent.ReviewEndChanged(AiHighlightReviewRules.formatSecondsInput(ms)))
                            },
                            Modifier.weight(1f).testTag("ai-review-set-end"),
                            enabled = canPlay && playerStatus.canPlay && !state.review.saving,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "半开区间 [开始, 结束)，单位毫秒；不超过原片时长 ${AiFormat.time(result?.durationMs ?: 0L)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { onEvent(AiEvent.ResetReviewRange) },
                            enabled = !state.review.saving,
                            modifier = Modifier.testTag("ai-review-reset"),
                        ) { Text("恢复 AI 原区间") }
                    }
                }
                AiCard {
                    Text("推荐理由", style = MaterialTheme.typography.titleMedium)
                    Text(highlight.reason, style = MaterialTheme.typography.bodyMedium)
                    highlight.evidenceExcerpt?.takeIf(String::isNotBlank)?.let { excerpt ->
                        AiNotice(
                            title = "证据摘录",
                            text = "$excerpt\n（ASR 识别可能有误，仅供审核）",
                            tone = AiNoticeTone.Neutral,
                        )
                    }
                }
                AiNotice(
                    "调整仅保存到本地，不重新调用 ASR 或 LLM；AI 原始推荐区间保留用于审计，新分析结果不会覆盖你的修改。",
                )
                if (state.fakeMode) {
                    AiNotice(
                        "当前为 Fake 环境：分析时间来自离线样例，片段导出只处理本地素材。",
                        tone = AiNoticeTone.Warning,
                    )
                }
            }
        }
    }
}

/** AI-03：批量导出确认页与串行导出队列页。 */
@Composable
internal fun AiBatchExportScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val export = state.clipExport
    if (export.confirming) {
        AiBatchConfirmScreen(state, onEvent)
    } else {
        AiBatchQueueScreen(state, onEvent)
    }
}

@Composable
private fun AiBatchConfirmScreen(state: AiWorkspaceUiState, onEvent: (AiEvent) -> Unit) {
    val export = state.clipExport
    val preparation = export.preparation
    val allowed = preparation?.clips?.filter { it.allowed }.orEmpty()
    val totalDurationMs = allowed.sumOf { it.durationMs }
    WorkspaceScaffold(
        title = "批量导出",
        onBack = { onEvent(AiEvent.DismissBatchConfirm) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    "返回",
                    { onEvent(AiEvent.DismissBatchConfirm) },
                    Modifier.weight(1f).testTag("ai-batch-dismiss"),
                )
                AiPrimaryButton(
                    "确认并导出 ${allowed.size} 个视频",
                    { onEvent(AiEvent.ConfirmBatchExport) },
                    Modifier.weight(1f).testTag("ai-batch-confirm"),
                    enabled = allowed.isNotEmpty() && !export.starting &&
                        (!export.warningRequired || export.warningAccepted),
                    loading = export.starting,
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                ExportForegroundNotice()
                AiCard {
                    Text("${allowed.size} 个独立视频", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "各片段单独生成 MP4，不拼接为一条视频；合计时长 ${AiFormat.seconds(totalDurationMs)}。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "逐个串行导出，避免多编码器竞争；设置仅应用于本次选中片段，不修改模板原件、当前项目草稿或原片。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                export.error?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                if (preparation == null) {
                    AiNotice("正在准备导出配置…")
                } else {
                    if (!preparation.hasExportable && preparation.blockedReason != null) {
                        AiNotice(preparation.blockedReason, tone = AiNoticeTone.Error)
                    }
                    for (prepared in preparation.clips) {
                        PreparedClipCard(prepared)
                    }
                }
                if (export.warningRequired) {
                    AiNotice(
                        title = "导出警告",
                        text = export.warningMessage ?: "当前输出规格尚未通过设备验证或能力查询失败，继续导出可能无法完成。",
                        tone = AiNoticeTone.Warning,
                    )
                    AiCheckboxRow(
                        checked = export.warningAccepted,
                        onCheckedChange = { onEvent(AiEvent.ToggleBatchWarning) },
                        title = "我已知晓，仍要继续导出",
                        testTag = "ai-batch-warning",
                    )
                }
                AiNotice(
                    "每个片段生成独立 MP4，完成后逐个保存到手机相册；导出完成后可在剪映中导入成片继续创作。源视频与成片均保留在手机，不上传服务器。",
                )
            }
        }
    }
}

@Composable
private fun PreparedClipCard(prepared: AiClipPrepared) {
    val clip = prepared.clip
    AiCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(clip.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    AiFormat.range(clip.range.startMs, clip.range.endMs) + " · ${AiFormat.seconds(prepared.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
            }
            AiPill(
                text = if (prepared.allowed) "可导出" else "不可导出",
                tone = if (prepared.allowed) AiNoticeTone.Accent else AiNoticeTone.Error,
            )
        }
        if (clip.edited) {
            Text(
                "已调整区间 · 原推荐 ${AiFormat.range(clip.original.startMs, clip.original.endMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val audioLabel = when (prepared.audio) {
            ExportAudioTrack.Original -> "原声：保留"
            ExportAudioTrack.NoTrack -> "原声：无音轨/已静音"
            ExportAudioTrack.PureDanmu -> "无画面合成"
        }
        Text(
            "${prepared.outputWidth}×${prepared.outputHeight} · ${prepared.frameRateFps} FPS · H.264/AAC · $audioLabel",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!prepared.allowed) {
            Text(
                prepared.message ?: "当前片段不可导出",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (prepared.requiresWarning) {
            Text(
                "该片段输出规格需要确认导出警告后才能继续",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun AiBatchQueueScreen(state: AiWorkspaceUiState, onEvent: (AiEvent) -> Unit) {
    val export = state.clipExport
    val queue = export.queue?.takeIf { it.jobId == state.job.jobId }
    val active = queue?.active == true
    val runningIndex = queue?.items?.indexOfFirst { it.status == AiClipExportStatus.Running } ?: -1
    val runningItem = queue?.items?.getOrNull(runningIndex)
    KeepScreenOn(active)
    var confirmCancel by rememberSaveable(queue?.jobId) { mutableStateOf(false) }
    var cancelRequested by rememberSaveable(queue?.jobId) { mutableStateOf(false) }
    LaunchedEffect(active, export.error) {
        if (!active || export.error != null) cancelRequested = false
    }
    // D3-03：运行中拦截系统返回，打开取消确认；禁止直接退出队列页。
    BackHandler(enabled = active) { confirmCancel = true }
    val hasRetryable = queue?.items?.any {
        it.status == AiClipExportStatus.Failed && it.retryable ||
            it.status == AiClipExportStatus.Pending
    } == true
    val context = LocalContext.current
    var openError by remember { mutableStateOf<String?>(null) }
    WorkspaceScaffold(
        title = "导出任务",
        onBack = {
            if (active) confirmCancel = true else onEvent(AiEvent.Back)
        },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                if (queue != null && queue.active) {
                    AiSecondaryButton(
                        if (cancelRequested) stringResource(R.string.d3_export_cancelling)
                        else "取消当前及剩余导出",
                        { confirmCancel = true },
                        Modifier.weight(1f).testTag("ai-batch-cancel"),
                        enabled = !cancelRequested && !confirmCancel,
                    )
                }
                if (queue != null && !queue.active && hasRetryable) {
                    AiPrimaryButton(
                        "继续 / 重试未完成片段",
                        { onEvent(AiEvent.RetryFailedClips) },
                        Modifier.weight(1f).testTag("ai-batch-retry"),
                    )
                }
                if (queue == null || (!queue.active && !hasRetryable)) {
                    AiSecondaryButton(
                        "返回结果",
                        { onEvent(AiEvent.Back) },
                        Modifier.weight(1f).testTag("ai-batch-back"),
                    )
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
                export.queueError?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                export.error?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                openError?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                if (queue != null && queue.active) ExportForegroundNotice()
                if (queue == null) {
                    AiEmptyState(
                        symbol = "⇩",
                        title = "暂无导出任务",
                        message = "返回结果页保留并勾选高光片段后，可创建独立的本地导出任务。",
                    )
                    return@Column
                }
                AiCard(Modifier.testTag("ai-batch-summary")) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("串行处理", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "已完成 ${queue.succeededCount} / ${queue.totalCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { queue.overallProgress / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    if (queue.active && runningItem != null) {
                        Text(
                            stringResource(
                                R.string.d3_batch_current_clip,
                                runningIndex + 1,
                                queue.totalCount,
                                runningItem.clip.title,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp).testTag("ai-batch-current"),
                        )
                        Text(
                            stringResource(
                                R.string.d3_ai_queue_spec,
                                runningItem.clip.style.size.width,
                                runningItem.clip.style.size.height,
                                runningItem.clip.frameRateFps,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (queue.failedCount > 0 || queue.cancelledCount > 0) {
                        Text(
                            "失败 ${queue.failedCount} 个" +
                                if (queue.cancelledCount > 0) " · 已取消 ${queue.cancelledCount} 个" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                queue.items.forEach { item ->
                    QueueItemCard(
                        item = item,
                        enabled = !queue.active,
                        onRetry = { onEvent(AiEvent.RetryClip(item.clip.clipId)) },
                        onOpen = { saved ->
                            if (!openVideo(context, saved, share = false)) {
                                openError = "无法打开成片，请确认相册文件和文件管理应用可用"
                            }
                        },
                        onShare = { saved ->
                            if (!openVideo(context, saved, share = true)) {
                                openError = "无法分享成片，请确认系统分享与剪映可用"
                            }
                        },
                    )
                }
                AiNotice(stringResource(R.string.d3_ai_batch_notice))
                if (queue.active && com.pockt48.lrc_to_cc_video.domain.model.BackgroundExportAdvisory.shouldShow(
                        Build.MANUFACTURER,
                        Build.BRAND,
                    )
                ) {
                    AiNotice(
                        stringResource(R.string.workspace_background_oem_advisory),
                        modifier = Modifier.testTag("ai-background-oem-advisory"),
                        tone = AiNoticeTone.Warning,
                    )
                }
                AiNotice(
                    "导出成功后可在剪映中导入成片继续创作；成片不包含 ASR 语音字幕，本功能不烧录字幕。",
                )
                if (state.fakeMode) {
                    AiNotice(
                        "当前为 Fake 环境：导出使用本地真实剪辑与编码链路，分析数据来自离线样例。",
                        tone = AiNoticeTone.Warning,
                    )
                }
            }
        }
    }
    if (active && confirmCancel) {
        ExportCancelDialog(
            title = stringResource(R.string.d3_ai_batch_cancel_title),
            message = stringResource(R.string.d3_ai_batch_cancel_message),
            confirmEnabled = !cancelRequested,
            onConfirm = {
                confirmCancel = false
                cancelRequested = true
                onEvent(AiEvent.CancelBatchExport)
            },
            onContinue = { confirmCancel = false },
            tagPrefix = "ai.batch.cancel",
        )
    }
}

private fun AiClipExportItem.toGalleryVideo(): GalleryVideo {
    val clip = clip
    return GalleryVideo(
        uri = outputUri.orEmpty(),
        name = filename ?: "高光片段.mp4",
        durationMs = clip.range.durationMs,
        sizeBytes = 0L,
        width = clip.style.size.width,
        height = clip.style.size.height,
        folder = clip.outputFolder,
        createdAtMs = updatedAtMs,
    )
}

@Composable
private fun QueueItemCard(
    item: AiClipExportItem,
    enabled: Boolean,
    onRetry: () -> Unit,
    onOpen: (GalleryVideo) -> Unit,
    onShare: (GalleryVideo) -> Unit,
) {
    // enabled 仅控制会离开应用的打开/分享入口；失败片段重试只把该片段排回队列，不提前启动新导出。
    val clip = item.clip
    AiCard(Modifier.testTag("ai-clip-item-${clip.highlightId}")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(clip.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    AiFormat.range(clip.range.startMs, clip.range.endMs) + " · ${AiFormat.seconds(clip.range.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
            }
            AiPill(
                text = when (item.status) {
                    AiClipExportStatus.Pending -> "等待导出"
                    AiClipExportStatus.Running -> "正在导出 ${item.progress}%"
                    AiClipExportStatus.Succeeded -> "已完成"
                    AiClipExportStatus.Failed -> "失败"
                    AiClipExportStatus.Cancelled -> "已取消"
                },
                tone = when (item.status) {
                    AiClipExportStatus.Succeeded -> AiNoticeTone.Accent
                    AiClipExportStatus.Failed -> AiNoticeTone.Error
                    AiClipExportStatus.Cancelled -> AiNoticeTone.Warning
                    else -> AiNoticeTone.Neutral
                },
            )
        }
        if (clip.edited) {
            Text(
                "已调整区间 · 原推荐 ${AiFormat.range(clip.original.startMs, clip.original.endMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (item.status) {
            AiClipExportStatus.Running -> {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Text(
                    item.stage?.let(::stageLabel) ?: "正在渲染与编码…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AiClipExportStatus.Succeeded -> {
                Text(
                    "已保存到相册" + (item.filename?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!item.outputUri.isNullOrBlank()) {
                    val saved = item.toGalleryVideo()
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiSecondaryButton(
                            "打开成片",
                            { onOpen(saved) },
                            Modifier.weight(1f).testTag("ai-clip-open-${clip.highlightId}"),
                            enabled = enabled,
                        )
                        AiSecondaryButton(
                            "分享 / 导入剪映",
                            { onShare(saved) },
                            Modifier.weight(1f).testTag("ai-clip-share-${clip.highlightId}"),
                            enabled = enabled,
                        )
                    }
                }
            }
            AiClipExportStatus.Failed -> {
                Text(
                    item.message ?: "导出失败",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                if (item.retryable) {
                    AiSecondaryButton(
                        "重试该片段",
                        onRetry,
                        Modifier.fillMaxWidth().padding(top = 6.dp).testTag("ai-clip-retry-${clip.highlightId}"),
                    )
                } else {
                    Text(
                        "该片段需要返回结果页重新确认（例如重新关联原片）后再导出。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AiClipExportStatus.Cancelled -> Text(
                "已取消，不会保存残缺产物。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AiClipExportStatus.Pending -> Text(
                "等待前一个片段完成后按顺序导出。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun stageLabel(stage: ExportStage): String = when (stage) {
    ExportStage.Waiting -> "等待开始"
    ExportStage.Preparing -> "准备导出"
    ExportStage.Initializing -> "初始化渲染"
    ExportStage.Encoding -> "渲染与编码"
    ExportStage.Finalizing -> "校验产物"
    ExportStage.Saving -> "保存到相册"
}
