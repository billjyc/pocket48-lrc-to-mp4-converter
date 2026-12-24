package com.pockt48.lrc_to_cc_video.ui.editor

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Color
import android.view.ViewGroup
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在测试宿主真实重建时重新挂接生产组件，媒体仅用随包测试样片。 */
@RunWith(AndroidJUnit4::class)
class Ue101OrientationTest {
    @Test
    fun landscapeAndPortraitReturnRetainOnePlaybackSession() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        assumeTrue(app.resources.configuration.smallestScreenWidthDp < 600)
        val fullscreen = mutableStateOf(false)
        val size = mutableStateOf(VideoSize.LANDSCAPE_LARGE)
        var current: EditorPlayback? = null
        var orientation = Configuration.ORIENTATION_UNDEFINED
        fun awaitOrientation(target: Int) {
            val deadline = SystemClock.elapsedRealtime() + 12_000
            while (SystemClock.elapsedRealtime() < deadline) {
                var ready = false
                instrumentation.runOnMainSync { ready = current != null && orientation == target }
                if (ready) return
                SystemClock.sleep(100)
            }
            assertEquals(target, orientation)
        }
        withHost(app, content = { activity ->
            val position = rememberSaveable { mutableLongStateOf(2_500_000L) }
            val session = rememberEditorPlayback(position)
            RunEditorPlayback(session, active = false, initialUs = 0, durationUs = 60_000_000)
            EditorOrientation(size.value, fullscreen.value)
            SideEffect {
                current = session
                orientation = activity.resources.configuration.orientation
            }
        }) {
            awaitOrientation(Configuration.ORIENTATION_PORTRAIT)
            val original = checkNotNull(current)
            instrumentation.runOnMainSync {
                original.seek(3_700_000)
                fullscreen.value = true
            }
            awaitOrientation(Configuration.ORIENTATION_LANDSCAPE)
            instrumentation.runOnMainSync {
                assertSame(original, current)
                assertFalse(original.playing)
                assertEquals(3_700_000L, original.timeUs())
                original.toggle(60_000_000)
                fullscreen.value = false
            }
            awaitOrientation(Configuration.ORIENTATION_PORTRAIT)
            instrumentation.runOnMainSync {
                assertSame(original, current)
                assertTrue(original.playing)
                assertEquals(3_700_000L, original.timeUs())
                original.pause()
                size.value = VideoSize.PORTRAIT_LARGE
                fullscreen.value = true
            }
            instrumentation.waitForIdleSync()
            it.onActivity { host ->
                assertEquals(Configuration.ORIENTATION_PORTRAIT, host.resources.configuration.orientation)
            }
        }
    }

    private fun withHost(
        app: Application,
        content: @Composable (Activity) -> Unit,
        verify: (ActivityScenario<ComponentActivity>) -> Unit,
    ) {
        var attached: Activity? = null
        val listener = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) {
                if (activity.javaClass != ComponentActivity::class.java || activity === attached) return
                attached = activity
                (activity as ComponentActivity).setContent { content(activity) }
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        app.registerActivityLifecycleCallbacks(listener)
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use(verify)
        } finally {
            app.unregisterActivityLifecycleCallbacks(listener)
        }
    }

    @Test
    fun audioVideoSurfaceSurvivesRotationAndStopsInBackground() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        assumeTrue(app.resources.configuration.smallestScreenWidthDp < 600)
        val file = File.createTempFile("ue101-preview-", ".mp4", app.cacheDir)
        lateinit var player: ExoVideoPlayer
        instrumentation.runOnMainSync { player = ExoVideoPlayer(app) }
        try {
            instrumentation.context.assets.open("video/drift_30s.mp4").use { source ->
                file.outputStream().use { source.copyTo(it) }
            }
            val metadata = runBlocking { VideoMetadataReader(app).readFile(file) }
            assertTrue(metadata.hasAudio)
            val asset = VideoAsset(
                id = "ue101-preview", fingerprint = "fixture",
                access = VideoAssetAccess.File(file.absolutePath), metadata = metadata,
            )
            val fullscreen = mutableStateOf(false)
            val style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, videoKeepAudio = true)
            var session: EditorPlayback? = null
            var host: Activity? = null
            fun await(label: String, test: () -> Boolean) {
                val deadline = SystemClock.elapsedRealtime() + 15_000
                while (SystemClock.elapsedRealtime() < deadline) {
                    var ready = false
                    instrumentation.runOnMainSync { ready = test() }
                    if (ready) return
                    SystemClock.sleep(100)
                }
                error("$label 超时，播放器状态 ${player.status.value}")
            }
            fun decoded(direction: Int): Boolean {
                val activity = host ?: return false
                if (activity.resources.configuration.orientation != direction) return false
                val root = activity.window.decorView as ViewGroup
                val surface = root.descendants.filterIsInstance<TextureView>().firstOrNull() ?: return false
                if (!surface.isAvailable) return false
                val sample = surface.getBitmap(8, 8) ?: return false
                return try {
                    Color.blue(sample.getPixel(4, 4)) > 140
                } finally {
                    sample.recycle()
                }
            }
            withHost(app, content = { activity ->
                val position = rememberSaveable { mutableLongStateOf(2_500_000L) }
                val playback = rememberEditorPlayback(position)
                RunVideoAsset(player, asset, playback, style, 2_500_000L, metadata.durationUs)
                VideoSurfaceLayer(player, asset, style, 240.dp)
                EditorOrientation(style.size, fullscreen.value)
                SideEffect {
                    host = activity
                    session = playback
                }
            }) { scenario ->
                await("初始定位并显示蓝帧") {
                    player.status.value.hasVideo && abs(player.currentPositionUs() - 2_500_000L) <= 50_000 &&
                        decoded(Configuration.ORIENTATION_PORTRAIT)
                }
                val original = checkNotNull(session)
                instrumentation.runOnMainSync { original.toggle(metadata.durationUs) }
                await("带音轨样片开始播放") { player.status.value.isPlaying && original.timeUs() > 2_700_000 }
                for (landscape in listOf(true, false, true, false)) {
                    var before = 0L
                    instrumentation.runOnMainSync {
                        before = original.timeUs()
                        fullscreen.value = landscape
                    }
                    val target = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    await("旋转后继续播放并显示蓝帧，方向 $target") {
                        original === session && player.status.value.isPlaying &&
                            original.timeUs() > before && decoded(target)
                    }
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                await("后台暂停") { !original.playing && !player.status.value.playWhenReady }
                scenario.moveToState(Lifecycle.State.RESUMED)
                await("回到前台仍显示暂停帧") { decoded(Configuration.ORIENTATION_PORTRAIT) }
                instrumentation.runOnMainSync {
                    assertSame(original, session)
                    assertFalse(original.playing)
                    assertFalse(player.status.value.playWhenReady)
                    assertTrue(abs(player.currentPositionUs() - original.timeUs()) <= 100_000L)
                }
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
        }
    }
}
