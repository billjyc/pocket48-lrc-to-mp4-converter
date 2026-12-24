package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.TextureView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 独立审查遗留问题回归：播放器失败反馈与同 ID 素材重新关联后的媒体刷新。
 */
@RunWith(AndroidJUnit4::class)
class PlaybackReviewRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    private val failureMessage: String
        get() = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.video_playback_failed)

    private class FakeVideoPlayer : VideoPlayer {
        private val mutable = MutableStateFlow(VideoPlayerStatus())
        override val status: StateFlow<VideoPlayerStatus> = mutable
        val loaded = mutableListOf<VideoAsset>()
        var playing = false
        var pauseCalls = 0
        var playCalls = 0
        var retryCalls = 0
        var unloadCalls = 0
        var positionUs = 0L
        var onRetry: () -> Unit = {}
        private var loadedKey: String? = null
        override val loadedAssetKey: String? get() = loadedKey

        override fun load(asset: VideoAsset) {
            // 与 ExoVideoPlayer 语义一致：同素材重复 load 幂等，失败/空闲态允许重载。
            val key = asset.playbackKey
            if (key == loadedKey && mutable.value.state != VideoPlayerStatus.PlaybackState.Failed &&
                mutable.value.state != VideoPlayerStatus.PlaybackState.Idle
            ) return
            loadedKey = key
            loaded += asset
        }

        override fun retry() {
            retryCalls++
            playing = false
            mutable.value = VideoPlayerStatus()
            onRetry()
        }

        override fun unload() {
            unloadCalls++
            playing = false
            loadedKey = null
            mutable.value = VideoPlayerStatus()
        }

        override fun play() {
            playCalls++
            playing = true
            mutable.value = mutable.value.copy(isPlaying = true, playWhenReady = true)
        }

        override fun pause() {
            pauseCalls++
            playing = false
            mutable.value = mutable.value.copy(isPlaying = false, playWhenReady = false)
        }

        override fun seekTo(positionUs: Long) {
            this.positionUs = positionUs
        }

        override fun setMuted(muted: Boolean) = Unit

        override fun currentPositionUs(): Long = positionUs

        override fun attachSurface(view: TextureView) = Unit

        override fun detachSurface() = Unit

        override fun release() = Unit

        fun emit(status: VideoPlayerStatus) {
            mutable.value = status
        }

        fun ready(durationUs: Long = 10_000_000L) {
            emit(
                VideoPlayerStatus(
                    state = VideoPlayerStatus.PlaybackState.Ready,
                    durationUs = durationUs,
                    hasVideo = true,
                ),
            )
        }

        fun failed() {
            emit(VideoPlayerStatus(state = VideoPlayerStatus.PlaybackState.Failed))
        }
    }

    private fun asset(
        id: String = "video-1",
        fingerprint: String = "fp-1",
        access: VideoAssetAccess = VideoAssetAccess.File("/data/test/a.mp4"),
        version: Int = 1,
    ) = VideoAsset(
        id = id,
        fingerprint = fingerprint,
        access = access,
        metadata = VideoMetadata(
            displayName = "sample.mp4",
            durationUs = 10_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = 1_000L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
        version = version,
    )

    private fun settle(frames: Int = 2) {
        repeat(frames) { compose.mainClock.advanceTimeByFrame() }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun setRunVideoAsset(
        player: FakeVideoPlayer,
        assetState: androidx.compose.runtime.MutableState<VideoAsset?>,
        playback: EditorPlayback,
        durationUs: Long = 10_000_000L,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                RunVideoAsset(
                    player = player,
                    asset = assetState.value,
                    playback = playback,
                    style = VideoStyle(),
                    initialUs = 0L,
                    durationUs = durationUs,
                )
                PlaybackPreviewBanner(playback)
            }
        }
        settle()
    }

    @Test
    fun firstLoadFailureReportsErrorAndDoesNotKeepPlaying() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        setRunVideoAsset(player, assetState, playback)

        compose.runOnIdle { player.failed() }
        settle(3)

        assertFalse("失败后不应显示播放中", playback.playing)
        assertTrue("失败应记录播放错误", playback.playbackError != null)
        compose.onNodeWithText(failureMessage).assertExists()
    }

    @Test
    fun readyToFailedDuringPlaybackStopsTimelineAndPlayer() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        setRunVideoAsset(player, assetState, playback)

        compose.runOnIdle {
            player.ready()
            playback.toggle(10_000_000L)
        }
        settle(3)
        assertTrue("开始播放后时间轴应为播放中", playback.playing)
        assertTrue("播放器应处于播放中", player.playing)

        compose.runOnIdle { player.failed() }
        settle(3)

        assertFalse("播放中失败必须停止时间轴", playback.playing)
        assertFalse("播放中失败必须停止播放器", player.playing)
        assertTrue("失败应记录播放错误", playback.playbackError != null)
        compose.onNodeWithText(failureMessage).assertExists()
    }

    @Test
    fun readyToFailedWhilePausedReportsError() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        setRunVideoAsset(player, assetState, playback)

        compose.runOnIdle { player.ready() }
        settle(2)
        assertFalse(playback.playing)
        // 暂停状态下解码器报错（例如切后台回来或预加载后文件损坏）：同样必须给出错误反馈。
        compose.runOnIdle { player.failed() }
        settle(3)

        assertFalse(playback.playing)
        assertTrue("暂停态失败也应记录播放错误", playback.playbackError != null)
        compose.onNodeWithText(failureMessage).assertExists()
    }

    @Test
    fun failedPlaybackDoesNotAutoRetryAndRecoversOnExplicitRetry() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        setRunVideoAsset(player, assetState, playback)
        compose.runOnIdle { player.failed() }
        settle(3)
        assertTrue(playback.playbackError != null)

        // 不允许自动循环重试：无用户操作时推进多帧也不应重试。
        settle(10)
        assertEquals("失败后不得自动重试", 0, player.retryCalls)

        compose.runOnIdle { playback.toggle(10_000_000L) }
        settle(3)
        assertEquals("用户再次播放应触发一次重试", 1, player.retryCalls)
        assertNull("重试请求应清除过期错误", playback.playbackError)
        compose.onNodeWithText(failureMessage).assertDoesNotExist()

        compose.runOnIdle { player.ready() }
        settle(3)
        assertTrue("恢复 Ready 后应继续播放", playback.playing)
        assertTrue(player.playing)
        assertNull(playback.playbackError)
    }

    @Test
    fun retryThatFailsAgainStopsAndKeepsErrorWithoutLooping() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        setRunVideoAsset(player, assetState, playback)
        compose.runOnIdle { player.failed() }
        settle(3)
        player.onRetry = { player.failed() }

        compose.runOnIdle { playback.toggle(10_000_000L) }
        settle(5)

        assertEquals(1, player.retryCalls)
        assertFalse("重试失败后不得保留虚假播放状态", playback.playing)
        assertFalse(player.playing)
        assertTrue(playback.playbackError != null)
        compose.onNodeWithText(failureMessage).assertExists()

        settle(10)
        assertEquals("重试失败不得自动再次重试", 1, player.retryCalls)
    }

    @Test
    fun recoveryClearsStaleErrorAndRecompositionDoesNotDuplicateIt() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val assetState = mutableStateOf<VideoAsset?>(asset())
        val tick = mutableIntStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                tick.intValue
                RunVideoAsset(
                    player = player,
                    asset = assetState.value,
                    playback = playback,
                    style = VideoStyle(),
                    initialUs = 0L,
                    durationUs = 10_000_000L,
                )
                PlaybackPreviewBanner(playback)
            }
        }
        settle()
        compose.runOnIdle { player.failed() }
        settle(3)
        compose.runOnIdle { tick.intValue++ }
        settle(2)
        compose.onAllNodesWithText(failureMessage).assertCountEquals(1)
        assertEquals("重组不应触发重试", 0, player.retryCalls)

        // 播放器自行恢复 Ready（例如重新绑定输出面后恢复）后过期错误必须清除。
        compose.runOnIdle { player.ready() }
        settle(2)
        assertNull(playback.playbackError)
        compose.onNodeWithText(failureMessage).assertDoesNotExist()
    }

    @Test
    fun sameIdChangedUriReloadsCurrentMedia() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(access = VideoAssetAccess.Uri("content://media/video/1"))
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        assertEquals(1, player.loaded.size)

        val relinked = first.copy(access = VideoAssetAccess.Uri("content://media/video/2"))
        compose.runOnIdle { assetState.value = relinked }
        settle()

        assertEquals("同 ID 更换 URI 必须重新加载", 2, player.loaded.size)
        assertEquals(relinked, player.loaded.last())
    }

    @Test
    fun sameIdChangedFilePathReloadsCurrentMedia() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(access = VideoAssetAccess.File("/data/test/a.mp4"))
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        assertEquals(1, player.loaded.size)

        val relinked = first.copy(access = VideoAssetAccess.File("/data/test/b.mp4"))
        compose.runOnIdle { assetState.value = relinked }
        settle()

        assertEquals("同 ID 更换文件路径必须重新加载", 2, player.loaded.size)
        assertEquals(relinked, player.loaded.last())
    }

    @Test
    fun sameIdChangedFingerprintReloadsCurrentMedia() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(fingerprint = "fp-1")
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        assertEquals(1, player.loaded.size)

        val relinked = first.copy(fingerprint = "fp-2", version = 2)
        compose.runOnIdle { assetState.value = relinked }
        settle()

        assertEquals("同 ID 更换指纹必须重新加载", 2, player.loaded.size)
        assertEquals(relinked, player.loaded.last())
    }

    @Test
    fun sameIdChangedVersionReloadsCurrentMedia() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(version = 1)
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        assertEquals(1, player.loaded.size)

        val relinked = first.copy(version = 2)
        compose.runOnIdle { assetState.value = relinked }
        settle()

        assertEquals("同 ID 版本变化（重新关联）必须重新加载", 2, player.loaded.size)
        assertEquals(relinked, player.loaded.last())
    }

    @Test
    fun sameAssetRebindingDoesNotReload() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset()
        val assetState = mutableStateOf<VideoAsset?>(first)
        val tick = mutableIntStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                tick.intValue
                RunVideoAsset(
                    player = player,
                    asset = assetState.value,
                    playback = playback,
                    style = VideoStyle(),
                    initialUs = 0L,
                    durationUs = 10_000_000L,
                )
            }
        }
        settle()
        compose.runOnIdle { assetState.value = first.copy() }
        settle()
        compose.runOnIdle { tick.intValue++ }
        settle()

        assertEquals("同一素材重复绑定/重组不应重复加载", 1, player.loaded.size)
    }

    @Test
    fun failureThenImmediateAssetSwitchClearsOldErrorAndLoadsNewAsset() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(id = "video-a")
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        compose.runOnIdle { player.failed() }
        settle(3)
        compose.onNodeWithText(failureMessage).assertExists()

        val next = asset(id = "video-b")
        compose.runOnIdle { assetState.value = next }
        settle(3)

        assertEquals(next, player.loaded.last())
        assertNull("旧素材错误不得污染新素材", playback.playbackError)
        compose.onNodeWithText(failureMessage).assertDoesNotExist()
    }

    @Test
    fun rapidSameIdAssetSwitchesLoadLatestAsset() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(access = VideoAssetAccess.File("/data/test/a.mp4"))
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)

        val second = first.copy(access = VideoAssetAccess.File("/data/test/b.mp4"))
        val third = first.copy(access = VideoAssetAccess.File("/data/test/c.mp4"))
        compose.runOnIdle {
            assetState.value = second
            assetState.value = third
        }
        settle(3)

        assertEquals(third, player.loaded.last())
        assertFalse("切换素材后应保持暂停", playback.playing)
    }

    @Test
    fun attachingFullscreenWithoutVideoKeepsDanmuClockRunning() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(7_500_000L))
        playback.toggle(10_000_000L)
        setRunVideoAsset(player, mutableStateOf(null), playback)
        assertTrue(playback.playing)
        assertEquals(7_500_000L, playback.timeUs())
        assertEquals(0, player.playCalls)
    }

    @Test
    fun unavailableAssetUnloadsPlayerAndReauthorizedAssetReloads() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = asset(access = VideoAssetAccess.File("/data/test/a.mp4"))
        val assetState = mutableStateOf<VideoAsset?>(first)
        setRunVideoAsset(player, assetState, playback)
        compose.runOnIdle {
            player.ready()
            playback.toggle(10_000_000L)
        }
        settle(3)
        assertTrue(playback.playing)

        // 权限失效/素材不可用：宿主过滤为 null，播放器必须解除旧媒体并停止时间轴。
        compose.runOnIdle { assetState.value = null }
        settle(3)
        assertEquals(1, player.unloadCalls)
        assertFalse("素材不可用时必须停止播放", playback.playing)
        assertFalse(player.playing)
        assertNull(playback.playbackError)

        // 重新授权后同 ID 素材以新路径与版本返回，必须重新加载并可再次播放。
        val reauthorized = first.copy(
            access = VideoAssetAccess.Uri("content://media/video/reauthorized"),
            version = 2,
        )
        compose.runOnIdle { assetState.value = reauthorized }
        settle(3)
        assertEquals(reauthorized, player.loaded.last())
        compose.runOnIdle {
            player.ready()
            playback.toggle(10_000_000L)
        }
        settle(3)
        assertTrue("重新授权后应可播放", playback.playing)
        assertTrue(player.playing)
    }

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    private fun workspaceState(video: VideoAsset): EditorUiState {
        val timeline = listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = "workspace-1",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 10_000, size = VideoSize.LANDSCAPE_MEDIUM),
            video = video,
            exportMode = ExportMode.Composition,
        )
    }

    @Test
    fun workspaceAndFullscreenSwitchKeepSingleLoadAndSharedFailureState() {
        val player = FakeVideoPlayer()
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val video = asset()
        val state = workspaceState(video)
        var fullscreen by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                if (fullscreen) {
                    FullscreenEditorPreview(
                        state = state,
                        createPreview = preview(),
                        playback = playback,
                        onBack = { fullscreen = false },
                        videoPlayer = player,
                    )
                } else {
                    EditorWorkspaceScreen(
                        state = state,
                        createPreview = preview(),
                        playback = playback,
                        onEvent = {},
                        onBack = {},
                        onTemplate = {},
                        onLibrary = {},
                        loadImage = { _, _ -> error("unexpected") },
                        loadVideoThumbnail = { _, _ -> null },
                        outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                        onOutputRequest = {},
                        onGenerate = {},
                        onFullscreen = { fullscreen = true },
                        videoPlayer = player,
                    )
                }
            }
        }
        settle(4)
        assertEquals("工作台首次绑定应只加载一次", 1, player.loaded.size)

        compose.runOnIdle {
            player.ready()
            playback.toggle(10_000_000L)
        }
        settle(4)
        assertTrue(playback.playing)
        assertTrue(player.playing)

        compose.runOnIdle { fullscreen = true }
        settle(4)
        assertEquals("工作台切全屏不可重复加载同一素材", 1, player.loaded.size)
        assertTrue("全屏应保持播放状态", playback.playing)
        assertTrue(player.playing)

        compose.runOnIdle { player.failed() }
        settle(4)
        assertFalse("全屏播放失败应停止时间轴", playback.playing)
        assertTrue(playback.playbackError != null)
        compose.onNodeWithTag("playback.playbackError").assertExists()
        compose.onNodeWithTag("playback.retry").assertExists()

        compose.runOnIdle { fullscreen = false }
        settle(4)
        assertEquals("返回工作台不可重复加载同一素材", 1, player.loaded.size)
        assertFalse(playback.playing)
        compose.onNodeWithTag("playback.playbackError").assertExists()
        compose.onNodeWithTag("playback.retry").performClick()
        settle(3)
        assertEquals("点击重试应触发一次重新加载", 1, player.retryCalls)
    }
}
