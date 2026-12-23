package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowManager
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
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

    private var normalRootBottom = 0f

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
        normalRootBottom = rootBounds().bottom
    }

    private fun imeBottomPx(): Int = compose.runOnUiThread {
        ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
    }

    private fun rootBounds(): Rect = compose.onAllNodes(isRoot())
        .fetchSemanticsNodes(atLeastOneRootRequired = false)
        .maxByOrNull { it.boundsInRoot.bottom }?.boundsInRoot ?: Rect.Zero

    private fun screenHeightPx(): Int = compose.runOnUiThread {
        compose.activity.resources.displayMetrics.heightPixels
    }

    private fun keyboardTop(): Float {
        val rootBottom = rootBounds().bottom
        val ime = imeBottomPx().toFloat()
        if (ime <= 0f) return rootBottom
        // adjustResize（窗口已收缩到键盘上方）时根布局高度小于无键盘基线，根布局底部即键盘顶部；
        // edge-to-edge 时根布局保持全屏，键盘顶部 = 根布局底部 - IME inset。
        return if (normalRootBottom > 0f && rootBottom < normalRootBottom - 2f) rootBottom else rootBottom - ime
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

    private fun dismissIme() {
        compose.runOnUiThread {
            WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        waitForImeHidden()
    }

    /** 将纵向参数面板滚动到目标节点完整可见（不依赖固定像素或设备坐标）。 */
    private fun scrollPanelTo(target: SemanticsMatcher, maxSteps: Int = 8) {
        val container = compose.onNodeWithTag("editor-parameters")
        repeat(maxSteps) { step ->
            compose.waitForIdle()
            val containerNode = container.fetchSemanticsNode()
            val viewport = containerNode.boundsInRoot
            val axis = containerNode.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                ?: throw AssertionError("editor-parameters 缺少纵向滚动语义")
            val targetNode = compose.onNode(target).fetchSemanticsNode("未找到目标 $target")
            val rect = Rect(targetNode.positionInRoot, targetNode.size.toSize())
            val margin = minOf(24f, viewport.height / 8f)
            val dy = when {
                rect.top < viewport.top + margin -> rect.top - (viewport.top + margin)
                rect.bottom > viewport.bottom - margin -> rect.bottom - (viewport.bottom - margin)
                else -> 0f
            }
            if (dy == 0f) {
                compose.onNode(target).performScrollTo()
                compose.waitForIdle()
                return
            }
            val before = axis.value()
            container.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
            compose.waitForIdle()
            val after = container.fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()
            if (before == after) {
                throw AssertionError("参数面板无法滚动到目标 $target（第 ${step + 1} 步，offset=$before）")
            }
        }
    }

    private fun isFocusedWhenPresent(): Boolean =
        compose.onAllNodes(hasTestTag("clip.offset.input") and androidx.compose.ui.test.isFocused())
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .isNotEmpty()

    private fun focusOffsetAndShowIme() {
        scrollPanelTo(hasTestTag("editor-secondary-tab-时间同步"))
        compose.onNodeWithTag("editor-secondary-tab-时间同步").assertIsDisplayed().performClick()
        compose.waitForIdle()
        scrollPanelTo(hasTestTag("clip.offset.input"))
        compose.onNodeWithTag("clip.offset.input").assertIsDisplayed().performClick()
        compose.waitForIdle()
        waitForImeVisible()
    }

    private fun assertPanelUsableWhileImeVisible() {
        assertTrue("WindowInsets.ime 必须可见", imeBottomPx() > 0)
        val panel = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "panel=${panel.height} root=${rootBounds().bottom} normal=$normalRootBottom " +
                "w=${rootBounds().width} screen=${screenHeightPx()} ime=${imeBottomPx()}",
            panel.width > 0f && panel.height > 0f,
        )
        val toolbars = compose.onAllNodes(hasTestTag("editor-tool-bar"))
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        toolbars.forEach { node ->
            val toolbar = node.boundsInRoot
            assertTrue(
                "底部面板栏不得被键盘遮挡：toolbar=$toolbar keyboardTop=${keyboardTop()} " +
                    "root=${rootBounds()} screen=${screenHeightPx()} ime=${imeBottomPx()}",
                toolbar.bottom <= keyboardTop() + 1f,
            )
        }
    }

    private fun assertFieldVisibleAboveIme(tag: String) {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val bounds = node.boundsInRoot
        assertTrue("$tag 必须有非零可视区域，实际 bounds=$bounds", bounds.width > 0f && bounds.height > 0f)
        assertTrue(
            "$tag 不得被键盘遮挡：bounds=$bounds keyboardTop=${keyboardTop()}",
            bounds.bottom <= keyboardTop() + 1f,
        )
    }

    private fun assertErrorVisible() {
        val invalid = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.workspace_invalid_time)
        val nodes = compose.onAllNodesWithText(invalid, substring = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val visible = nodes.any { node ->
            val bounds = node.boundsInRoot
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
        assertTrue("键盘可见时预览区应收缩但保持可测量，实际=$preview", preview.height >= 0f)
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
        assertEquals("-1.25", state.value.offsetInput)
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
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        assertErrorVisible()
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("1..")
        // 键盘保持可见时可修正为合法值并解除错误态。
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("2.5")
        compose.waitForIdle()
        assertEquals("2.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        assertFieldVisibleAboveIme("clip.offset.input")
    }

    @Test
    fun dismissImeRestoresPreviewAndPanelHeight() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        val normalPreview = compose.onNodeWithTag("workspace.preview").fetchSemanticsNode().boundsInRoot
        val normalPanel = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot
        val normalTimeline = compose.onNodeWithTag("workspace.timeline").fetchSemanticsNode().boundsInRoot
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        compose.waitForIdle()
        assertPanelUsableWhileImeVisible()
        val imePreview = compose.onNodeWithTag("workspace.preview").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "键盘可见时预览应压缩：normal=${normalPreview.height} ime=${imePreview.height}",
            imePreview.height < normalPreview.height,
        )
        dismissIme()
        val restoredPanel = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot
        val restoredPreview = compose.onNodeWithTag("workspace.preview").fetchSemanticsNode().boundsInRoot
        val restoredTimeline = compose.onNodeWithTag("workspace.timeline").fetchSemanticsNode().boundsInRoot
        assertEquals(normalPanel.height, restoredPanel.height, 1f)
        assertEquals(normalPreview.height, restoredPreview.height, 1f)
        assertEquals(normalTimeline.height, restoredTimeline.height, 1f)
        compose.onNodeWithTag("clip.offset.input").assertIsFocused().assertTextContains("1..")
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
    }

    @Test
    fun panelSwitchPreservesTimingInputAndFocus() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        compose.waitForIdle()
        assertPanelUsableWhileImeVisible()
        // 键盘保持可见时可通过底部面板栏切换面板。
        compose.onNodeWithTag("workspace.panel.style").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(Panel.Style, state.value.panel)
        compose.onNodeWithTag("workspace.panel.clips").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(Panel.Clips, state.value.panel)
        compose.waitUntil(5_000) { isFocusedWhenPresent() }
        compose.waitForIdle()
        waitForImeVisible()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input")
            .assertIsFocused()
            .assertTextContains("1..")
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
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
        normalRootBottom = rootBounds().bottom
        focusOffsetAndShowIme()
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        compose.waitForIdle()
        assertPanelUsableWhileImeVisible()
        val fullscreenLabel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.workbench_fullscreen)
        val backLabel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.workspace_back)
        compose.onNodeWithContentDescription(fullscreenLabel).assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("editor-preview-zoom")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        waitForImeHidden()
        compose.onNodeWithContentDescription(backLabel).assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { isFocusedWhenPresent() }
        compose.waitForIdle()
        waitForImeVisible()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input")
            .assertIsFocused()
            .assertTextContains("1..")
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun largeFontImeKeepsFocusedFieldReachable() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback, darkTheme = false, fontScale = 2.0f, widthDp = 360.dp)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1.25")
        compose.waitForIdle()
        assertEquals("1.25", state.value.offsetInput)
        assertFieldVisibleAboveIme("clip.offset.input")
        assertPanelUsableWhileImeVisible()
    }

    @Test
    fun mediumFontImeKeepsFocusedFieldReachable() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(state, playback, darkTheme = false, fontScale = 1.3f, widthDp = 390.dp)
        compose.waitForIdle()
        focusOffsetAndShowIme()
        assertPanelUsableWhileImeVisible()
        assertFieldVisibleAboveIme("clip.offset.input")
        compose.onNodeWithTag("clip.offset.input").performTextReplacement("1..")
        compose.waitForIdle()
        assertTrue(state.value.offsetError)
        assertFieldVisibleAboveIme("clip.offset.input")
        assertErrorVisible()
        assertPanelUsableWhileImeVisible()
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
        scrollPanelTo(hasTestTag("editor-secondary-tab-时间同步"))
        compose.onNodeWithTag("editor-secondary-tab-时间同步").assertIsDisplayed().performClick()
        compose.waitForIdle()
        scrollPanelTo(hasTestTag("clip.offset.input"))
        repeat(3) { index ->
            if (index == 0) {
                compose.onNodeWithTag("clip.offset.input").assertIsDisplayed().performClick()
                compose.waitForIdle()
            } else {
                // 切到其他面板再返回，通过焦点恢复重新拉起系统键盘，模拟重复 IME 往返。
                compose.onNodeWithTag("workspace.panel.style").assertIsDisplayed().performClick()
                compose.waitForIdle()
                compose.onNodeWithTag("workspace.panel.clips").assertIsDisplayed().performClick()
                compose.waitForIdle()
                compose.waitUntil(5_000) { isFocusedWhenPresent() }
                compose.waitForIdle()
            }
            waitForImeVisible()
            assertPanelUsableWhileImeVisible()
            assertFieldVisibleAboveIme("clip.offset.input")
            dismissIme()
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
