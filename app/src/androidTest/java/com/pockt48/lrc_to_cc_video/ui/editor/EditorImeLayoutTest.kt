package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.Panel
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 统一工作台软键盘布局回归（Issue #177）。
 *
 * 所有核心断言均在系统软键盘实际显示期间执行：
 * - 确认 `WindowInsets.ime` 可见；
 * - 确认参数面板仍具有效高度；
 * - 确认当前输入框裁剪后存在可视区域且不与键盘区域重叠；
 * - 确认可继续编辑、错误提示可见、收起键盘后布局恢复。
 */
@RunWith(AndroidJUnit4::class)
class EditorImeLayoutTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()


    private val video = VideoAsset(
        id = "video-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "海边日落.mp4",
            durationUs = 1_816_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = 123_456_789L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    private fun initialState(panel: Panel = Panel.Clips, video: VideoAsset? = null): EditorUiState {
        val timeline = listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = "ime-test-1",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 10_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
            offsetInput = "0.5",
            video = video,
            exportMode = ExportMode.Composition,
            panel = panel,
            capability = EditorCapabilityState(
                projectId = "ime-test-1",
                request = EditorCapabilityRequest(
                    "ime-test-1", 1L, OutputSpec(1280, 720, 30), ExportMode.Composition,
                ),
                spec = OutputSpec(1280, 720, 30),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
    }

    private fun statefulEvent(state: MutableState<EditorUiState>, event: EditorUiEvent) {
        val old = state.value
        when (event) {
            is EditorUiEvent.PickPanel -> state.value = old.copy(panel = event.panel)
            is EditorUiEvent.StyleChanged -> state.value = old.copy(style = event.value)
            is EditorUiEvent.TextStyleChanged -> state.value = old.copy(style = old.style.copy(text = event.value))
            is EditorUiEvent.ExportRangeChanged -> state.value = old.copy(exportRange = event.value)
            is EditorUiEvent.OffsetChanged -> state.value = old.copy(
                style = old.style.copy(offsetMs = (event.input.toDoubleOrNull()?.times(1_000) ?: 0.0).toInt()),
                offsetInput = event.input,
                offsetError = event.input.toDoubleOrNull() == null,
            )
            is EditorUiEvent.DurationChanged -> state.value = old.copy(
                durationInput = event.input,
                durationError = event.input.isNotBlank() && event.input.toDoubleOrNull() == null,
            )
            else -> Unit
        }
    }

    private fun showWorkspace(
        state: MutableState<EditorUiState>,
        playback: EditorPlayback,
        darkTheme: Boolean = true,
        fontScale: Float = 1f,
        widthDp: Dp? = null,
        videoPlayer: VideoPlayer? = null,
    ) {
        // 与生产 MainActivity 一致启用 edge-to-edge，并保留 adjustResize 以兼容旧版本非 edge-to-edge 行为。
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    val content: @androidx.compose.runtime.Composable () -> Unit = {
                        EditorWorkspaceScreen(
                            state = state.value,
                            createPreview = preview(),
                            playback = playback,
                            onEvent = { statefulEvent(state, it) },
                            onBack = {},
                            onTemplate = {},
                            onLibrary = {},
                            loadImage = { _, _ -> error("unexpected") },
                            loadVideoThumbnail = { _, _ -> null },
                            outputChoices = WorkspaceOutput(
                                null,
                                VideoSize.LANDSCAPE_MEDIUM,
                                emptyList(),
                                setOf(VideoSize.LANDSCAPE_MEDIUM),
                            ),
                            onOutputRequest = {},
                            onGenerate = {},
                            onFullscreen = {},
                            videoPlayer = videoPlayer,
                        )
                    }
                    if (widthDp != null) {
                        Box(Modifier.requiredWidth(widthDp).fillMaxHeight()) { content() }
                    } else {
                        content()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    // 独立输入层拥有自己的窗口。键盘状态和可见边界均以实际焦点窗口计算。
    private fun focusedWindow(): View {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WindowInspector.getGlobalWindowViews().firstOrNull { it.hasWindowFocus() }?.let { return it }
        }
        return compose.activity.window.decorView
    }

    private fun imeBottomPx(): Int = compose.runOnUiThread {
        // 浮动对话框已摆到键盘上方时，自身遮挡可能为零。屏幕键盘高度来自全屏宿主。
        fun bottom(view: View) = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        maxOf(bottom(compose.activity.window.decorView), bottom(focusedWindow()))
    }

    private fun keyboardTop(): Float = compose.runOnUiThread {
        val frame = android.graphics.Rect()
        compose.activity.window.decorView.getWindowVisibleDisplayFrame(frame)
        val location = IntArray(2)
        focusedWindow().getLocationOnScreen(location)
        (frame.bottom - location[1]).toFloat()
    }

    private fun waitForImeVisible() {
        try {
            compose.waitUntil(6_000) { imeBottomPx() > 0 }
        } catch (e: Throwable) {
            throw AssertionError("软键盘未实际显示，WindowInsets.ime 仍为 0", e)
        }
        compose.waitForIdle()
    }

    private fun waitForImeHidden() {
        compose.waitUntil(6_000) { imeBottomPx() == 0 }
        compose.waitForIdle()
    }

    private fun openInput() {
        compose.onNodeWithTag("clip.offset.open").assertIsDisplayed().performClick()
        compose.onNodeWithTag("clip.offset.input").assertIsDisplayed().performClick()
        waitForImeVisible()
    }

    private fun focusOffsetAndShowIme() {
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().assertIsDisplayed().performClick()
        openInput()
    }

    private fun assertPanelUsableWhileImeVisible() {
        assertTrue("WindowInsets.ime 必须可见", imeBottomPx() > 0)
        val panel = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode()
        assertTrue(panel.boundsInRoot.width > 0f && panel.boundsInRoot.height > 0f)
        assertEquals(null, panel.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
    }

    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun assertFieldVisibleAboveIme(tag: String) {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val bounds = node.boundsInWindow
        assertTrue("$tag 必须有非零可视区域，实际 bounds=$bounds", bounds.width > 0f && bounds.height > 0f)
        assertTrue(
            "$tag 不得被键盘遮挡：bounds=$bounds keyboardTop=${keyboardTop()}",
            bounds.bottom <= keyboardTop() + 1f,
        )
    }

    private fun assertErrorVisible() {
        val invalid = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.media_invalid_time)
        val nodes = compose.onAllNodesWithText(invalid, substring = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val visible = nodes.any { node ->
            val bounds = node.boundsInWindow
            bounds.width > 0f && bounds.height > 0f && bounds.bottom <= keyboardTop() + 1f
        }
        assertTrue(
            "错误提示应在键盘上方可见；text=$invalid keyboardTop=${keyboardTop()} nodes=" +
                nodes.joinToString { "bounds=${it.boundsInRoot}" },
            visible,
        )
    }

    @Test
    fun imeVisibleKeepsParameterPanelUsable() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input").assertIsFocused()
        val preview = compose.onNodeWithTag("workspace.preview").fetchSemanticsNode().boundsInRoot
        assertTrue("键盘可见时仍需显示预览，实际=$preview", preview.height > 0f)
    }

    @Test
    fun timingInputRemainsVisibleWhileTyping() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("-1.25")
        compose.waitForIdle()
        assertEquals("0.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("-1.25")
    }

    @Test
    fun invalidOffsetRemainsVisibleWithKeyboard() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        compose.waitForIdle()
        assertEquals("0.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        compose.onNodeWithTag("clip.offset.apply").assertIsNotEnabled()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        assertErrorVisible()
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("1..")
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("2.5")
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.apply").performClick()
        waitForImeHidden()
        assertEquals("2.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
    }

    @Test
    fun dismissImeRestoresPreviewAndPanelHeight() {
        runInputRestorationScenario(1f, null)
    }

    @Test
    fun keyboardErrorKeepsBoundsAtSmallWidth() {
        runInputRestorationScenario(1.3f, 320.dp)
    }

    @Test
    fun keyboardErrorKeepsBoundsAtLargeFont() {
        runInputRestorationScenario(2f, 360.dp)
    }

    private fun runInputRestorationScenario(fontScale: Float, widthDp: Dp?) {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback, darkTheme = false, fontScale = fontScale, widthDp = widthDp)
        val tags = listOf("workspace.preview", "workspace.timeline", "editor-parameters", "editor-tool-bar")
        val original = tags.associateWith(::bounds)
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        assertPanelUsableWhileImeVisible()
        assertErrorVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        assertEquals(original.getValue("workspace.preview"), bounds("workspace.preview"))
        compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
        waitForImeHidden()
        tags.forEach { tag -> assertEquals(tag, original.getValue(tag), bounds(tag)) }
        assertEquals("0.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        compose.onNodeWithTag("clip.offset.open").assertIsDisplayed()
        openInput()
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("0.5")
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("2.5")
        compose.onNodeWithTag("clip.offset.apply").performClick()
        waitForImeHidden()
        assertEquals("2.5", state.value.offsetInput)
        tags.forEach { tag -> assertEquals(tag, original.getValue(tag), bounds(tag)) }
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun panelSwitchPreservesConfirmedTimingInputAndSubpage() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("2.5")
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.apply").performClick()
        waitForImeHidden()
        compose.onNodeWithTag("workspace.panel.style").assertIsDisplayed().performClick()
        compose.onNodeWithTag("workspace.panel.clips").assertIsDisplayed().performClick()
        openInput()
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("2.5")
        assertEquals("2.5", state.value.offsetInput)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun fullscreenRoundTripPreservesInputState() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        var fullscreen by mutableStateOf(false)
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val holder = rememberSaveableStateHolder()
                if (fullscreen) {
                    FullscreenEditorPreview(
                        state = state.value,
                        createPreview = preview(),
                        playback = playback,
                        onBack = { fullscreen = false },
                        onEvent = { statefulEvent(state, it) },
                    )
                } else {
                    holder.SaveableStateProvider("ime-workspace") {
                        EditorWorkspaceScreen(
                            state = state.value,
                            createPreview = preview(),
                            playback = playback,
                            onEvent = { statefulEvent(state, it) },
                            onBack = {},
                            onTemplate = {},
                            onLibrary = {},
                            loadImage = { _, _ -> error("unexpected") },
                            loadVideoThumbnail = { _, _ -> null },
                            outputChoices = WorkspaceOutput(
                                null,
                                VideoSize.LANDSCAPE_MEDIUM,
                                emptyList(),
                                setOf(VideoSize.LANDSCAPE_MEDIUM),
                            ),
                            onOutputRequest = {},
                            onGenerate = {},
                            onFullscreen = { fullscreen = true },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1.25")
        assertPanelUsableWhileImeVisible()
        compose.onNodeWithTag("clip.offset.apply").performClick()
        waitForImeHidden()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithContentDescription(context.getString(R.string.workbench_fullscreen)).performClick()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_back)).performClick()
        openInput()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("1.25")
        assertEquals("1.25", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun largeFontImeKeepsFocusedFieldReachable() {
        verifyInputReachable(2.0f)
    }

    @Test
    fun mediumFontImeKeepsFocusedFieldReachable() {
        verifyInputReachable(1.3f)
    }

    private fun verifyInputReachable(fontScale: Float) {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback, darkTheme = false, fontScale = fontScale, widthDp = 360.dp)
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        assertFieldVisibleAboveIme("clip.offset.input")
        assertPanelUsableWhileImeVisible()
        assertErrorVisible()
        compose.onNodeWithTag("clip.offset.apply").assertIsNotEnabled()
        assertEquals("0.5", state.value.offsetInput)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun landscapeImeDoesNotCollapseEditor() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        // 在 setContent 之前请求横屏：测试 Activity 会按配置重建，重建后再挂载内容。
        compose.runOnUiThread {
            compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        compose.waitUntil(8_000) {
            orientation() == Configuration.ORIENTATION_LANDSCAPE
        }
        showWorkspace(state, playback, darkTheme = false)
        compose.waitForIdle()
        try {
            compose.waitForIdle()
            focusOffsetAndShowIme()
            assertPanelUsableWhileImeVisible()
            assertFieldVisibleAboveIme("clip.offset.input")
            compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
            compose.waitForIdle()
            assertFieldVisibleAboveIme("clip.offset.input")
            assertPanelUsableWhileImeVisible()
        } finally {
            compose.runOnUiThread {
                compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            compose.waitUntil(8_000) {
                orientation() == Configuration.ORIENTATION_PORTRAIT
            }
            compose.waitForIdle()
        }
    }

    private fun orientation(): Int = compose.runOnUiThread {
        compose.activity.resources.configuration.orientation
    }

    @Test
    fun repeatedImeTransitionsKeepSinglePlayer() {
        val state = mutableStateOf(initialState(video = video))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        val player = CountingVideoPlayer()
        showWorkspace(state, playback, darkTheme = true, videoPlayer = player)
        compose.waitForIdle()
        assertEquals(1, player.loads)
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().performClick()
        repeat(3) { index ->
            if (index > 0) {
                compose.onNodeWithTag("workspace.panel.style").assertIsDisplayed().performClick()
                compose.onNodeWithTag("workspace.panel.clips").assertIsDisplayed().performClick()
            }
            openInput()
            assertPanelUsableWhileImeVisible()
            assertFieldVisibleAboveIme("clip.offset.input")
            compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
            waitForImeHidden()
            assertEquals("第 ${index + 1} 次 IME 往返不得重复加载播放器", 1, player.loads)
            assertEquals(1_700_000L, playback.timeUs())
            compose.waitUntil(5_000) {
                compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot.height > 0f
            }
        }
        assertEquals(1, player.loads)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun customResolutionFieldRemainsVisibleWhileTyping() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        compose.onNodeWithTag("editor-output-spec").assertIsDisplayed().performClick()
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.output_spec_advanced))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-custom-width").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        waitForImeVisible()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("output-custom-width")
        compose.onNodeWithTag("output-custom-width").performTextReplacement("960")
        compose.waitForIdle()
        compose.onNodeWithTag("output-custom-width").assertIsFocused().assertTextContains("960")
        assertFieldVisibleAboveIme("output-custom-width")
    }

    private class CountingVideoPlayer : VideoPlayer {
        var loads = 0
        private val state = MutableStateFlow(
            VideoPlayerStatus(state = VideoPlayerStatus.PlaybackState.Ready, hasVideo = true),
        )
        override val status: StateFlow<VideoPlayerStatus> = state
        override fun load(asset: VideoAsset) {
            loads++
        }
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionUs: Long) = Unit
        override fun setMuted(muted: Boolean) = Unit
        override fun currentPositionUs(): Long = 1_700_000L
        override fun attachSurface(view: android.view.TextureView) = Unit
        override fun detachSurface() = Unit
        override fun release() = Unit
    }
}
