package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import android.Manifest
import android.graphics.Bitmap
import androidx.activity.result.PickVisualMediaRequest
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.domain.ai.buildProjectDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportRules
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiPickPurpose
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceViewModel
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceDestination
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceNavigation
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportHistoryScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportResultScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsScreen
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.PreferencesStatus
import com.pockt48.lrc_to_cc_video.ui.settings.SettingsPage
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiEvent
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterViewModel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private enum class WorkspacePage { Home, Style, Preview, Render, History, HistoryResult, Settings, SettingsSection, Templates, TemplateEditor, Ai, TaskCenter, TaskDetail }

@Composable
internal fun EditorScreen(
    model: EditorViewModel,
    gallery: GalleryViewModel,
    appSettings: AppSettingsViewModel,
    versionName: String,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    templates: CustomTemplateViewModel,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    loadVideoThumbnail: suspend (String, Int) -> ByteArray?,
    createStyleSample: (List<Comment>, VideoStyle) -> PreviewPainter,
    videoPlayer: VideoPlayer? = null,
    aiWorkspace: AiWorkspaceViewModel,
    taskCenter: TaskCenterViewModel,
    modifier: Modifier = Modifier,
    onExportProgressSurfaceVisible: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val state by model.uiState.collectAsStateWithLifecycle()
    val templateState by templates.uiState.collectAsStateWithLifecycle()
    val aiState by aiWorkspace.uiState.collectAsStateWithLifecycle()
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { templates.onEvent(CustomTemplateEvent.PickImage(it.toString())) }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.onEvent(EditorUiEvent.VideoPicked(it.toString())) }
    }
    val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.onEvent(EditorUiEvent.CreateVideoProject(it.toString())) }
    }
    var aiPickPurpose by rememberSaveable { mutableStateOf(AiPickPurpose.Source) }
    val aiVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { aiWorkspace.onEvent(AiEvent.VideoPicked(it.toString(), aiPickPurpose)) }
    }
    val launchAiPicker: (AiPickPurpose) -> Unit = { purpose ->
        aiPickPurpose = purpose
        try {
            aiVideoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
            )
        } catch (error: IllegalStateException) {
            Log.w("EditorScreen", "Could not launch the AI video picker", error)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, it))
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, it))
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle, videoPicker) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.uiState
                .map { it.videoPick }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { pick ->
                    if (model.takeVideoPick(pick)) {
                        try {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                            )
                        } catch (error: IllegalStateException) {
                            Log.w("EditorScreen", "Could not launch the video picker", error)
                        }
                    }
                }
        }
    }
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

    val routeState = rememberSaveableStateHolder()
    val previewPosition = androidx.compose.runtime.key("projectPositionUs") {
        rememberSaveable(state.projectId, state.document) { mutableLongStateOf(-1) }
    }
    val playback = androidx.compose.runtime.remember(previewPosition) { EditorPlayback(previewPosition) }
    var page by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    var pendingTaskDetail by rememberSaveable { mutableStateOf(false) }
    var taskDetailReturn by rememberSaveable { mutableStateOf(WorkspacePage.TaskCenter) }
    // P2-02：只在任务中心相关页面订阅只读聚合，离开后停止无意义的来源读取与刷新。
    val observingTaskCenter = page == WorkspacePage.TaskCenter || page == WorkspacePage.TaskDetail || pendingTaskDetail
    val taskCenterStateFlow = remember(observingTaskCenter) {
        if (observingTaskCenter) taskCenter.uiState else flowOf(TaskCenterUiState(loading = false))
    }
    val taskCenterState by taskCenterStateFlow.collectAsStateWithLifecycle(
        initialValue = TaskCenterUiState(loading = observingTaskCenter),
    )
    val exportBusy = state.exportInProgress || aiState.clipExport.queue?.active == true
    val aiClipExportActive = aiState.clipExport.queue?.active == true
    val openTaskDetail: (TaskKey) -> Unit = { key ->
        if (page != WorkspacePage.TaskDetail) {
            taskDetailReturn = if (page == WorkspacePage.TaskCenter) WorkspacePage.TaskCenter else page
            taskCenter.onEvent(TaskCenterUiEvent.OpenTask(key))
            pendingTaskDetail = true
        }
    }
    LaunchedEffect(taskCenterState.selectedKey, pendingTaskDetail, page) {
        when {
            pendingTaskDetail && taskCenterState.selectedKey != null -> {
                pendingTaskDetail = false
                page = WorkspacePage.TaskDetail
            }
            page == WorkspacePage.TaskDetail && taskCenterState.selectedKey == null -> {
                // 账号切换或任务选择被清除后，立即离开旧账号详情并清理导航目标。
                pendingTaskDetail = false
                taskDetailReturn = WorkspacePage.TaskCenter
                page = WorkspacePage.TaskCenter
            }
        }
    }
    var aiReturnToWorkspace by rememberSaveable { mutableStateOf(false) }
    // AI 页面只由用户显式操作打开；后台结果到达或 projectId 变化不自动切页/切项目。
    val enterAiWorkspace: (Boolean) -> Unit = { openLogin ->
        if (openLogin) aiWorkspace.onEvent(AiEvent.OpenLogin)
        aiReturnToWorkspace = true
        page = WorkspacePage.Ai
    }
    LaunchedEffect(page, aiState.screen, aiReturnToWorkspace) {
        if (EditorAiReturnRule.shouldReturnToWorkspace(
                pageIsAi = page == WorkspacePage.Ai,
                openedExplicitly = aiReturnToWorkspace,
                aiScreenPresent = aiState.screen != null,
            )
        ) {
            aiReturnToWorkspace = false
            page = if (state.document != null) WorkspacePage.Style else WorkspacePage.Home
        }
    }
    LaunchedEffect(lifecycle, aiWorkspace) {
        // AI 任务与工作台 AI 面板共用同一后台任务：只要应用在前台就允许同步与轮询，切面板不取消。
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            aiWorkspace.onForeground(true)
            try {
                awaitCancellation()
            } finally {
                aiWorkspace.onForeground(false)
            }
        }
    }
    var handledImportRevision by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(state.importRevision) {
        if (state.importRevision != handledImportRevision) {
            handledImportRevision = state.importRevision
            if (state.importRevision > 0 && page == WorkspacePage.Home) page = WorkspacePage.Style
        }
    }
    LaunchedEffect(page) {
        if (page == WorkspacePage.Home) templates.onEvent(CustomTemplateEvent.Refresh)
    }
    val previewActive = (page == WorkspacePage.Style || page == WorkspacePage.Preview) &&
        state.document != null && !state.preparingTimeline
    LaunchedEffect(page) {
        // 离开工作台/全屏去其他页面时保持编辑位置但默认暂停，避免返回后自动出声。
        if (page != WorkspacePage.Style && page != WorkspacePage.Preview) playback.pause()
    }
    LaunchedEffect(state.clip, state.preparingTimeline, playback) {
        if (!state.preparingTimeline) playback.updateClip(state.clip)
    }
    // 有可用视频时由播放器位置驱动同一时间基准，关闭按帧模拟的时钟，避免两套时钟互相覆盖。
    val videoDrivesPlayback = state.video?.available == true
    RunEditorPlayback(playback, previewActive && !videoDrivesPlayback,
        state.restoredPositionUs ?: ((state.timeline.firstOrNull()?.timeMs ?: 0) + state.style.animationMs) * 1_000,
        state.playbackDurationUs)
    LaunchedEffect(previewActive, playback, state.projectId) {
        val projectId = state.projectId
        if (previewActive) snapshotFlow {
            if (playback.playing || previewPosition.longValue < 0) null else playback.savedPositionUs()
        }
            .filterNotNull().collectLatest { position ->
                delay(350)
                model.savePreviewPosition(projectId, position)
            }
        else if (previewPosition.longValue >= 0) model.savePreviewPosition(projectId, playback.savedPositionUs())
    }
    DisposableEffect(lifecycle, playback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && previewPosition.longValue >= 0) {
                model.savePreviewPosition(model.uiState.value.projectId, playback.savedPositionUs())
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                model.refreshCapabilityEnvironment()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var previewFromStyle by rememberSaveable { mutableStateOf(false) }
    var historyUri by rememberSaveable { mutableStateOf<String?>(null) }
    var renderFrom by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    val showTask = {
        renderFrom = page
        page = WorkspacePage.Render
    }
    var settingsSection by rememberSaveable { mutableStateOf(SettingsPage.Theme) }
    var settingsFrom by rememberSaveable { mutableStateOf(WorkspacePage.Settings) }
    // 设置内部子页面来源（例如 默认导出设置 → 默认画面），返回时回到来源子页面。
    var settingsParent by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val openSettings: (SettingsPage) -> Unit = { target ->
        if (page == WorkspacePage.SettingsSection) {
            settingsParent = settingsSection
        } else {
            settingsFrom = page
            settingsParent = null
        }
        settingsSection = target
        page = WorkspacePage.SettingsSection
    }
    var libraryFrom by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    var initialTemplateAction by rememberSaveable { mutableStateOf(TemplateEditorAction.Region) }
    var templateFrom by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    val openLibrary: () -> Unit = openLibrary@{
        if (state.submitting || state.awaitingPermission) return@openLibrary
        libraryFrom = page
        templates.onEvent(CustomTemplateEvent.Refresh)
        page = WorkspacePage.Templates
    }
    val openTemplate: (Boolean, TemplateEditorAction) -> Unit = openTemplate@{ fresh, action ->
        if (state.submitting || state.awaitingPermission) return@openTemplate
        templateFrom = page
        initialTemplateAction = action
        templates.onEvent(CustomTemplateEvent.Begin(state.style, fresh))
        page = WorkspacePage.TemplateEditor
    }
    LaunchedEffect(templateState.appliedStyle, state.ready) {
        val applied = templateState.appliedStyle
        if (applied != null && state.ready) {
            // D2：完整应用默认保留项目时间，只有显式勾选才覆盖；快速应用继续保留项目尺寸与时间。
            val fullApply = page == WorkspacePage.TemplateEditor
            model.onEvent(EditorUiEvent.ApplyTemplate(
                applied,
                keepProjectTiming = !fullApply || !templateState.appliedTiming,
                keepProjectLayout = !fullApply,
            ))
            templates.onEvent(CustomTemplateEvent.ConsumeApplied)
            page = if (state.document != null) WorkspacePage.Style else WorkspacePage.Home
        }
    }
    LaunchedEffect(templateState.editReady) {
        if (templateState.editReady) {
            templates.onEvent(CustomTemplateEvent.ConsumeEdit)
            templateFrom = WorkspacePage.Templates
            initialTemplateAction = TemplateEditorAction.Region
            page = WorkspacePage.TemplateEditor
        }
    }
    val back = {
        if (page == WorkspacePage.Ai) {
            aiWorkspace.onEvent(AiEvent.Back)
        } else {
            if (page == WorkspacePage.Preview) videoPlayer?.detachSurface()
            if (page == WorkspacePage.TaskDetail) {
                pendingTaskDetail = false
                taskCenter.onEvent(TaskCenterUiEvent.CloseTask)
            }
            page = when (page) {
                WorkspacePage.Preview -> if (previewFromStyle && state.document != null) WorkspacePage.Style else WorkspacePage.Home
                WorkspacePage.HistoryResult -> WorkspacePage.History
                WorkspacePage.Render -> renderFrom
                WorkspacePage.SettingsSection -> settingsFrom
                WorkspacePage.Templates -> libraryFrom
                WorkspacePage.TemplateEditor -> templateFrom
                WorkspacePage.TaskDetail -> {
                    val target = taskDetailReturn
                    if (target == WorkspacePage.TaskDetail) WorkspacePage.TaskCenter else target
                }
                WorkspacePage.TaskCenter -> WorkspacePage.History
                else -> WorkspacePage.Home
            }
        }
    }
    // D3-01/P2-01：进度界面就绪信号按当前任务身份重新上报，避免旧运行的就绪布尔误放行新运行。
    val exportProgressSurfaceKey: String? = when {
        page == WorkspacePage.Render && state.export is ExportState.Working ->
            "single:${(state.export as ExportState.Working).id}"
        page == WorkspacePage.Render && (state.submitting || state.awaitingPermission) ->
            "single:preparing"
        state.projectExportVisible && state.projectExport?.active == true ->
            "batch:${state.projectExport?.batchId}"
        page == WorkspacePage.Ai && aiState.screen == com.pockt48.lrc_to_cc_video.ui.ai.AiScreen.Batch &&
            !aiState.clipExport.confirming && aiState.clipExport.queue?.active == true ->
            "ai:${aiState.clipExport.queue?.jobId}"
        else -> null
    }
    LaunchedEffect(exportProgressSurfaceKey) {
        onExportProgressSurfaceVisible(exportProgressSurfaceKey != null)
    }
    DisposableEffect(Unit) {
        onDispose { onExportProgressSurfaceVisible(false) }
    }
    val relinkVisible = page == WorkspacePage.Style && state.document != null && state.relink != null
    LaunchedEffect(state.videoNotice) {
        state.videoNotice?.let { notice ->
            android.widget.Toast.makeText(context, notice, android.widget.Toast.LENGTH_SHORT).show()
            model.takeVideoNotice()
        }
    }
    BackHandler(enabled = page != WorkspacePage.Home && page != WorkspacePage.TemplateEditor && !relinkVisible, onBack = back)
    val openAiWorkspace: () -> Unit = {
        if (aiState.screen == null && aiState.hasJobState) aiWorkspace.onEvent(AiEvent.ResumeTask)
        if (EditorAiNavigation.canEnterWorkspace(aiState)) enterAiWorkspace(false)
    }
    val openAiLogin: () -> Unit = { enterAiWorkspace(true) }
    val openAiFromHome: () -> Unit = {
        val latest = aiWorkspace.uiState.value
        EditorAiNavigation.historyTarget(latest, EditorAiNavigation.newHistoryRequestId())?.let { target ->
            model.onEvent(EditorUiEvent.OpenProjectTarget(target))
        }
        enterAiWorkspace(false)
    }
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
    // 同帧重复点击保护：入口迁移到顶栏后仍需防止重复创建导出任务。
    var exportStarting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(page) {
        if (page != WorkspacePage.Render) exportStarting = false
    }
    val openExport = {
        if (!exportStarting && !aiClipExportActive) {
            exportStarting = true
            playback.pause()
            showTask()
            generate()
        }
    }
    var confirmExport by rememberSaveable { mutableStateOf(false) }
    val requestExport = {
        if (!exportStarting && !state.exportInProgress && !aiClipExportActive) {
            if (state.exportRange.isFull) openExport() else if (!confirmExport) confirmExport = true
        }
    }
    val onExportRequest: (ProjectExportChoice) -> Unit = { choice ->
        if (!state.exportInProgress && !aiClipExportActive) {
            val preview = ProjectExportRules.preview(state.projectExportInput(), choice)
            val permission = when {
                Build.VERSION.SDK_INT == 28 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                    ExportPermission.Storage
                Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                    ExportPermission.Notifications
                else -> null
            }
            model.onEvent(
                EditorUiEvent.StartProjectExport(
                    content = choice.content,
                    scope = choice.scope,
                    delivery = choice.delivery,
                    permission = permission,
                ),
            )
            if (preview.canSubmit) {
                val isBatch = preview.choice.scope == ExportScope.Selected &&
                    preview.choice.delivery == Delivery.Separate && preview.outputCount > 1
                if (!isBatch && !exportStarting) {
                    exportStarting = true
                    playback.pause()
                    showTask()
                }
            }
        }
    }
    val settingsStatus by appSettings.uiState.collectAsStateWithLifecycle()
    var confirmDefaults by rememberSaveable { mutableStateOf(false) }
    var awaitingDefaultSave by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settingsStatus.status, awaitingDefaultSave) {
        if (awaitingDefaultSave) when (settingsStatus.status) {
            PreferencesStatus.Saved -> {
                awaitingDefaultSave = false
                android.widget.Toast.makeText(context, R.string.workspace_preferences_saved, android.widget.Toast.LENGTH_SHORT).show()
            }
            PreferencesStatus.SaveFailed -> {
                awaitingDefaultSave = false
                android.widget.Toast.makeText(context, R.string.workspace_preferences_save_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
            else -> Unit
        }
    }
    if (confirmDefaults) {
        AlertDialog(
            onDismissRequest = { confirmDefaults = false },
            title = { Text(stringResource(R.string.style_make_default)) },
            text = { Text(stringResource(R.string.style_make_default_confirmation)) },
            confirmButton = {
                TextButton(enabled = settingsStatus.canEdit, onClick = {
                    confirmDefaults = false
                    awaitingDefaultSave = true
                    appSettings.saveProjectStyle(state.style.text)
                }) { Text(stringResource(R.string.phase8_save_defaults_action)) }
            },
            dismissButton = { TextButton(onClick = { confirmDefaults = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    if (confirmExport) {
        val output = state.style
        val background = output.customBackground?.name
            ?: if (output.customBackground != null) stringResource(R.string.template_background)
            else com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel(output.background)
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text(stringResource(R.string.phase8_confirm_export)) },
            text = {
                val clip = state.clip
                val durationMs = clip?.durationUs?.div(1_000) ?: state.durationMs
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.d3_export_foreground_notice),
                        modifier = Modifier.testTag("export.confirm.foreground"),
                    )
                    Text(stringResource(R.string.phase8_confirm_export_message, state.sourceName,
                        output.size.toString(), timestamp(durationMs), background, state.effectiveFrameRateFps, state.output.folder))
                    if (!state.exportRange.isFull && clip != null) {
                        Text(stringResource(R.string.range_summary, timestamp(clip.startUs / 1_000),
                            timestamp(clip.endUs / 1_000)))
                        Text(stringResource(if (clip.keepContext) R.string.range_context_on else R.string.range_context_off))
                        if (clip.comments(state.timeline).isEmpty()) Text(stringResource(R.string.range_no_comments))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { confirmExport = false; openExport() }, enabled = state.canExport && !aiClipExportActive) {
                Text(stringResource(R.string.phase8_start_export))
            } },
            dismissButton = { TextButton(onClick = { confirmExport = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    if (page == WorkspacePage.Ai) {
        AiWorkspaceScreen(
            state = aiState,
            onEvent = aiWorkspace::onEvent,
            onPickVideo = launchAiPicker,
            onOpenSettings = { openSettings(SettingsPage.AiService) },
            modifier = modifier,
            videoPlayer = videoPlayer,
        )
    } else if (page == WorkspacePage.Style && state.document != null) {
        routeState.SaveableStateProvider(WorkspacePage.Style.name) {
            val video = state.video
            val link = state.currentSource as? CommentSource.Link
            EditorWorkspaceScreen(state, createPreview, playback, model::onEvent, back,
                onTemplate = { openTemplate(false, it) }, onLibrary = openLibrary, loadImage = loadImage,
                loadVideoThumbnail = loadVideoThumbnail,
                onAnalyze = when {
                    !aiState.serviceEnabled -> null
                    video?.available == true -> ({
                        // 面板内准备授权：绑定当前项目素材与不可变弹幕快照，不上传、不创建任务。
                        aiWorkspace.prepareProjectAnalysis(
                            asset = video,
                            projectId = state.projectId,
                            danmakuSnapshot = buildProjectDanmakuSnapshot(
                                state.document?.comments.orEmpty(),
                                state.style.offsetMs,
                            ),
                        )
                    })
                    link != null && state.replayDownloadable -> ({
                        // 回放下载、授权与后续分析全部留在 AI 面板内，不跳转独立页面。
                        aiWorkspace.onEvent(
                            AiEvent.LinkSubmitted(
                                raw = link.address,
                                projectId = state.projectId,
                                danmakuSnapshot = buildProjectDanmakuSnapshot(
                                    state.document?.comments.orEmpty(),
                                    state.style.offsetMs,
                                ),
                            ),
                        )
                    })
                    else -> null
                },
                aiState = aiState,
                onOpenAiWorkspace = openAiWorkspace,
                onOpenAiLogin = openAiLogin,
                onOpenAiSettings = { openSettings(SettingsPage.AiService) },
                onAiEvent = aiWorkspace::onEvent,
                outputChoices = templateState.workspaceOutput,
                onOutputRequest = { templates.onEvent(CustomTemplateEvent.QueryWorkspaceOutput(it)) },
                onGenerate = requestExport, onExportRequest = onExportRequest,
                onSaveDefaults = { confirmDefaults = true }, onFullscreen = {
                    // 进入全屏先 detachSurface，再让全屏 TextureView 绑定同一播放器实例，保持同一音轨与位置。
                    videoPlayer?.detachSurface()
                    previewFromStyle = true
                    page = WorkspacePage.Preview
                }, videoPlayer = videoPlayer,
                aiNeedsReplayDownload = link != null && state.replayDownloadable && video?.available != true)
        }
        if (relinkVisible) {
            state.relink?.let { relink ->
                RelinkSheet(
                    state = relink,
                    onSelectOriginal = { model.onEvent(EditorUiEvent.RelinkVideo) },
                    onDismiss = { model.onEvent(EditorUiEvent.DismissRelink) },
                )
            }
        }
    } else if (page == WorkspacePage.Templates) {
        MyTemplatesScreen(templateState, loadImage, templates::onEvent, onNew = { openTemplate(true, TemplateEditorAction.Region) }, onBack = back)
    } else if (page == WorkspacePage.TemplateEditor) {
        CustomTemplateEditorScreen(templateState, state, createPreview, loadImage, templates::onEvent,
            onPick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onClose = back, initialAction = initialTemplateAction,
            onActionHandled = { initialTemplateAction = TemplateEditorAction.Region },
            showOutputSettings = templateFrom != WorkspacePage.Style)
    } else if (page == WorkspacePage.Preview && state.document != null) {
        if (previewFromStyle) FullscreenEditorPreview(state, createPreview, playback, {
            videoPlayer?.detachSurface()
            back()
        }, videoPlayer, model::onEvent)
        else PreviewScreen(state, createPreview, playback, back, onGenerate = requestExport,
            onEdit = { page = WorkspacePage.Style })
    } else if (page == WorkspacePage.SettingsSection) {
        routeState.SaveableStateProvider("settings-${settingsSection.name}") {
            AppSettingsScreen(appSettings, versionName, navigation = {}, onSection = openSettings,
                section = settingsSection,
                onBack = {
                    val parent = settingsParent
                    if (parent != null) {
                        settingsSection = parent
                        settingsParent = null
                    } else {
                        settingsParent = null
                        back()
                    }
                },
                createStyleSample = createStyleSample,
                aiState = aiState, onAiEvent = aiWorkspace::onEvent)
        }
    } else if (page == WorkspacePage.Render) {
        val task = state.export
        if (task is ExportState.Saved && !state.submitting && !state.awaitingPermission && state.exportError == null) {
            ExportResultScreen(task.uri, gallery, back, background = task.background,
                note = exportAudioNote(task.audio),
                onContinue = { page = WorkspacePage.Home })
        } else {
            RenderTaskScreen(
                state = state,
                onBack = back,
                onHome = { page = WorkspacePage.Home },
                onRetry = { exportStarting = false; confirmExport = true },
                onCancel = { model.onEvent(EditorUiEvent.CancelExport(it)) },
            )
        }
    } else if (page == WorkspacePage.HistoryResult && historyUri != null) {
        val uri = checkNotNull(historyUri)
        val saved = (state.export as? ExportState.Saved)?.takeIf { it.uri == uri }
        ExportResultScreen(uri, gallery, back, R.string.workspace_back_history, startPlayback = true, background = saved?.background)
    } else {
        val destination = when (page) {
            WorkspacePage.History, WorkspacePage.TaskCenter, WorkspacePage.TaskDetail -> WorkspaceDestination.History
            WorkspacePage.Settings -> WorkspaceDestination.Settings
            else -> WorkspaceDestination.Home
        }
        WorkspaceNavigation(destination, onSelect = {
            if (page == WorkspacePage.TaskDetail) {
                pendingTaskDetail = false
                taskCenter.onEvent(TaskCenterUiEvent.CloseTask)
            }
            page = when (it) {
                WorkspaceDestination.Home -> WorkspacePage.Home
                WorkspaceDestination.History -> WorkspacePage.History
                WorkspaceDestination.Settings -> WorkspacePage.Settings
            }
        }, modifier = modifier) { navigation ->
            val routeKey = when (page) {
                WorkspacePage.TaskCenter -> "TaskCenter"
                WorkspacePage.TaskDetail -> "TaskDetail"
                else -> destination.name
            }
            routeState.SaveableStateProvider(routeKey) {
                if (page == WorkspacePage.TaskCenter) {
                    TaskCenterScreen(
                        state = taskCenterState,
                        onEvent = taskCenter::onEvent,
                        onBack = back,
                        onOpenTask = openTaskDetail,
                        navigation = navigation,
                    )
                } else if (page == WorkspacePage.TaskDetail) {
                    TaskDetailScreen(state = taskCenterState, onBack = back)
                } else if (page == WorkspacePage.History) {
                    ExportHistoryScreen(gallery, onOpen = { video ->
                        historyUri = video.uri
                        page = WorkspacePage.HistoryResult
                    }, navigation = navigation, onStart = { page = WorkspacePage.Home },
                        task = state.export, onTask = showTask,
                        onOpenTaskCenter = {
                            if (!exportBusy) page = WorkspacePage.TaskCenter
                        },
                        taskCenterEnabled = !exportBusy)
                } else if (page == WorkspacePage.Settings) {
                    AppSettingsScreen(appSettings, versionName, navigation, onSection = openSettings,
                        aiState = aiState, onAiEvent = aiWorkspace::onEvent)
                } else {
                    ImportScreen(
                        state = state,
                        onEvent = model::onEvent,
                        onEdit = { page = WorkspacePage.Style },
                        onTask = showTask,
                        onHelp = { openSettings(SettingsPage.Guide) },
                        onTemplates = openLibrary,
                        onNewTemplate = { openTemplate(true, TemplateEditorAction.Pick) },
                        templates = templateState.templates,
                        onApplyTemplate = { templates.onEvent(CustomTemplateEvent.Open(it, use = true)) },
                        loadImage = loadImage,
                        navigation = navigation,
                        aiState = aiState,
                        onAiEvent = aiWorkspace::onEvent,
                        onOpenAi = openAiFromHome,
                        onPickLocalVideo = { localPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    )
                }
            }
        }
    }
}

/** 成功页的音轨说明，取自导出时写入任务快照的音轨。 */
@Composable
private fun exportAudioNote(audio: ExportAudioTrack): String =
    stringResource(R.string.workspace_result_audio, stringResource(audioStateOf(audio).label))
