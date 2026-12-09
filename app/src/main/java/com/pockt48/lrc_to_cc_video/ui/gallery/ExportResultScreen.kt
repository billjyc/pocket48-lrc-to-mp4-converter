package com.pockt48.lrc_to_cc_video.ui.gallery

import android.net.Uri
import android.text.format.Formatter
import android.widget.MediaController
import android.widget.VideoView
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.settings.BackgroundGuide
import com.pockt48.lrc_to_cc_video.ui.settings.GuideMode
import com.pockt48.lrc_to_cc_video.ui.editor.timestamp
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun ExportResultScreen(
    uri: String,
    model: GalleryViewModel,
    onBack: () -> Unit,
    @StringRes returnLabel: Int = R.string.workspace_home,
    startPlayback: Boolean = false,
    background: ExportBackground? = null,
    onContinue: () -> Unit = onBack,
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
    val menuLabel = stringResource(R.string.template_more)
    var menu by remember(uri) { mutableStateOf(false) }
    var showFilename by rememberSaveable(uri) { mutableStateOf(false) }
    WorkspaceScaffold(
        title = stringResource(if (startPlayback) R.string.phase8_work_details else R.string.workspace_result_title),
        onBack = onBack,
        actions = {
            if (details is VideoDetails.Ready) Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.semantics {
                    contentDescription = menuLabel
                }) { Text("⋯") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.workspace_external_video)) }, onClick = {
                        menu = false
                        shareError = !openVideo(context, details.video, share = false)
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.phase8_original_filename)) }, onClick = {
                        menu = false
                        showFilename = true
                    })
                }
            }
        },
        bottomBar = {
            WorkspaceFooter {
                if (details is VideoDetails.Ready) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onContinue, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(stringResource(if (startPlayback) returnLabel else R.string.phase8_resume_creation))
                        }
                        WorkspacePrimaryButton(stringResource(R.string.studio_share_video),
                            { shareError = !openVideo(context, details.video, share = true) }, Modifier.weight(1f))
                    }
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
                    is VideoDetails.Ready -> ResultDetails(details.video, model, preview, !startPlayback, background) { preview = it }
                }
            }
        }
    }
    if (showFilename && details is VideoDetails.Ready) AlertDialog(
        onDismissRequest = { showFilename = false },
        title = { Text(stringResource(R.string.phase8_original_filename)) },
        text = { Text(details.video.name) },
        confirmButton = { TextButton(onClick = { showFilename = false }) { Text(stringResource(R.string.editor_close)) } },
    )
}

@Composable
private fun ResultDetails(
    video: GalleryVideo,
    model: GalleryViewModel,
    preview: Boolean,
    newlyExported: Boolean,
    background: ExportBackground?,
    onPreview: (Boolean) -> Unit,
) {
    var actionError by remember(video.uri) { mutableStateOf(false) }
    var showGuide by rememberSaveable(video.uri) { mutableStateOf(false) }
    if (newlyExported) Text(stringResource(R.string.editor_saved), style = MaterialTheme.typography.headlineSmall)
    if (video.folder.isNotBlank()) WorkspaceMessage(stringResource(R.string.workspace_video_location, video.folder))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (preview) GalleryPlayback(video, onError = { onPreview(false); actionError = true })
        else {
            VideoThumbnail(video, model, Modifier.clickable { onPreview(true); actionError = false })
            TextButton(onClick = { onPreview(true); actionError = false }) {
                Text(stringResource(R.string.workspace_watch_video))
            }
        }
    }
    if (preview) TextButton(onClick = { onPreview(false) }) { Text(stringResource(R.string.workspace_close_video)) }
    Text(video.title, style = MaterialTheme.typography.titleMedium)
    WorkspaceMessage(videoSpecs(video))
    video.frameRate?.let { fps ->
        val rate = java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(fps)
        WorkspaceMessage(stringResource(R.string.phase8_actual_fps, rate))
    }
    TextButton(onClick = { showGuide = true }) { Text(stringResource(R.string.workspace_edit_guide)) }
    if (actionError) WorkspaceMessage(stringResource(R.string.workspace_video_action_failed), error = true)
    if (showGuide) {
        AlertDialog(
            onDismissRequest = { showGuide = false },
            title = { Text(stringResource(R.string.workspace_edit_guide)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BackgroundGuide(when (background) {
                        ExportBackground.Green -> GuideMode.Green
                        ExportBackground.Blue -> GuideMode.Blue
                        ExportBackground.Solid -> GuideMode.Solid
                        ExportBackground.Picture -> GuideMode.Picture
                        null -> null
                    })
                }
            },
            confirmButton = { TextButton(onClick = { showGuide = false }) { Text(stringResource(R.string.editor_close)) } },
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
