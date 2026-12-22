package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** D3-06 回放恢复 UI：只有校验通过才显示“继续下载”，不可续传时必须走重新解析确认。 */
class D3RecoveryUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val interrupted = ReplayDownloadState.Interrupted("replay-1", resumable = true)

    @Test
    fun interruptedDownloadShowsCheckingThenResumeOrRedownload() {
        val events = mutableListOf<EditorUiEvent>()
        var resume by mutableStateOf<ReplayResumeState>(ReplayResumeState.Checking)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                VideoAssetPanel(
                    state = EditorUiState(
                        replayDownload = interrupted,
                        replayResume = resume,
                    ),
                    onEvent = { events += it },
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = {},
                )
            }
        }
        // 尚未校验完成：只显示“正在检查分片”，不提供继续下载。
        compose.onNodeWithText("正在检查分片…").assertExists()
        assertTrue(compose.onAllNodesWithText("继续下载").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("重新下载").fetchSemanticsNodes().isEmpty())

        compose.runOnIdle { resume = ReplayResumeState.Available }
        compose.waitForIdle()
        compose.onNodeWithText("继续下载").performClick()
        assertTrue(events.lastOrNull() == EditorUiEvent.ResumeReplayDownload)

        compose.runOnIdle { resume = ReplayResumeState.NeedsReparse("truncated_segment") }
        compose.waitForIdle()
        compose.onNodeWithText("重新下载").performClick()
        assertTrue(events.lastOrNull() == EditorUiEvent.RedownloadReplay)
        assertTrue(compose.onAllNodesWithText("继续下载").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun redownloadConfirmationIsExplicitAndDoesNotClaimResume() {
        val events = mutableListOf<EditorUiEvent>()
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                VideoAssetPanel(
                    state = EditorUiState(
                        replayDownload = interrupted,
                        replayResume = ReplayResumeState.NeedsReparse(),
                        replaySource = com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource(
                            liveId = "1",
                            playlistUrl = "https://cdn.example.com/a.m3u8",
                            title = "回放",
                            streamerName = "主播",
                            startedAtMs = 0L,
                        ),
                        replayRedownload = true,
                    ),
                    onEvent = { events += it },
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = {},
                )
            }
        }
        compose.onNodeWithText("重新解析并下载？").assertExists()
        compose.onNodeWithText("不会覆盖已有有效成片", substring = true).assertExists()
        compose.onNodeWithTag("replay.redownload.confirm").performClick()
        assertTrue(events.lastOrNull() == EditorUiEvent.ConfirmReplayDownload)
    }

    @Test
    fun replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2() {
        val events = mutableListOf<EditorUiEvent>()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2.0f)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(Modifier.size(360.dp, 760.dp)) {
                        VideoAssetPanel(
                            state = EditorUiState(
                                replayDownload = interrupted,
                                replayResume = ReplayResumeState.NeedsReparse("truncated_segment"),
                            ),
                            onEvent = { events += it },
                            loadThumbnail = { _, _ -> null },
                            onAdjustRange = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // 字号 2.0 + 360dp：重新下载仍可点击，且不会误显示“继续下载”。
        compose.onNodeWithText("重新下载").assertExists().assertHasClickAction().performClick()
        assertTrue(events.lastOrNull() == EditorUiEvent.RedownloadReplay)
        assertTrue(compose.onAllNodesWithText("继续下载").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("知道了").assertExists().assertHasClickAction()
    }
}
