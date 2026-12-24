package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoPaneTest {
    @Test
    fun retryAfterResolveError() {
        val state = EditorUiState(
            currentSource = CommentSource.Link("https://h5.48.cn/2019appshare/memberLiveShare/?id=1341159893559480320"),
            replayError = "解析中断",
        )
        assertEquals(VideoPane.Replay, videoPane(state))
        assertEquals(VideoPane.Resolving, videoPane(state.copy(replayResolving = true)))
        assertEquals(VideoPane.Importing, videoPane(state.copy(videoLoading = true)))
    }

    @Test
    fun legacyDraftCanRelink() {
        val state = EditorUiState(currentSource = CommentSource.File("content://legacy"))
        assertEquals(VideoPane.Pick, videoPane(state))
    }
}
