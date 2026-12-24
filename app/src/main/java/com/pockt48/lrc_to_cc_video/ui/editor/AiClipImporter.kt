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
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity
import java.util.UUID

private val AiWorkspaceUiState.showingHighlights: Boolean
    get() = screen == AiScreen.Results && results.tab == AiResultTab.Highlights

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
    // 保存回执属于编辑器项目和请求，AI 结果刷新不应丢掉尚未确认的请求。
    var pending by rememberSaveable(state.projectId) { mutableStateOf<String?>(null) }
    // 跨页面仍须确认已持久化的回执，只有留在发起导入的结果页才自动跳转。
    var navigateOnSave by rememberSaveable(state.projectId, identity, ai.screen, ai.results.tab) { mutableStateOf(false) }
    val outcome = state.clipOperationResult
    LaunchedEffect(outcome, pending, identity) {
        if (outcome == null || outcome.requestId != pending || outcome.projectId != state.projectId) {
            return@LaunchedEffect
        }
        pending = null
        onEvent(EditorUiEvent.AckClipOperation(outcome.requestId))
        val latest = currentAi()
        if (!navigateOnSave || !latest.showingHighlights ||
            identity == null || identity != latest.resultIdentity()
        ) return@LaunchedEffect
        if (outcome.success && outcome.clipId != null && state.clips.any { it.id == outcome.clipId }) {
            onSaved()
        } else {
            val message = outcome.message ?: resources.getString(R.string.ai_clip_invalid_default)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    if (!ai.showingHighlights || identity == null || state.video?.available != true || ai.source.asset?.available != true ||
        resolveAiPanelTaskScope(state, ai) != AiPanelTaskScope.CurrentProject || pending != null
    ) return null
    return add@{ id ->
        val latest = currentAi()
        if (pending != null || !latest.showingHighlights || latest.resultIdentity() != identity) return@add
        val message = when (val resolution = state.resolveAiHighlightClip(latest, id)) {
            is AiClipImportResolution.Ready -> {
                val request = UUID.randomUUID().toString()
                navigateOnSave = true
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
