package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultIdentity
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.ai.resultIdentity

internal data class CaptionBinding(
    val result: AiResultIdentity,
    val assetId: String,
    val fingerprint: String,
) {
    fun matches(state: EditorUiState): Boolean =
        state.projectId == result.projectId && state.video?.let {
            it.available && it.id == assetId && it.fingerprint == fingerprint
        } == true
}

internal data class EditorCaptions(
    val binding: CaptionBinding,
    val track: SpeechTrack? = null,
    val failed: Boolean = false,
) {
    val loading get() = !failed && track == null
}

internal fun EditorUiState.captionBinding(ai: AiWorkspaceUiState): CaptionBinding? {
    val asset = video?.takeIf { it.available } ?: return null
    val result = ai.job.result ?: return null
    if (resolveAiPanelTaskScope(this, ai) != AiPanelTaskScope.CurrentProject ||
        ai.source.asset?.available != true || result.sourceFingerprint != asset.fingerprint
    ) return null
    return CaptionBinding(ai.resultIdentity() ?: return null, asset.id, asset.fingerprint)
}
