package com.pockt48.lrc_to_cc_video.ui.gallery

import android.net.Uri
import android.text.format.Formatter
import android.widget.MediaController
import android.widget.VideoView
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.timestamp
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun ExportResultScreen(
    uri: String,
    model: GalleryViewModel,
    onBack: () -> Unit,
    @StringRes returnLabel: Int = R.string.workspace_home,
    startPlayback: Boolean = false,
) {
    val uiState by model.result.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, uri, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.observeResult(uri) }
    }
    var preview by rememberSaveable(uri) { mutableStateOf(startPlayback) }
    val details = if (uiState.uri == uri) uiState.details else VideoDetails.Loading
    val context = LocalContext.current
    var shareError by remember(uri) { mutableStateOf(false) }
    WorkspaceScaffold(
        title = stringResource(R.string.workspace_result_title),
        onBack = onBack,
        bottomBar = {
            WorkspaceFooter {
                if (details is VideoDetails.Ready) {
                    WorkspacePrimaryButton(stringResource(R.string.studio_share_video),
                        { shareError = !openVideo(context, details.video, share = true) }, Modifier.fillMaxWidth())
                } else {
                    WorkspacePrimaryButton(stringResource(returnLabel), onBack, Modifier.fillMaxWidth())
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                    .padding(vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                if (shareError) WorkspaceMessage(stringResource(R.string.workspace_video_action_failed), error = true)
                when (details) {
                    VideoDetails.Loading -> {
                        WorkspaceMessage(stringResource(R.string.workspace_checking_video))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    VideoDetails.Missing -> WorkspaceMessage(stringResource(R.string.workspace_video_missing), error = true)
                    VideoDetails.Unavailable -> {
                        WorkspaceMessage(stringResource(R.string.workspace_video_unavailable), error = true)
                        OutlinedButton(onClick = { model.load(uri) }) { Text(stringResource(R.string.workspace_check_again)) }
                    }
                    is VideoDetails.Ready -> ResultDetails(details.video, model, preview) { preview = it }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultDetails(video: GalleryVideo, model: GalleryViewModel, preview: Boolean, onPreview: (Boolean) -> Unit) {
    val context = LocalContext.current
    var actionError by remember(video.uri) { mutableStateOf(false) }
    var showGuide by rememberSaveable(video.uri) { mutableStateOf(false) }

    Text(stringResource(R.string.editor_saved), style = MaterialTheme.typography.headlineMedium)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (preview) {
            GalleryPlayback(video, onError = { onPreview(false); actionError = true })
        } else {
            VideoThumbnail(video, model)
        }
    }
    Text(video.name, style = MaterialTheme.typography.titleMedium)
    WorkspaceMessage(videoSpecs(video))
    if (video.folder.isNotBlank()) {
        WorkspaceMessage(stringResource(R.string.workspace_video_location, video.folder))
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
        verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
    ) {
        OutlinedButton(onClick = { onPreview(!preview); actionError = false }) {
            Text(stringResource(if (preview) R.string.workspace_close_video else R.string.workspace_watch_video))
        }
        OutlinedButton(onClick = { actionError = !openVideo(context, video, share = false) }) {
            Text(stringResource(R.string.workspace_external_video))
        }
    }
    TextButton(onClick = { showGuide = true }) { Text(stringResource(R.string.workspace_edit_guide)) }
    if (actionError) WorkspaceMessage(stringResource(R.string.workspace_video_action_failed), error = true)
    if (showGuide) {
        AlertDialog(
            onDismissRequest = { showGuide = false },
            title = { Text(stringResource(R.string.workspace_edit_guide)) },
            text = { Text(stringResource(R.string.workspace_edit_steps)) },
            confirmButton = {
                TextButton(onClick = { showGuide = false }) { Text(stringResource(R.string.editor_close)) }
            },
        )
    }
}

@Composable
internal fun videoSpecs(video: GalleryVideo): String {
    val context = LocalContext.current
    return listOfNotNull(
        video.durationMs.takeIf { it > 0 }?.let { timestamp(it) },
        video.width.takeIf { it > 0 && video.height > 0 }?.let { "${it}×${video.height}" },
        video.sizeBytes.takeIf { it > 0 }?.let { Formatter.formatFileSize(context, it) },
    ).joinToString(" · ")
}

@Composable
private fun GalleryPlayback(video: GalleryVideo, onError: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var player by remember { mutableStateOf<VideoView?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player?.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val ratio = video.aspectRatio
    AndroidView(
        modifier = Modifier.widthIn(max = 300.dp * ratio).fillMaxWidth().aspectRatio(ratio),
        factory = { context ->
            VideoView(context).apply {
                setMediaController(MediaController(context))
                setOnErrorListener { _, _, _ -> onError(); true }
                setVideoURI(Uri.parse(video.uri))
                start()
            }.also { player = it }
        },
        onReset = null,
        onRelease = { it.setMediaController(null); it.stopPlayback(); player = null },
        update = {},
    )
}
