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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LocateKind
import com.pockt48.lrc_to_cc_video.domain.model.LocateTarget
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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
            val invalid = ExportRange(2_000_000L, 8_000_000L).resolve(5_000_000L, 30)
            check(invalid == null)
            ObserveExportClip(invalid, false, session)
            RunEditorPlayback(session, active = false, initialUs = 0, durationUs = 5_000_000)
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
                original.previewLocate(
                    LocateTarget("project", null, null, 1_000_000L, 3_000_000L, "片段", LocateKind.Clip),
                    ExportClip(1_000_000L, 3_000_000L, keepContext = true),
                    clipId = "clip",
                )
                size.value = VideoSize.LANDSCAPE_MEDIUM
            }
            awaitOrientation(Configuration.ORIENTATION_LANDSCAPE)
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertEquals("clip", original.previewingClipId)
                assertTrue(original.playing)
                assertEquals(1_000_000L, original.timeUs())
                original.exitPreview()
                size.value = VideoSize.SQUARE_MEDIUM
            }
            awaitOrientation(Configuration.ORIENTATION_PORTRAIT)
            instrumentation.runOnMainSync {
                assertSame(original, current)
                assertFalse(original.playing)
                assertEquals(3_700_000L, original.timeUs())
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun unconfirmedLandscapeTrialSurvivesFullscreenRoundTrip() = runEmptyComposeUiTest {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        assumeTrue(app.resources.configuration.smallestScreenWidthDp < 600)
        val base = VideoStyle(size = VideoSize.PORTRAIT_MEDIUM, durationMs = 10_000)
        val timeline = listOf(Comment(1_000, "甲", "演示"))
        val orientation = AtomicInteger(Configuration.ORIENTATION_UNDEFINED)
        lateinit var observed: EditorUiState
        val preview: (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
            PreviewPainter {
                object : PreviewFrame {
                    override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                }
            }
        }
        withHost(app, content = {
            // 仅替代项目来源和能力查询。试用、预览布局、全屏控制和方向请求均走生产组件。
            val editor = retain {
                MutableStateFlow(
                    EditorUiState(
                        ready = true, projectId = "rotation", style = base,
                        timeline = timeline, document = LrcDocument(timeline, emptyList()),
                    ),
                )
            }
            val state by editor.collectAsState()
            val scope = rememberCoroutineScope()
            val trials = remember(editor, scope) {
                VisualTrialController(
                    scope, editor, library = null,
                    query = object : DeclarationCapabilityQuery {
                        override suspend fun query(spec: OutputSpec): CapabilityQueryResult = error("无需导出")
                        override suspend fun supportsCanvasSize(spec: OutputSpec) = true
                    },
                    commit = { _, _ -> error("未确认的试用不得写盘") },
                    publish = { _, _ -> error("未确认的试用不得发布") },
                )
            }
            val handle: (EditorUiEvent) -> Unit = { event ->
                when (event) {
                    is EditorUiEvent.PickPanel -> editor.update { it.copy(panel = event.panel) }
                    is EditorUiEvent.PickCanvasTab -> editor.update { it.copy(canvasTab = event.tab) }
                    is EditorUiEvent.PreviewRatio -> trials.start(ratio = event.aspect.label)
                    EditorUiEvent.CancelTrial -> trials.cancel()
                    EditorUiEvent.ConfirmTrial -> trials.confirm()
                    else -> Unit
                }
            }
            val fullscreen = rememberSaveable { mutableStateOf(false) }
            val playback = rememberEditorPlayback(rememberSaveable { mutableLongStateOf(2_500_000L) })
            EditorOrientation(state.previewStyle.size, fullscreen.value)
            if (fullscreen.value) {
                FullscreenEditorPreview(state, preview, playback, onBack = { fullscreen.value = false }, onEvent = handle)
            } else {
                EditorWorkspaceScreen(
                    state, preview, playback, handle, onBack = {},
                    loadVideoThumbnail = { _, _ -> null }, outputChoices = null, onOutputRequest = {},
                    onFullscreen = { fullscreen.value = true },
                    canvasPanel = { CanvasPanel(state, pickImage = {}, event = handle) },
                )
            }
            val direction = LocalConfiguration.current.orientation
            SideEffect {
                observed = state
                orientation.set(direction)
            }
        }) {
            fun awaitDirection(target: Int) {
                waitUntil(timeoutMillis = 12_000) { orientation.get() == target }
                waitForIdle()
            }
            fun assertLandscapePreview() {
                val bounds = onNodeWithContentDescription("弹幕视频输出区域", useUnmergedTree = true)
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertEquals(16f / 9f, bounds.width / bounds.height, 0.02f)
            }

            awaitDirection(Configuration.ORIENTATION_PORTRAIT)
            onNodeWithTag("workspace.panel.canvas").performClick()
            onNodeWithText("比例").performScrollTo().performClick()
            onNodeWithText("16:9").performScrollTo().performClick()
            onNodeWithText("应用").assertIsEnabled()
            val pending = runOnIdle { checkNotNull(observed.trial) }
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, pending.style?.size)
            assertLandscapePreview()
            onNodeWithContentDescription("全屏预览").performClick()
            awaitDirection(Configuration.ORIENTATION_LANDSCAPE)
            onNodeWithTag("editor-preview-viewport").assertIsDisplayed()
            assertLandscapePreview()
            onNodeWithContentDescription("返回").performClick()
            awaitDirection(Configuration.ORIENTATION_PORTRAIT)
            onNodeWithTag("workspace.panel.canvas").assertIsSelected()
            onNodeWithTag("workspace.export").assertIsNotEnabled()
            onNodeWithText("应用").assertIsDisplayed().assertIsEnabled()
            assertLandscapePreview()
            runOnIdle {
                assertEquals(Panel.Canvas, observed.panel)
                assertEquals(CanvasTab.Ratio, observed.canvasTab)
                assertEquals(pending, observed.trial)
                assertEquals(base, observed.style)
            }
            onNodeWithText(app.getString(android.R.string.cancel)).performClick()
            onNodeWithText("16:9").assertIsDisplayed()
            runOnIdle {
                assertEquals(null, observed.trial)
                assertEquals(base, observed.previewStyle)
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
            fun decoded(direction: Int, red: Boolean = false): Boolean {
                val activity = host ?: return false
                if (activity.resources.configuration.orientation != direction) return false
                val root = activity.window.decorView as ViewGroup
                val surface = root.descendants.filterIsInstance<TextureView>().firstOrNull() ?: return false
                if (!surface.isAvailable) return false
                val sample = surface.getBitmap(8, 8) ?: return false
                return try {
                    val pixel = sample.getPixel(4, 4)
                    if (red) Color.red(pixel) > 140 else Color.blue(pixel) > 140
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
                    // 10s 恰好是红闪的第一帧，不能出现在 [9s,10s) 片段的暂停预览中。
                    original.seek(10_000_000L)
                }
                await("校准区间外第一帧为红色") {
                    decoded(Configuration.ORIENTATION_PORTRAIT, red = true)
                }
                instrumentation.runOnMainSync {
                    original.previewRange(ExportClip(9_000_000L, 10_000_000L, true), "片段", play = false)
                    original.seekFraction(1f, metadata.durationUs)
                }
                await("拖至片段末尾显示最后一帧蓝色画面") {
                    original.timeUs() == 10_000_000L &&
                        player.currentPositionUs() in 9_965_000L..9_967_000L &&
                        decoded(Configuration.ORIENTATION_PORTRAIT)
                }
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
        }
    }
}
