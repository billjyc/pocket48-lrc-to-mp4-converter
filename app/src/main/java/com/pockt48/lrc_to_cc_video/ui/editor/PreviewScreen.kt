package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

@Composable
internal fun PreviewScreen(
    state: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    playback: EditorPlayback,
    onBack: () -> Unit,
    onGenerate: () -> Unit,
    onEdit: () -> Unit,
) {
    WorkspaceScaffold(
        title = state.sourceName.ifBlank { stringResource(R.string.studio_preview_title) },
        actions = { TextButton(onClick = onEdit) { Text(stringResource(R.string.workspace_edit_style)) } },
        onBack = onBack,
        bottomBar = {
            if (state.timeline.isNotEmpty()) {
                WorkspaceFooter {
                    WorkspacePrimaryButton(
                        stringResource(R.string.studio_generate),
                        onGenerate,
                        Modifier.fillMaxWidth(),
                        enabled = state.canExport && state.frameRateAuthorizedForExport,
                    )
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding)) { inset ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
                    .padding(bottom = WorkspaceSpacing.large),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
            ) {
                if (state.timeline.isNotEmpty()) {
                    Text(stringResource(R.string.studio_preview_title), style = MaterialTheme.typography.headlineMedium)
                    PreviewContent(state.timeline, state.style, state.durationMs, createPreview, playback,
                        Modifier.fillMaxWidth(), state.effectiveFrameRateFps)
                    if (state.hasCommentsBeyondDuration) WorkspaceMessage(stringResource(R.string.editor_beyond_duration))
                    if (!state.formValid) WorkspaceMessage(stringResource(R.string.editor_invalid_fields), error = true)
                }
            }
        }
    }
}
