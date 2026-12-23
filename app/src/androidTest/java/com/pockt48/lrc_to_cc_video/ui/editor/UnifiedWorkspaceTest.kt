package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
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
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.dismissSoftKeyboardIfShown
import com.pockt48.lrc_to_cc_video.ui.scrollContainerToNode
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import com.pockt48.lrc_to_cc_video.ui.waitUntilNodeDisplayed
import com.pockt48.lrc_to_cc_video.ui.waitUntilNodeFocused
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class UnifiedWorkspaceTest {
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

    private fun initialState(
        panel: Panel = Panel.Style,
        video: VideoAsset? = null,
        emptyComments: Boolean = false,
    ): EditorUiState {
        val timeline = if (emptyComments) emptyList() else listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = "workspace-1",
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
                projectId = "workspace-1",
                request = EditorCapabilityRequest(
                    "workspace-1", 1L, OutputSpec(1280, 720, 30), ExportMode.Composition,
                ),
                spec = OutputSpec(1280, 720, 30),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
    }

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    /** 将 AI 状态绑定到当前编辑器项目与素材，模拟真实面板展示任务/结果的前提。 */
    private fun boundAiState(
        ai: AiWorkspaceUiState,
        editor: EditorUiState,
    ): AiWorkspaceUiState = ai.copy(
        projectId = editor.projectId,
        projectScope = ai.activeScope,
        source = ai.source.copy(asset = editor.video),
    )

    private fun statefulEvent(
        state: androidx.compose.runtime.MutableState<EditorUiState>,
        event: EditorUiEvent,
    ) {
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

    @Test
    fun sixPanelsSwitchWithoutResettingPlaybackOrProjectState() {
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        val aiState = AiTestStates.baseState(loggedIn = false, serviceEnabled = false)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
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
                    outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                    aiState = aiState,
                )
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { playback.toggle(state.value.durationUs) }
        val original = state.value
        compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").assertIsDisplayed()

        val markers = mapOf(
            "style" to "配色预设",
            "video" to "还没有原片",
            "canvas" to "弹幕展示区域",
            "clips" to "剪辑片段",
            "ai" to "AI 服务暂未开放",
        )
        markers.forEach { (key, marker) ->
            compose.onNodeWithTag("workspace.panel.$key").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
            compose.waitForIdle()
            assertEquals(key, panelKey(state.value.panel))
            compose.onNodeWithText(marker).performScrollTo().assertIsDisplayed()
            val now = state.value
            assertEquals(original.projectId, now.projectId)
            assertEquals(original.document, now.document)
            assertEquals(original.style, now.style)
            assertEquals(original.exportRange, now.exportRange)
            assertEquals("0.5", now.offsetInput)
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
        }
        // 比例菜单隐藏一级 Tab，只保留底部标题与确认图标，切换不扰动播放与项目状态。
        compose.onNodeWithTag("workspace.panel.ratio").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals("ratio", panelKey(state.value.panel))
        compose.onNodeWithTag("editor-tool-bar").assertDoesNotExist()
        compose.onNodeWithText("比例").assertIsDisplayed()
        compose.onNodeWithTag("ratio-confirm").assertIsDisplayed()
        compose.onNodeWithText("16:9").assertIsDisplayed()
        val ratioNow = state.value
        assertEquals(original.projectId, ratioNow.projectId)
        assertEquals(original.style, ratioNow.style)
        assertEquals("0.5", ratioNow.offsetInput)
        assertTrue(playback.playing)
        assertEquals(1_700_000L, playback.timeUs())
    }

    @Test
    fun switchingPanelsKeepsSingleVideoPlayerInstance() {
        val state = mutableStateOf(initialState(video = video))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        val player = CountingVideoPlayer()
        val aiState = AiTestStates.baseState(loggedIn = false, serviceEnabled = false)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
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
                    outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                    videoPlayer = player,
                    aiState = aiState,
                )
            }
        }
        compose.waitForIdle()
        assertEquals(1, player.loads)
        listOf(
            "style" to "配色预设",
            "video" to "当前素材",
            "canvas" to "画面适配",
            "clips" to "剪辑片段",
            "ai" to "AI 服务暂未开放",
        ).forEach { (key, marker) ->
            compose.onNodeWithTag("workspace.panel.$key").performClick()
            compose.waitForIdle()
            compose.onNodeWithText(marker).performScrollTo().assertIsDisplayed()
            assertEquals(1, player.loads)
        }
        // 比例菜单同样复用单一播放器实例。
        compose.onNodeWithTag("workspace.panel.ratio").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("16:9").assertIsDisplayed()
        assertEquals(1, player.loads)
        assertEquals(1_700_000L, playback.timeUs())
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

    private fun panelKey(panel: Panel) = when (panel) {
        Panel.Style -> "style"
        Panel.Video -> "video"
        Panel.Canvas -> "canvas"
        Panel.Ratio -> "ratio"
        Panel.Clips -> "clips"
        Panel.Ai -> "ai"
    }

    @Test
    fun temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen() {
        val state = mutableStateOf(initialState(panel = Panel.Clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        var fullscreen by mutableStateOf(false)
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
                    holder.SaveableStateProvider("workspace") {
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
                            outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                            onOutputRequest = {},
                            onGenerate = {},
                            onFullscreen = { fullscreen = true },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val timeSyncTab = hasTestTag("editor-secondary-tab-时间同步")
        val offsetInput = hasTestTag("clip.offset.input")
        // 二级 Tab 位于参数面板横向滚动容器内，先驱动外层纵向容器确保其真实可见后再点击。
        compose.scrollContainerToNode("editor-parameters", timeSyncTab)
        compose.onNode(timeSyncTab).assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNode(offsetInput).assertExists()
        compose.scrollContainerToNode("editor-parameters", offsetInput)
        compose.onNode(offsetInput).assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNode(offsetInput).assertIsFocused()
        compose.onNode(offsetInput).performTextReplacement("1..")
        compose.waitForIdle()
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
        // 收起 IME，避免软键盘 inset 改变面板高度并遮挡底部工具条。
        compose.dismissSoftKeyboardIfShown(compose.activity)
        compose.waitUntilNodeDisplayed(hasTestTag("editor-parameters"))

        listOf("style", "video", "canvas", "ai").forEach { key ->
            compose.onNodeWithTag("workspace.panel.$key").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        }
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.waitForIdle()
        // 焦点恢复可能异步拉起 IME；确认焦点已恢复后再等待并收起 IME，避免与布局中间态竞争。
        compose.waitUntilNodeFocused(offsetInput)
        compose.dismissSoftKeyboardIfShown(compose.activity)
        compose.waitUntilNodeDisplayed(hasTestTag("editor-parameters"))
        compose.scrollContainerToNode("editor-parameters", hasTestTag("clips-time-settings"))
        compose.onNodeWithTag("clips-time-settings")
            .assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.clips_time_settings))
        compose.scrollContainerToNode("editor-parameters", offsetInput)
        compose.onNode(offsetInput)
            .assertIsDisplayed()
            .assertTextContains("1..")
            .assertIsFocused()
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)

        compose.onNodeWithContentDescription(context.getString(R.string.workbench_fullscreen)).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_back)).performClick()
        compose.waitForIdle()
        compose.waitUntilNodeFocused(offsetInput)
        compose.dismissSoftKeyboardIfShown(compose.activity)
        compose.waitUntilNodeDisplayed(hasTestTag("editor-parameters"))
        assertEquals(Panel.Clips, state.value.panel)
        compose.scrollContainerToNode("editor-parameters", offsetInput)
        compose.onNode(offsetInput)
            .assertIsDisplayed()
            .assertTextContains("1..")
            .assertIsFocused()
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
        assertEquals(1_700_000L, playback.timeUs())
        // 焦点恢复后输入框仍可继续编辑，且错误态随输入实时更新。
        compose.onNode(offsetInput).performTextReplacement("2.5")
        compose.waitForIdle()
        assertEquals("2.5", state.value.offsetInput)
        assertFalse(state.value.offsetError)
        compose.onNode(offsetInput).performTextReplacement("1..")
        compose.waitForIdle()
        assertEquals("1..", state.value.offsetInput)
        assertTrue(state.value.offsetError)
    }

    @Test
    fun aiPanelCoversServiceLoginSourceTaskResultAndErrorStates() {
        val editor = mutableStateOf(initialState(panel = Panel.Ai))
        val ai = mutableStateOf(
            AiTestStates.baseState(loggedIn = false, serviceEnabled = false).copy(
                screen = null,
                job = AiJobUi(),
            ),
        )
        var continueClicks = 0
        var loginClicks = 0
        var videoClicks = 0
        var workspaceClicks = 0
        var startClicks = 0
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiPanelContent(
                    state = editor.value,
                    aiState = ai.value,
                    callbacks = AiPanelCallbacks(
                        onOpenWorkspace = { workspaceClicks++ },
                        onOpenLogin = { loginClicks++ },
                        onOpenVideoPanel = { videoClicks++ },
                        onContinueEditing = { continueClicks++ },
                        onStartAnalysis = { startClicks++ },
                    ),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-disabled").assertIsDisplayed()
        compose.onNodeWithText("AI 服务暂未开放").assertIsDisplayed()
        compose.onNodeWithText("去剪辑").performClick()
        assertEquals(1, continueClicks)
        assertEquals(0, startClicks + workspaceClicks + loginClicks)

        compose.runOnIdle {
            ai.value = AiTestStates.baseState(loggedIn = false).copy(screen = null, job = AiJobUi())
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-signed-out").assertIsDisplayed()
        compose.onNodeWithText("登录并使用 AI").performClick()
        assertEquals(1, loginClicks)

        compose.runOnIdle {
            ai.value = AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi())
            editor.value = editor.value.copy(video = null, replayDownloadable = false)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-need-video").assertIsDisplayed()
        compose.onNodeWithText("前往视频面板").performClick()
        assertEquals(1, videoClicks)

        compose.runOnIdle { editor.value = editor.value.copy(video = video) }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-ready").assertIsDisplayed()
        assertEquals(0, startClicks)
        compose.onNodeWithText("使用当前原视频开始分析").performClick()
        assertEquals(1, startClicks)

        val running = AiJobStatus(
            schemaVersion = 1, jobId = "job-1", status = AiJobState.Highlighting,
            revision = 2L, resultVersion = 0L, progress = 40,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Running),
            warnings = emptyList(), error = null,
        )
        compose.runOnIdle {
            ai.value = boundAiState(
                AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi(jobId = "job-1", status = running)),
                editor.value,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithText("查看任务进度").performClick()
        assertEquals(1, workspaceClicks)

        compose.runOnIdle {
            ai.value = boundAiState(AiTestStates.resultsState(), editor.value)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithText("查看分析结果").performClick()
        assertEquals(2, workspaceClicks)

        val failed = running.copy(
            status = AiJobState.Failed,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Failed, AiModuleState.Failed),
            error = AiErrorInfo("failed", "服务暂时不可用", true, "req-1"),
        )
        compose.runOnIdle {
            ai.value = boundAiState(
                AiTestStates.baseState(loggedIn = true).copy(
                    screen = null,
                    job = AiJobUi(jobId = "job-1", status = failed),
                ),
                editor.value,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-error").assertIsDisplayed()
        compose.onNodeWithText("服务暂时不可用").assertIsDisplayed()
    }

    @Test
    fun localVideoWithoutCommentsOpensAndCanExportComposition() {
        val state = mutableStateOf(
            initialState(panel = Panel.Video, video = video, emptyComments = true).copy(
                exportRange = ExportRange(),
                style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, durationMs = 0),
            ),
        )
        val playback = EditorPlayback(mutableLongStateOf(0L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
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
                    outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("当前素材").assertIsDisplayed()
        compose.onNodeWithText("海边日落.mp4").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").assertIsEnabled()
    }

    @Test
    fun aiPanelIsolatesOtherProjectAccountAndUnboundTasksWithoutDisturbingCurrentProject() {
        val editorA = initialState(panel = Panel.Ai, video = video)
        val editor = mutableStateOf(editorA)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        val aiA = boundAiState(AiTestStates.resultsState(), editorA)
        val aiState = mutableStateOf(aiA)
        var startClicks = 0
        var workspaceClicks = 0
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                EditorWorkspaceScreen(
                    state = editor.value,
                    createPreview = preview(),
                    playback = playback,
                    onEvent = { statefulEvent(editor, it) },
                    onBack = {},
                    onTemplate = {},
                    onLibrary = {},
                    loadImage = { _, _ -> error("unexpected") },
                    loadVideoThumbnail = { _, _ -> null },
                    outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                    onAnalyze = { startClicks++ },
                    aiState = aiState.value,
                    onOpenAiWorkspace = { workspaceClicks++ },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()

        // 切到项目 B：只展示 B 自身的素材与分析入口，不展示 A 的任务结果。
        val editorB = editorA.copy(projectId = "workspace-2", video = video.copy(id = "video-2", fingerprint = "fp-2"))
        compose.runOnIdle { editor.value = editorB }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-ready").assertIsDisplayed()
        assertEquals(2_345_678L, playback.timeUs())

        // A 在后台完成新结果时，不得改变 B 的面板、画布与播放位置。
        compose.runOnIdle {
            aiState.value = aiA.copy(job = aiA.job.copy(revision = 99L, resultVersion = 99L))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-ready").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result").assertDoesNotExist()
        assertEquals(editorB, editor.value)
        assertEquals(2_345_678L, playback.timeUs())
        compose.onNodeWithText("使用当前原视频开始分析").performClick()
        assertEquals(1, startClicks)
        assertEquals(0, workspaceClicks)

        // 返回 A：恢复展示 A 自己的任务结果。
        compose.runOnIdle { editor.value = editorA }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithText("查看分析结果").performClick()
        assertEquals(1, workspaceClicks)

        // 跨账号：任务归属另一账号时不展示为当前项目任务。
        compose.runOnIdle {
            aiState.value = aiA.copy(
                session = AiSessionState.Active(AiAccountScope.of(AiTestStates.server, "other"), 1_900_000_000_000L),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-ready").assertIsDisplayed()

        // 旧任务无项目绑定：不展示其内容，改为引导重新关联。
        compose.runOnIdle {
            aiState.value = aiA.copy(projectId = null, projectScope = null)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-unlinked").assertIsDisplayed()
    }

    @Test
    fun fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout() {
        var compact by mutableStateOf(true)
        val state = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                val density = LocalDensity.current
                if (compact) {
                    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2.0f)) {
                        Box(Modifier.requiredWidth(360.dp).fillMaxHeight().consumeWindowInsets(WindowInsets.systemBars)) {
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
                                outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                                onOutputRequest = {},
                                onGenerate = {},
                                onFullscreen = {},
                            )
                        }
                    }
                } else {
                    CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                        Box(
                            Modifier.requiredWidth(844.dp).requiredHeight(390.dp)
                                .consumeWindowInsets(WindowInsets.systemBars),
                        ) {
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
                            outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                            onOutputRequest = {},
                            onGenerate = {},
                            onFullscreen = {},
                        )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        listOf("style", "video", "canvas", "ratio", "clips", "ai").forEach {
            compose.onNodeWithTag("workspace.panel.$it").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("workspace.export").assertIsDisplayed()
        compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("剪辑片段").performScrollTo().assertIsDisplayed()

        compose.runOnIdle { compact = false; state.value = state.value.copy(panel = Panel.Style) }
        compose.waitForIdle()
        listOf("style", "video", "canvas", "ratio", "clips", "ai").forEach {
            compose.onNodeWithTag("workspace.panel.$it").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithText("配色预设").assertIsDisplayed()
    }
}
