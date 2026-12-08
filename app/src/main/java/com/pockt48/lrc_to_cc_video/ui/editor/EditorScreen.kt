package com.pockt48.lrc_to_cc_video.ui.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

private enum class WorkspacePage { Home, Style, Preview }

@Composable
internal fun EditorScreen(
    model: EditorViewModel,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by model.uiState.collectAsStateWithLifecycle()
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (error: SecurityException) {
                Log.i("EditorScreen", "Document provider offers temporary access only", error)
            }
            model.onEvent(EditorUiEvent.ImportFile(uri.toString()))
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, it))
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, it))
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.uiState
                .map { it.permissionToLaunch }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { permission ->
                    if (model.takePermissionRequest(permission)) {
                        try {
                            when (permission) {
                                ExportPermission.Storage -> storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                ExportPermission.Notifications -> {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    askedNotifications = true
                                }
                            }
                        } catch (error: IllegalStateException) {
                            Log.w("EditorScreen", "Could not launch permission request", error)
                            model.onEvent(EditorUiEvent.PermissionLaunchFailed(permission))
                        } catch (error: SecurityException) {
                            Log.w("EditorScreen", "Permission request blocked", error)
                            model.onEvent(EditorUiEvent.PermissionLaunchFailed(permission))
                        }
                    }
                }
        }
    }

    var page by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    val back = {
        page = if (page == WorkspacePage.Preview && state.document != null) WorkspacePage.Style else WorkspacePage.Home
    }
    BackHandler(enabled = page != WorkspacePage.Home, onBack = back)
    val generate = {
        val permission = when {
            Build.VERSION.SDK_INT == 28 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                ExportPermission.Storage
            Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                ExportPermission.Notifications
            else -> null
        }
        model.onEvent(EditorUiEvent.Generate(permission))
    }
    if (page == WorkspacePage.Style && state.document != null) {
        DraftStyleScreen(state.styleFields, state.canExport, model::onEvent, back) { page = WorkspacePage.Preview }
    } else if (page == WorkspacePage.Preview) {
        WorkspaceScaffold(stringResource(R.string.workspace_project), onBack = back) { padding ->
            EditorContent(state, model::onEvent, generate, createPreview, modifier.padding(padding))
        }
    } else {
        ImportScreen(
            state = state,
            onEvent = model::onEvent,
            onPick = { picker.launch(arrayOf("*/*")) },
            onContinue = { page = WorkspacePage.Style },
            onTask = { page = WorkspacePage.Preview },
            modifier = modifier,
        )
    }
}

@Composable
private fun EditorContent(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onGenerate: () -> Unit,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    modifier: Modifier = Modifier,
) {
    var shareError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.timeline.isNotEmpty()) {
            Section {
                Text(stringResource(R.string.editor_preview), style = MaterialTheme.typography.titleMedium)
                VideoPreview(state.timeline, state.style, state.durationMs, createPreview)
                Text(stringResource(R.string.editor_output, timestamp(state.durationMs), VideoStyle.FPS))
                if (state.hasCommentsBeyondDuration) Text(stringResource(R.string.editor_beyond_duration))
                if (!state.formValid) ErrorText(stringResource(R.string.editor_invalid_fields))
                if (state.export !is ExportState.Working) {
                    Button(
                        enabled = state.canExport,
                        onClick = {
                            shareError = null
                            onGenerate()
                        },
                    ) { Text(stringResource(R.string.editor_generate)) }
                }
            }
        }

        ExportSection(
            export = state.export,
            exportError = state.exportError,
            actionError = shareError,
            onShareError = { shareError = it },
            onCancel = { onEvent(EditorUiEvent.CancelExport(it)) },
        )
    }
}
