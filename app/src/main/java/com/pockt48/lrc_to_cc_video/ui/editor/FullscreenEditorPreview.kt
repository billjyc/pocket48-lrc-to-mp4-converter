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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import kotlin.math.roundToLong

@Composable
internal fun FullscreenEditorPreview(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onBack: () -> Unit,
) {
    val style = state.style
    val frame = rememberMonitorFrame(state.timeline, style, createPreview) {
        (playback.timeMs().toDouble() * 1000).roundToLong()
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
                    WorkspaceTransport(playback, state.durationMs.toFloat(), enabled = true)
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).background(ViewerMatte)) {
            val limit = maxHeight
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MonitorCanvas(style.size, frame, playback.simulate && style.customBackground == null, limit)
            }
        }
    }
}
