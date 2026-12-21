package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.TextureView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 前后台切换：播放器与帧时钟都应暂停，恢复前台默认保持暂停，不继续出声也不把后台时长计入进度。
 */
class PlaybackLifecycleTest {
    @get:Rule
    val compose = createComposeRule()

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private class ControlledPlayer : VideoPlayer {
        private val mutable = MutableStateFlow(
            VideoPlayerStatus(
                state = VideoPlayerStatus.PlaybackState.Ready,
                durationUs = 10_000_000L,
                hasVideo = true,
            ),
        )
        override val status: StateFlow<VideoPlayerStatus> = mutable
        val pauseCount = AtomicInteger(0)
        var playing = false
        var positionUs = 2_000_000L

        override fun load(asset: VideoAsset) = Unit
        override fun play() {
            playing = true
            mutable.value = mutable.value.copy(isPlaying = true, playWhenReady = true)
        }
        override fun pause() {
            if (playing || mutable.value.playWhenReady) pauseCount.incrementAndGet()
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
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun settle() {
        compose.mainClock.advanceTimeByFrame()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    @Test
    fun backgroundPausesVideoAndFrameClockAndForegroundStaysPaused() {
        val owner = TestLifecycleOwner()
        onMain { owner.registry.currentState = Lifecycle.State.CREATED }
        val player = ControlledPlayer()
        val videoPlayback = EditorPlayback(mutableLongStateOf(2_000_000L))
        val clockPlayback = EditorPlayback(mutableLongStateOf(2_000_000L))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                RunVideoPlayback(player, videoPlayback, active = true, initialUs = 2_000_000L, durationUs = 10_000_000L)
                RunEditorPlayback(clockPlayback, active = true, initialUs = 2_000_000L, durationUs = 10_000_000L)
            }
        }
        settle()
        onMain { owner.registry.currentState = Lifecycle.State.STARTED }
        settle()
        onMain {
            videoPlayback.toggle(10_000_000L)
            clockPlayback.toggle(10_000_000L)
        }
        settle()
        settle()
        assertTrue("播放器应开始播放", player.playing)
        assertTrue(videoPlayback.playing)
        assertTrue(clockPlayback.playing)

        onMain { owner.registry.currentState = Lifecycle.State.CREATED }
        settle()
        assertFalse("退到后台应暂停视频播放", player.playing)
        assertTrue("退到后台应触发暂停", player.pauseCount.get() > 0)
        assertFalse("退到后台应暂停视频时间轴", videoPlayback.playing)
        assertFalse("退到后台应暂停帧时钟", clockPlayback.playing)
        val clockPositionBefore = clockPlayback.timeUs()
        val videoPositionBefore = videoPlayback.timeUs()

        onMain { owner.registry.currentState = Lifecycle.State.STARTED }
        compose.mainClock.advanceTimeBy(500)
        settle()
        assertFalse("恢复前台默认保持暂停，不重复出声", player.playing)
        assertFalse(videoPlayback.playing)
        assertFalse(clockPlayback.playing)
        assertEquals(clockPositionBefore, clockPlayback.timeUs())
        assertEquals(videoPositionBefore, videoPlayback.timeUs())
    }
}
