package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer

/**
 * AI 工作台子流程宿主：根据 ViewModel 的 [AiScreen] 渲染对应页面并保留各页面的滚动状态。
 * 返回上一级或退出由 [AiEvent.Back] / [AiEvent.LeaveToHome] 驱动，不在此执行任何网络或文件逻辑。
 */
@Composable
internal fun AiWorkspaceScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: (AiPickPurpose) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    videoPlayer: VideoPlayer? = null,
    onAddHighlight: ((String) -> Unit)? = null,
) {
    val screen = state.screen ?: return
    val holder = rememberSaveableStateHolder()
    holder.SaveableStateProvider(screen.name) {
        when (screen) {
            AiScreen.Login -> AiLoginScreen(state, onEvent)
            AiScreen.Source -> AiSourceScreen(state, onEvent, onPickVideo)
            AiScreen.Consent -> AiConsentScreen(state, onEvent)
            AiScreen.Transfer -> AiTransferScreen(state, onEvent)
            AiScreen.Running -> AiRunningScreen(state, onEvent)
            AiScreen.Partial -> AiPartialScreen(state, onEvent)
            AiScreen.Results -> AiResultsScreen(state, onEvent, onPickVideo, onAddHighlight)
            AiScreen.Reanalysis -> AiReanalysisScreen(state, onEvent)
            AiScreen.Preview -> AiPreviewScreen(
                state = state,
                onEvent = onEvent,
                onPickVideo = onPickVideo,
                modifier = modifier,
                videoPlayer = videoPlayer,
            )
            AiScreen.Review -> AiReviewScreen(
                state = state,
                onEvent = onEvent,
                onPickVideo = onPickVideo,
                modifier = modifier,
                videoPlayer = videoPlayer,
            )
            AiScreen.Batch -> AiBatchExportScreen(state, onEvent)
            AiScreen.Blocked -> AiBlockedScreen(state, onEvent, onOpenSettings)
            AiScreen.Expired -> AiExpiredScreen(state, onEvent)
            AiScreen.Recovering -> AiRecoveringScreen(state, onEvent)
        }
    }
}
