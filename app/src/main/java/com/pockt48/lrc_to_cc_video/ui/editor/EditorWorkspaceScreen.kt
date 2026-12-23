package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.LocateKind
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSlider
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerTrack
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private enum class PanelHeight(@param:StringRes val label: Int) {
    Collapsed(R.string.workbench_collapsed), Normal(R.string.workbench_regular), Expanded(R.string.workbench_expanded),
}

// IME 编辑模式的自适应布局参数：按实际测量高度与预算分配，不绑定具体设备像素。
private val WorkspaceTransportBarHeight = 48.dp
/** 比例菜单内容高度（形状+底部文字+内边距），用于比例模式下为预览预留空间。 */
private val RatioPanelContentHeight = 96.dp
private val ImePanelMinHeight = 220.dp
private val ImeTimelineMinHeight = 420.dp
private val ImeTransportMinHeight = 200.dp
private val ImePreviewMinHeight = 56.dp
private val ImeLayoutGap = 8.dp
private val ImeCompactChromeMaxHeight = 260.dp
private val ImeCompactHeightThreshold = 460.dp
private val ImeWideCompactHeightThreshold = 160.dp

/** 顶栏输出规格文案：仅冻结契约标准档使用简称（480p 按 D-003 使用 854×480），其余真实尺寸全部明示。 */
internal fun outputSpecLabel(size: VideoFrameSize): String = when {
    size == VideoFrameSize.Custom(854, 480) -> "480p"
    size == VideoSize.LANDSCAPE_MEDIUM -> "720p"
    size == VideoSize.LANDSCAPE_LARGE -> "1080p"
    else -> "${size.width}×${size.height}"
}

private fun Panel.titleRes(): Int = when (this) {
    Panel.Style -> R.string.workbench_style
    Panel.Video -> R.string.workbench_video
    Panel.Canvas -> R.string.workbench_canvas
    Panel.Ratio -> R.string.workbench_ratio
    Panel.Clips -> R.string.workbench_clips
    Panel.Ai -> R.string.workbench_ai
}

private fun Panel.panelDescriptionRes(): Int = when (this) {
    Panel.Style -> R.string.workspace_panel_style
    Panel.Video -> R.string.workspace_panel_video
    Panel.Canvas -> R.string.workspace_panel_canvas
    Panel.Ratio -> R.string.workspace_panel_ratio
    Panel.Clips -> R.string.workspace_panel_clips
    Panel.Ai -> R.string.workspace_panel_ai
}

private fun Panel.semanticKey(): String = when (this) {
    Panel.Style -> "style"
    Panel.Video -> "video"
    Panel.Canvas -> "canvas"
    Panel.Ratio -> "ratio"
    Panel.Clips -> "clips"
    Panel.Ai -> "ai"
}

@Composable
internal fun EditorWorkspaceScreen(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
    onBack: () -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    loadVideoThumbnail: suspend (String, Int) -> ByteArray?,
    outputChoices: WorkspaceOutput?,
    onOutputRequest: (VideoStyle) -> Unit,
    onGenerate: () -> Unit = {},
    /** UE-07 统一导出设置入口；提供时顶栏导出按钮打开统一设置面板。 */
    onExportRequest: ((ProjectExportChoice) -> Unit)? = null,
    onFullscreen: () -> Unit,
    onSaveDefaults: (() -> Unit)? = null,
    videoPlayer: VideoPlayer? = null,
    onAnalyze: (() -> Unit)? = null,
    aiNeedsReplayDownload: Boolean = false,
    aiState: AiWorkspaceUiState? = null,
    onOpenAiWorkspace: (() -> Unit)? = null,
    onOpenAiLogin: (() -> Unit)? = null,
    onOpenAiSettings: (() -> Unit)? = null,
    onAiEvent: ((AiEvent) -> Unit)? = null,
    onOpenReplayTaskDetail: (() -> Unit)? = null,
) {
    val panel = state.panel
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeVisible = imeBottomPx > 0
    val activeBatch = state.projectExport?.takeIf { state.projectExportVisible }
    val exportLocked = activeBatch?.active == true
    BackHandler(enabled = playback.previewActive) { playback.exitPreview() }
    LaunchedEffect(state.projectId, state.video?.takeIf { it.available }?.id, state.video?.takeIf { it.available }?.fingerprint) {
        val usable = state.video?.takeIf { it.available }
        playback.onProjectContextChanged(state.projectId, usable?.id, usable?.fingerprint)
    }
    var height by rememberSaveable { mutableStateOf(PanelHeight.Normal) }
    var showSolidRegion by rememberSaveable(state.importRevision) { mutableStateOf(false) }
    var showOutputOverlay by rememberSaveable { mutableStateOf(false) }
    var showExportSettings by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(exportLocked) {
        if (exportLocked) {
            showOutputOverlay = false
            showExportSettings = false
        }
    }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var confirmApplyDefaults by rememberSaveable { mutableStateOf(false) }
    var confirmAiDownload by rememberSaveable { mutableStateOf(false) }
    var chooseTemplatePicture by rememberSaveable { mutableStateOf(false) }
    val panelStates = rememberSaveableStateHolder()
    val resources = LocalResources.current
    val clipAddedMessage = stringResource(R.string.ai_clip_added)
    val clipInvalidDefault = stringResource(R.string.ai_clip_invalid_default)
    val style = state.style
    val picture = style.customBackground
    val ratioMode = panel == Panel.Ratio && !exportLocked
    val currentAspect = (style.size as? VideoSize)?.aspect
    val ratioInitial = currentAspect?.takeIf { it in RATIO_PANEL_ASPECTS } ?: VideoAspect.Landscape
    // 进入比例菜单时按当前比例重置待确认选择；确认后才提交到项目样式。
    var ratioSelection by rememberSaveable(state.projectId, currentAspect, ratioMode) {
        mutableStateOf(ratioInitial)
    }
    var lastNonRatioPanel by rememberSaveable { mutableStateOf(Panel.Style) }
    LaunchedEffect(panel) { if (panel != Panel.Ratio) lastNonRatioPanel = panel }
    val supportedRatioSizes = outputChoices
        ?.takeIf { it.selected == style.size && it.image == style.customBackground?.image }
        ?.takeUnless { it.failed }
        ?.supported
    val confirmRatio: () -> Unit = {
        if (ratioMode) {
            val target = ratioTargetSize(style.size, ratioSelection, supportedRatioSizes)
            if (target != style.size) onEvent(EditorUiEvent.StyleChanged(style.copy(size = target)))
            onEvent(EditorUiEvent.PickPanel(lastNonRatioPanel))
        }
    }
    LaunchedEffect(picture?.image, style.size) { onOutputRequest(style) }
    BackHandler(enabled = showOutputOverlay) { showOutputOverlay = false }
    BackHandler(enabled = state.projectExportVisible && state.projectExport != null) {
        // 运行中由批量导出面板内部的确认对话框处理，不能直接收起。
        if (state.projectExport?.active != true) onEvent(EditorUiEvent.DismissProjectExport)
    }
    BackHandler(enabled = showExportSettings && !state.projectExportVisible) {
        showExportSettings = false
    }
    BackHandler(
        enabled = ratioMode && !showOutputOverlay && !showExportSettings &&
            !(state.projectExportVisible && state.projectExport != null),
    ) {
        onEvent(EditorUiEvent.PickPanel(lastNonRatioPanel))
    }

    if (showSolidRegion) {
        SolidRegionScreen(style, onBack = { showSolidRegion = false }, onApply = { region ->
            onEvent(EditorUiEvent.StyleChanged(style.copy(solidRegion = region)))
            showSolidRegion = false
        })
        return
    }

    val startExportLabel = stringResource(
        if (state.effectiveExportMode == ExportMode.Composition) R.string.workbench_start_composition_export
        else R.string.workbench_start_danmu_export,
    )
    val outputSpec = outputSpecLabel(style.size)
    val outputSpecDescription = stringResource(R.string.workbench_output_spec_entry, outputSpec)
    val requestAnalyze: (() -> Unit)? = onAnalyze?.let { analyze ->
        {
            if (aiNeedsReplayDownload) confirmAiDownload = true else analyze()
        }
    }
    val openAiWorkspace: () -> Unit = { onOpenAiWorkspace?.invoke() }
    val openAiLogin: () -> Unit = { if (onOpenAiLogin != null) onOpenAiLogin() else onOpenAiWorkspace?.invoke() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val availableHeightDp = maxHeight - with(density) { imeBottomPx.toDp() }
    // 极小可见高度（典型为横屏大键盘或 adjustResize 剩余高度）下临时折叠顶栏、面板栏与拖动手柄。
    val compactImeChrome = availableHeightDp < ImeCompactChromeMaxHeight
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            if (!compactImeChrome) Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().height(56.dp)
                        .padding(start = 4.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { if (!exportLocked) onBack() }, enabled = !exportLocked) {
                        Icon(
                            painterResource(R.drawable.ic_workspace_back),
                            contentDescription = stringResource(R.string.workspace_back),
                        )
                    }
                    Text(
                        state.sourceName.ifBlank { stringResource(R.string.studio_edit_title) },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val density = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                onClick = { if (!exportLocked) showOutputOverlay = !showOutputOverlay },
                                enabled = !exportLocked,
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
                                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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
                                        showExportSettings = true
                                    } else {
                                        onGenerate()
                                    }
                                },
                                enabled = state.canExport && state.frameRateAuthorizedForExport && !exportLocked,
                                modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                    .testTag("workspace.export")
                                    .semantics { contentDescription = startExportLabel },
                                shape = MaterialTheme.shapes.large,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    stringResource(R.string.workbench_export),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        bottomBar = {
            if (!compactImeChrome) {
                if (ratioMode) {
                    RatioBottomBar(onConfirm = confirmRatio)
                } else Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.navigationBarsPadding().testTag("editor-tool-bar")) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        EditorPanelBar(panel, enabled = !exportLocked) { target ->
                            showOutputOverlay = false
                            showExportSettings = false
                            if (height == PanelHeight.Collapsed) height = PanelHeight.Normal
                            onEvent(EditorUiEvent.PickPanel(target))
                        }
                    }
                }
            }
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            val wide = maxWidth >= 600.dp
            val fontScale = LocalDensity.current.fontScale
            val compactPreviewLimit = when {
                maxWidth <= 360.dp || fontScale >= 1.3f -> 152.dp
                else -> 240.dp
            }
            // 键盘弹出（edge-to-edge inset）或窗口被键盘压缩导致可用高度不足时，
            // 按实际测量高度压缩预览/时间轴，并为参数面板保留最小可编辑视口。
            // 常规高度下保持既有布局尺寸不变。
            val compactEditing = imeVisible || compactImeChrome || if (wide) {
                maxHeight < ImeWideCompactHeightThreshold
            } else {
                maxHeight < ImeCompactHeightThreshold
            }
            val transportVisible = !compactEditing || maxHeight >= ImeTransportMinHeight
            val timelineVisible = !compactEditing || maxHeight >= ImeTimelineMinHeight
            val timelineHeight = if (timelineVisible) WorkspaceTimelineHeight else 0.dp
            val chromeHeight = (if (transportVisible) WorkspaceTransportBarHeight else 0.dp) +
                (if (timelineVisible) WorkspaceTimelineHeight else 0.dp)
            val imePreviewBudget = when {
                wide -> (maxHeight - chromeHeight - ImeLayoutGap).coerceAtLeast(0.dp)
                else -> (maxHeight - chromeHeight - ImePanelMinHeight).coerceAtLeast(0.dp)
            }
            val imePreviewLimit = if (imePreviewBudget >= ImePreviewMinHeight) {
                imePreviewBudget.coerceAtMost(compactPreviewLimit)
            } else {
                0.dp
            }
            val previewLimit = when {
                compactEditing -> imePreviewLimit
                wide -> (maxHeight - 170.dp).coerceIn(120.dp, 360.dp)
                ratioMode -> (maxHeight - chromeHeight - RatioPanelContentHeight - 8.dp).coerceAtLeast(120.dp)
                height == PanelHeight.Collapsed -> (maxWidth / style.size.ratio).coerceAtMost(320.dp)
                else -> compactPreviewLimit
            }
            val preview: @Composable () -> Unit = {
                WorkspacePreview(
                    state = state,
                    previewSize = if (ratioMode) {
                        ratioTargetSize(style.size, ratioSelection, supportedRatioSizes)
                    } else {
                        style.size
                    },
                    createPreview = createPreview,
                    playback = playback,
                    heightLimit = previewLimit,
                    onFullscreen = onFullscreen,
                    onEvent = onEvent,
                    videoPlayer = videoPlayer,
                )
            }
            val transport: @Composable () -> Unit = {
                if (transportVisible) {
                    WorkspaceTransportBar(state, playback, onFullscreen, onEvent)
                }
            }
            val timeline: @Composable () -> Unit = {
                // 保留组合以维持时间轴视口状态；IME 紧凑模式下以 0 高度隐藏。
                WorkspaceTimeline(state, playback, height = timelineHeight)
            }
            val compactPanel = ratioMode || height == PanelHeight.Collapsed
            val panelSurface: @Composable (Modifier) -> Unit = { modifier ->
                Surface(
                    modifier,
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        if (compactPanel) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
                    ) {
                        if (ratioMode) {
                            RatioPanelContent(selected = ratioSelection, onSelect = { ratioSelection = it })
                        } else {
                        if (!compactImeChrome) PanelHandle(height) { height = it }
                        // 导出设置/批量面板关闭后，提交前校验或启动失败的错误仍需在当前工作台可见。
                        if (activeBatch == null && !showExportSettings) {
                            state.projectExportError?.let { message ->
                                WorkspaceMessage(
                                    message,
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                                        .testTag("workspace.export.error"),
                                    error = true,
                                )
                            }
                        }
                        if (height != PanelHeight.Collapsed) {
                            panelStates.SaveableStateProvider(panel.name) {
                                val scroll = rememberScrollState()
                                Column(
                                    Modifier.fillMaxWidth().weight(1f).testTag("editor-parameters")
                                        .verticalScroll(scroll)
                                        .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    key(state.projectId, panel) {
                                        when (panel) {
                                            Panel.Style -> StylePanelContent(
                                                state = state,
                                                onEvent = onEvent,
                                                onSaveTemplate = {
                                                    if (picture == null) chooseTemplatePicture = true
                                                    else onTemplate(TemplateEditorAction.Save)
                                                },
                                                onApplyDefaults = { confirmApplyDefaults = true },
                                                onSaveDefaults = onSaveDefaults,
                                                onReset = { confirmReset = true },
                                            )
                                            Panel.Video -> VideoAssetPanel(
                                                state = state,
                                                onEvent = onEvent,
                                                loadThumbnail = loadVideoThumbnail,
                                                onAdjustRange = { onEvent(EditorUiEvent.PickPanel(Panel.Clips)) },
                                                onOpenTaskDetail = onOpenReplayTaskDetail,
                                            )
                                            Panel.Canvas -> CanvasPanelContent(
                                                state = state,
                                                onEvent = onEvent,
                                                onTemplate = onTemplate,
                                                onLibrary = onLibrary,
                                                loadImage = loadImage,
                                                onEditCommentRegion = {
                                                    playback.pause()
                                                    if (picture == null) showSolidRegion = true
                                                    else onTemplate(TemplateEditorAction.Region)
                                                },
                                                onFullscreen = onFullscreen,
                                            )
                                            Panel.Ratio -> RatioPanelContent(
                                                selected = ratioSelection,
                                                onSelect = { ratioSelection = it },
                                            )
                                            Panel.Clips -> ClipsPanelContent(
                                                state = state,
                                                playback = playback,
                                                onEvent = onEvent,
                                                onViewAi = { onEvent(EditorUiEvent.PickPanel(Panel.Ai)) },
                                                onPreviewClip = { clip ->
                                                    playback.applyLocate(state.resolveClipLocate(clip))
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
                                                    onStartAnalysis = if (aiState != null && aiState.serviceEnabled) requestAnalyze else null,
                                                    onOpenSettings = onOpenAiSettings,
                                                    onAiEvent = onAiEvent,
                                                    onLocateHighlight = aiState?.let { ai ->
                                                        { highlight ->
                                                            playback.applyLocate(
                                                                state.resolveAiLocate(
                                                                    ai = ai,
                                                                    startMs = highlight.startMs,
                                                                    endMs = highlight.endMs,
                                                                    title = highlight.title,
                                                                    kind = LocateKind.Highlight,
                                                                ),
                                                            )
                                                        }
                                                    },
                                                    onLocateChapter = aiState?.let { ai ->
                                                        { _, chapter ->
                                                            playback.applyLocate(
                                                                state.resolveAiLocate(
                                                                    ai = ai,
                                                                    startMs = chapter.startMs,
                                                                    endMs = chapter.endMs,
                                                                    title = chapter.title,
                                                                    kind = LocateKind.Chapter,
                                                                ),
                                                            )
                                                        }
                                                    },
                                                    onAddHighlight = aiState?.let { ai ->
                                                        { highlight ->
                                                            when (val resolved = state.resolveAiHighlightClip(ai, highlight.id)) {
                                                                is AiClipImportResolution.Ready -> {
                                                                    onEvent(EditorUiEvent.AddAiClip(resolved.import))
                                                                    onEvent(EditorUiEvent.PickPanel(Panel.Clips))
                                                                    clipAddedMessage
                                                                }
                                                                is AiClipImportResolution.Duplicate ->
                                                                    resources.getString(
                                                                        R.string.ai_clip_duplicate,
                                                                        resolved.existingClipTitle,
                                                                    )
                                                                is AiClipImportResolution.Invalid ->
                                                                    resolved.message.ifBlank { clipInvalidDefault }
                                                            }
                                                        }
                                                    },
                                                ),
                                            )
                                        }
                                    }
                                    state.settingsError?.let { WorkspaceMessage(it, error = true) }
                                    if (panel != Panel.Clips && state.clip == null && !state.preparingTimeline) {
                                        WorkspaceMessage(stringResource(R.string.range_needs_repair), error = true)
                                    }
                                    if (!state.formValid && panel != Panel.Clips) {
                                        WorkspaceMessage(stringResource(R.string.editor_invalid_fields), error = true)
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
            if (wide) {
                val panelWidth = when (height) {
                    PanelHeight.Collapsed -> 48.dp
                    PanelHeight.Expanded -> (maxWidth * 0.48f).coerceIn(340.dp, 400.dp)
                    PanelHeight.Normal -> (maxWidth * 0.42f).coerceIn(320.dp, 380.dp)
                }
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        preview()
                        transport()
                        timeline()
                        Spacer(Modifier.weight(1f))
                    }
                    panelSurface(Modifier.width(panelWidth).fillMaxHeight())
                }
            } else {
                // 预览与时间轴保持固定组合位置，仅通过权重切换面板高度，避免切换比例菜单时重建播放器。
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (ratioMode) Modifier.background(ViewerMatte) else Modifier)
                            .then(if (compactPanel) Modifier.weight(1f) else Modifier),
                    ) {
                        preview()
                        transport()
                        timeline()
                        if (compactPanel) Spacer(Modifier.weight(1f))
                    }
                    panelSurface(
                        if (compactPanel) Modifier.fillMaxWidth()
                        else Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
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
                        state = state,
                        onEvent = onEvent,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .fillMaxWidth()
                            .heightIn(max = (maxHeight - 16.dp).coerceAtLeast(120.dp)),
                    )
                }
            }
        }
    }
    }
    if (confirmApplyDefaults) AlertDialog(
        onDismissRequest = { confirmApplyDefaults = false },
        title = { Text(stringResource(R.string.style_apply_defaults)) },
        text = { Text(stringResource(R.string.style_apply_defaults_confirmation)) },
        confirmButton = { TextButton(onClick = {
            confirmApplyDefaults = false
            onEvent(EditorUiEvent.ApplyDefaultTextStyle)
        }) { Text(stringResource(R.string.studio_apply)) } },
        dismissButton = { TextButton(onClick = { confirmApplyDefaults = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
    if (chooseTemplatePicture) AlertDialog(
        onDismissRequest = { chooseTemplatePicture = false },
        title = { Text(stringResource(R.string.workbench_save_template)) },
        text = { Text(stringResource(R.string.style_template_needs_picture)) },
        confirmButton = { TextButton(onClick = {
            chooseTemplatePicture = false
            onTemplate(TemplateEditorAction.Pick)
        }) { Text(stringResource(R.string.template_choose_image)) } },
        dismissButton = { TextButton(onClick = { chooseTemplatePicture = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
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
    previewSize: VideoFrameSize,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    heightLimit: Dp,
    onFullscreen: () -> Unit,
    onEvent: (EditorUiEvent) -> Unit,
    videoPlayer: VideoPlayer?,
) {
    val asset = state.video?.takeIf { it.available }
    val player = videoPlayer
    // 比例菜单中未确认的选择只用于预览渲染，不写入项目样式。
    val previewStyle = if (previewSize == state.style.size) state.style else state.style.copy(size = previewSize)
    RunVideoAsset(
        player = player,
        asset = asset,
        playback = playback,
        style = previewStyle,
        initialUs = state.restoredPositionUs
            ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + state.style.animationMs) * 1_000,
        durationUs = state.playbackDurationUs,
    )
    var videoSelected by rememberSaveable(asset?.id) { mutableStateOf(false) }
    var gestureRegion by remember { mutableStateOf<NormalizedRect?>(null) }
    var resumeOnRelease by remember { mutableStateOf(false) }
    val effectiveRegion = gestureRegion ?: previewStyle.videoRegion
    val video: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width -> VideoSurfaceLayer(player, asset, previewStyle, width, effectiveRegion) }
    } else null
    val overlay: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width ->
            VideoRegionEditorOverlay(
                region = effectiveRegion,
                metadata = asset.metadata,
                fitMode = previewStyle.videoFitMode,
                selected = videoSelected,
                canvasWidth = width,
                outputSize = previewStyle.size,
                onSelectionChange = { videoSelected = it },
                onRegionPreview = {
                    if (!resumeOnRelease && playback.playing) {
                        resumeOnRelease = true
                        playback.pause()
                    }
                    gestureRegion = it
                },
                onRegionCommit = { region ->
                    gestureRegion = null
                    onEvent(EditorUiEvent.StyleChanged(state.style.copy(videoRegion = region)))
                    if (resumeOnRelease) {
                        resumeOnRelease = false
                        if (!playback.playing) playback.toggle(state.playbackDurationUs)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else null
    val frame = rememberProjectMonitorFrame(state.timeline, previewStyle, createPreview, playback)
    Box(Modifier.fillMaxWidth().background(ViewerMatte).testTag("workspace.preview")) {
        Column(Modifier.fillMaxWidth().testTag("editor-fixed-monitor")) {
            MonitorCanvas(
                outputSize = state.style.size,
                frame = frame,
                simulate = playback.simulate && previewStyle.customBackground == null,
                heightLimit = heightLimit,
                video = video,
                overlay = overlay,
                previewSize = previewStyle.size,
            )
            if (videoSelected && asset != null) {
                VideoSelectionBar(state.style, onEvent, onReset = {
                    videoSelected = false
                    gestureRegion = null
                    onRestoreFullFrame(state.style, onEvent)
                }, onDeselect = { videoSelected = false })
            }
            PlaybackPreviewBanner(playback, onRetry = { playback.toggle(state.playbackDurationUs) })
        }
    }
}

@Composable
private fun WorkspaceTransportBar(
    state: EditorUiState,
    playback: EditorPlayback,
    onFullscreen: () -> Unit,
    onEvent: (EditorUiEvent) -> Unit,
) {
    val durationUs = state.playbackDurationUs
    val length = (playback.endUs(durationUs) - playback.startUs).coerceAtLeast(1L)
    val asset = state.video
    val hasAudio = asset?.available == true && asset.metadata.hasAudio
    val audioEnabled = hasAudio && state.style.videoKeepAudio
    Row(
        Modifier.fillMaxWidth().height(WorkspaceTransportBarHeight).background(ViewerMatte)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = { playback.toggle(durationUs) }, enabled = state.ready) {
            WorkspaceGlyph(
                if (playback.playing) Glyph.Pause else Glyph.Play,
                stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play),
                tint = ViewerForeground,
            )
        }
        TransportTimeText(playback, length, Modifier.weight(1f).padding(start = 4.dp))
        IconButton(
            onClick = {
                if (hasAudio) onEvent(EditorUiEvent.StyleChanged(state.style.copy(videoKeepAudio = !state.style.videoKeepAudio)))
            },
            enabled = hasAudio,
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
    val end = timestamp(length.coerceAtLeast(0L) / 1_000).substringBefore('.')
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
            Text(end, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium,
                color = ViewerSecondary, maxLines = 1, softWrap = false)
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

/** 比例菜单底栏：仅居中标题与右侧确认图标，替代一级 Tab 栏。 */
@Composable
private fun RatioBottomBar(onConfirm: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding().heightIn(min = 52.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.workbench_ratio),
            style = MaterialTheme.typography.titleMedium,
        )
        IconButton(
            onClick = onConfirm,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).testTag("ratio-confirm"),
        ) {
            WorkspaceGlyph(
                Glyph.Check,
                stringResource(R.string.workbench_ratio_confirm),
                Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun EditorPanelBar(selected: Panel, enabled: Boolean = true, onSelect: (Panel) -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
    ) {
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
                    Modifier.weight(1f).heightIn(min = 60.dp)
                        .testTag("workspace.panel.${panel.semanticKey()}")
                        .selectable(selected = active, enabled = enabled, role = Role.Tab, onClick = { onSelect(panel) })
                        .semantics { contentDescription = description }
                        .padding(horizontal = 1.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(width = 54.dp, height = 28.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (panel == Panel.Style) {
                            Text(
                                "T",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = tint,
                            )
                        } else {
                            WorkspaceGlyph(
                                when (panel) {
                                    Panel.Video -> Glyph.Video
                                    Panel.Canvas -> Glyph.Layout
                                    Panel.Ratio -> Glyph.Ratio
                                    Panel.Clips -> Glyph.Clip
                                    Panel.Ai -> Glyph.Ai
                                    Panel.Style -> Glyph.Type
                                },
                                null,
                                Modifier.size(20.dp),
                                tint,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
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
}

@Composable
private fun PanelHandle(height: PanelHeight, onChange: (PanelHeight) -> Unit) {
    val current by rememberUpdatedState(height)
    val change by rememberUpdatedState(onChange)
    val labels = PanelHeight.entries.map { stringResource(it.label) }
    val description = stringResource(R.string.workbench_resize)
    Box(Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch).semantics {
        contentDescription = description
        stateDescription = labels[height.ordinal]
        customActions = PanelHeight.entries.map { target ->
            CustomAccessibilityAction(labels[target.ordinal]) { onChange(target); true }
        }
    }.clickable(role = Role.Button) { onChange(PanelHeight.entries[(height.ordinal + 1) % PanelHeight.entries.size]) }
        .pointerInput(Unit) {
            var travel = 0f
            detectVerticalDragGestures(onDragStart = { travel = 0f }, onDragEnd = {
                if (kotlin.math.abs(travel) >= 18.dp.toPx()) {
                    val next = (current.ordinal + if (travel < 0) 1 else -1).coerceIn(0, PanelHeight.entries.lastIndex)
                    change(PanelHeight.entries[next])
                }
            }) { input, distance ->
                input.consume()
                travel += distance
            }
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp, 4.dp)) {
            drawRoundRect(
                color = Color(0xFF818A95),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
            )
        }
    }
}
