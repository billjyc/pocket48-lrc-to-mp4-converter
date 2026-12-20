package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleEditor
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleSection
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSlider
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerTrack
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private enum class EditorTool(@param:StringRes val title: Int, val glyph: Glyph) {
    Style(R.string.workbench_style, Glyph.Type), Video(R.string.workbench_video, Glyph.Video),
    Canvas(R.string.workbench_canvas, Glyph.Layout),
    Time(R.string.workbench_time, Glyph.Time),
}

internal enum class StyleTab(@param:StringRes val label: Int) {
    Presets(R.string.workbench_style_presets),
    Font(R.string.workbench_style_font),
    Color(R.string.workbench_style_color),
}

private enum class CanvasTab(@param:StringRes val label: Int) {
    Background(R.string.workbench_background),
    Ratio(R.string.workbench_ratio),
    Layout(R.string.workbench_comment_layout),
}

private enum class TimeTab(@param:StringRes val label: Int) {
    Range(R.string.workbench_export_range),
    Sync(R.string.workbench_time_sync),
}

private enum class PanelHeight(@param:StringRes val label: Int) {
    Collapsed(R.string.workbench_collapsed), Normal(R.string.workbench_regular), Expanded(R.string.workbench_expanded),
}

/** 顶栏输出规格文案：仅冻结契约标准档使用简称（480p 按 D-003 使用 854×480），其余真实尺寸全部明示。 */
internal fun outputSpecLabel(size: VideoFrameSize): String = when {
    size == VideoFrameSize.Custom(854, 480) -> "480p"
    size == VideoSize.LANDSCAPE_MEDIUM -> "720p"
    size == VideoSize.LANDSCAPE_LARGE -> "1080p"
    else -> "${size.width}×${size.height}"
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
    onGenerate: () -> Unit,
    onFullscreen: () -> Unit,
    onSaveDefaults: (() -> Unit)? = null,
    videoPlayer: VideoPlayer? = null,
    onAnalyze: (() -> Unit)? = null,
    aiNeedsReplayDownload: Boolean = false,
) {
    var tool by rememberSaveable { mutableStateOf(EditorTool.Style) }
    var styleTab by rememberSaveable { mutableStateOf(StyleTab.Presets) }
    var canvasTab by rememberSaveable { mutableStateOf(CanvasTab.Background) }
    var timeTab by rememberSaveable { mutableStateOf(TimeTab.Range) }
    var height by rememberSaveable { mutableStateOf(PanelHeight.Normal) }
    var showSolidRegion by rememberSaveable(state.importRevision) { mutableStateOf(false) }
    var showOutputOverlay by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var confirmApplyDefaults by rememberSaveable { mutableStateOf(false) }
    var confirmAiDownload by rememberSaveable { mutableStateOf(false) }
    var chooseTemplatePicture by rememberSaveable { mutableStateOf(false) }
    val panelStates = rememberSaveableStateHolder()
    val style = state.style
    val picture = style.customBackground
    LaunchedEffect(picture?.image, style.size) { onOutputRequest(style) }
    BackHandler(enabled = showOutputOverlay) { showOutputOverlay = false }

    if (showSolidRegion) {
        SolidRegionScreen(style, onBack = { showSolidRegion = false }, onApply = { region ->
            onEvent(EditorUiEvent.StyleChanged(style.copy(solidRegion = region)))
            showSolidRegion = false
        })
        return
    }

    val startExportLabel = stringResource(
        if (state.effectiveExportMode == ExportMode.Composition) R.string.workbench_start_composition_export
        else R.string.workbench_start_danmu_export
    )
    val outputSpec = outputSpecLabel(style.size)
    val outputSpecDescription = stringResource(R.string.workbench_output_spec_entry, outputSpec)
    WorkspaceScaffold(
        title = state.sourceName.ifBlank { stringResource(R.string.studio_edit_title) },
        onBack = onBack,
        actions = {
            // 顶栏空间有限，操作区限制字体放大上限，避免 360dp + 大字体时挤压标题和控件。
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
            ) {
                Row(
                    modifier = Modifier.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            WorkspaceGlyph(Glyph.More, stringResource(R.string.workbench_project_actions))
                        }
                        DropdownMenu(showMenu, onDismissRequest = { showMenu = false }) {
                            if (onAnalyze != null) DropdownMenuItem(
                                text = { Text("AI 分析") },
                                onClick = {
                                    showMenu = false
                                    if (aiNeedsReplayDownload) confirmAiDownload = true else onAnalyze()
                                },
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.style_apply_defaults)) }, onClick = {
                                showMenu = false
                                confirmApplyDefaults = true
                            })
                            if (onSaveDefaults != null) DropdownMenuItem(
                                text = { Text(stringResource(R.string.style_make_default)) },
                                onClick = { showMenu = false; onSaveDefaults() },
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.workbench_save_template)) }, onClick = {
                                showMenu = false
                                if (picture == null) chooseTemplatePicture = true else onTemplate(TemplateEditorAction.Save)
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.style_restore_project)) }, onClick = {
                                showMenu = false
                                confirmReset = true
                            })
                        }
                    }
                    // 输出规格入口：展开顶栏下方覆盖式浮层；不挤压预览，再次点击收起。
                    Surface(
                        onClick = { showOutputOverlay = !showOutputOverlay },
                        shape = MaterialTheme.shapes.medium,
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                            .testTag("editor-output-spec")
                            .semantics(mergeDescendants = true) {
                                contentDescription = outputSpecDescription
                                role = Role.Button
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                outputSpec,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                            WorkspaceGlyph(Glyph.Down, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Button(
                        onClick = {
                            showOutputOverlay = false
                            onGenerate()
                        },
                        enabled = state.canExport && state.frameRateAuthorizedForExport,
                        modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                            .testTag("editor-top-export")
                            .semantics { contentDescription = startExportLabel },
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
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
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                // 导出入口已迁移至顶栏，底部只保留四个一级工具，不再占用固定主按钮空间。
                Column(Modifier.navigationBarsPadding().testTag("editor-tool-bar")) {
                    HorizontalDivider()
                    EditorTools(tool) {
                        tool = it
                        showOutputOverlay = false
                        if (height == PanelHeight.Collapsed) height = PanelHeight.Normal
                    }
                }
            }
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets).imePadding()) {
            val wide = maxWidth >= 700.dp
            val viewport = maxHeight
            val monitorLimit = when {
                wide -> (viewport - 72.dp).coerceIn(0.dp, 540.dp)
                height == PanelHeight.Collapsed -> (viewport - 118.dp).coerceIn(0.dp, 440.dp)
                height == PanelHeight.Expanded -> (viewport * .25f - 48.dp).coerceIn(24.dp, 160.dp)
                else -> (viewport * .43f - 48.dp).coerceIn(32.dp, 234.dp)
            }
            val monitor: @Composable (Modifier) -> Unit = { modifier ->
                WorkspaceMonitor(state, createPreview, playback, monitorLimit, onFullscreen, modifier, videoPlayer, onEvent,
                    showFitControls = tool != EditorTool.Video,
                )
            }
            val inspector: @Composable (Modifier) -> Unit = { modifier ->
                Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column {
                        PanelHandle(height) { height = it }
                        if (height != PanelHeight.Collapsed) panelStates.SaveableStateProvider(tool.name) {
                            Column(Modifier.fillMaxWidth().weight(1f).testTag("editor-parameters")
                                .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                when (tool) {
                                    EditorTool.Style -> {
                                        WorkspaceSecondaryTabs(StyleTab.entries, styleTab, { stringResource(it.label) }, { styleTab = it })
                                        key(state.importRevision) {
                                            DanmuStyleEditor(
                                                style = style.text,
                                                onStyleChange = { onEvent(EditorUiEvent.TextStyleChanged(it)) },
                                                enabled = state.ready,
                                                section = when (styleTab) {
                                                    StyleTab.Presets -> DanmuStyleSection.Presets
                                                    StyleTab.Font -> DanmuStyleSection.Font
                                                    StyleTab.Color -> DanmuStyleSection.Color
                                                },
                                            )
                                        }
                                    }
                                    EditorTool.Video -> VideoAssetPanel(
                                        state = state,
                                        onEvent = onEvent,
                                        loadThumbnail = loadVideoThumbnail,
                                        onAdjustRange = {
                                            tool = EditorTool.Time
                                            timeTab = TimeTab.Range
                                        },
                                    )
                                    EditorTool.Canvas -> {
                                        WorkspaceSecondaryTabs(CanvasTab.entries, canvasTab, { stringResource(it.label) }, { canvasTab = it })
                                        when (canvasTab) {
                                            CanvasTab.Background -> BackgroundControls(style,
                                                onSolid = { onEvent(EditorUiEvent.SolidBackgroundChanged(it)) },
                                                onTemplate = onTemplate, onLibrary = onLibrary, loadImage = loadImage)
                                            CanvasTab.Ratio -> CanvasRatioControls(state, outputChoices, onEvent)
                                            CanvasTab.Layout -> {
                                                ToolRow(stringResource(R.string.workbench_region)) {
                                                    playback.pause()
                                                    if (picture == null) showSolidRegion = true
                                                    else onTemplate(TemplateEditorAction.Region)
                                                }
                                                CommentLayoutControls(state.styleFields, onEvent)
                                            }
                                        }
                                    }
                                    EditorTool.Time -> {
                                        WorkspaceSecondaryTabs(TimeTab.entries, timeTab, { stringResource(it.label) }, { timeTab = it })
                                        when (timeTab) {
                                            TimeTab.Range -> ExportRangeControls(state, playback) {
                                                onEvent(EditorUiEvent.ExportRangeChanged(it))
                                            }
                                            TimeTab.Sync -> TimeSyncControls(state, onEvent, playback)
                                        }
                                    }
                                }
                                state.settingsError?.let { WorkspaceMessage(it, error = true) }
                                if (tool != EditorTool.Time && state.clip == null && !state.preparingTimeline) {
                                    WorkspaceMessage(stringResource(R.string.range_needs_repair), error = true)
                                }
                                if (!state.formValid && tool != EditorTool.Time) {
                                    WorkspaceMessage(stringResource(R.string.editor_invalid_fields), error = true)
                                }
                            }
                        }
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1.12f).fillMaxHeight(), contentAlignment = Alignment.Center) { monitor(Modifier) }
                    inspector(when (height) {
                        PanelHeight.Collapsed -> Modifier.width(48.dp).fillMaxHeight()
                        PanelHeight.Normal -> Modifier.weight(1f).fillMaxHeight()
                        PanelHeight.Expanded -> Modifier.weight(1.4f).fillMaxHeight()
                    })
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (height == PanelHeight.Collapsed) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { monitor(Modifier) }
                        inspector(Modifier.fillMaxWidth())
                    } else {
                        monitor(Modifier.fillMaxWidth())
                        inspector(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
            if (showOutputOverlay) {
                val scrimInteraction = remember { MutableInteractionSource() }
                // 遮罩与浮层都位于内容区域内：不覆盖顶栏，不挤压预览布局，点击外部只收起浮层。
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
                // 项目切换后不继承上一项目的浮层临时选择（展开态、待确认尺寸等）。
                key(state.projectId) {
                    OutputSpecOverlay(
                        state = state,
                        onEvent = onEvent,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .fillMaxWidth()
                            .heightIn(max = (viewport - 16.dp).coerceAtLeast(120.dp)),
                    )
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
private fun WorkspaceMonitor(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    heightLimit: Dp,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    videoPlayer: VideoPlayer? = null,
    onEvent: (EditorUiEvent) -> Unit = {},
    showFitControls: Boolean,
) {
    val asset = state.video?.takeIf { it.available }
    val player = videoPlayer
    if (player != null) {
        // 只按素材标识重载，改样式不会重建播放器。
        LaunchedEffect(player, asset?.id) { if (asset == null) player.detachSurface() else player.load(asset) }
        val hasAudio = asset?.metadata?.hasAudio == true
        LaunchedEffect(player, asset?.id, state.style.videoKeepAudio, hasAudio) {
            player.setMuted(!state.style.videoKeepAudio || !hasAudio)
        }
        if (asset != null) {
            // 从未设置过位置时从首条弹幕进入画面的时刻开始，与纯弹幕预览一致。
            val initialUs = state.restoredPositionUs
                ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + state.style.animationMs) * 1_000
            RunVideoPlayback(player, playback, true, initialUs, state.durationUs)
        }
    }
    var videoSelected by rememberSaveable(asset?.id) { mutableStateOf(false) }
    var gestureRegion by remember { mutableStateOf<NormalizedRect?>(null) }
    var resumeOnRelease by remember { mutableStateOf(false) }
    val effectiveRegion = gestureRegion ?: state.style.videoRegion
    val video: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width -> VideoSurfaceLayer(player, asset, state.style, width, effectiveRegion) }
    } else {
        null
    }
    val overlay: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width ->
            VideoRegionEditorOverlay(
                region = effectiveRegion,
                metadata = asset.metadata,
                fitMode = state.style.videoFitMode,
                selected = videoSelected,
                canvasWidth = width,
                outputSize = state.style.size,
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
                        if (!playback.playing) playback.toggle(state.durationUs)
                    }
                },
                // 浮层必须铺满画布：默认 Modifier 下 Box 尺寸为 0，既画不出选中框也收不到手势。
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        null
    }
    Column(modifier.fillMaxWidth().background(ViewerMatte).padding(horizontal = 8.dp, vertical = 4.dp)
        .testTag("editor-fixed-monitor")) {
        val frame = rememberProjectMonitorFrame(state.timeline, state.style, createPreview, playback)
        MonitorCanvas(state.style.size, frame, playback.simulate && state.style.customBackground == null, heightLimit,
            video = video, overlay = overlay)
        if (videoSelected && asset != null) {
            VideoSelectionBar(state.style, onEvent, showFitControls = showFitControls, onReset = {
                videoSelected = false
                gestureRegion = null
                onEvent(EditorUiEvent.StyleChanged(state.style.copy(videoRegion = NormalizedRect.Full, videoFitMode = VideoFitMode.Fit)))
            }, onDeselect = { videoSelected = false })
        }
        if (playback.clip != null) Text(stringResource(R.string.range_preview_mode),
            style = MaterialTheme.typography.labelSmall, color = ViewerSecondary)
        WorkspaceTransport(playback, state.durationUs, true, onFullscreen)
    }
}

@Composable
internal fun VideoSelectionBar(
    style: VideoStyle,
    onEvent: (EditorUiEvent) -> Unit,
    onReset: () -> Unit,
    onDeselect: () -> Unit,
    showFitControls: Boolean = true,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showFitControls) {
            VideoRegionWarning(style) { onReset() }
            Choices(
                R.string.video_fit_title,
                listOf(VideoFitMode.Fit, VideoFitMode.Crop),
                style.videoFitMode,
                { stringResource(if (it == VideoFitMode.Fit) R.string.video_fit_contain else R.string.video_fit_cover) },
            ) { onEvent(EditorUiEvent.StyleChanged(style.copy(videoFitMode = it))) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onReset, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.workbench_region_full)) }
            TextButton(onClick = onDeselect, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.video_region_deselect)) }
        }
    }
}

@Composable
internal fun WorkspaceTransport(playback: EditorPlayback, durationUs: Long, enabled: Boolean, onFullscreen: (() -> Unit)? = null) {
    val length = playback.endUs(durationUs) - playback.startUs
    val elapsed = (playback.timeUs() - playback.startUs).coerceIn(0L, length)
    val timestamp = timestamp(elapsed / 1_000).substringBefore('.')
    val end = timestamp(length / 1_000).substringBefore('.')
    val seekLabel = stringResource(R.string.workspace_seek)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { playback.toggle(durationUs) }, enabled = enabled) {
            WorkspaceGlyph(if (playback.playing) Glyph.Pause else Glyph.Play,
                stringResource(if (playback.playing) R.string.editor_pause else R.string.editor_play), tint = ViewerForeground)
        }
        Text(timestamp, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium,
            color = ViewerForeground)
        WorkspaceSlider((elapsed.toDouble() / length.coerceAtLeast(1)).toFloat(), { playback.seekFraction(it, durationUs) }, 0f..1f,
            Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = seekLabel }, enabled,
            activeColor = ViewerAccent, disabledColor = ViewerSecondary, trackColor = ViewerTrack)
        Text(end, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium,
            color = ViewerSecondary)
        if (onFullscreen != null) IconButton(onClick = onFullscreen, enabled = enabled) {
            WorkspaceGlyph(Glyph.Fullscreen, stringResource(R.string.workbench_fullscreen), tint = ViewerForeground)
        }
    }
}

@Composable
private fun EditorTools(selected: EditorTool, onSelect: (EditorTool) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp)) {
        EditorTool.entries.forEach { tool ->
            val active = tool == selected
            val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.weight(1f).heightIn(min = 58.dp).testTag("editor-tool-${tool.name}")
                .selectable(active, role = Role.Tab, onClick = { onSelect(tool) })
                .padding(horizontal = 1.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                // 仅在图标胶囊上使用品牌绿选中容器，避免整列重复强调。
                Box(Modifier.size(width = 36.dp, height = 27.dp)
                    .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                    if (tool == EditorTool.Style) Text("Aa", style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = tint)
                    else WorkspaceGlyph(tool.glyph, null, Modifier.size(19.dp), tint)
                }
                Spacer(Modifier.height(2.dp))
                Text(stringResource(tool.title), style = MaterialTheme.typography.labelMedium, color = tint,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center, maxLines = 1)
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
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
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
            drawRoundRect(color = Color(0xFF818A95), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
        }
    }
}
