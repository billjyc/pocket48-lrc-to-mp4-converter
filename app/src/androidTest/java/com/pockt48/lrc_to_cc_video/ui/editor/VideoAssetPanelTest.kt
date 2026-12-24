package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真机验证视频面板各状态渲染与事件派发（不含系统 Photo Picker）。 */
@RunWith(AndroidJUnit4::class)
class VideoAssetPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val metadata = VideoMetadata(
        displayName = "直播回放 2026-03-12.mp4",
        durationUs = 205_000_000,
        rotationDegrees = 0,
        displayWidth = 1920,
        displayHeight = 1080,
        frameRate = 30f,
        containerMime = "video/mp4",
        videoMime = "video/avc",
        audioMime = "audio/mp4a-latm",
        hasAudio = true,
        sizeBytes = 134_217_728,
        hdr = false,
        seekable = true,
        modifiedMs = 1_700_000_000_000,
    )

    private fun asset(
        access: VideoAssetAccess = VideoAssetAccess.Uri("content://media/external/video/media/1"),
        metadata: VideoMetadata = this.metadata,
    ) = VideoAsset("asset-1", "0123456789abcdef0123456789abcdef", access, metadata)

    private fun show(
        state: EditorUiState,
        events: MutableList<EditorUiEvent>,
        onAdjust: () -> Int = { 0 },
    ) {
        compose.setContent {
            androidx.compose.foundation.layout.Column(Modifier.height(200.dp)) {
                VideoAssetPanel(
                    state = state,
                    onEvent = { events += it },
                    loadThumbnail = { _, _ -> null },
                    onAdjustRange = { onAdjust() },
                )
            }
        }
    }

    @Test
    fun emptyStateOffersTheImportAction() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(), events)

        compose.onNodeWithText("还没有原片").assertIsDisplayed()
        compose.onNodeWithText("不会修改或删除相册原文件 · 取消选择无副作用").assertIsDisplayed()
        compose.onNodeWithText("选择本地视频").performClick()

        assertEquals(listOf(EditorUiEvent.PickVideo), events)
    }

    @Test
    fun replayResolveFailureOffersRetryAndLocalImportWithoutStartingWork() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(
            currentSource = CommentSource.Link("https://h5.48.cn/2019appshare/memberLiveShare/?id=1341159893559480320"),
            replayError = "解析失败",
        ), events)
        compose.onNodeWithText("解析失败").assertIsDisplayed()
        assertEquals(emptyList<EditorUiEvent>(), events)
        compose.onNodeWithText("重新解析").performClick()
        compose.onNodeWithText("选择本地视频").performClick()
        assertEquals(listOf(EditorUiEvent.ResolveReplayVideo, EditorUiEvent.PickVideo), events)
    }

    @Test
    fun copyingStateShowsProgressAndCancels() {
        val events = mutableListOf<EditorUiEvent>()
        show(
            EditorUiState(
                videoLoading = true,
                videoProgress = ImportVideoProgress.Copying(1_200_000_000, 3_600_000_000),
            ),
            events,
        )

        compose.onNodeWithText("正在创建本地副本").assertIsDisplayed()
        compose.onNodeWithText("33%").assertIsDisplayed()
        compose.onNodeWithText("取消复制").performClick()

        assertEquals(listOf(EditorUiEvent.CancelVideoImport), events)
    }

    @Test
    fun assetCardShowsRealMetadataAndActions() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(video = asset()), events)

        compose.onNodeWithText("直播回放 2026-03-12.mp4").assertIsDisplayed()
        compose.onNodeWithText("1920×1080 · 03:25 · 128 MB").assertIsDisplayed()
        compose.onNodeWithText("音轨 AAC").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("SDR").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("30 fps").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("素材已就绪 · 引用相册文件，未复制").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("更换视频").performClick()
        compose.onNodeWithText("移除").performClick()

        assertEquals(listOf(EditorUiEvent.ReplaceVideo, EditorUiEvent.RemoveVideo), events)
    }

    @Test
    fun unavailableAssetOffersReauthorization() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(video = asset(access = VideoAssetAccess.Unavailable)), events)

        compose.onNodeWithText("已失效").assertIsDisplayed()
        compose.onNodeWithText("无法访问该视频。文件可能已被删除，或访问权限已撤销。").assertIsDisplayed()
        compose.onNodeWithText("重新授权").performClick()

        assertEquals(listOf(EditorUiEvent.ReauthorizeVideo), events)
    }

    @Test
    fun rangeConflictBannerSwitchesToTheTimeTool() {
        val events = mutableListOf<EditorUiEvent>()
        var adjusted = 0
        show(EditorUiState(video = asset(), videoRangeConflict = true), events, onAdjust = { adjusted++ })

        compose.onNodeWithText("导出区间超出视频时长").assertIsDisplayed()
        compose.onNodeWithText("调整时间区间").performScrollTo().performClick()

        assertEquals(1, adjusted)
    }

    @Test
    fun unsupportedFormatShowsThePendingCompositionNotice() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(video = asset(metadata = metadata.copy(hdr = true))), events)

        compose.onNodeWithText("HDR").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("当前格式的合成支持待验证").assertIsDisplayed()
    }

    @Test
    fun importErrorIsSurfacedOnThePanel() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(videoError = "存储空间不足：需要 3.6 GB，当前可用 1.1 GB"), events)

        compose.onNodeWithText("存储空间不足：需要 3.6 GB，当前可用 1.1 GB").assertIsDisplayed()
    }

    @Test
    fun displayControlsKeepAudioAndLeaveFitModeToCanvasPanel() {
        val events = mutableListOf<EditorUiEvent>()
        val state = EditorUiState(video = asset())
        show(state, events)

        // 画面适配/裁剪只在画面面板维护，视频面板不重复提供。
        compose.onNodeWithText("裁剪填满").assertDoesNotExist()
        compose.onNodeWithText("保留原声").performClick()
        // 面板无状态：每次点击都基于传入的 style 拷贝，因此原声开关只翻转原声字段。
        assertEquals(
            EditorUiEvent.StyleChanged(state.style.copy(videoKeepAudio = false)),
            events.single(),
        )
    }

    @Test
    fun silentVideoKeepsTheAudioToggleUnavailable() {
        val events = mutableListOf<EditorUiEvent>()
        show(EditorUiState(video = asset(metadata = metadata.copy(hasAudio = false, audioMime = null))), events)

        compose.onNodeWithText("该视频没有音轨，原声不可用。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保留原声").performClick()

        assertEquals(emptyList<EditorUiEvent>(), events)
    }
}
