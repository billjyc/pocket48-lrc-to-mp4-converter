package com.pockt48.lrc_to_cc_video.ui.gallery

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ExportHistoryScreen(
    model: GalleryViewModel,
    onOpen: (GalleryVideo) -> Unit,
    navigation: @Composable () -> Unit,
    onStart: () -> Unit,
) {
    val state by model.history.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.observeHistory() }
    }
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<GalleryVideo?>(null) }
    var shareError by remember { mutableStateOf(false) }
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_nav_history),
        bottomBar = navigation,
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            LazyColumn(
                contentPadding = PaddingValues(horizontal = inset, vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.loading && state.videos.isEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (state.error != null) item {
                    val message = when (state.error) {
                        HistoryError.Refresh -> R.string.workspace_history_error
                        HistoryError.Missing -> R.string.workspace_video_missing
                        else -> R.string.workspace_delete_error
                    }
                    WorkspaceMessage(stringResource(message), error = true)
                    TextButton(onClick = model::refreshHistory) {
                        Text(stringResource(R.string.workspace_check_again))
                    }
                }
                if (shareError) item {
                    WorkspaceMessage(stringResource(R.string.workspace_video_action_failed), error = true)
                }
                if (!state.loading && state.error == null && state.videos.isEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
                        Text(stringResource(R.string.workspace_history_empty), style = MaterialTheme.typography.headlineSmall)
                        WorkspaceMessage(stringResource(R.string.workspace_history_empty_hint))
                        TextButton(onClick = onStart) { Text(stringResource(R.string.workspace_nav_home)) }
                    }
                }
                items(state.videos, key = GalleryVideo::uri) { video ->
                    HistoryVideo(
                        video,
                        model,
                        deleting = state.deletingUri == video.uri,
                        onOpen = { onOpen(video) },
                        onShare = {
                            shareError = !openVideo(context, video, share = true)
                            if (shareError) model.refreshHistory()
                        },
                        onDelete = { pendingDelete = video },
                    )
                    HorizontalDivider(Modifier.padding(top = WorkspaceSpacing.medium))
                }
            }
        }
    }
    pendingDelete?.let { video ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.workspace_delete_confirm)) },
            text = {
                Column {
                    Text(stringResource(R.string.workspace_delete_prompt, video.name))
                    TextButton(onClick = {
                        pendingDelete = null
                        model.removeVideo(video.uri, deleteFile = false)
                    }) { Text(stringResource(R.string.workspace_hide_video)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(android.R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    model.removeVideo(video.uri, deleteFile = true)
                }) { Text(stringResource(R.string.workspace_delete_video)) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryVideo(
    video: GalleryVideo, model: GalleryViewModel, deleting: Boolean,
    onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
        VideoThumbnail(video, model)
        Text(video.name, style = MaterialTheme.typography.titleMedium)
        WorkspaceMessage(DateUtils.formatDateTime(context, video.createdAtMs,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME))
        WorkspaceMessage(videoSpecs(video))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
            TextButton(onClick = onOpen, enabled = !deleting) { Text(stringResource(R.string.editor_play)) }
            TextButton(onClick = onShare, enabled = !deleting) { Text(stringResource(R.string.editor_share)) }
            TextButton(onClick = onDelete, enabled = !deleting) { Text(stringResource(R.string.workspace_history_manage)) }
        }
    }
}

@Composable
internal fun VideoThumbnail(video: GalleryVideo, model: GalleryViewModel) {
    val uri = video.uri
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, uri, model) {
        value = model.thumbnail(uri)?.let { bytes ->
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        }
    }
    Surface(
        modifier = Modifier.widthIn(max = minOf(360.dp, 270.dp * video.aspectRatio)).fillMaxWidth().aspectRatio(video.aspectRatio),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        val image = thumbnail
        if (image == null) {
            Box(contentAlignment = Alignment.Center) { Text(stringResource(R.string.workspace_video_format)) }
        } else {
            Image(image, null, contentScale = ContentScale.Fit)
        }
    }
}
