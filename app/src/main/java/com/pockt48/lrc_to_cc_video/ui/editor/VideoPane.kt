package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource

internal enum class VideoPane { Importing, Downloading, Resolving, Interrupted, DownloadError, Asset, Replay, Pick }

internal fun videoPane(state: EditorUiState): VideoPane = when {
    state.videoLoading -> VideoPane.Importing
    state.replayDownload is ReplayDownloadState.Working -> VideoPane.Downloading
    state.replayResolving -> VideoPane.Resolving
    state.replayDownload is ReplayDownloadState.Interrupted -> VideoPane.Interrupted
    state.replayDownload is ReplayDownloadState.Failed ||
        state.replayDownload is ReplayDownloadState.Cancelled -> VideoPane.DownloadError
    state.video != null -> VideoPane.Asset
    state.replayInfo != null || state.replayDownloadable ||
        (state.currentSource as? CommentSource.Link)?.let { SharedLink.liveIdInUrl(it.address) } != null -> VideoPane.Replay
    else -> VideoPane.Pick
}
