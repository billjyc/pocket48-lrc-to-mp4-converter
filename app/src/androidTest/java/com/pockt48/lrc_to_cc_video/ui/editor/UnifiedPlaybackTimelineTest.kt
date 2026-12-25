package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LocateKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultsScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UnifiedPlaybackTimelineTest {
    @get:Rule
    val compose = createComposeRule()

    private val video = VideoAsset(
        id = "video-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "海边日落.mp4",
            durationUs = 1_816_000_000L,
            rotationDegrees = 0,
            displayWidth = 1080,
            displayHeight = 1920,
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

    private fun timelineState(durationMs: Int = 600_000): EditorUiState {
        val timeline = listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = "project-a",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = durationMs, size = VideoSize.LANDSCAPE_MEDIUM),
        )
    }

    @Test
    fun narrowTimelineKeepsTheFirstTimeLabelClearOfTheHourLabel() {
        val state = timelineState(7_200_000)
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var width by mutableStateOf(220.dp)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale = 2f)) {
                WorkspaceTimeline(state, playback, Modifier.width(width))
            }
        }
        // 同一设备、字号及起点。缩至分屏宽度时第二个标签不能叠入 00:00 及其右侧间隙。
        fun firstLabel() = compose.onNodeWithTag("timeline.seek").captureToImage().toPixelMap().let { pixels ->
            (0 until 44).flatMap { y -> (0 until 140).map { x -> pixels[x, y] } }
        }
        val wide = firstLabel()
        assertTrue(wide.distinct().size > 1)
        compose.runOnIdle { width = 152.dp }
        val narrow = firstLabel()
        assertEquals("相邻刻度遮挡了起始时间", 0, wide.indices.count { wide[it] != narrow[it] })
        assertTrue(windowDescription().contains("2:00:00"))
    }

    private fun fullState(
        panel: Panel = Panel.Style,
        video: VideoAsset? = this.video,
        clips: List<ProjectClip> = emptyList(),
    ): EditorUiState {
        val timeline = listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = "project-a",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            exportRange = ExportRange(),
            video = video,
            panel = panel,
            clips = clips,
        )
    }

    private fun boundAi(base: AiWorkspaceUiState, editor: EditorUiState): AiWorkspaceUiState =
        base.copy(
            projectId = editor.projectId,
            projectScope = base.activeScope,
            source = base.source.copy(asset = editor.video),
        )

    private fun statefulEvent(state: androidx.compose.runtime.MutableState<EditorUiState>, event: EditorUiEvent) {
        val old = state.value
        when (event) {
            is EditorUiEvent.PickPanel -> state.value = old.copy(panel = event.panel)
            is EditorUiEvent.StyleChanged -> state.value = old.copy(style = event.value)
            is EditorUiEvent.ExportRangeChanged -> state.value = old.copy(exportRange = event.value)
            else -> Unit
        }
    }

    private fun showWorkspace(
        editor: androidx.compose.runtime.MutableState<EditorUiState>,
        ai: androidx.compose.runtime.MutableState<AiWorkspaceUiState>? = null,
        playback: EditorPlayback,
        onAiEvent: (AiEvent) -> Unit = {},
    ) {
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
                    outputChoices = WorkspaceOutput(
                        null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                    ),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                    aiState = ai?.value,
                    onAiEvent = onAiEvent,
                )
            }
        }
    }

    private fun windowDescription(): String =
        compose.onNodeWithTag("timeline.seek").fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]

    @Test
    fun timelineClickDragAndAccessibilityUseProjectTime() {
        val state = timelineState(600_000)
        val playback = EditorPlayback(mutableLongStateOf(0L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.height(70.dp)) {
                    WorkspaceTimeline(state, playback)
                }
            }
        }
        compose.waitForIdle()
        assertEquals("显示 00:00 至 10:00", windowDescription())

        val timeline = compose.onNodeWithTag("timeline.seek")
        compose.runOnIdle { playback.toggle(600_000_000L) }
        assertTrue(playback.playing)
        timeline.performTouchInput { click(Offset(width * 0.25f, height * 0.6f)) }
        compose.waitForIdle()
        assertTrue("点击定位应暂停播放", !playback.playing)
        assertTrue("点击 25% 应定位约 150s，实际 ${playback.timeUs()}", abs(playback.timeUs() - 150_000_000L) <= 1_000_000L)

        timeline.performTouchInput { click(center) }
        compose.waitForIdle()
        assertTrue("点击中点应定位约 300s，实际 ${playback.timeUs()}", abs(playback.timeUs() - 300_000_000L) <= 1_000_000L)

        // 播放头在 300s（中点）；拖动到 60% 位置，松手精确落在 360s。
        timeline.performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.1f, 0f), durationMillis = 180)
        }
        compose.waitForIdle()
        assertTrue("拖动播放头应定位约 360s，实际 ${playback.timeUs()}", abs(playback.timeUs() - 360_000_000L) <= 2_000_000L)

        val beforeJump = playback.timeUs()
        val actions = timeline.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.first { it.label == "前进 1 秒" }.action() }
        assertEquals(beforeJump + 1_000_000L, playback.timeUs())

        val beforeFrame = playback.timeUs()
        val frameActions = timeline.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { frameActions.first { it.label == "上一帧" }.action() }
        assertEquals(beforeFrame - 33_333L, playback.timeUs())
    }

    @Test
    fun timelinePinchZoomPanAndClickMapInsideVisibleWindow() {
        val state = timelineState(600_000)
        val playback = EditorPlayback(mutableLongStateOf(300_000_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.height(70.dp)) {
                    WorkspaceTimeline(state, playback)
                }
            }
        }
        compose.waitForIdle()
        val initialWindow = windowDescription()
        val timeline = compose.onNodeWithTag("timeline.seek")

        timeline.performTouchInput {
            pinch(
                start0 = center - Offset(60f, 0f),
                end0 = center - Offset(140f, 0f),
                start1 = center + Offset(60f, 0f),
                end1 = center + Offset(140f, 0f),
            )
        }
        compose.waitForIdle()
        val zoomedWindow = windowDescription()
        assertNotEquals("双指缩放应改变可见窗口", initialWindow, zoomedWindow)

        // 缩放后点击最左侧应定位到可见窗口起点，而不是 0。
        timeline.performTouchInput { click(Offset(2f, height * 0.6f)) }
        compose.waitForIdle()
        assertTrue("缩放后左侧点击应定位在可见窗口内", playback.timeUs() > 0L)
        assertTrue("缩放后左侧点击不应落在窗口外", playback.timeUs() < 300_000_000L)

        val beforePan = windowDescription()
        val width = timeline.fetchSemanticsNode().size.width.toFloat()
        timeline.performTouchInput {
            swipe(
                start = Offset((width * 0.78f).coerceAtMost(width - 2f), height * 0.6f),
                end = Offset((width * 0.92f).coerceAtMost(width - 1f), height * 0.6f),
                durationMillis = 180,
            )
        }
        compose.waitForIdle()
        assertNotEquals("单指平移应移动可见窗口", beforePan, windowDescription())
    }

    @Test
    fun aiHighlightChapterLocateMainPlayerAndRestoreAnchorAcrossProjects() {
        val editor = mutableStateOf(fullState(panel = Panel.Ai))
        val ai = mutableStateOf(boundAi(AiTestStates.resultsState(), editor.value))
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        val actions = mutableListOf<AiEvent>()
        showWorkspace(editor, ai, playback) { actions += it }
        compose.waitForIdle()

        fun checkEntryAndPreview(tab: AiResultTab) {
            val summary = tab == AiResultTab.Summary
            val entry = if (summary) "ai-panel-open-summary" else "ai-panel-open-highlights"
            val before = playback.timeUs()
            compose.onNodeWithTag(if (summary) "editor-secondary-tab-直播总结" else "editor-secondary-tab-推荐高光")
                .performClick()
            compose.onNodeWithTag(entry).performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(tab, (actions.last() as AiEvent.OpenProjectResult).tab)
                // Opening details leaves the editor untouched. Also exercise the shared locator and anchor policy.
                assertEquals(before, playback.timeUs())
                val result = requireNotNull(ai.value.job.result)
                val highlight = result.highlights.first()
                val chapter = result.summary.chapters.first()
                playback.applyLocate(
                    if (summary) editor.value.resolveAiLocate(
                        ai.value, chapter.startMs, chapter.endMs, chapter.title, LocateKind.Chapter,
                    ) else editor.value.resolveAiLocate(
                        ai.value, highlight.startMs, highlight.endMs, highlight.title, LocateKind.Highlight,
                    ),
                )
            }
        }
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        checkEntryAndPreview(AiResultTab.Highlights)
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertTrue(playback.playing)
            assertEquals(11_000_000L, playback.timeUs())
            assertEquals(11_000_000L, playback.clip?.startUs)
            assertEquals(41_000_000L, playback.clip?.endUs)
            assertEquals("回应观众", playback.previewLabel)
        }
        compose.onNodeWithTag("playback.previewBanner").assertIsDisplayed()

        // 连续点击章节：只更新目标，首次锚点仍是 2_345_678。
        checkEntryAndPreview(AiResultTab.Summary)
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(11_000_000L, playback.timeUs())
            assertEquals(15_000_000L, playback.clip?.endUs)
            assertEquals("开场", playback.previewLabel)
        }

        compose.onNodeWithTag("playback.exitPreview").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertFalse(playback.playing)
            assertNull(playback.clip)
            assertEquals(2_345_678L, playback.timeUs())
        }

        // 再次定位后切换到项目 B：旧项目预览与位置不得污染新项目。
        checkEntryAndPreview(AiResultTab.Highlights)
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
        }
        val editorB = editor.value.copy(
            projectId = "project-b",
            video = video.copy(id = "video-2", fingerprint = "fp-2"),
        )
        compose.runOnIdle { editor.value = editorB }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-open-highlights").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertNull(playback.clip)
            assertFalse(playback.playing)
            assertEquals(2_345_678L, playback.timeUs())
        }

        // 返回项目 A：只有当前项目/素材绑定的结果可再次定位。
        compose.runOnIdle { editor.value = fullState(panel = Panel.Ai) }
        compose.waitForIdle()
        checkEntryAndPreview(AiResultTab.Highlights)
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(11_000_000L, playback.clip?.startUs)
            assertEquals(41_000_000L, playback.clip?.endUs)
        }
    }

    @Test
    fun aiLocatorDisablesWhenSourceUnavailable() {
        val editor = mutableStateOf(fullState(panel = Panel.Ai))
        val ai = mutableStateOf(boundAi(AiTestStates.resultsState(), editor.value))
        val playback = EditorPlayback(mutableLongStateOf(1_000_000L))
        val opened = mutableStateOf<AiEvent.OpenProjectResult?>(null)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val request = opened.value
                if (request == null) {
                    AiPanelContent(editor.value, ai.value, AiPanelCallbacks(
                        onOpenWorkspace = {}, onOpenLogin = {}, onOpenVideoPanel = {},
                        onContinueEditing = {}, onStartAnalysis = null,
                        onAiEvent = { if (it is AiEvent.OpenProjectResult) opened.value = it },
                    ))
                } else {
                    val results = ai.value.results.copy(tab = request.tab, projectSourceAvailable = request.projectSourceAvailable)
                    AiResultsScreen(ai.value.copy(results = results), onEvent = {})
                }
            }
        }
        compose.runOnIdle {
            editor.value = editor.value.copy(video = video.copy(access = VideoAssetAccess.Unavailable))
        }
        compose.onNodeWithTag("ai-panel-result-relink").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().performClick()
        compose.onNodeWithTag("ai-preview-h1").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("ai-add-clip-h1").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertEquals(1_000_000L, playback.timeUs())
        }
    }

    @Test
    fun clipLocatorPreviewsRestoresAnchorAndReportsInvalidAsset() {
        val clips = listOf(
            ProjectClip(
                id = "clip-1",
                title = "第一段",
                range = ExportRange(5_000_000L, 8_000_000L),
                selected = true,
                assetId = "video-1",
                fingerprint = "fp-1",
            ),
            ProjectClip(
                id = "clip-2",
                title = "失效片段",
                range = ExportRange(5_000_000L, 8_000_000L),
                selected = true,
                assetId = "video-x",
                fingerprint = "fp-x",
            ),
        )
        val editor = mutableStateOf(fullState(panel = Panel.Clips, clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, null, playback)
        compose.waitForIdle()

        compose.onNodeWithTag("clip.clip-1.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertTrue(playback.playing)
            assertEquals(5_000_000L, playback.timeUs())
            assertEquals(8_000_000L, playback.clip?.endUs)
            assertEquals("第一段", playback.previewLabel)
        }
        compose.onNodeWithTag("playback.exitPreview").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertFalse(playback.playing)
            assertNull(playback.clip)
            assertEquals(1_700_000L, playback.timeUs())
        }

        compose.onNodeWithTag("clip.clip-2.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("playback.locateError").assertIsDisplayed()
        compose.runOnIdle {
            assertNull(playback.clip)
            assertFalse(playback.previewActive)
            assertEquals(1_700_000L, playback.timeUs())
        }
    }

    @Test
    fun fullscreenSharesTimelinePlaybackAndPositionWithWorkspace() {
        val editor = mutableStateOf(fullState(panel = Panel.Style, video = null))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var fullscreen by mutableStateOf(false)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                if (fullscreen) {
                    FullscreenEditorPreview(
                        state = editor.value,
                        createPreview = preview(),
                        playback = playback,
                        onBack = { fullscreen = false },
                    )
                } else {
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
                        outputChoices = WorkspaceOutput(
                            null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                        ),
                        onOutputRequest = {},
                        onGenerate = {},
                        onFullscreen = { fullscreen = true },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithTag("timeline.seek").performTouchInput { click(Offset(width * 0.25f, height * 0.6f)) }
        compose.waitForIdle()
        val anchored = playback.timeUs()
        assertTrue(anchored > 0L)
        compose.runOnIdle { playback.toggle(editor.value.playbackDurationUs) }
        assertTrue(playback.playing)

        compose.onNodeWithContentDescription("全屏预览").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("workspace.timeline").assertDoesNotExist()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(anchored, playback.timeUs())
            assertTrue("进入全屏应保持同一播放状态", playback.playing)
        }
        compose.onNodeWithContentDescription("预览播放位置").performSemanticsAction(SemanticsActions.SetProgress) { it(.75f) }
        compose.waitForIdle()
        val jumped = playback.timeUs()
        assertTrue("全屏时间轴定位应作用于同一播放状态", abs(jumped - editor.value.playbackDurationUs * 3 / 4) <= 2_000_000L)
        assertFalse(playback.playing)

        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(jumped, playback.timeUs())
            assertFalse(playback.playing)
        }
        // 返回工作台后再次使用同一时间轴定位仍作用于同一 playback。
        compose.onNodeWithTag("timeline.seek").performTouchInput { click(Offset(width * 0.5f, height * 0.6f)) }
        compose.waitForIdle()
        assertTrue(abs(playback.timeUs() - editor.value.playbackDurationUs / 2) <= 2_000_000L)
    }
}
