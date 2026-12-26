package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.visualSize
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSlider
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerTrack
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private val WorkspaceTransportBarHeight = 48.dp

internal data class WorkspaceLayout(
    val wide: Boolean,
    val toolsHeightDp: Int,
    val toolsWidthDp: Int,
    val topDp: Int,
    val navigationDp: Int,
)

/** 按扣除系统栏后的窗口统一预算，短分屏将三行工具放到预览右侧。 */
internal fun workspaceLayout(widthDp: Int, heightDp: Int, fontScale: Float): WorkspaceLayout {
    val short = heightDp < 500
    val wide = widthDp >= 600 || short
    val toolsHeight = when {
        short -> 200
        fontScale >= 1.5f -> 232
        heightDp >= 720 -> 224
        else -> 200
    }
    val toolsWidth = when {
        !wide -> widthDp
        widthDp >= 600 -> (widthDp * 0.45f).toInt().coerceIn(320, 440)
        // 左侧至少容纳三个 48dp 按钮及两侧留白。
        else -> (widthDp - 152).coerceIn(168, 320)
    }
    return WorkspaceLayout(
        wide, toolsHeight, toolsWidth,
        topDp = if (short) 48 else 56,
        navigationDp = if (short) 48 else 60,
    )
}

/** 顶栏呈现输出档位，画面比例的试用和切换不改变同档位的名称。 */
internal fun outputSpecLabel(size: VideoFrameSize): String {
    val edge = minOf(size.width, size.height)
    val standard = standardResolutionIndex(size) != null ||
        (size.visualAspect != VideoAspect.Landscape.label &&
            RATIO_PANEL_ASPECTS.any { it.label == size.visualAspect } &&
            edge in listOf(480, 720, 1080) && visualSize(size.visualAspect, edge) == size)
    return if (standard) "${edge}p" else "${size.width}×${size.height}"
}

private fun Panel.titleRes(): Int = when (this) {
    Panel.Style -> R.string.workbench_style
    Panel.Video -> R.string.workbench_video
    Panel.Canvas -> R.string.workbench_canvas
    Panel.Template -> R.string.ue101_workspace_template
    Panel.Clips -> R.string.workbench_clips
    Panel.Ai -> R.string.workbench_ai
}

private fun Panel.panelDescriptionRes(): Int = when (this) {
    Panel.Style -> R.string.workspace_panel_style
    Panel.Video -> R.string.workspace_panel_video
    Panel.Canvas -> R.string.workspace_panel_canvas
    Panel.Template -> R.string.ue101_workspace_template_panel
    Panel.Clips -> R.string.workspace_panel_clips
    Panel.Ai -> R.string.workspace_panel_ai
}

@Composable
internal fun EditorWorkspaceScreen(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
    onBack: () -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit = {},
    onLibrary: () -> Unit = {},
    loadImage: (suspend (BackgroundImage, Int) -> Bitmap)? = null,
    loadVideoThumbnail: suspend (String, Int) -> ByteArray?,
    outputChoices: WorkspaceOutput?,
    onOutputRequest: (VideoStyle) -> Unit,
    onGenerate: () -> Unit = {},
    /** UE-07 统一导出设置入口；提供时顶栏导出按钮打开统一设置面板。 */
    onExportRequest: ((ProjectExportChoice) -> Unit)? = null,
    onFullscreen: () -> Unit,
    videoPlayer: VideoPlayer? = null,
    onAnalyze: (() -> Unit)? = null,
    aiNeedsReplayDownload: Boolean = false,
    aiState: AiWorkspaceUiState? = null,
    onOpenAiWorkspace: (() -> Unit)? = null,
    onOpenAiLogin: (() -> Unit)? = null,
    onOpenAiSettings: (() -> Unit)? = null,
    onAiEvent: ((AiEvent) -> Unit)? = null,
    onOpenReplayTaskDetail: (() -> Unit)? = null,
    templatePanel: @Composable () -> Unit = {},
    canvasPanel: @Composable () -> Unit = {},
) {
    ObservePreviewClip(state, playback)
    val panel = state.panel
    val activeBatch = state.projectExport?.takeIf { state.projectExportVisible }
    val exportLocked = activeBatch?.active == true
    BackHandler(enabled = playback.previewActive) { playback.exitPreview() }
    LaunchedEffect(state.projectId, state.video?.takeIf { it.available }?.id, state.video?.takeIf { it.available }?.fingerprint) {
        val usable = state.video?.takeIf { it.available }
        playback.onProjectContextChanged(state.projectId, usable?.id, usable?.fingerprint)
    }
    val trial = state.trial
    val locked = exportLocked || trial?.committing == true
    val editsEnabled = !exportLocked && trial == null
    val leave: () -> Unit = {
        if (!locked) {
            if (trial != null) onEvent(EditorUiEvent.CancelTrial) else onBack()
        }
    }
    BackHandler(enabled = trial != null, onBack = leave)
    var projectMenu by rememberSaveable(state.projectId) { mutableStateOf(false) }
    var showOutputOverlay by rememberSaveable { mutableStateOf(false) }
    var showExportSettings by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editsEnabled) {
        if (!editsEnabled) {
            projectMenu = false
            showOutputOverlay = false
            showExportSettings = false
        }
    }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var confirmAiDownload by rememberSaveable { mutableStateOf(false) }
    val panelStates = rememberSaveableStateHolder()
    val style = state.style
    LaunchedEffect(style.customBackground?.image, style.size, state.effectiveFrameRateFps) { onOutputRequest(style) }
    BackHandler(enabled = showOutputOverlay) { showOutputOverlay = false }
    BackHandler(enabled = state.projectExportVisible && state.projectExport != null) {
        // 运行中由批量导出面板内部的确认对话框处理，不能直接收起。
        if (state.projectExport?.active != true) onEvent(EditorUiEvent.DismissProjectExport)
    }
    BackHandler(enabled = showExportSettings && !state.projectExportVisible) {
        showExportSettings = false
    }
    val startExportLabel = stringResource(
        if (state.effectiveExportMode == ExportMode.Composition) R.string.workbench_start_composition_export
        else R.string.workbench_start_danmu_export,
    )
    val outputSpec = outputSpecLabel(state.style.size)
    val outputSpecDescription = stringResource(R.string.workbench_output_spec_entry, outputSpec)
    val requestAnalyze: (() -> Unit)? = onAnalyze?.let { analyze ->
        {
            if (aiNeedsReplayDownload) confirmAiDownload = true else analyze()
        }
    }
    val openAiWorkspace: () -> Unit = { onOpenAiWorkspace?.invoke() }
    val openAiLogin: () -> Unit = { if (onOpenAiLogin != null) onOpenAiLogin() else onOpenAiWorkspace?.invoke() }

    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val layout = workspaceLayout(maxWidth.value.toInt(), maxHeight.value.toInt(), LocalDensity.current.fontScale)
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                    Row(
                        Modifier.fillMaxWidth().height(layout.topDp.dp)
                            .padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = leave, enabled = !locked) {
                            Icon(
                                painterResource(R.drawable.ic_workspace_back),
                                contentDescription = stringResource(R.string.workspace_back),
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            val menuLabel = stringResource(R.string.ue101_workspace_project_options)
                            Row(
                                Modifier.fillMaxWidth().height(48.dp).testTag("workspace.project.menu")
                                    .clickable(enabled = editsEnabled, role = Role.Button) { projectMenu = true }
                                    .semantics { contentDescription = menuLabel },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    state.sourceName.ifBlank { stringResource(R.string.studio_edit_title) },
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                WorkspaceGlyph(Glyph.More, null)
                            }
                            DropdownMenu(expanded = projectMenu, onDismissRequest = { projectMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.style_restore_project)) },
                                    onClick = {
                                        projectMenu = false
                                        confirmReset = true
                                    },
                                )
                            }
                        }
                        Surface(
                            onClick = { showOutputOverlay = !showOutputOverlay },
                            enabled = editsEnabled,
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                .testTag("editor-output-spec")
                                .semantics(mergeDescendants = true) {
                                    contentDescription = outputSpecDescription
                                    role = Role.Button
                                },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    outputSpec,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                WorkspaceGlyph(
                                    Glyph.Down, null, Modifier.size(14.dp),
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Button(
                            onClick = {
                                showOutputOverlay = false
                                if (onExportRequest != null) {
                                    onExportRequest(state.quickExportChoice())
                                } else {
                                    onGenerate()
                                }
                            },
                            enabled = state.canExport && state.frameRateAuthorizedForExport && editsEnabled,
                            modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                .testTag("workspace.export")
                                .semantics { contentDescription = startExportLabel },
                            shape = MaterialTheme.shapes.large,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                stringResource(R.string.workbench_export),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            },
            bottomBar = {
                Column(Modifier.testTag("editor-tool-bar")) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    EditorPanelBar(panel, layout.navigationDp.dp, enabled = !locked) { target ->
                        showOutputOverlay = false
                        showExportSettings = false
                        if (target != panel) {
                            if (trial != null) onEvent(EditorUiEvent.CancelTrial)
                            onEvent(EditorUiEvent.PickPanel(target))
                        }
                    }
                }
            },
        ) { insets ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
                val narrowMonitor = maxWidth - layout.toolsWidthDp.dp < 280.dp
                val previewError = when {
                    activeBatch != null || showExportSettings -> null
                    else -> state.projectExportError ?: state.settingsError ?: when {
                        panel == Panel.Clips -> null
                        state.clip == null && !state.preparingTimeline -> stringResource(R.string.range_needs_repair)
                        !state.formValid -> stringResource(R.string.editor_invalid_fields)
                        else -> null
                    }
                }
                val monitor: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier) {
                        WorkspacePreview(
                            state = state,
                            createPreview = createPreview,
                            playback = playback,
                            videoPlayer = videoPlayer,
                            error = previewError,
                            editable = editsEnabled && state.ready && !state.exportInProgress && !state.videoLoading,
                            onCommit = { onEvent(EditorUiEvent.StyleChanged(it)) },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                        WorkspaceTransportBar(
                            state, playback, onFullscreen, onEvent,
                            compact = layout.wide && narrowMonitor,
                        )
                        WorkspaceTimeline(state, playback)
                    }
                }
                val tools: @Composable (Modifier) -> Unit = { modifier ->
                    Surface(
                        modifier.testTag("editor-parameters"),
                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        panelStates.SaveableStateProvider(state.projectId.orEmpty() + "." + panel.name) {
                            Column(Modifier.fillMaxSize()) {
                                when (panel) {
                                    Panel.Style -> StylePanelContent(
                                        state = state,
                                        onEvent = onEvent,
                                    )
                                    Panel.Template -> templatePanel()
                                    Panel.Video -> VideoAssetPanel(
                                        state = state,
                                        onEvent = onEvent,
                                        loadThumbnail = loadVideoThumbnail,
                                        onAdjustRange = { onEvent(EditorUiEvent.OpenClipRange) },
                                        onOpenTaskDetail = onOpenReplayTaskDetail,
                                    )
                                    Panel.Canvas -> canvasPanel()
                                    Panel.Clips -> ClipsPanelContent(
                                        onExportRequest = onExportRequest?.takeUnless { aiState?.clipExport?.queue?.active == true },
                                        state = state,
                                        playback = playback,
                                        onEvent = onEvent,
                                        onViewAi = { onEvent(EditorUiEvent.PickPanel(Panel.Ai)) },
                                        onPreviewClip = { clip ->
                                            playback.previewProjectClip(clip.id, state.resolveClipLocate(clip))
                                        },
                                    )
                                    Panel.Ai -> AiPanelContent(
                                        state = state,
                                        aiState = aiState,
                                        callbacks = AiPanelCallbacks(
                                            onOpenWorkspace = openAiWorkspace,
                                            onOpenLogin = openAiLogin,
                                            onOpenVideoPanel = { onEvent(EditorUiEvent.PickPanel(Panel.Video)) },
                                            onContinueEditing = { onEvent(EditorUiEvent.PickPanel(Panel.Clips)) },
                                            onStartAnalysis = if (aiState?.serviceEnabled == true) requestAnalyze else null,
                                            onOpenSettings = onOpenAiSettings,
                                            onAiEvent = onAiEvent,
                                            onCaptions = { onEvent(EditorUiEvent.SetCaptions(it)) },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                // 同一组合位置承载两种排列。改变窗口时不会重建选中的子页或丢失时间轴状态。
                val toolsHeight = layout.toolsHeightDp.dp
                val toolsWidth = layout.toolsWidthDp.dp
                val monitorBounds = if (layout.wide) {
                    Modifier.width((maxWidth - toolsWidth).coerceAtLeast(0.dp)).fillMaxHeight()
                } else {
                    Modifier.fillMaxWidth().height((maxHeight - toolsHeight).coerceAtLeast(0.dp))
                }
                val toolsBounds = if (layout.wide) {
                    Modifier.align(Alignment.CenterEnd).width(toolsWidth)
                } else {
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                }
                monitor(monitorBounds)
                tools(toolsBounds.height(toolsHeight))
                if (activeBatch != null) {
                    val scrimInteraction = remember { MutableInteractionSource() }
                    Box(
                        Modifier.matchParentSize()
                            .testTag("export.batch.scrim")
                            .background(Color.Black.copy(alpha = 0.32f))
                            .clickable(
                                interactionSource = scrimInteraction,
                                indication = null,
                                onClick = {
                                    if (!activeBatch.active) onEvent(EditorUiEvent.DismissProjectExport)
                                },
                            ),
                    )
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .heightIn(max = (maxHeight * 0.9f).coerceAtLeast(180.dp))
                            .imePadding().navigationBarsPadding()
                            .pointerInput(Unit) { detectTapGestures { } }
                            .testTag("export.batch.surface"),
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 3.dp,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        ) {
                            ProjectExportBatchContent(
                                batch = activeBatch,
                                error = state.projectExportError,
                                onRetry = { itemId -> onEvent(EditorUiEvent.RetryProjectExportItem(itemId)) },
                                onRecheck = { itemId -> onEvent(EditorUiEvent.RecheckProjectExportItem(itemId)) },
                                onCancel = { onEvent(EditorUiEvent.CancelProjectExport) },
                                onDismiss = { onEvent(EditorUiEvent.DismissProjectExport) },
                                outputSpec = "${state.style.size.width}×${state.style.size.height} · ${state.effectiveFrameRateFps} FPS",
                            )
                        }
                    }
                } else if (showExportSettings && onExportRequest != null) {
                    val scrimInteraction = remember { MutableInteractionSource() }
                    Box(
                        Modifier.matchParentSize()
                            .testTag("export.settings.scrim")
                            .background(Color.Black.copy(alpha = 0.32f))
                            .clickable(
                                interactionSource = scrimInteraction,
                                indication = null,
                                onClick = {
                                    showExportSettings = false
                                    onEvent(EditorUiEvent.DismissProjectExport)
                                },
                            ),
                    )
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .heightIn(max = (maxHeight * 0.9f).coerceAtLeast(180.dp))
                            .imePadding().navigationBarsPadding()
                            .pointerInput(Unit) { detectTapGestures { } }
                            .testTag("export.sheet.surface"),
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 3.dp,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        ) {
                            key(state.projectId) {
                                ProjectExportSettingsContent(
                                    state = state,
                                    onEvent = onEvent,
                                    onStart = { choice ->
                                        showExportSettings = false
                                        onExportRequest(choice)
                                    },
                                    onAdjustSpec = { showOutputOverlay = true },
                                    onDismiss = {
                                        showExportSettings = false
                                        onEvent(EditorUiEvent.DismissProjectExport)
                                    },
                                )
                            }
                        }
                    }
                }
                if (showOutputOverlay) {
                    val scrimInteraction = remember { MutableInteractionSource() }
                    Box(
                        Modifier.matchParentSize()
                            .testTag("output-spec-scrim")
                            .background(Color.Black.copy(alpha = 0.32f))
                            .clickable(
                                interactionSource = scrimInteraction,
                                indication = null,
                                onClick = { showOutputOverlay = false },
                            ),
                    )
                    key(state.projectId) {
                        OutputSpecOverlay(
                            onChooseRange = if (onExportRequest == null || showExportSettings) null else ({
                                showOutputOverlay = false
                                showExportSettings = true
                            }),
                            state = state,
                            onEvent = onEvent,
                            modifier = Modifier.align(Alignment.TopCenter)
                                .imePadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .fillMaxWidth()
                                .heightIn(max = (maxHeight - 16.dp).coerceAtLeast(120.dp)),
                        )
                    }
                }
            }
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.style_restore_project)) },
        text = { Text(stringResource(R.string.workbench_reset_prompt)) },
        confirmButton = { TextButton(onClick = {
            confirmReset = false
            onEvent(EditorUiEvent.ResetStyle)
        }) { Text(stringResource(R.string.style_restore_project)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
    if (confirmAiDownload && onAnalyze != null) AlertDialog(
        onDismissRequest = { confirmAiDownload = false },
        title = { Text(stringResource(R.string.workspace_ai_download_confirm_title)) },
        text = { Text(stringResource(R.string.workspace_ai_download_confirm_message)) },
        confirmButton = { TextButton(
            onClick = { confirmAiDownload = false; onAnalyze() },
            modifier = Modifier.testTag("workspace-ai-download-confirm"),
        ) { Text(stringResource(R.string.workspace_ai_download_start)) } },
        dismissButton = { TextButton(onClick = { confirmAiDownload = false }) {
            Text(stringResource(R.string.workspace_ai_download_cancel))
        } },
    )
}

@Composable
private fun WorkspacePreview(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    videoPlayer: VideoPlayer?,
    editable: Boolean,
    onCommit: (VideoStyle) -> Unit,
    error: String?,
    modifier: Modifier,
) {
    val asset = state.video?.takeIf { it.available }
    val player = videoPlayer
    val layout = state.canvasTab.takeIf { state.panel == Panel.Canvas }
    val comments = layout == CanvasTab.Danmu
    val handles = comments || layout == CanvasTab.Video
    var drag by remember(state.projectId, state.panel, layout, state.style, asset, editable) {
        mutableStateOf<VideoStyle?>(null)
    }
    val previewStyle = drag ?: state.previewStyle
    val dragging = drag != null
    val overlay: MonitorVideoLayer? = if (editable && (comments || asset != null)) {
        { _, _ ->
            CanvasRegionOverlay(
                base = state.style, preview = previewStyle, video = !comments,
                metadata = if (comments) null else asset?.metadata,
                showHandles = handles, onDrag = { drag = it }, commit = onCommit,
            )
        }
    } else null
    var resumeAfterDrag by remember(state.projectId, asset?.id) { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (dragging) {
            resumeAfterDrag = playback.playing
            playback.pause()
        } else if (resumeAfterDrag) {
            resumeAfterDrag = false
            if (!playback.playing) playback.toggle(state.playbackDurationUs)
        }
    }
    RunVideoAsset(
        player = player,
        asset = asset,
        playback = playback,
        style = previewStyle,
        initialUs = state.restoredPositionUs
            ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + state.style.animationMs) * 1_000,
        durationUs = state.playbackDurationUs,
    )
    val video: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width -> VideoSurfaceLayer(player, asset, previewStyle, width) }
    } else null
    val frame = rememberProjectMonitorFrame(
        state.timeline, previewStyle.copy(speech = state.speechTrack), createPreview, playback,
    )
    BoxWithConstraints(modifier.background(ViewerMatte).testTag("workspace.preview")) {
        MonitorCanvas(
            outputSize = previewStyle.size,
            frame = frame,
            simulate = playback.simulate && previewStyle.customBackground == null,
            heightLimit = maxHeight,
            modifier = Modifier.fillMaxSize().testTag("editor-fixed-monitor"),
            video = video,
            overlay = overlay,
        )
        // 错误提示只占预览内部一行，窄窗口横向查看全文，不能遮住播控或右侧工具。
        var dismissed by rememberSaveable(error, state.projectId) { mutableStateOf(false) }
        if (error != null && !dismissed) {
            Surface(
                onClick = { dismissed = true },
                modifier = Modifier.align(Alignment.TopCenter).testTag("workspace.export.error"),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                key(error) {
                    Text(
                        error,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
        PlaybackPreviewBanner(
            playback,
            Modifier.align(Alignment.BottomCenter).background(ViewerMatte.copy(alpha = 0.84f)),
            onRetry = { playback.toggle(state.playbackDurationUs) },
        )
    }
}

@Composable
private fun WorkspaceTransportBar(
    state: EditorUiState,
    playback: EditorPlayback,
    onFullscreen: () -> Unit,
    onEvent: (EditorUiEvent) -> Unit,
    compact: Boolean,
) {
    val durationUs = state.playbackDurationUs
    val length = (playback.endUs(durationUs) - playback.startUs).coerceAtLeast(1L)
    val asset = state.video
    val hasAudio = asset?.available == true && asset.metadata.hasAudio
    val audioEnabled = hasAudio && state.style.videoKeepAudio
    if (compact) {
        Box(
            Modifier.fillMaxWidth().height(32.dp).background(ViewerMatte),
            contentAlignment = Alignment.Center,
        ) {
            TransportTimeText(playback, length, Modifier.horizontalScroll(rememberScrollState()))
        }
    }
    Row(
        Modifier.fillMaxWidth().height(WorkspaceTransportBarHeight).background(ViewerMatte)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.SpaceEvenly else Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = { playback.toggle(durationUs) }, enabled = state.ready) {
            WorkspaceGlyph(
                if (playback.playing) Glyph.Pause else Glyph.Play,
                stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play),
                tint = ViewerForeground,
            )
        }
        if (!compact) {
            TransportTimeText(playback, length, Modifier.weight(1f).padding(start = 4.dp).horizontalScroll(rememberScrollState()))
        }
        IconButton(
            onClick = {
                if (hasAudio) onEvent(EditorUiEvent.StyleChanged(state.style.copy(videoKeepAudio = !state.style.videoKeepAudio)))
            },
            enabled = hasAudio && state.trial == null,
        ) {
            WorkspaceGlyph(
                Glyph.Sound,
                stringResource(if (audioEnabled) R.string.workbench_audio_original else R.string.workspace_audio_muted),
                tint = if (audioEnabled) ViewerForeground else ViewerSecondary,
            )
        }
        IconButton(onClick = onFullscreen, enabled = state.ready) {
            WorkspaceGlyph(Glyph.Fullscreen, stringResource(R.string.workbench_fullscreen), tint = ViewerForeground)
        }
    }
}

@Composable
internal fun VideoSelectionBar(
    style: VideoStyle,
    onEvent: (EditorUiEvent) -> Unit,
    onReset: () -> Unit,
    onDeselect: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VideoRegionWarning(style) { onReset() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.workbench_region_full), color = ViewerForeground)
            }
            TextButton(onClick = onDeselect, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.video_region_deselect), color = ViewerSecondary)
            }
        }
    }
}

/** 全屏预览复用播控栏：保留滑动条，退出后回到工作台面板与播放位置。 */
@Composable
internal fun WorkspaceTransport(playback: EditorPlayback, durationUs: Long, enabled: Boolean, onFullscreen: (() -> Unit)? = null) {
    val length = playback.endUs(durationUs) - playback.startUs
    val seekLabel = stringResource(R.string.workspace_seek)
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    if (largeFont) {
        // 大字号下把滑动条放到第二行，时间保持单行不拆字，避免与播放/全屏按钮挤压。
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { playback.toggle(durationUs) }, enabled = enabled) {
                    WorkspaceGlyph(if (playback.playing) Glyph.Pause else Glyph.Play,
                        stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play), tint = ViewerForeground)
                }
                TransportTimeText(playback, length, Modifier.weight(1f))
                if (onFullscreen != null) IconButton(onClick = onFullscreen, enabled = enabled) {
                    WorkspaceGlyph(Glyph.Fullscreen, stringResource(R.string.workbench_fullscreen), tint = ViewerForeground)
                }
            }
            TransportSeekSlider(playback, durationUs, length, enabled, seekLabel,
                Modifier.fillMaxWidth().padding(horizontal = 10.dp))
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playback.toggle(durationUs) }, enabled = enabled) {
                WorkspaceGlyph(if (playback.playing) Glyph.Pause else Glyph.Play,
                    stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play), tint = ViewerForeground)
            }
            TransportTimeText(playback, length, Modifier)
            TransportSeekSlider(playback, durationUs, length, enabled, seekLabel, Modifier.weight(1f).padding(horizontal = 6.dp))
            if (onFullscreen != null) IconButton(onClick = onFullscreen, enabled = enabled) {
                WorkspaceGlyph(Glyph.Fullscreen, stringResource(R.string.workbench_fullscreen), tint = ViewerForeground)
            }
        }
    }
}

@Composable
private fun TransportTimeText(playback: EditorPlayback, length: Long, modifier: Modifier = Modifier) {
    val elapsedUs by remember(playback, length) {
        derivedStateOf { (playback.timeUs() - playback.startUs).coerceIn(0L, length.coerceAtLeast(0L)) }
    }
    Text(
        "${formatTimelineTime(elapsedUs)} / ${formatTimelineTime(length)}",
        modifier = modifier,
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.labelMedium,
        color = ViewerForeground,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun TransportSeekSlider(
    playback: EditorPlayback,
    durationUs: Long,
    length: Long,
    enabled: Boolean,
    seekLabel: String,
    modifier: Modifier = Modifier,
) {
    val elapsedUs by remember(playback, length) {
        derivedStateOf { (playback.timeUs() - playback.startUs).coerceIn(0L, length.coerceAtLeast(0L)) }
    }
    WorkspaceSlider(
        (elapsedUs.toDouble() / length.coerceAtLeast(1)).toFloat(),
        { playback.seekFraction(it, durationUs) },
        0f..1f,
        modifier.semantics { contentDescription = seekLabel },
        enabled,
        activeColor = ViewerAccent,
        disabledColor = ViewerSecondary,
        trackColor = ViewerTrack,
    )
}

@Composable
private fun EditorPanelBar(selected: Panel, height: Dp, enabled: Boolean, onSelect: (Panel) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Panel.entries.forEach { panel ->
            val active = panel == selected
            val label = stringResource(panel.titleRes())
            val description = stringResource(panel.panelDescriptionRes())
            val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).height(height)
                    .testTag("workspace.panel.${panel.name.lowercase()}")
                    .selectable(selected = active, enabled = enabled, role = Role.Tab, onClick = { onSelect(panel) })
                    .semantics { contentDescription = description }
                    .padding(horizontal = 1.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (height > 48.dp) {
                    Box(
                        Modifier.size(width = 48.dp, height = 24.dp).background(
                            if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            RoundedCornerShape(14.dp),
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        WorkspaceGlyph(
                            when (panel) {
                                Panel.Video -> Glyph.Video
                                Panel.Canvas -> Glyph.Layout
                                Panel.Template -> Glyph.Template
                                Panel.Clips -> Glyph.Clip
                                Panel.Ai -> Glyph.Ai
                                Panel.Style -> Glyph.Type
                            },
                            null,
                            Modifier.size(20.dp),
                            tint,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}
