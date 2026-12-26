package com.pockt48.lrc_to_cc_video.ui.editor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerForeground
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import kotlinx.coroutines.delay

internal fun previewOrientation(size: VideoFrameSize): Int =
    if (size.width > size.height) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

internal tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.hostActivity()
    else -> null
}

private fun Activity.requestEditorOrientation(orientation: Int) {
    if (requestedOrientation == orientation) return
    try {
        requestedOrientation = orientation
    } catch (error: IllegalStateException) {
        // 部分设备/分屏模式不允许改变方向。画布仍按当前窗口等比适配。
        Log.w("EditorOrientation", "Window did not accept orientation request", error)
    }
}

/** 编辑和观看共享方向所有权。目标变化时只设置一次，避免切换中间恢复系统方向。 */
@Composable
internal fun EditorOrientation(size: VideoFrameSize, fullscreen: Boolean) {
    val activity = LocalContext.current.hostActivity() ?: return
    val initial = rememberSaveable { activity.requestedOrientation }
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val requested = when {
        !phone -> initial
        fullscreen -> previewOrientation(size)
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    DisposableEffect(activity) {
        onDispose {
            if (!activity.isChangingConfigurations) activity.requestEditorOrientation(initial)
        }
    }
    LaunchedEffect(activity, requested) { activity.requestEditorOrientation(requested) }
}

@Composable
internal fun FullscreenEditorPreview(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onBack: () -> Unit,
    videoPlayer: VideoPlayer? = null,
    onEvent: (EditorUiEvent) -> Unit = {},
) {
    ObservePreviewClip(state, playback)
    val style = state.monitorStyle
    val asset = state.video?.takeIf { it.available }
    RunVideoAsset(
        player = videoPlayer,
        asset = asset,
        playback = playback,
        style = style,
        initialUs = state.restoredPositionUs
            ?: ((state.timeline.firstOrNull()?.timeMs ?: 0L) + state.style.animationMs) * 1_000,
        durationUs = state.playbackDurationUs,
    )
    val video: MonitorVideoLayer? = if (videoPlayer != null && asset != null) {
        { _, width -> VideoSurfaceLayer(videoPlayer, asset, style, width) }
    } else null
    val frame = rememberProjectMonitorFrame(state.timeline, style, createPreview, playback)
    var controls by rememberSaveable { mutableStateOf(true) }
    var touching by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    LaunchedEffect(playback.playing, controls, touching, interaction) {
        if (playback.playing && controls && !touching) {
            delay(3_000L)
            controls = false
        }
    }
    LaunchedEffect(playback.playing) { if (!playback.playing) controls = true }
    val toggleLabel = stringResource(R.string.ue101_workspace_controls)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(ViewerMatte).safeDrawingPadding()
            .testTag("editor-preview-viewport")
            .pointerInput(Unit) {
                // 只观察输入。Final 阶段可辨别按钮和进度条已经处理的触摸。
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching = true
                    try {
                        var tap = !awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val pointer = event.changes.singleOrNull()
                            if (pointer == null || pointer.id != down.id || pointer.isConsumed ||
                                (pointer.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                                pointer.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                            ) tap = false
                        } while (event.changes.any { it.pressed })
                        if (tap) controls = !controls
                    } finally {
                        touching = false
                        interaction++
                    }
                }
            }
            .semantics {
                onClick(toggleLabel) {
                    controls = !controls
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        MonitorCanvas(
            outputSize = style.size,
            frame = frame,
            simulate = playback.simulate && style.customBackground == null,
            heightLimit = maxHeight,
            video = video,
        )
        if (controls) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).background(ViewerMatte.copy(alpha = 0.76f)),
            ) {
                Icon(painterResource(R.drawable.ic_workspace_back), stringResource(R.string.workspace_back), tint = ViewerForeground)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().testTag("fullscreen.controls")
                    .background(ViewerMatte.copy(alpha = 0.84f)),
            ) {
                PlaybackPreviewBanner(
                    playback,
                    onRetry = { playback.toggle(state.playbackDurationUs) },
                    showClipControls = false,
                )
                WorkspaceTransport(playback, state.playbackDurationUs, enabled = state.ready)
            }
        }
    }
}
