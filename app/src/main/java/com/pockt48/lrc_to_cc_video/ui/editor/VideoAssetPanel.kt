package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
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
    val pane = videoPane(state)
    val download = state.replayDownload
    val error = state.videoError ?: state.replayError
    MediaPanelBody(pane) {
        when (pane) {
            VideoPane.Importing -> {
                val copy = state.videoProgress as? ImportVideoProgress.Copying
                val fraction = copy?.totalBytes?.takeIf { it > 0 }?.let {
                    (copy.copiedBytes.toFloat() / it).coerceIn(0f, 1f)
                }
                MediaInfoRow {
                    MediaLabel(stringResource(if (copy == null) R.string.video_inspecting else R.string.video_copying_title), true)
                    if (fraction != null) MediaLabel("${(fraction * 100).toInt()}%")
                }
                MediaProgress(fraction)
                MediaInfoRow {
                    if (copy == null) MediaLabel(stringResource(R.string.video_inspecting_hint))
                    else MediaLabel(formatByteSize(copy.copiedBytes) + " / " + formatByteSize(copy.totalBytes))
                }
                MediaInfoRow {
                    MediaAction(stringResource(if (copy != null) R.string.video_copy_cancel else android.R.string.cancel),
                        "video-import-cancel") { onEvent(EditorUiEvent.CancelVideoImport) }
                }
            }
            VideoPane.Downloading -> {
                val working = download as ReplayDownloadState.Working
                val progress = working.progress
                val fraction = when (progress.stage) {
                    ReplayDownloadStage.Downloading -> progress.fraction
                    ReplayDownloadStage.Remuxing -> progress.totalMediaUs.takeIf { it > 0L }?.let {
                        (progress.processedMediaUs.toFloat() / it).coerceIn(0f, 1f)
                    }
                    else -> null
                }
                MediaInfoRow {
                    MediaLabel(replayStageLabel(progress), true)
                    if (fraction != null) MediaLabel("${(fraction * 100).toInt()}%")
                }
                MediaProgress(fraction)
                MediaInfoRow { MediaLabel(replayProgressDetail(progress)) }
                MediaInfoRow {
                    val label = if (working.cancelling) R.string.video_download_cancelling else R.string.video_download_cancel
                    MediaAction(stringResource(label), "video-download-cancel", !working.cancelling) {
                        onEvent(EditorUiEvent.CancelReplayDownload)
                    }
                    ReplayTaskAction(onOpenTaskDetail)
                }
            }
            VideoPane.Resolving -> {
                MediaInfoRow { MediaLabel(stringResource(R.string.video_resolving_replay), true) }
                MediaProgress(null)
            }
            VideoPane.Interrupted, VideoPane.DownloadError -> {
                val interrupted = pane == VideoPane.Interrupted
                val title = when (download) {
                    is ReplayDownloadState.Interrupted -> R.string.video_download_interrupted
                    is ReplayDownloadState.Cancelled -> R.string.video_download_cancelled
                    else -> R.string.video_download_failed
                }
                val hint = if (interrupted) {
                    stringResource(when (state.replayResume) {
                        ReplayResumeState.Available -> R.string.video_download_interrupted_hint
                        is ReplayResumeState.NeedsReparse -> R.string.d3_replay_resume_unavailable
                        else -> R.string.d3_replay_resume_checking
                    })
                } else (download as? ReplayDownloadState.Failed)?.message
                MediaInfoRow { MediaLabel(stringResource(title), true) }
                (error ?: hint)?.let { MediaInfoRow { MediaLabel(it, error = error != null) } }
                MediaInfoRow {
                    when {
                        !interrupted -> MediaAction(stringResource(R.string.video_download_retry), "video-retry", primary = true) {
                            onEvent(EditorUiEvent.ResolveReplayVideo)
                        }
                        state.replayResume == ReplayResumeState.Available ->
                            MediaAction(stringResource(R.string.video_download_resume), "video-resume", primary = true) {
                                onEvent(EditorUiEvent.ResumeReplayDownload)
                            }
                        state.replayResume is ReplayResumeState.NeedsReparse ->
                            MediaAction(stringResource(R.string.d3_replay_redownload), "video-redownload", primary = true) {
                                onEvent(EditorUiEvent.RedownloadReplay)
                            }
                    }
                    ReplayTaskAction(onOpenTaskDetail)
                    MediaAction(stringResource(R.string.video_download_dismiss), "video-dismiss") {
                        onEvent(EditorUiEvent.DismissReplayResult)
                    }
                }
                if (state.video == null) MediaInfoRow { PickLocalVideo(onEvent) }
            }
            VideoPane.Asset -> VideoSummary(state, requireNotNull(state.video), loadThumbnail, onEvent, onAdjustRange)
            VideoPane.Replay, VideoPane.Pick -> Column(Modifier.testTag("video-empty-state"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val info = state.replayInfo
                MediaInfoRow {
                    MediaLabel(info?.displayName ?: stringResource(R.string.video_empty_title), title = true)
                    if (info != null && info.startedAtMs > 0L) {
                        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(info.startedAtMs))
                        MediaLabel(stringResource(R.string.video_replay_started, time))
                    }
                }
                MediaInfoRow {
                    MediaLabel(error ?: stringResource(R.string.video_import_privacy), error = error != null)
                }
                if (pane == VideoPane.Replay) {
                    MediaInfoRow {
                        val label = when {
                            state.replayError != null -> R.string.media_retry_link
                            info == null -> R.string.video_download_replay_action
                            else -> R.string.video_download_replay
                        }
                        MediaAction(stringResource(label), "video-download-replay", primary = true) {
                            onEvent(EditorUiEvent.ResolveReplayVideo)
                        }
                    }
                }
                MediaInfoRow { PickLocalVideo(onEvent, primary = pane == VideoPane.Pick) }
            }
        }
    }
    state.replaySource?.let { source ->
        ReplayDownloadConfirmDialog(
            title = source.displayName,
            redownload = state.replayRedownload,
            onConfirm = { onEvent(EditorUiEvent.ConfirmReplayDownload) },
            onDismiss = { onEvent(EditorUiEvent.DismissReplayConfirm) },
        )
    }
}

@Composable
private fun PickLocalVideo(onEvent: (EditorUiEvent) -> Unit, primary: Boolean = false) {
    MediaAction(stringResource(R.string.video_pick_local_action), "video-pick-local", primary = primary) {
        onEvent(EditorUiEvent.PickVideo)
    }
}

@Composable
private fun ReplayTaskAction(onOpenTaskDetail: (() -> Unit)?) {
    if (onOpenTaskDetail != null) {
        MediaAction(stringResource(R.string.d3_replay_task_detail), "video.replay-task-detail", onClick = onOpenTaskDetail)
    }
}

@Composable
internal fun MediaProgress(fraction: Float?) {
    if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun VideoSummary(
    state: EditorUiState,
    asset: VideoAsset,
    loadThumbnail: suspend (String, Int) -> ByteArray?,
    onEvent: (EditorUiEvent) -> Unit,
    onAdjustRange: () -> Unit,
) {
    val metadata = asset.metadata
    val error = state.videoError ?: state.replayError
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("video-asset-card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VideoThumbnail(asset.id, metadata.displayName, asset.available, loadThumbnail)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        metadata.displayName.ifBlank { stringResource(R.string.video_import_title) },
                        style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    MediaLabel("${metadata.displayWidth}×${metadata.displayHeight} · ${durationText(metadata.durationUs)} · " +
                        formatByteSize(metadata.sizeBytes))
                }
            }
            MediaInfoRow {
                if (!asset.available) MediaLabel(stringResource(R.string.video_unavailable), error = true)
                VideoAttribute(stringResource(if (metadata.hasAudio) R.string.video_chip_audio else R.string.video_chip_no_audio))
                VideoAttribute(stringResource(if (metadata.hdr) R.string.video_chip_hdr else R.string.video_chip_sdr))
                metadata.frameRate?.let { VideoAttribute(stringResource(R.string.video_chip_fps, it.toInt())) }
            }
            when {
                error != null -> MediaLabel(error, error = true)
                !asset.available -> MediaLabel(stringResource(R.string.video_unavailable_reason), error = true)
                state.videoRangeConflict -> MediaLabel(stringResource(R.string.video_range_conflict_title), error = true)
                !metadata.supportedForComposition -> MediaLabel(stringResource(R.string.video_format_pending_title), error = true)
                !metadata.hasAudio -> MediaLabel(stringResource(R.string.video_audio_missing))
                else -> MediaLabel(stringResource(
                    if (asset.access is VideoAssetAccess.File) R.string.video_ready_file else R.string.video_ready_uri,
                ))
            }
        }
    }
    if (!asset.available || state.videoRangeConflict) MediaInfoRow {
        if (!asset.available) {
            MediaAction(stringResource(R.string.video_reauthorize), "video-reauthorize", primary = true) {
                onEvent(EditorUiEvent.ReauthorizeVideo)
            }
        }
        if (state.videoRangeConflict) {
            MediaAction(stringResource(R.string.video_range_adjust), "video-adjust-range", primary = true, onClick = onAdjustRange)
        }
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = { onEvent(EditorUiEvent.ReplaceVideo) },
                modifier = Modifier.testTag("video-replace"),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) { Text(stringResource(R.string.video_replace)) }
            if (state.document?.comments?.isEmpty() != true) {
                MediaAction(stringResource(R.string.video_remove), "video-remove") { onEvent(EditorUiEvent.RemoveVideo) }
            }
        }
        if (asset.available) {
            val keep = metadata.hasAudio && state.style.videoKeepAudio
            Row(
                Modifier.height(48.dp).toggleable(keep, enabled = metadata.hasAudio, role = Role.Switch) {
                    onEvent(EditorUiEvent.StyleChanged(state.style.copy(videoKeepAudio = it)))
                },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MediaLabel(stringResource(R.string.video_audio_keep))
                Switch(checked = keep, onCheckedChange = null, enabled = metadata.hasAudio)
            }
        }
    }
}

@Composable
private fun VideoAttribute(label: String) {
    Text(
        label,
        Modifier.background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
            android.util.Log.w("VideoAssetPanel", "Thumbnail unavailable", error)
            null
        }
    }
    val description = stringResource(R.string.video_thumbnail, displayName)
    Box(
        Modifier.width(80.dp).height(45.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surface),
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
