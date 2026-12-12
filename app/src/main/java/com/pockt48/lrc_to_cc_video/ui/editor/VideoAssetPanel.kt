package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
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
    onEditVideoRegion: () -> Unit,
) {
    val asset = state.video
    when {
        state.videoLoading -> VideoImportCard(state.videoProgress) { onEvent(EditorUiEvent.CancelVideoImport) }
        asset == null -> VideoEmptyCard { onEvent(EditorUiEvent.PickVideo) }
        else -> {
            VideoCard(asset, loadThumbnail)
            if (asset.available) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = { onEvent(EditorUiEvent.ReplaceVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_replace)) }
                    OutlinedButton(
                        onClick = { onEvent(EditorUiEvent.RemoveVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_remove), color = MaterialTheme.colorScheme.error) }
                }
                WorkspaceMessage(stringResource(R.string.video_remove_hint))
                VideoDisplayControls(state.style, asset.metadata.hasAudio, onEvent, onEditVideoRegion)
            } else {
                WorkspaceMessage(stringResource(R.string.video_unavailable_reason), error = true)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { onEvent(EditorUiEvent.ReauthorizeVideo) },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.video_reauthorize)) }
                    OutlinedButton(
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
    state.videoError?.let { WorkspaceMessage(it, error = true) }
}

/** 画面适配、原声与区域入口：只改样式，不改素材本身。 */
@Composable
private fun VideoDisplayControls(
    style: VideoStyle,
    hasAudio: Boolean,
    onEvent: (EditorUiEvent) -> Unit,
    onEditRegion: () -> Unit,
) {
    Choices(
        R.string.video_fit_title,
        listOf(VideoFitMode.Fit, VideoFitMode.Crop),
        style.videoFitMode,
        {
            stringResource(if (it == VideoFitMode.Fit) R.string.video_fit_contain else R.string.video_fit_cover)
        },
    ) { onEvent(EditorUiEvent.StyleChanged(style.copy(videoFitMode = it))) }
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
    OutlinedButton(
        onClick = onEditRegion,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
    ) { Text(stringResource(R.string.video_region_entry)) }
}

@Composable
private fun VideoEmptyCard(onPick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WorkspaceGlyph(Glyph.Video, null, Modifier.size(32.dp), MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.video_import_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.video_import_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onPick,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.video_pick)) }
            Text(
                stringResource(R.string.video_import_privacy),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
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
