package com.pockt48.lrc_to_cc_video.ui.editor

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity
import java.util.UUID

/** Wait for the editor's matching persisted clip before closing the results page. */
@Composable
internal fun rememberAiClipImporter(
    state: EditorUiState,
    ai: AiWorkspaceUiState,
    currentAi: () -> AiWorkspaceUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onSaved: () -> Unit,
): ((String) -> Unit)? {
    val context = LocalContext.current
    val resources = LocalResources.current
    val identity = ai.resultIdentity()
    var pending by rememberSaveable(state.projectId, identity) { mutableStateOf<String?>(null) }
    val outcome = state.clipOperationResult
    LaunchedEffect(outcome, pending, identity) {
        if (outcome == null || outcome.requestId != pending || outcome.projectId != state.projectId) {
            return@LaunchedEffect
        }
        pending = null
        onEvent(EditorUiEvent.AckClipOperation(outcome.requestId))
        if (identity == null || identity != currentAi().resultIdentity()) return@LaunchedEffect
        if (outcome.success && outcome.clipId != null && state.clips.any { it.id == outcome.clipId }) {
            onSaved()
        } else {
            val message = outcome.message ?: resources.getString(R.string.ai_clip_invalid_default)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    if (identity == null || state.video?.available != true || ai.source.asset?.available != true ||
        resolveAiPanelTaskScope(state, ai) != AiPanelTaskScope.CurrentProject || pending != null
    ) return null
    return add@{ id ->
        val latest = currentAi()
        if (pending != null || latest.resultIdentity() != identity) return@add
        val message = when (val resolution = state.resolveAiHighlightClip(latest, id)) {
            is AiClipImportResolution.Ready -> {
                val request = UUID.randomUUID().toString()
                pending = request
                onEvent(EditorUiEvent.AddAiClip(resolution.import, request))
                return@add
            }
            is AiClipImportResolution.Duplicate ->
                resources.getString(R.string.ai_clip_duplicate, resolution.existingClipTitle)
            is AiClipImportResolution.Invalid -> resolution.message
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
