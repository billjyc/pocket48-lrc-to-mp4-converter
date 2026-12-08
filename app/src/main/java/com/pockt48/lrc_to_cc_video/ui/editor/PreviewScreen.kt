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
import androidx.compose.runtime.MutableFloatState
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
    position: MutableFloatState,
    onBack: () -> Unit,
    onGenerate: () -> Unit,
    taskContent: @Composable () -> Unit,
) {
    WorkspaceScaffold(
        title = stringResource(R.string.editor_preview),
        onBack = onBack,
        bottomBar = {
            if (state.timeline.isNotEmpty()) {
                WorkspaceFooter {
                    WorkspacePrimaryButton(
                        stringResource(R.string.editor_generate),
                        onGenerate,
                        Modifier.fillMaxWidth(),
                        enabled = state.canExport,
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
                    Text(stringResource(R.string.workspace_preview_format, state.style.size.toString(), VideoStyle.FPS),
                        style = MaterialTheme.typography.labelLarge)
                    VideoPreview(state.timeline, state.style, state.durationMs, createPreview, position, Modifier.fillMaxWidth())
                    if (state.hasCommentsBeyondDuration) WorkspaceMessage(stringResource(R.string.editor_beyond_duration))
                    if (!state.formValid) WorkspaceMessage(stringResource(R.string.editor_invalid_fields), error = true)
                    TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_edit_style)) }
                }
                taskContent()
            }
        }
    }
}
