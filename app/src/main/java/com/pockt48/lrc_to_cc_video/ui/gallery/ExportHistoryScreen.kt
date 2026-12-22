package com.pockt48.lrc_to_cc_video.ui.gallery

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.editor.TaskSummary
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class WorkFilter(val title: Int) {
    All(R.string.phase8_all_works), Active(R.string.phase8_active_works), Completed(R.string.phase8_completed_works)
}
private enum class WorkAction { Rename, Hide, Delete }

@Composable
internal fun ExportHistoryScreen(
    model: GalleryViewModel,
    onOpen: (GalleryVideo) -> Unit,
    navigation: @Composable () -> Unit,
    onStart: () -> Unit,
    task: ExportState,
    onTask: () -> Unit,
    onOpenTaskCenter: (() -> Unit)? = null,
    taskCenterEnabled: Boolean = true,
) {
    val state by model.history.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.observeHistory() }
    }
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(WorkFilter.All) }
    var search by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<GalleryVideo, WorkAction>?>(null) }
    var shareError by remember { mutableStateOf(false) }
    val visible = remember(state.videos, search, filter) {
        if (filter == WorkFilter.Active) emptyList()
        else state.videos.filter {
            (filter == WorkFilter.All || it.available) &&
                (it.title.contains(search.trim(), ignoreCase = true) || it.name.contains(search.trim(), ignoreCase = true))
        }
    }
    val hasTask = task != ExportState.Idle && task !is ExportState.Saved
    // 首次进入且无记录、无任务、无错误时，隐藏无意义的搜索与筛选，仅展示空态和创作入口。
    val bareEmpty = state.videos.isEmpty() && !hasTask && state.error == null
    val showTask = hasTask && (filter == WorkFilter.All || filter == WorkFilter.Active)
    val taskCenterDisabledLabel = stringResource(R.string.d3_task_center_entry_disabled)
    WorkspaceScaffold(
        title = stringResource(R.string.phase8_works),
        bottomBar = navigation,
        actions = {
            if (onOpenTaskCenter != null) {
                TextButton(
                    onClick = onOpenTaskCenter,
                    enabled = taskCenterEnabled,
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                        .testTag("works-task-center")
                        .semantics {
                            if (!taskCenterEnabled) contentDescription = taskCenterDisabledLabel
                        },
                ) { Text(stringResource(R.string.d3_task_center_entry)) }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            LazyColumn(
                contentPadding = PaddingValues(horizontal = inset, vertical = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("works-list"),
            ) {
                if (!bareEmpty) item {
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().testTag("works-search"),
                        singleLine = true, label = { Text(stringResource(R.string.phase8_search_works)) })
                    Spacer(Modifier.height(WorkspaceSpacing.small))
                    Choices(R.string.phase8_works, WorkFilter.entries, filter, { stringResource(it.title) },
                        showLabel = false) { filter = it }
                }
                if (showTask) {
                    item(key = "task") { TaskSummary(task, onTask) }
                }
                if (state.loading && visible.isEmpty() && filter != WorkFilter.Active) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
                state.error?.let { error -> item {
                    val message = when (error) {
                        HistoryError.Refresh -> R.string.workspace_history_error
                        HistoryError.Missing -> R.string.workspace_video_missing
                        HistoryError.Delete -> R.string.workspace_delete_error
                        HistoryError.Rename -> R.string.phase8_rename_failed
                    }
                    WorkspaceMessage(stringResource(message), error = true)
                    if (error == HistoryError.Refresh) TextButton(onClick = model::refreshHistory) {
                        Text(stringResource(R.string.workspace_check_again))
                    }
                } }
                if (shareError) item { WorkspaceMessage(stringResource(R.string.workspace_video_action_failed), error = true) }
                if (filter == WorkFilter.Active && !showTask) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            WorkspaceMessage(stringResource(R.string.phase8_no_running_task))
                            if (state.videos.isNotEmpty()) {
                                TextButton(onClick = { filter = WorkFilter.All }, modifier = Modifier.testTag("works-view-all")) {
                                    Text(stringResource(R.string.workspace_history_view_all))
                                }
                            }
                        }
                    }
                } else if (filter != WorkFilter.Active && !state.loading && visible.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            when {
                                search.isNotBlank() -> {
                                    Text(stringResource(R.string.phase8_no_matching_works),
                                        style = MaterialTheme.typography.titleMedium)
                                    WorkspaceMessage(stringResource(R.string.workspace_history_no_match_hint))
                                    TextButton(
                                        onClick = { search = "" },
                                        modifier = Modifier.testTag("works-clear-search"),
                                    ) { Text(stringResource(R.string.workspace_history_clear_search)) }
                                    if (filter != WorkFilter.All) {
                                        TextButton(
                                            onClick = { filter = WorkFilter.All },
                                            modifier = Modifier.testTag("works-view-all"),
                                        ) { Text(stringResource(R.string.workspace_history_view_all)) }
                                    }
                                }
                                state.videos.isNotEmpty() -> {
                                    Text(stringResource(R.string.workspace_history_filter_empty),
                                        style = MaterialTheme.typography.titleMedium)
                                    WorkspaceMessage(
                                        stringResource(
                                            if (filter == WorkFilter.Completed) R.string.workspace_history_completed_empty_hint
                                            else R.string.workspace_history_no_match_hint,
                                        ),
                                    )
                                    TextButton(
                                        onClick = { filter = WorkFilter.All },
                                        modifier = Modifier.testTag("works-view-all"),
                                    ) { Text(stringResource(R.string.workspace_history_view_all)) }
                                }
                                else -> {
                                    Text(stringResource(R.string.workspace_history_empty),
                                        style = MaterialTheme.typography.titleMedium)
                                    WorkspaceMessage(stringResource(R.string.workspace_history_empty_hint))
                                    if (state.error == null) {
                                        TextButton(
                                            onClick = onStart,
                                            modifier = Modifier.testTag("works-start-creation"),
                                        ) { Text(stringResource(R.string.phase8_start_creation)) }
                                    }
                                }
                            }
                        }
                    }
                }
                // 已完成作品在前；文件失效的记录单独归入“未完成记录”，保留记录不自动删除。
                val (completed, incomplete) = visible.partition(GalleryVideo::available)
                val grouped = filter == WorkFilter.All && incomplete.isNotEmpty()
                if (grouped && completed.isNotEmpty()) item(key = "completed-header") {
                    WorkSectionHeader(stringResource(R.string.ux05_completed_section), completed.size)
                }
                items(completed, key = GalleryVideo::uri) { video ->
                    HistoryVideo(video, model, state.deletingUri == video.uri,
                        onOpen = { onOpen(video) },
                        onShare = { shareError = !openVideo(context, video, share = true) },
                        onAction = { pending = video to it })
                }
                if (grouped) item(key = "incomplete-header") {
                    WorkSectionHeader(stringResource(R.string.ux05_incomplete_section), incomplete.size,
                        Modifier.testTag("works-incomplete-section"))
                    WorkspaceMessage(stringResource(R.string.ux05_incomplete_hint))
                }
                items(incomplete, key = GalleryVideo::uri) { video ->
                    HistoryVideo(video, model, state.deletingUri == video.uri,
                        onOpen = { onOpen(video) },
                        onShare = { shareError = !openVideo(context, video, share = true) },
                        onAction = { pending = video to it })
                }
            }
        }
    }
    pending?.let { (video, action) ->
        var alias by rememberSaveable(video.uri) { mutableStateOf(video.title) }
        val confirm = when (action) {
            WorkAction.Rename -> R.string.phase8_rename_work
            WorkAction.Hide -> R.string.workspace_hide_video
            WorkAction.Delete -> R.string.workspace_delete_video
        }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(confirm)) },
            text = {
                when (action) {
                    WorkAction.Rename -> OutlinedTextField(alias, { if (it.length <= 80) alias = it },
                        label = { Text(stringResource(R.string.phase8_display_name)) })
                    WorkAction.Hide -> Text(stringResource(R.string.phase8_hide_work_message, video.title))
                    WorkAction.Delete -> Text(stringResource(R.string.phase8_delete_work_message, video.title))
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(android.R.string.cancel)) } },
            confirmButton = {
                TextButton(enabled = action != WorkAction.Rename || alias.isNotBlank(), onClick = {
                    pending = null
                    if (action == WorkAction.Rename) model.rename(video, alias)
                    else model.removeVideo(video.uri, deleteFile = action == WorkAction.Delete)
                }) { Text(stringResource(confirm)) }
            },
        )
    }
}

@Composable
private fun WorkSectionHeader(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        WorkspaceMessage(stringResource(R.string.ux05_section_count, count))
    }
}

@Composable
private fun HistoryVideo(
    video: GalleryVideo, model: GalleryViewModel, deleting: Boolean,
    onOpen: () -> Unit, onShare: () -> Unit, onAction: (WorkAction) -> Unit,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val openLabel = stringResource(R.string.phase8_play_work, video.title)
    Surface(Modifier.fillMaxWidth().testTag("works-card"), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VideoThumbnail(video, model, Modifier.width(112.dp).heightIn(min = 60.dp), compact = true,
            onPlay = onOpen.takeIf { video.available && !deleting }, playLabel = openLabel)
        Column(Modifier.weight(1f)) {
            Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            WorkspaceMessage(DateUtils.formatDateTime(context, video.createdAtMs,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME))
            if (video.available) WorkspaceMessage(videoSpecs(video)) else Text(
                stringResource(R.string.workspace_video_missing), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error)
        }
        Box {
            val menuLabel = stringResource(R.string.phase8_work_actions)
            IconButton(onClick = { expanded = true }, enabled = !deleting,
                modifier = Modifier.semantics { contentDescription = menuLabel }) { WorkspaceGlyph(Glyph.More, null) }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                if (video.available) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.editor_share)) },
                        onClick = { expanded = false; onShare() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.phase8_rename_work)) },
                        onClick = { expanded = false; onAction(WorkAction.Rename) })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.workspace_hide_video)) },
                    onClick = { expanded = false; onAction(WorkAction.Hide) })
                if (video.available) DropdownMenuItem(text = { Text(stringResource(R.string.workspace_delete_video)) },
                    onClick = { expanded = false; onAction(WorkAction.Delete) })
            }
        }
    }
    }
}

@Composable
internal fun VideoThumbnail(
    video: GalleryVideo,
    model: GalleryViewModel,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onPlay: (() -> Unit)? = null,
    playLabel: String? = null,
) {
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, video.uri, video.modifiedAtMs,
        video.sizeBytes, video.available, model) {
        value = model.thumbnail(video)?.let { bytes ->
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        }
    }
    val sizing = if (compact) Modifier.aspectRatio(16f / 9f)
        else Modifier.widthIn(max = minOf(440.dp, 270.dp * video.aspectRatio)).fillMaxWidth().aspectRatio(video.aspectRatio)
    val click = if (onPlay == null) Modifier else Modifier.clickable(onClick = onPlay)
        .semantics { playLabel?.let { contentDescription = it } }
    Surface(modifier.then(sizing).then(click), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val image = thumbnail
            if (image == null && onPlay == null) {
                Text(stringResource(R.string.phase8_cover_unavailable), style = MaterialTheme.typography.labelSmall)
            } else if (image != null) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            if (onPlay != null) Surface(shape = CircleShape, color = ViewerMatte, modifier = Modifier.size(if (compact) 25.dp else 44.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    WorkspaceGlyph(Glyph.Play, null, Modifier.size(if (compact) 14.dp else 22.dp), tint = ViewerForeground)
                }
            }
        }
    }
}
