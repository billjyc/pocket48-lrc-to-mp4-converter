package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerAccent
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerSecondary

@Composable
internal fun FullscreenEditorPreview(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onBack: () -> Unit,
    videoPlayer: VideoPlayer? = null,
    onEvent: (EditorUiEvent) -> Unit = {},
) {
    val style = state.style
    val asset = state.video?.takeIf { it.available }
    val player = videoPlayer
    RunVideoAsset(
        player = player,
        asset = asset,
        playback = playback,
        style = style,
        initialUs = state.restoredPositionUs
            ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + style.animationMs) * 1_000,
        durationUs = state.playbackDurationUs,
    )
    var videoSelected by rememberSaveable(asset?.id) { mutableStateOf(false) }
    var gestureRegion by remember { mutableStateOf<NormalizedRect?>(null) }
    var resumeOnRelease by remember { mutableStateOf(false) }
    val effectiveRegion = gestureRegion ?: style.videoRegion
    val video: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width -> VideoSurfaceLayer(player, asset, style, width, effectiveRegion) }
    } else null
    val overlay: MonitorVideoLayer? = if (player != null && asset != null) {
        { _, width ->
            VideoRegionEditorOverlay(
                region = effectiveRegion,
                metadata = asset.metadata,
                fitMode = style.videoFitMode,
                selected = videoSelected,
                canvasWidth = width,
                outputSize = style.size,
                onSelectionChange = { videoSelected = it },
                onRegionPreview = {
                    if (!resumeOnRelease && playback.playing) { resumeOnRelease = true; playback.pause() }
                    gestureRegion = it
                },
                onRegionCommit = { region ->
                    gestureRegion = null
                    onEvent(EditorUiEvent.StyleChanged(style.copy(videoRegion = region)))
                    if (resumeOnRelease) { resumeOnRelease = false; if (!playback.playing) playback.toggle(state.playbackDurationUs) }
                },
                // 浮层必须铺满画布：默认 Modifier 下 Box 尺寸为 0，既画不出选中框也收不到手势。
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else null
    val frame = rememberProjectMonitorFrame(state.timeline, style, createPreview, playback)
    // 纯弹幕预览支持缩放/平移查看局部文字；视频区域编辑模式继续由原覆盖层处理手势，二者不叠加。
    val zoomEnabled = overlay == null
    var zoom by remember(style.size) { mutableFloatStateOf(1f) }
    var panX by remember(style.size) { mutableFloatStateOf(0f) }
    var panY by remember(style.size) { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val resetView = {
        zoom = 1f
        panX = 0f
        panY = 0f
    }
    WorkspaceScaffold(
        stringResource(R.string.workbench_fullscreen),
        onBack = onBack,
        actions = {
            if (style.customBackground == null) {
                TextButton(onClick = { playback.simulate = !playback.simulate }) {
                    Text(stringResource(if (playback.simulate) R.string.studio_actual else R.string.editor_simulate_key))
                }
            }
            TextButton(onClick = playback::replay) { Text(stringResource(R.string.workspace_replay)) }
        },
        bottomBar = {
            WorkspaceFooter {
                Column(Modifier.fillMaxWidth().background(ViewerMatte)) {
                    if (videoSelected && asset != null) {
                        VideoSelectionBar(style, onEvent, onReset = {
                            videoSelected = false; gestureRegion = null
                            onEvent(EditorUiEvent.StyleChanged(style.copy(videoRegion = NormalizedRect.Full, videoFitMode = VideoFitMode.Fit)))
                        }, onDeselect = { videoSelected = false })
                    }
                    if (zoomEnabled) {
                        val largeFont = LocalDensity.current.fontScale >= 1.5f
                        val zoomHint = if (zoom > 1f) "已放大 · 双指缩放或拖动查看局部，不影响导出布局"
                        else "双指缩放或拖动可查看局部文字；导出布局与字号保持不变"
                        val zoomAction = {
                            if (zoom > 1f) resetView() else {
                                zoom = 2f
                                panX = 0f
                                panY = 0f
                            }
                        }
                        if (largeFont) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                                Text(
                                    zoomHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ViewerSecondary,
                                )
                                TextButton(
                                    onClick = zoomAction,
                                    modifier = Modifier.align(Alignment.End).testTag("editor-preview-zoom"),
                                ) { Text(if (zoom > 1f) "恢复适屏" else "放大查看", color = ViewerAccent) }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    zoomHint,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ViewerSecondary,
                                )
                                TextButton(
                                    onClick = zoomAction,
                                    modifier = Modifier.testTag("editor-preview-zoom"),
                                ) { Text(if (zoom > 1f) "恢复适屏" else "放大查看", color = ViewerAccent) }
                            }
                        }
                    }
                    PlaybackPreviewBanner(playback, onRetry = { playback.toggle(state.playbackDurationUs) })
                    WorkspaceTimeline(state, playback)
                    WorkspaceTransport(playback, state.playbackDurationUs, enabled = true)
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).background(ViewerMatte)) {
            val limit = maxHeight
            val ratio = style.size.ratio
            val zoomState = if (zoom > 1f) "已放大" else "适屏"
            val zoomModifier = if (zoomEnabled) {
                Modifier.pointerInput(zoomEnabled) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        val oldZoom = zoom
                        val nextZoom = (oldZoom * gestureZoom).coerceIn(1f, 4f)
                        val scaleRatio = if (oldZoom > 0f) nextZoom / oldZoom else 1f
                        val baseWidth = viewportSize.width.toFloat()
                        val baseHeight = if (ratio > 0f) baseWidth / ratio else viewportSize.height.toFloat()
                        val maxPanX = maxOf(0f, (baseWidth * nextZoom - viewportSize.width) / 2f)
                        val maxPanY = maxOf(0f, (baseHeight * nextZoom - viewportSize.height) / 2f)
                        val focusX = centroid.x - viewportSize.width / 2f
                        val focusY = centroid.y - viewportSize.height / 2f
                        zoom = nextZoom
                        panX = if (nextZoom <= 1f) 0f else {
                            (focusX - (focusX - panX) * scaleRatio + pan.x).coerceIn(-maxPanX, maxPanX)
                        }
                        panY = if (nextZoom <= 1f) 0f else {
                            (focusY - (focusY - panY) * scaleRatio + pan.y).coerceIn(-maxPanY, maxPanY)
                        }
                    }
                }
            } else {
                Modifier
            }
            Box(
                Modifier.fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { viewportSize = it }
                    .then(zoomModifier)
                    .then(
                        if (zoomEnabled) {
                            Modifier.testTag("editor-preview-viewport")
                                .semantics { stateDescription = zoomState }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.graphicsLayer {
                        scaleX = if (zoomEnabled) zoom else 1f
                        scaleY = if (zoomEnabled) zoom else 1f
                        translationX = if (zoomEnabled) panX else 0f
                        translationY = if (zoomEnabled) panY else 0f
                        transformOrigin = TransformOrigin.Center
                    },
                ) {
                    MonitorCanvas(style.size, frame, playback.simulate && style.customBackground == null, limit,
                        video = video, overlay = overlay)
                }
            }
        }
    }
}
