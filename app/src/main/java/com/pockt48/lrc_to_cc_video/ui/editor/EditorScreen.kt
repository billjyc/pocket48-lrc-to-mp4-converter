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
import com.pockt48.lrc_to_cc_video.ui.gallery.ResultOrigin
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsScreen
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.PreferencesStatus
import com.pockt48.lrc_to_cc_video.ui.settings.SettingsPage
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRequest
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskActionRules
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiEvent
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterUiState
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterViewModel
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailAction
import com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskDetailScreen
import com.pockt48.lrc_to_cc_video.ui.taskcenter.shouldLeaveDetail
import com.pockt48.lrc_to_cc_video.domain.model.OpenTarget
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

private enum class WorkspacePage { Home, Style, Preview, Render, History, HistoryResult, TaskResult, Settings, SettingsSection, Templates, TemplateEditor, Ai, TaskCenter, TaskDetail }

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
    val captionKey = state.captionBinding(aiState)
    LaunchedEffect(captionKey, state.captions?.binding) {
        if (state.captions != null && state.captions?.binding != captionKey) {
            model.onEvent(EditorUiEvent.SetCaptions(null))
        }
    }
    val projectLiveId = state.aiProjectLiveId()
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { templates.onEvent(CustomTemplateEvent.PickImage(it.toString())) }
    }
    var pictureProject by rememberSaveable { mutableStateOf<String?>(null) }
    val canvasPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val owner = pictureProject
        pictureProject = null
        if (owner != null && uri != null) model.onEvent(EditorUiEvent.PreviewPicture(uri.toString(), owner))
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        model.finishVideoPick(uri?.toString())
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
                            model.finishVideoPick(null)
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
    val playback = rememberEditorPlayback(previewPosition)
    var page by rememberSaveable { mutableStateOf(WorkspacePage.Home) }
    if (state.document != null && (page == WorkspacePage.Style || page == WorkspacePage.Preview)) {
        EditorOrientation(state.previewStyle.size, fullscreen = page == WorkspacePage.Preview)
    }
    var pendingTaskDetail by rememberSaveable { mutableStateOf(false) }
    var taskDetailReturn by rememberSaveable { mutableStateOf(WorkspacePage.TaskCenter) }
    var taskCenterReturn by rememberSaveable { mutableStateOf(WorkspacePage.History) }
    var taskResultUri by rememberSaveable { mutableStateOf<String?>(null) }
    // D3-05：首页也需要读取任务中心同一份聚合结果来展示任务动态；离开任务相关页面即停止订阅。
    val observingTaskCenter = page == WorkspacePage.Home || page == WorkspacePage.TaskCenter ||
        page == WorkspacePage.TaskDetail || page == WorkspacePage.TaskResult || pendingTaskDetail
    val taskCenterState = if (observingTaskCenter) {
        taskCenter.uiState.collectAsStateWithLifecycle().value
    } else {
        TaskCenterUiState(loading = false)
    }
    val taskHighlights = remember(taskCenterState.allRows) {
        TaskActionRules.homeHighlights(taskCenterState.allRows)
    }
    val exportBusy = state.exportInProgress || aiState.clipExport.queue?.active == true
    val aiClipExportActive = aiState.clipExport.queue?.active == true
    val replayTaskId: String? = when (val download = state.replayDownload) {
        ReplayDownloadState.Idle -> null
        is ReplayDownloadState.Working -> download.id
        is ReplayDownloadState.Saved -> download.id
        is ReplayDownloadState.Failed -> download.id
        is ReplayDownloadState.Cancelled -> download.id
        is ReplayDownloadState.Interrupted -> download.id
    }
    val openTaskDetail: (TaskKey) -> Unit = { key ->
        if (page != WorkspacePage.TaskDetail) {
            taskDetailReturn = if (page == WorkspacePage.TaskCenter) WorkspacePage.TaskCenter else page
            taskCenter.onEvent(TaskCenterUiEvent.OpenTask(key))
            pendingTaskDetail = true
        }
    }
    LaunchedEffect(taskCenterState.selectedKey, taskCenterState.loading, pendingTaskDetail, page) {
        when {
            pendingTaskDetail && taskCenterState.selectedKey != null -> {
                pendingTaskDetail = false
                page = WorkspacePage.TaskDetail
            }
            (page == WorkspacePage.TaskDetail || page == WorkspacePage.TaskResult) &&
                taskCenterState.shouldLeaveDetail -> {
                // 账号切换或任务选择被清除后，立即离开旧账号详情/结果并清理导航目标。
                pendingTaskDetail = false
                taskDetailReturn = WorkspacePage.TaskCenter
                taskResultUri = null
                page = WorkspacePage.TaskCenter
            }
        }
    }
    var taskActionError by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTaskProjectSwitch by remember { mutableStateOf<TaskRow?>(null) }
    var pendingOpenProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    val staleTaskMessage = stringResource(R.string.d3_task_action_stale)
    val missingProjectMessage = stringResource(R.string.d3_task_action_missing_project)
    val replayNotCurrentMessage = stringResource(R.string.d3_task_action_replay_not_current)
    val aiScopeChangedMessage = stringResource(R.string.d3_task_action_ai_scope_changed)
    val projectSwitchMissingMessage = stringResource(R.string.d3_task_project_switch_missing)
    LaunchedEffect(page, taskCenterState.selectedKey) {
        if (page != WorkspacePage.TaskDetail) {
            taskActionError = null
            pendingTaskProjectSwitch = null
        }
    }
    LaunchedEffect(state.projectId, state.ready, pendingOpenProjectId) {
        val target = pendingOpenProjectId ?: return@LaunchedEffect
        if (state.ready && state.projectId == target) {
            pendingOpenProjectId = null
            page = WorkspacePage.Style
        }
    }
    LaunchedEffect(state.projectActionError, pendingOpenProjectId) {
        if (pendingOpenProjectId != null && state.projectActionError != null) {
            pendingOpenProjectId = null
            taskActionError = projectSwitchMissingMessage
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
    LaunchedEffect(
        page,
        state.panel,
        state.ready,
        state.projectId,
        projectLiveId,
        state.video?.id,
        state.video?.fingerprint,
        aiState.serviceEnabled,
        aiState.session,
    ) {
        val aiVisible = page == WorkspacePage.Ai || (page == WorkspacePage.Style && state.panel == Panel.Ai)
        if (!aiVisible || !aiState.serviceEnabled || !state.ready) return@LaunchedEffect
        val projectId = state.projectId ?: return@LaunchedEffect
        val liveId = projectLiveId ?: return@LaunchedEffect
        aiWorkspace.onEvent(
            AiEvent.CheckCloudHistory(
                liveId = liveId,
                projectId = projectId,
                asset = state.video,
                danmakuSnapshot = buildProjectDanmakuSnapshot(
                    state.document?.comments.orEmpty(),
                    state.style.offsetMs,
                ),
            ),
        )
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
    ObserveExportClip(state.clip, state.preparingTimeline, playback)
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
    val chooseTemplate: (String) -> Unit = { id ->
        if (page == WorkspacePage.Templates && libraryFrom == WorkspacePage.Style && state.document != null) {
            model.onEvent(EditorUiEvent.PreviewTemplate(id))
            page = WorkspacePage.Style
        } else {
            model.onEvent(EditorUiEvent.PreselectTemplate(id))
            page = WorkspacePage.Home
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
            if (page == WorkspacePage.TaskDetail) {
                pendingTaskDetail = false
                taskCenter.onEvent(TaskCenterUiEvent.CloseTask)
            }
            page = when (page) {
                WorkspacePage.Preview -> if (state.document != null) WorkspacePage.Style else WorkspacePage.Home
                WorkspacePage.HistoryResult -> WorkspacePage.History
                WorkspacePage.TaskResult -> WorkspacePage.TaskDetail
                WorkspacePage.Render -> renderFrom
                WorkspacePage.SettingsSection -> settingsFrom
                WorkspacePage.Templates -> libraryFrom
                WorkspacePage.TemplateEditor -> templateFrom
                WorkspacePage.TaskDetail -> {
                    val target = taskDetailReturn
                    if (target == WorkspacePage.TaskDetail) WorkspacePage.TaskCenter else target
                }
                WorkspacePage.TaskCenter -> {
                    // 快速返回时取消尚未完成的详情跳转，避免残留 pending 状态在下次进入时抢占页面。
                    pendingTaskDetail = false
                    taskCenter.onEvent(TaskCenterUiEvent.CloseTask)
                    taskCenterReturn
                }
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
        val latest = aiWorkspace.uiState.value
        if (latest.activeScope == aiState.activeScope && latest.projectId == aiState.projectId &&
            latest.job.jobId == aiState.job.jobId && latest.job.resultVersion == aiState.job.resultVersion
        ) {
            if (latest.screen == null && latest.hasJobState) aiWorkspace.onEvent(AiEvent.ResumeTask)
            if (EditorAiNavigation.canEnterWorkspace(aiWorkspace.uiState.value)) enterAiWorkspace(false)
        }
    }
    val openAiLogin: () -> Unit = { enterAiWorkspace(true) }
    val openAiFromHome: () -> Unit = {
        val latest = aiWorkspace.uiState.value
        EditorAiNavigation.historyTarget(latest, EditorAiNavigation.newHistoryRequestId())?.let { target ->
            model.onEvent(EditorUiEvent.OpenProjectTarget(target))
        }
        enterAiWorkspace(false)
    }
    val openTaskResult: (TaskRow, TaskResultRef, com.pockt48.lrc_to_cc_video.domain.task.TaskChild?) -> Boolean =
        { row, target, child ->
            when (target.kind) {
                TaskResultKind.VideoFile, TaskResultKind.ClipFile -> {
                    val uri = target.uri
                    if (uri.isNullOrBlank() || target.available == false) {
                        false
                    } else {
                        taskResultUri = uri
                        page = WorkspacePage.TaskResult
                        true
                    }
                }
                TaskResultKind.AiResult -> {
                    val owner = row.key.owner
                    if (owner !is TaskOwner.Ai) {
                        false
                    } else {
                        val activeScope = (aiState.session as? com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active)?.scope
                        if (activeScope == null || activeScope != owner.scope) {
                            taskActionError = aiScopeChangedMessage
                            false
                        } else {
                            aiWorkspace.onEvent(
                                AiEvent.OpenTaskFromCenter(
                                    scope = owner.scope,
                                    taskId = row.sourceTaskId,
                                    jobId = target.id,
                                    projectId = row.projectId,
                                    openClipQueue = false,
                                ),
                            )
                            aiReturnToWorkspace = true
                            page = WorkspacePage.Ai
                            true
                        }
                    }
                }
                TaskResultKind.ReplayAsset -> {
                    val link = state.currentSource as? CommentSource.Link
                    val expected = link?.let { SharedLink.liveIdInUrl(it.address)?.let { id -> "replay-$id" } }
                    if (expected == row.key.sourceId && state.replayDownloadable) {
                        model.onEvent(EditorUiEvent.PickPanel(Panel.Video))
                        page = WorkspacePage.Style
                        true
                    } else {
                        taskActionError = replayNotCurrentMessage
                        false
                    }
                }
            }
        }
    val requestTaskProject: (TaskRow) -> Unit = { row ->
        val projectId = row.projectId?.takeIf { it.isNotBlank() }
        if (projectId == null) {
            taskActionError = missingProjectMessage
        } else if (state.projectId == projectId && state.document != null) {
            val panel = if (row.key.kind == TaskKind.AiCloudAnalysis || row.key.kind == TaskKind.AiAudioUpload ||
                row.key.kind == TaskKind.AiClipExport
            ) Panel.Ai else Panel.Video
            model.onEvent(EditorUiEvent.PickPanel(panel))
            page = WorkspacePage.Style
        } else {
            pendingTaskProjectSwitch = row
        }
    }
    val handleTaskAction: (TaskActionRequest) -> Unit = { request ->
        val current = taskCenterState.allRows.firstOrNull { it.key == request.key }
        if (!TaskActionRules.allows(current, request)) {
            taskActionError = staleTaskMessage
        } else if (current != null) {
            taskActionError = null
            when (request.action) {
                TaskDetailAction.OpenResult -> {
                    val target = request.target ?: current.target
                    if (target == null) {
                        taskActionError = missingProjectMessage
                    } else {
                        openTaskResult(current, target, null)
                    }
                }
                TaskDetailAction.OpenProject, TaskDetailAction.Retry, TaskDetailAction.Recheck ->
                    requestTaskProject(current)
                TaskDetailAction.VerifyRequest -> {
                    val owner = current.key.owner
                    val activeScope = (aiState.session as? com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active)?.scope
                    if (owner !is TaskOwner.Ai || activeScope == null || activeScope != owner.scope) {
                        taskActionError = aiScopeChangedMessage
                    } else {
                        aiWorkspace.onEvent(
                            AiEvent.OpenTaskFromCenter(
                                scope = owner.scope,
                                taskId = current.sourceTaskId,
                                jobId = current.sourceJobId,
                                projectId = current.projectId,
                                openClipQueue = false,
                            ),
                        )
                        aiReturnToWorkspace = true
                        page = WorkspacePage.Ai
                    }
                }
                TaskDetailAction.OpenSource, TaskDetailAction.ResumeDownload -> when (current.key.kind) {
                    TaskKind.ReplayDownload -> {
                        val link = state.currentSource as? CommentSource.Link
                        val expected = link?.let { SharedLink.liveIdInUrl(it.address)?.let { id -> "replay-$id" } }
                        if (expected == current.key.sourceId && state.replayDownloadable) {
                            model.onEvent(EditorUiEvent.PickPanel(Panel.Video))
                            page = WorkspacePage.Style
                        } else {
                            taskActionError = replayNotCurrentMessage
                        }
                    }
                    TaskKind.AiAudioUpload, TaskKind.AiCloudAnalysis, TaskKind.AiClipExport -> {
                        val owner = current.key.owner
                        val activeScope = (aiState.session as? com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active)?.scope
                        if (owner !is TaskOwner.Ai || activeScope == null || activeScope != owner.scope) {
                            taskActionError = aiScopeChangedMessage
                        } else {
                            aiWorkspace.onEvent(
                                AiEvent.OpenTaskFromCenter(
                                    scope = owner.scope,
                                    taskId = current.sourceTaskId,
                                    jobId = current.sourceJobId,
                                    projectId = current.projectId,
                                    openClipQueue = current.key.kind == TaskKind.AiClipExport,
                                ),
                            )
                            aiReturnToWorkspace = true
                            page = WorkspacePage.Ai
                        }
                    }
                    else -> requestTaskProject(current)
                }
            }
        }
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
    // 冲突刷新或时间线重算可能拒绝旧界面的确认，只有已受理的单项任务才进入进度页。
    fun showAcceptedExport() {
        if (!exportStarting && model.uiState.value.exportInProgress) {
            exportStarting = true
            playback.pause()
            showTask()
        }
    }
    val openExport = {
        if (!exportStarting && !model.uiState.value.exportInProgress && !aiClipExportActive) {
            generate()
            showAcceptedExport()
        }
    }
    var confirmExport by rememberSaveable { mutableStateOf(false) }
    val requestExport = {
        if (!exportStarting && !state.exportInProgress && !aiClipExportActive) {
            if (state.exportRange.isFull) openExport() else if (!confirmExport) confirmExport = true
        }
    }
    val onExportRequest: (ProjectExportChoice) -> Unit = { choice ->
        if (!model.uiState.value.exportInProgress && !aiClipExportActive) {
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
                if (!isBatch) showAcceptedExport()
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
            onAddHighlight = rememberAiClipImporter(state, aiState, { aiWorkspace.uiState.value }, model::onEvent) {
                aiWorkspace.onEvent(AiEvent.LeaveToHome)
                model.onEvent(EditorUiEvent.OpenClipList)
            },
            onOpenSettings = { openSettings(SettingsPage.AiService) },
            modifier = modifier,
            videoPlayer = videoPlayer,
        )
    } else if (page == WorkspacePage.Style && state.document != null) {
        routeState.SaveableStateProvider(WorkspacePage.Style.name) {
            val video = state.video
            val link = state.currentSource as? CommentSource.Link
            val targetVideo = state.canvasTab == CanvasTab.Video && state.compositionAvailable
            val metadata = if (targetVideo) video?.metadata else null
            var drag by remember(state.projectId, state.panel, state.canvasTab, state.style, state.trial, metadata) {
                mutableStateOf<VideoStyle?>(null)
            }
            val projected = if (drag == null) state else state.copy(dragStyle = drag)
            EditorWorkspaceScreen(projected, createPreview, playback, model::onEvent, back,
                templatePanel = { TemplatePanelContent(state, templateState.templates, loadImage, model::onEvent, openLibrary) },
                canvasPanel = {
                    CanvasPanel(state, pickImage = {
                        pictureProject = state.projectId
                        canvasPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, event = model::onEvent)
                },
                canvasOverlay = if (targetVideo || state.canvasTab == CanvasTab.Danmu) { _, _ ->
                    CanvasRegionOverlay(
                        state.style, projected.previewStyle, targetVideo, metadata, onDrag = { drag = it },
                    ) {
                        model.onEvent(EditorUiEvent.StyleChanged(it))
                    }
                } else null,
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
                            liveId = projectLiveId,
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
                        // LinkSubmitted 会先检查云端历史；只有确认无历史或旧服务端不支持时才进入下载与分析。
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
                    page = WorkspacePage.Preview
                }, videoPlayer = videoPlayer,
                aiNeedsReplayDownload = link != null && state.replayDownloadable && video?.available != true,
                onOpenReplayTaskDetail = replayTaskId?.let { taskId ->
                    {
                        openTaskDetail(
                            TaskKey(TaskOwner.Device, TaskKind.ReplayDownload, taskId),
                        )
                    }
                })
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
        MyTemplatesScreen(templateState, loadImage, { event ->
            if (event is CustomTemplateEvent.Open && event.use) chooseTemplate(event.id)
            else templates.onEvent(event)
        }, onNew = { openTemplate(true, TemplateEditorAction.Region) }, onBack = back)
    } else if (page == WorkspacePage.TemplateEditor) {
        CustomTemplateEditorScreen(templateState, state, createPreview, loadImage, templates::onEvent,
            onPick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onClose = back, initialAction = initialTemplateAction,
            onActionHandled = { initialTemplateAction = TemplateEditorAction.Region },
            showOutputSettings = templateFrom != WorkspacePage.Style)
    } else if (page == WorkspacePage.Preview && state.document != null) {
        FullscreenEditorPreview(state, createPreview, playback, back, videoPlayer, model::onEvent)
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
        val task = state.renderResult
        if (task != null) {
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
        ExportResultScreen(
            uri,
            gallery,
            back,
            R.string.workspace_back_history,
            startPlayback = true,
            background = saved?.background,
            origin = ResultOrigin.Gallery,
        )
    } else if (page == WorkspacePage.TaskResult && taskResultUri != null) {
        ExportResultScreen(
            uri = checkNotNull(taskResultUri),
            model = gallery,
            onBack = {
                taskResultUri = null
                page = WorkspacePage.TaskDetail
            },
            origin = ResultOrigin.TaskDetail,
        )
    } else {
        val destination = when (page) {
            WorkspacePage.History, WorkspacePage.TaskCenter, WorkspacePage.TaskDetail -> WorkspaceDestination.History
            WorkspacePage.Settings -> WorkspaceDestination.Settings
            else -> WorkspaceDestination.Home
        }
        WorkspaceNavigation(destination, onSelect = {
            if (page == WorkspacePage.TaskDetail || page == WorkspacePage.TaskCenter || pendingTaskDetail) {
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
                WorkspacePage.TaskResult -> "TaskResult"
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
                    TaskDetailScreen(
                        state = taskCenterState,
                        onBack = back,
                        onOpenResult = openTaskResult,
                        onAction = handleTaskAction,
                        actionError = taskActionError,
                    )
                } else if (page == WorkspacePage.History) {
                    ExportHistoryScreen(gallery, onOpen = { video ->
                        historyUri = video.uri
                        page = WorkspacePage.HistoryResult
                    }, navigation = navigation, onStart = { page = WorkspacePage.Home },
                        task = state.export, onTask = showTask,
                        onOpenTaskCenter = {
                            if (!exportBusy) {
                                taskCenterReturn = WorkspacePage.History
                                page = WorkspacePage.TaskCenter
                            }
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
                        onNewTemplate = { openTemplate(true, TemplateEditorAction.Region) },
                        templates = templateState.templates,
                        onApplyTemplate = chooseTemplate,
                        loadImage = loadImage,
                        navigation = navigation,
                        aiState = aiState,
                        onAiEvent = aiWorkspace::onEvent,
                        onOpenAi = openAiFromHome,
                        onPickLocalVideo = { localPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                        taskHighlights = taskHighlights,
                        onOpenTaskHighlight = { row -> openTaskDetail(row.key) },
                        onOpenTaskCenter = {
                            if (!exportBusy) {
                                taskCenterReturn = WorkspacePage.Home
                                taskCenter.onEvent(TaskCenterUiEvent.SelectFilter(com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterFilter.All))
                                page = WorkspacePage.TaskCenter
                            }
                        },
                    )
                }
            }
        }
    }
    pendingTaskProjectSwitch?.let { row ->
        val projectId = row.projectId
        AlertDialog(
            onDismissRequest = { pendingTaskProjectSwitch = null },
            title = { Text(stringResource(R.string.d3_task_project_switch_title)) },
            text = { Text(stringResource(R.string.d3_task_project_switch_message)) },
            confirmButton = {
                TextButton(
                    enabled = !projectId.isNullOrBlank(),
                    onClick = {
                        pendingTaskProjectSwitch = null
                        if (!projectId.isNullOrBlank()) {
                            pendingOpenProjectId = projectId
                            model.onEvent(
                                EditorUiEvent.OpenProjectTarget(
                                    OpenTarget(
                                        projectId = projectId,
                                        panel = null,
                                        requestId = "task:${row.key.kind.name}:${row.key.sourceId}:$projectId",
                                    ),
                                ),
                            )
                        }
                    },
                    modifier = Modifier.testTag("task.project-switch.confirm"),
                ) { Text(stringResource(R.string.d3_task_project_switch_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingTaskProjectSwitch = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/** 成功页的音轨说明，取自导出时写入任务快照的音轨。 */
@Composable
private fun exportAudioNote(audio: ExportAudioTrack): String =
    stringResource(R.string.workspace_result_audio, stringResource(audioStateOf(audio).label))
