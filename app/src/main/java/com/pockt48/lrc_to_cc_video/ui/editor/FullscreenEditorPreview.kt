package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte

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
    if (player != null) {
        LaunchedEffect(player, asset?.id) { if (asset == null) player.detachSurface() else player.load(asset) }
        val hasAudio = asset?.metadata?.hasAudio == true
        LaunchedEffect(player, asset?.id, style.videoKeepAudio, hasAudio) {
            player.setMuted(!style.videoKeepAudio || !hasAudio)
        }
        if (asset != null) {
            val initialUs = state.restoredPositionUs
                ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + style.animationMs) * 1_000
            RunVideoPlayback(player, playback, true, initialUs, state.durationUs)
        }
    }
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
                    if (resumeOnRelease) { resumeOnRelease = false; if (!playback.playing) playback.toggle(state.durationUs) }
                },
                // 浮层必须铺满画布：默认 Modifier 下 Box 尺寸为 0，既画不出选中框也收不到手势。
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else null
    val frame = rememberProjectMonitorFrame(state.timeline, style, createPreview, playback)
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
                    WorkspaceTransport(playback, state.durationUs, enabled = true)
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).background(ViewerMatte)) {
            val limit = maxHeight
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MonitorCanvas(style.size, frame, playback.simulate && style.customBackground == null, limit,
                    video = video, overlay = overlay)
            }
        }
    }
}
