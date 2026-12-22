package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 视频工具面板：空态、导入中、素材卡、失效、区间越界与格式待验证。
 * 仅渲染 [EditorUiState] 并派发事件，不执行文件读写或媒体处理。
 */
@Composable
internal fun VideoAssetPanel(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    loadThumbnail: suspend (String, Int) -> ByteArray?,
    onAdjustRange: () -> Unit,
    onOpenTaskDetail: (() -> Unit)? = null,
) {
    val asset = state.video
    val download = state.replayDownload
    when {
        state.videoLoading -> VideoImportCard(state.videoProgress) { onEvent(EditorUiEvent.CancelVideoImport) }
        download is ReplayDownloadState.Working -> ReplayDownloadCard(download) {
            onEvent(EditorUiEvent.CancelReplayDownload)
        }
        state.replayResolving -> ReplayResolvingCard()
        asset == null -> {
            val info = state.replayInfo
            if (info != null) {
                ReplayInfoCard(
                    info = info,
                    onDownload = { onEvent(EditorUiEvent.ResolveReplayVideo) },
                    onPick = { onEvent(EditorUiEvent.PickVideo) },
                )
            } else {
                VideoEmptyCard(
                    downloadEnabled = state.replayDownloadable,
                    commentCount = state.document?.comments?.size ?: 0,
                    onPick = { onEvent(EditorUiEvent.PickVideo) },
                    onDownload = { onEvent(EditorUiEvent.ResolveReplayVideo) },
                )
            }
            when (download) {
                is ReplayDownloadState.Failed -> ReplayResultCard(
                    title = stringResource(R.string.video_download_failed),
                    message = download.message,
                    onRetry = { onEvent(EditorUiEvent.ResolveReplayVideo) },
                    onDismiss = { onEvent(EditorUiEvent.DismissReplayResult) },
                )
                is ReplayDownloadState.Cancelled -> ReplayResultCard(
                    title = stringResource(R.string.video_download_cancelled),
                    message = null,
                    onRetry = { onEvent(EditorUiEvent.ResolveReplayVideo) },
                    onDismiss = { onEvent(EditorUiEvent.DismissReplayResult) },
                )
                is ReplayDownloadState.Interrupted -> when (state.replayResume) {
                    ReplayResumeState.Available -> ReplayResultCard(
                        title = stringResource(R.string.video_download_interrupted),
                        message = stringResource(R.string.video_download_interrupted_hint),
                        retryLabel = stringResource(R.string.video_download_resume),
                        onRetry = { onEvent(EditorUiEvent.ResumeReplayDownload) },
                        onDismiss = { onEvent(EditorUiEvent.DismissReplayResult) },
                    )
                    is ReplayResumeState.NeedsReparse -> ReplayResultCard(
                        title = stringResource(R.string.video_download_interrupted),
                        message = stringResource(R.string.d3_replay_resume_unavailable),
                        retryLabel = stringResource(R.string.d3_replay_redownload),
                        onRetry = { onEvent(EditorUiEvent.RedownloadReplay) },
                        onDismiss = { onEvent(EditorUiEvent.DismissReplayResult) },
                    )
                    ReplayResumeState.Checking, ReplayResumeState.None -> ReplayResultCard(
                        title = stringResource(R.string.video_download_interrupted),
                        message = stringResource(R.string.d3_replay_resume_checking),
                        onRetry = null,
                        onDismiss = { onEvent(EditorUiEvent.DismissReplayResult) },
                    )
                }
                else -> Unit
            }
        }
        else -> {
            val canRemove = state.document?.comments?.isEmpty() != true
            Text(stringResource(R.string.video_current_material), style = MaterialTheme.typography.titleMedium)
            VideoCard(asset, loadThumbnail)
            if (asset.available) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = { onEvent(EditorUiEvent.ReplaceVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_replace)) }
                    if (canRemove) OutlinedButton(
                        onClick = { onEvent(EditorUiEvent.RemoveVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_remove), color = MaterialTheme.colorScheme.error) }
                }
                if (canRemove) WorkspaceMessage(stringResource(R.string.video_remove_hint))
                VideoDisplayControls(state.style, asset.metadata.hasAudio, onEvent)
            } else {
                WorkspaceMessage(stringResource(R.string.video_unavailable_reason), error = true)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { onEvent(EditorUiEvent.ReauthorizeVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_reauthorize)) }
                    if (canRemove) OutlinedButton(
                        onClick = { onEvent(EditorUiEvent.RemoveVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_remove), color = MaterialTheme.colorScheme.error) }
                }
                WorkspaceMessage(stringResource(R.string.video_reauthorize_hint))
            }
            if (state.videoRangeConflict) VideoRangeBanner(onAdjustRange)
            if (asset.available && !asset.metadata.supportedForComposition) VideoFormatBanner()
        }
    }
    if (onOpenTaskDetail != null && state.replayDownload !is ReplayDownloadState.Idle) {
        TextButton(
            onClick = onOpenTaskDetail,
            modifier = Modifier.testTag("video.replay-task-detail"),
        ) { Text(stringResource(R.string.d3_replay_task_detail)) }
    }
    state.videoError?.let { WorkspaceMessage(it, error = true) }
    state.replayError?.let { WorkspaceMessage(it, error = true) }
    state.replaySource?.let { source ->
        ReplayDownloadConfirmDialog(
            title = source.displayName,
            redownload = state.replayRedownload,
            onConfirm = { onEvent(EditorUiEvent.ConfirmReplayDownload) },
            onDismiss = { onEvent(EditorUiEvent.DismissReplayConfirm) },
        )
    }
}

/** 画面适配与原声：只改样式，不改素材本身。视频区域直接在画布中选中调整。 */
@Composable
private fun VideoDisplayControls(
    style: VideoStyle,
    hasAudio: Boolean,
    onEvent: (EditorUiEvent) -> Unit,
) {
    // 画面适配/裁剪统一在「画面」面板与画布选中条维护，视频面板只保留素材与原声操作。
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
            value = style.videoKeepAudio, enabled = hasAudio, role = Role.Switch,
            onValueChange = { onEvent(EditorUiEvent.StyleChanged(style.copy(videoKeepAudio = it))) },
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.video_audio_keep))
            if (!hasAudio) WorkspaceMessage(stringResource(R.string.video_audio_missing))
        }
        Switch(checked = style.videoKeepAudio && hasAudio, onCheckedChange = null, enabled = hasAudio)
    }
}

@Composable
private fun ReplayInfoCard(info: ReplayMediaSource, onDownload: () -> Unit, onPick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 封面地址尚未接入（getLiveOne 封面字段待实测），先用占位块。
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                WorkspaceGlyph(Glyph.Video, null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                info.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (info.startedAtMs > 0L) {
                Text(
                    stringResource(R.string.video_replay_started, formatReplayStart(info.startedAtMs)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_download_replay)) }
            OutlinedButton(
                onClick = onPick,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_replay_pick_local)) }
            Text(
                stringResource(R.string.video_import_privacy),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun formatReplayStart(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(millis))

@Composable
private fun VideoEmptyCard(downloadEnabled: Boolean, commentCount: Int, onPick: () -> Unit, onDownload: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("video-empty-state"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.video_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            if (commentCount > 0) stringResource(R.string.video_empty_danmu_hint, commentCount)
            else stringResource(R.string.video_import_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (downloadEnabled) {
            Button(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("video-download-replay"),
                shape = MaterialTheme.shapes.medium,
            ) {
                WorkspaceGlyph(Glyph.Download, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.video_download_replay_action))
            }
            OutlinedButton(
                onClick = onPick,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("video-pick-local"),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_pick_local_action)) }
            Text(
                stringResource(R.string.video_download_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Button(
                onClick = onPick,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("video-pick-local"),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_pick_local_action)) }
        }
        Text(
            stringResource(R.string.video_import_privacy),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReplayResolvingCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 3.dp)
            Text(stringResource(R.string.video_resolving_replay), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ReplayDownloadCard(working: ReplayDownloadState.Working, onCancel: () -> Unit) {
    val progress = working.progress
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 3.dp)
                Text(
                    stringResource(
                        if (working.cancelling) R.string.video_download_cancelling
                        else R.string.video_download_replay,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text(replayStageLabel(progress), style = MaterialTheme.typography.bodyMedium)
            val fraction = when (progress.stage) {
                ReplayDownloadStage.Downloading -> progress.fraction
                ReplayDownloadStage.Remuxing -> progress.totalMediaUs.takeIf { it > 0L }?.let {
                    (progress.processedMediaUs.toFloat() / it).coerceIn(0f, 1f)
                }
                else -> null
            }
            if (fraction != null) {
                Box(
                    Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (progress.downloadedBytes > 0L || progress.totalBytes != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        replayProgressDetail(progress),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (fraction != null) {
                        Text(
                            "${(fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onCancel,
                enabled = !working.cancelling,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_download_cancel)) }
        }
    }
}

@Composable
private fun ReplayResultCard(
    title: String,
    message: String?,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit,
    retryLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = scheme.errorContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onErrorContainer)
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onErrorContainer) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRetry != null) {
                    OutlinedButton(onClick = onRetry, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                        Text(retryLabel ?: stringResource(R.string.video_download_retry))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.video_download_dismiss)) }
            }
        }
    }
}

@Composable
private fun ReplayDownloadConfirmDialog(
    title: String,
    redownload: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (redownload) R.string.d3_replay_redownload_title
                    else R.string.video_download_confirm_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        if (redownload) R.string.d3_replay_redownload_message
                        else R.string.video_download_confirm_hint,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag(if (redownload) "replay.redownload.confirm" else "replay.download.confirm"),
            ) {
                Text(
                    stringResource(
                        if (redownload) R.string.d3_replay_redownload_confirm
                        else R.string.video_download_start,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun replayStageLabel(progress: ReplayDownloadProgress): String = when (progress.stage) {
    ReplayDownloadStage.Preparing -> stringResource(R.string.video_download_stage_preparing)
    ReplayDownloadStage.Downloading -> if (progress.segmentCount > 0) {
        stringResource(
            R.string.video_download_stage_downloading,
            progress.completedSegments,
            progress.segmentCount,
        )
    } else {
        stringResource(R.string.video_download_stage_preparing)
    }
    ReplayDownloadStage.Assembling -> stringResource(R.string.video_download_stage_assembling)
    ReplayDownloadStage.Remuxing -> stringResource(R.string.video_download_stage_remuxing)
    ReplayDownloadStage.Verifying -> stringResource(R.string.video_download_stage_verifying)
    ReplayDownloadStage.Publishing -> stringResource(R.string.video_download_stage_publishing)
}

@Composable
private fun replayProgressDetail(progress: ReplayDownloadProgress): String {
    val downloaded = formatByteSize(progress.downloadedBytes)
    val total = progress.totalBytes
    return if (total != null && total > 0L) {
        val totalLabel = if (progress.totalBytesEstimated) {
            stringResource(R.string.video_download_estimated_size, formatByteSize(total))
        } else {
            formatByteSize(total)
        }
        "$downloaded / $totalLabel"
    } else {
        stringResource(R.string.video_download_progress_unknown, downloaded)
    }
}

@Composable
private fun VideoImportCard(progress: ImportVideoProgress?, onCancel: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 3.dp)
                Text(
                    stringResource(
                        if (progress is ImportVideoProgress.Copying) R.string.video_copying_title
                        else R.string.video_inspecting,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (progress is ImportVideoProgress.Copying) VideoCopyProgress(progress, onCancel)
            else WorkspaceMessage(stringResource(R.string.video_inspecting_hint))
        }
    }
}

@Composable
private fun VideoCopyProgress(progress: ImportVideoProgress.Copying, onCancel: () -> Unit) {
    val fraction = if (progress.totalBytes > 0) {
        (progress.copiedBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
    } else 0f
    WorkspaceMessage(stringResource(R.string.video_copying_hint))
    Box(
        Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${formatByteSize(progress.copiedBytes)} / ${formatByteSize(progress.totalBytes)}",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    WorkspaceMessage(stringResource(R.string.video_copy_cleanup))
    OutlinedButton(
        onClick = onCancel,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
    ) { Text(stringResource(R.string.video_copy_cancel)) }
}

@Composable
private fun VideoCard(asset: VideoAsset, loadThumbnail: suspend (String, Int) -> ByteArray?) {
    val metadata = asset.metadata
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VideoThumbnail(asset.id, metadata.displayName, asset.available, loadThumbnail)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        metadata.displayName.ifBlank { stringResource(R.string.video_import_title) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${metadata.displayWidth}×${metadata.displayHeight} · ${durationText(metadata.durationUs)} · " +
                            formatByteSize(metadata.sizeBytes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (asset.available) {
                    if (metadata.hasAudio) {
                        VideoChip(
                            stringResource(R.string.video_chip_audio),
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        VideoChip(
                            stringResource(R.string.video_chip_no_audio),
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (metadata.hdr) {
                        VideoChip(
                            stringResource(R.string.video_chip_hdr),
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.secondary,
                        )
                    } else {
                        VideoChip(
                            stringResource(R.string.video_chip_sdr),
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    metadata.frameRate?.let { rate ->
                        VideoChip(
                            // VFR 素材只能估算帧率，文案明确标注。
                            stringResource(R.string.video_chip_fps, rate.toInt()),
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                } else {
                    VideoChip(
                        stringResource(R.string.video_unavailable),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            if (asset.available) {
                Text(
                    stringResource(
                        if (asset.access is VideoAssetAccess.File) R.string.video_ready_file
                        else R.string.video_ready_uri,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VideoChip(label: String, container: Color, content: Color) {
    Surface(shape = MaterialTheme.shapes.small, color = container) {
        Text(
            label,
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = content,
        )
    }
}

@Composable
private fun VideoThumbnail(
    assetId: String,
    displayName: String,
    available: Boolean,
    load: suspend (String, Int) -> ByteArray?,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, assetId, available) {
        value = if (!available) null else try {
            withContext(Dispatchers.IO) {
                load(assetId, THUMBNAIL_SIDE)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            null
        }
    }
    val description = stringResource(R.string.video_thumbnail, displayName)
    Box(
        Modifier.width(96.dp).height(54.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = description,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            WorkspaceGlyph(Glyph.Video, description, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VideoRangeBanner(onAdjust: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = scheme.errorContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.video_range_conflict_title),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onErrorContainer,
            )
            Text(
                stringResource(R.string.video_range_conflict_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onErrorContainer,
            )
            TextButton(onClick = onAdjust, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.video_range_adjust), color = scheme.error)
            }
        }
    }
}

@Composable
private fun VideoFormatBanner() {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = scheme.secondaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.video_format_pending_title),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSecondaryContainer,
            )
            Text(
                stringResource(R.string.video_format_pending_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSecondaryContainer,
            )
        }
    }
}

private fun durationText(durationUs: Long): String {
    val totalSeconds = (durationUs / 1_000_000).coerceAtLeast(0)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private const val THUMBNAIL_SIDE = 320

/**
 * 视频区域异常提示：仅在区域可见宽或高过小时出现。
 *
 * 历史手势调试遗留的极窄区域会让画面只露出一条边、颜色单一，容易被误判为渲染或旋转缺陷。
 * 这里只做提示，不修改用户配置；用户可恢复全画面，也可选择保留当前自定义区域。
 */
@Composable
internal fun VideoRegionWarning(style: VideoStyle, onRestore: () -> Unit) {
    val degenerate = style.videoRegion.videoRegionLooksDegenerate
    var dismissed by remember(degenerate) { mutableStateOf(false) }
    if (!degenerate || dismissed) return
    Column(Modifier.fillMaxWidth().testTag("video-region-warning"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.video_region_degenerate_warning),
            style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRestore, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.workbench_region_full))
            }
            TextButton(onClick = { dismissed = true }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.video_region_keep))
            }
        }
    }
}

/** 恢复全画面：区域与适配模式一起复位，作为异常区域的统一修复动作。 */
internal fun onRestoreFullFrame(style: VideoStyle, onEvent: (EditorUiEvent) -> Unit) {
    onEvent(EditorUiEvent.StyleChanged(style.copy(videoRegion = NormalizedRect.Full, videoFitMode = VideoFitMode.Fit)))
}
