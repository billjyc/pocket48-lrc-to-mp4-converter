package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceLoad
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportHistoryScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.ExportResultScreen
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsScreen
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.PreferencesStatus
import com.pockt48.lrc_to_cc_video.ui.settings.SettingsPage
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onSubscription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * UE100-E UI/UX 最终验收证据矩阵（脱敏夹具 / Fake 状态，非真实用户数据）。
 * 覆盖首页、导入弹层、统一工作台六面板、全屏、AI 授权/进度/结果/审核、导出设置/进度/批量结果、
 * 历史作品、作品详情、模板管理与设置页面，并断言关键入口可达。
 */
@RunWith(AndroidJUnit4::class)
class Ue100eUiEvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.getExternalFilesDir(null), "ue100-e-evidence/screenshots").apply { mkdirs() }

    private val timeline = listOf(
        Comment(12_000L, "小满", "今天的天空好温柔"),
        Comment(25_000L, "阿梨", "好想去海边吹吹风"),
        Comment(38_000L, "夏至", "刚好赶上日落啦"),
    )

    private val video = AiTestStates.asset

    private val clips = listOf(
        ProjectClip(
            id = "ai-1",
            title = "片段 1",
            range = ExportRange(11_000_000L, 41_000_000L, keepContext = true),
            selected = true,
            assetId = video.id,
            fingerprint = video.fingerprint,
            recommendationRef = "ai:opaque",
            origin = ClipOrigin.AiHighlight,
            originalRange = ExportRange(11_000_000L, 41_000_000L, keepContext = true),
            sourceResultVersion = 2L,
        ),
        ProjectClip(
            id = "manual-1",
            title = "手动补录片段",
            range = ExportRange(5_000_000L, 18_500_000L, keepContext = true),
            selected = false,
            assetId = video.id,
            fingerprint = video.fingerprint,
        ),
    )

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    private fun fixturePreview(): (List<Comment>, VideoStyle) -> PreviewPainter = { comments, style ->
        PreviewPainter { timeUs ->
            val renderer = CommentRenderer(comments, style, style.size.width, style.size.height)
            val rows = renderer.prepare(timeUs)
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) {
                    canvas.drawColor(style.background)
                    renderer.drawPrepared(canvas, rows, CommentRenderer.TRANSPARENT)
                }
            }
        }
    }

    private fun editorState(panel: Panel): EditorUiState = EditorUiState(
        ready = true,
        projectId = "ue100e-project",
        sourceName = "海边的傍晚",
        timeline = timeline,
        document = LrcDocument(timeline, emptyList()),
        style = VideoStyle(durationMs = 60_000, size = VideoSize.LANDSCAPE_MEDIUM),
        exportRange = ExportRange(1_000_000L, 8_000_000L),
        offsetInput = "0.5",
        video = video,
        exportMode = ExportMode.Composition,
        panel = panel,
        clips = clips,
        activeClipId = "ai-1",
        frameRateFps = 30,
        capability = EditorCapabilityState(
            projectId = "ue100e-project",
            request = EditorCapabilityRequest(
                "ue100e-project", 1L,
                com.pockt48.lrc_to_cc_video.domain.model.OutputSpec(1280, 720, 30),
                ExportMode.Composition,
            ),
            spec = com.pockt48.lrc_to_cc_video.domain.model.OutputSpec(1280, 720, 30),
            policy = com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution.Resolved(
                com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy.Allow,
            ),
        ),
    )

    private fun boundAi(base: AiWorkspaceUiState, editor: EditorUiState): AiWorkspaceUiState = base.copy(
        projectId = editor.projectId,
        projectScope = base.activeScope,
        source = base.source.copy(asset = editor.video),
    )

    private data class ScreenSpec(
        val width: Int,
        val height: Int,
        val fontScale: Float,
        val dark: Boolean,
        val content: @androidx.compose.runtime.Composable () -> Unit,
    )

    private val screenState = mutableStateOf<ScreenSpec?>(null)
    private var hostReady = false

    /** 固定逻辑画布为矩阵尺寸；超过测试窗口时等比缩小 density，保证完整截图与点击命中。 */
    private fun scaledContent(width: Int, height: Int, fontScale: Float, dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        val spec = ScreenSpec(width, height, fontScale, dark, content)
        if (!hostReady) {
            hostReady = true
            screenState.value = spec
            compose.setContent { EvidenceHost() }
        } else {
            // 同一测试内多次切换页面/主题/字体矩阵时复用唯一宿主，避免重复 setContent。
            compose.runOnIdle { screenState.value = spec }
        }
        compose.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun EvidenceHost() {
        val spec = screenState.value ?: return
        LrcToCcVideoTheme(darkTheme = spec.dark) {
            val density = LocalDensity.current
            val windowInfo = LocalWindowInfo.current
            val windowWidthDp = with(density) { windowInfo.containerSize.width.toDp().value }
            val windowHeightDp = with(density) { windowInfo.containerSize.height.toDp().value }
            val scale = minOf(1f, windowWidthDp / spec.width, windowHeightDp / spec.height)
            CompositionLocalProvider(LocalDensity provides Density(density.density * scale, spec.fontScale)) {
                Box(
                    Modifier.requiredWidth(spec.width.dp).requiredHeight(spec.height.dp).testTag("evidence.root"),
                ) { spec.content() }
            }
        }
    }

    private fun showWorkspace(
        width: Int,
        height: Int,
        fontScale: Float,
        dark: Boolean,
        state: EditorUiState,
        aiState: AiWorkspaceUiState? = null,
        onEvent: (EditorUiEvent) -> Unit = {},
        onExportRequest: ((com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice) -> Unit)? = {},
    ) {
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(width, height, fontScale, dark) {
            EditorWorkspaceScreen(
                state = state,
                createPreview = fixturePreview(),
                playback = playback,
                onEvent = onEvent,
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(
                    null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                ),
                onOutputRequest = {},
                onGenerate = {},
                onExportRequest = onExportRequest,
                onFullscreen = {},
                onAnalyze = if (aiState != null) ({}) else null,
                aiState = aiState,
            )
        }
    }

    private fun showAi(
        width: Int,
        height: Int,
        fontScale: Float,
        dark: Boolean,
        state: AiWorkspaceUiState,
        player: VideoPlayer? = null,
    ) {
        scaledContent(width, height, fontScale, dark) {
            AiWorkspaceScreen(
                state = state,
                onEvent = {},
                onPickVideo = {},
                onOpenSettings = {},
                videoPlayer = player,
            )
        }
    }

    private fun capture(name: String, tag: String? = null) {
        val image = if (tag != null) compose.onNodeWithTag(tag).captureToImage() else compose.onRoot().captureToImage()
        val bitmap = image.asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertWorkspaceReachable() {
        compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").assertIsDisplayed()
        listOf("video", "ai", "template", "style", "canvas", "clips").forEach { key ->
            compose.onNodeWithTag("workspace.panel.$key").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }

    // ---- 统一工作台六面板与全屏 ----

    @Test
    fun compactDarkEditorPanels() {
        val state = editorState(Panel.Ai)
        val ai = boundAi(AiTestStates.baseState(loggedIn = true).copy(
            screen = null, job = AiJobUi(),
        ), state)
        showWorkspace(360, 760, 1f, true, state, ai)
        compose.onNodeWithTag("ai-panel-primary").assertIsDisplayed()
        capture("360-dark-ready", "editor-parameters")
        showWorkspace(360, 760, 1f, true, state, boundAi(AiTestStates.resultsState(), state))
        compose.onNodeWithTag("ai-panel-open-summary").assertIsDisplayed()
        capture("360-dark-summary", "editor-parameters")
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").assertIsDisplayed()
        capture("360-dark-highlights", "editor-parameters")
        showWorkspace(360, 760, 1f, true, state.copy(panel = Panel.Clips))
        capture("360-dark-clips", "editor-parameters")
        compose.onNodeWithTag("editor-secondary-tab-导出范围").performClick()
        capture("360-dark-range", "editor-parameters")
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performClick()
        capture("360-dark-sync", "editor-parameters")
        showWorkspace(360, 760, 1f, true, state.copy(panel = Panel.Video))
        compose.onNodeWithTag("video-replace").assertIsDisplayed()
        capture("360-dark-asset", "editor-parameters")
        showWorkspace(360, 760, 1f, true, state.copy(panel = Panel.Style))
        compose.onNodeWithText("应用默认样式").assertDoesNotExist()
        compose.onNodeWithText("设为默认样式").assertDoesNotExist()
        compose.onNodeWithText("森林直播", useUnmergedTree = true).assertIsDisplayed()
        capture("360-dark-palettes", "editor-parameters")
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithTag("style-custom-color").assertIsDisplayed()
        capture("360-dark-colors", "editor-parameters")
        compose.onNodeWithTag("style-custom-color").performClick()
        compose.onNodeWithTag("color-picker-hex").performScrollTo().assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("editor-secondary-tab-格式").performClick()
        compose.onNodeWithTag("editor-format-Underline").assertIsDisplayed()
        capture("360-dark-format", "editor-parameters")
        for (tab in CanvasTab.entries) {
            scaledContent(360, 224, 1f, true) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    CanvasPanel(state.copy(panel = Panel.Canvas, canvasTab = tab), {}, {})
                }
            }
            capture("360-dark-${tab.name.lowercase()}", "canvas_panel")
        }
    }

    @Test
    fun light390Font1CapturesAllSixPanels() {
        val state = mutableStateOf(editorState(Panel.Style))
        val ai = boundAi(AiTestStates.resultsState(), state.value)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(390, 844, 1f, false) {
            EditorWorkspaceScreen(
                state = state.value,
                createPreview = fixturePreview(),
                playback = playback,
                onEvent = { event ->
                    if (event is EditorUiEvent.PickPanel) state.value = state.value.copy(panel = event.panel)
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(
                    null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                ),
                onOutputRequest = {},
                onGenerate = {},
                onExportRequest = {},
                onFullscreen = {},
                onAnalyze = {},
                aiState = ai,
                templatePanel = { TemplatePanel(state.value, emptyList(), { _, _ -> error("empty") }, {}) },
                canvasPanel = {
                    CanvasPanel(state.value, pickImage = {}) {
                        if (it is EditorUiEvent.PickCanvasTab) state.value = state.value.copy(canvasTab = it.tab)
                    }
                },
            )
        }
        assertWorkspaceReachable()
        for (panel in Panel.entries) {
            compose.onNodeWithTag("workspace.panel.${panel.name.lowercase()}").performClick()
            compose.waitForIdle()
            assertWorkspaceReachable()
            capture("390x844-light-font1-panel-${panel.name.lowercase()}")
        }
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithText("比例").performClick()
        assertWorkspaceReachable()
        compose.onNodeWithTag("editor-tool-bar").assertIsDisplayed()
        compose.onNodeWithText("16:9").assertIsDisplayed()
        capture("390x844-light-font1-panel-ratio")
    }

    @Test
    fun dark360Font20KeyPanelsAndClipDialogRemainReachable() {
        val state = mutableStateOf(editorState(Panel.Style))
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(360, 740, 2f, true) {
            EditorWorkspaceScreen(
                state = state.value,
                createPreview = fixturePreview(),
                playback = playback,
                onEvent = { event ->
                    if (event is EditorUiEvent.PickPanel) state.value = state.value.copy(panel = event.panel)
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(
                    null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                ),
                onOutputRequest = {},
                onGenerate = {},
                onExportRequest = {},
                onFullscreen = {},
                onAnalyze = null,
                aiState = null,
                canvasPanel = { CanvasPanel(state.value, {}, {}) },
            )
        }
        for (panel in listOf(Panel.Style, Panel.Video, Panel.Canvas, Panel.Clips)) {
            compose.onNodeWithTag("workspace.panel.${panel.name.lowercase()}").performClick()
            compose.waitForIdle()
            assertWorkspaceReachable()
            capture("360x740-dark-font2-panel-${panel.name.lowercase()}")
        }
        // 大字体下片段区间时间必须保持单行，不能被拆成多行数字。
        val rangeText = "00:00:11.000 – 00:00:41.000"
        val rangeLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(rangeText, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(rangeLayouts) }
        val rangeLayout = rangeLayouts.single()
        assertEquals("片段区间时间不得拆行", 1, rangeLayout.lineCount)
        assertEquals("片段区间时间不得被裁切", rangeText.length, rangeLayout.getLineEnd(0, visibleEnd = true))
        compose.onNodeWithTag("clip.ai-1.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-save").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-cancel").assertIsDisplayed()
        capture("360x740-dark-font2-clip-edit-dialog", tag = "clip-edit-dialog")
    }

    @Test
    fun light360Font13PanelsAndExportSettings() {
        val state = mutableStateOf(editorState(Panel.Clips))
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(360, 740, 1.3f, false) {
            EditorWorkspaceScreen(
                state = state.value,
                createPreview = fixturePreview(),
                playback = playback,
                onEvent = { event ->
                    if (event is EditorUiEvent.PickPanel) state.value = state.value.copy(panel = event.panel)
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(
                    null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                ),
                onOutputRequest = {},
                onGenerate = {},
                onExportRequest = {},
                onFullscreen = {},
            )
        }
        assertWorkspaceReachable()
        capture("360x740-light-font13-panel-clips")
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.sheet.surface").assertIsDisplayed()
        compose.onNodeWithTag("export.start").performScrollTo().assertIsDisplayed()
        capture("360x740-light-font13-export-settings")
    }

    @Test
    fun landscape844x390DarkPanelsKeepCoreReachable() {
        val state = mutableStateOf(editorState(Panel.Clips))
        val ai = boundAi(AiTestStates.resultsState(), state.value)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(844, 390, 1f, true) {
            EditorWorkspaceScreen(
                state = state.value,
                createPreview = fixturePreview(),
                playback = playback,
                onEvent = { event ->
                    if (event is EditorUiEvent.PickPanel) state.value = state.value.copy(panel = event.panel)
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(
                    null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                ),
                onOutputRequest = {},
                onGenerate = {},
                onExportRequest = {},
                onFullscreen = {},
                onAnalyze = {},
                aiState = ai,
            )
        }
        assertWorkspaceReachable()
        capture("844x390-landscape-dark-panel-clips")
        compose.onNodeWithTag("workspace.panel.ai").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        capture("844x390-landscape-dark-panel-ai")
    }

    @Test
    fun fullscreenPreviewLight360Font20AndDarkLandscape() {
        val state = editorState(Panel.Clips)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(360, 740, 2f, false) {
            FullscreenEditorPreview(
                state = state,
                createPreview = fixturePreview(),
                playback = playback,
                onBack = {},
                onEvent = {},
            )
        }
        compose.onNodeWithTag("editor-preview-viewport").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertDoesNotExist()
        compose.onNodeWithTag("fullscreen.controls").assertIsDisplayed()
        val timeLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("00:02 / 15:01", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(timeLayouts) }
        assertEquals("全屏播控时间不得拆行", 1, timeLayouts.single().lineCount)
        capture("360x740-light-font2-fullscreen")
    }

    @Test
    fun fullscreenPreviewDarkLandscape() {
        val state = editorState(Panel.Clips)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        scaledContent(844, 390, 1f, true) {
            FullscreenEditorPreview(
                state = state,
                createPreview = fixturePreview(),
                playback = playback,
                onBack = {},
                onEvent = {},
            )
        }
        compose.onNodeWithTag("editor-preview-viewport").assertIsDisplayed()
        capture("844x390-landscape-dark-fullscreen")
    }

    // ---- AI 页面与面板 ----

    @Test
    fun aiReplayDownloadPageLight360Font13() {
        val downloading = AiSourceLoad.Downloading(
            ReplayDownloadProgress(
                stage = ReplayDownloadStage.Downloading,
                downloadedBytes = 126_000_000L,
                totalBytes = 320_000_000L,
                totalBytesEstimated = true,
                completedSegments = 12,
                segmentCount = 30,
            ),
        )
        val state = AiTestStates.baseState(screen = AiScreen.Source).copy(
            source = AiSourceUi(loading = downloading, asset = null),
        )
        showAi(360, 740, 1.3f, false, state)
        compose.onNodeWithTag("ai-source-loading").assertIsDisplayed()
        compose.onNodeWithTag("ai-source-cancel").performScrollTo().assertIsDisplayed()
        capture("360x740-light-font13-ai-replay-download")
    }

    @Test
    fun aiConsentRunningAndResultScreensLight390Font1() {
        showAi(390, 844, 1f, false, AiTestStates.consentState(agreed = true))
        compose.onNodeWithText("确认 AI 分析").assertIsDisplayed()
        compose.onNodeWithText("模拟数据 · Fake").assertExists()
        capture("390x844-light-font1-ai-consent")

        val running = AiTestStates.runningState()
        showAi(390, 844, 1f, false, running)
        capture("390x844-light-font1-ai-running")
    }

    @Test
    fun aiProgressResultAndReviewDark390Font1() {
        showAi(390, 844, 1f, true, AiTestStates.runningState())
        capture("390x844-dark-font1-ai-progress")

        showAi(390, 844, 1f, true, AiTestStates.resultsState())
        compose.onNodeWithTag("ai-result-status").assertIsDisplayed()
        capture("390x844-dark-font1-ai-result")

        showAi(390, 844, 1f, true, AiTestStates.reviewScreenState())
        compose.onNodeWithText("审核高光").assertIsDisplayed()
        compose.onNodeWithTag("ai-review-adopt").assertIsDisplayed()
        capture("390x844-dark-font1-ai-review")
    }

    @Test
    fun aiSmallScreenLargeFontConsentAndResultReachable() {
        showAi(360, 740, 2f, true, AiTestStates.consentState(agreed = true))
        compose.onNodeWithText("分析授权").assertIsDisplayed()
        compose.onNodeWithText("确认 AI 分析").assertIsDisplayed()
        compose.onNodeWithText("开始分析").assertIsDisplayed()
        capture("360x740-dark-font2-ai-consent")

        showAi(360, 740, 2f, true, AiTestStates.resultsState())
        compose.onNodeWithText("直播分析").assertIsDisplayed()
        compose.onNodeWithTag("ai-result-status").assertIsDisplayed()
        compose.onNodeWithTag("ai-highlight-h1").performScrollTo().assertIsDisplayed()
        val actionLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("审核 / 调整").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(actionLayouts) }
        assertTrue("大字体下操作按钮文案应保持单行", actionLayouts.single().lineCount == 1)
        capture("360x740-dark-font2-ai-result")
    }

    @Test
    fun aiBatchConfirmLight390Font1() {
        showAi(390, 844, 1f, false, AiTestStates.batchConfirmState())
        compose.onNodeWithTag("ai-batch-confirm").assertIsDisplayed()
        capture("390x844-light-font1-ai-batch-confirm")
    }

    // ---- 导出、失败状态与工作表 ----

    @Test
    fun dark360Font13ExportBatchPartialAndUnknown() {
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "ue100e-project",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    "clip-ai-1", "ai-1", 1, "片段 1", 11_000_000L, 41_000_000L, 30_000_000L,
                    "海边的傍晚_01_片段1.mp4", ProjectExportItemStatus.Succeeded, 100,
                    filename = "海边的傍晚_01_片段1.mp4", outputUri = "content://media/external/video/media/1",
                ),
                ProjectExportItem(
                    "clip-manual-1", "manual-1", 2, "手动补录片段", 5_000_000L, 18_500_000L, 13_500_000L,
                    "海边的傍晚_02_手动补录片段.mp4", ProjectExportItemStatus.Failed, 100,
                    message = "存储空间不足，请清理后重试", retryable = true,
                ),
            ),
        )
        val state = editorState(Panel.Clips).copy(projectExport = batch, projectExportVisible = true)
        showWorkspace(360, 740, 1.3f, true, state)
        compose.onNodeWithTag("export.batch.surface").assertIsDisplayed()
        capture("360x740-dark-font13-batch-partial")

        val unknown = batch.copy(
            items = listOf(
                batch.items.first().copy(status = ProjectExportItemStatus.Unknown, message = "上次导出结果未知，请重新核对状态"),
            ),
        )
        showWorkspace(360, 740, 1.3f, true, editorState(Panel.Clips).copy(projectExport = unknown, projectExportVisible = true))
        compose.onNodeWithTag("export.batch.unknown-count").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("export.batch.recheck.clip-ai-1").performScrollTo().assertIsDisplayed()
        capture("360x740-dark-font13-batch-unknown")
    }

    @Test
    fun exportValidationErrorStaysVisibleInWorkspaceAndRender() {
        val error = "上次导出结果尚未确认，请先重新核对状态"
        showWorkspace(390, 844, 1f, false, editorState(Panel.Clips).copy(projectExportError = error))
        compose.onNodeWithTag("workspace.export.error").assertIsDisplayed()
        compose.onNodeWithText(error).assertIsDisplayed()
        capture("390x844-light-font1-export-error-banner")

        scaledContent(360, 740, 1.3f, true) {
            RenderTaskScreen(
                state = editorState(Panel.Clips).copy(projectExportError = error),
                onBack = {},
                onHome = {},
                onRetry = {},
                onCancel = {},
            )
        }
        compose.onNodeWithTag("render.project-export-error").assertIsDisplayed()
        capture("360x740-dark-font13-render-project-export-error")
    }

    @Test
    fun renderProgressLight390Font1() {
        val working = ExportState.Working(
            id = "task-1",
            progress = 42,
            stage = ExportStage.Encoding,
            size = VideoSize.LANDSCAPE_MEDIUM,
            durationMs = 30_000L,
            frameRateFps = 30,
            startedAtMs = 0L,
            projectName = "海边的傍晚",
        )
        scaledContent(390, 844, 1f, false) {
            RenderTaskScreen(
                state = editorState(Panel.Clips).copy(export = working, submitting = true),
                onBack = {},
                onHome = {},
                onRetry = {},
                onCancel = {},
            )
        }
        compose.onNodeWithText("42%").assertIsDisplayed()
        capture("390x844-light-font1-render-progress")
    }

    // ---- 首页、导入、历史、模板、设置 ----

    @Test
    fun homeImportSheetTemplatesAndSettingsLight360Font13() {
        val recent = listOf(
            RecentImport("海边的傍晚", CommentSource.Link("https://h5.48.cn/2019appshare/memberLiveShare/?id=123456"), aspectLabel = "16:9", projectId = "p1", lastEditedAt = 1_900_000_003_000L),
            RecentImport("本地视频剪辑", CommentSource.File("content://ue100e-home"), aspectLabel = "9:16", projectId = "p2", lastEditedAt = 1_900_000_002_000L),
            RecentImport("同名项目", CommentSource.File("content://ue100e-c"), aspectLabel = "16:9", projectId = "p3", lastEditedAt = 1_900_000_001_000L),
        )
        val template = CustomVideoTemplate(
            id = "fixture",
            name = "周末直播弹幕剪辑模板",
            style = VideoStyle(customBackground = CustomBackground(BackgroundImage("example", 1280, 720))),
            createdAt = 0,
            updatedAt = 0,
        )
        val state = EditorUiState(ready = true, recentImports = recent)
        scaledContent(360, 740, 1.3f, false) {
            ImportScreen(
                state = state,
                onEvent = {},
                onEdit = {},
                onTask = {},
                onHelp = {},
                navigation = {},
                onTemplates = {},
                onNewTemplate = {},
                templates = listOf(template),
                onApplyTemplate = {},
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
            )
        }
        compose.onNodeWithTag("workspace-home-content").assertIsDisplayed()
        capture("360x740-light-font13-home-recent-templates")

        compose.onNodeWithText("开始创作").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("进入编辑器").assertIsDisplayed()
        capture("360x740-light-font13-import-sheet", tag = "import.sheet")
    }

    @Test
    fun templatesLibraryDark360Font13AndLight390() {
        val template = CustomVideoTemplate(
            id = "fixture",
            name = "周末直播弹幕剪辑模板",
            style = VideoStyle(customBackground = CustomBackground(BackgroundImage("example", 1280, 720))),
            createdAt = 0,
            updatedAt = 0,
            lastUsedAt = 1_760_000_000_000L,
        )
        scaledContent(390, 844, 1f, false) {
            MyTemplatesScreen(
                state = CustomTemplateUiState(templates = listOf(template)),
                loadImage = { _, _ -> Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) },
                onEvent = {},
                onNew = {},
                onBack = {},
            )
        }
        compose.onNodeWithTag("template-card").assertIsDisplayed()
        compose.onNodeWithTag("templates-new-top").assertIsDisplayed()
        capture("390x844-light-font1-templates-library")
    }

    @Test
    fun historyAndWorkDetailLight390Font1() {
        val done = GalleryVideo(
            "content://done", "done.mp4", 60_000, 1_000, 1280, 720, "Movies", 2_000,
            displayName = "周末直播片段", frameRate = 29.97003f,
        )
        val gallery = FakeGallery(listOf(done))
        val model = GalleryViewModel(gallery)
        scaledContent(390, 844, 1f, false) {
            ExportHistoryScreen(
                model = model, onOpen = {}, navigation = {}, onStart = {}, task = ExportState.Idle, onTask = {},
            )
        }
        compose.waitUntil(5_000) { model.history.value.videos.isNotEmpty() }
        compose.onNodeWithTag("works-card").assertIsDisplayed()
        compose.onNodeWithText("封面不可用").assertDoesNotExist()
        capture("390x844-light-font1-history")

        scaledContent(390, 844, 1f, false) {
            ExportResultScreen(
                uri = done.uri,
                model = model,
                onBack = {},
                note = "已保留原声",
            )
        }
        compose.waitUntil(5_000) { model.result.value.details is com.pockt48.lrc_to_cc_video.ui.gallery.VideoDetails.Ready }
        compose.onNodeWithText("周末直播片段").assertIsDisplayed()
        capture("390x844-light-font1-work-detail")
    }

    @Test
    fun settingsHomeAndAISummaryDark360Font13() {
        val repo = FakePreferences(ProjectDefaults(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.GREEN))
        val model = AppSettingsViewModel(repo, FakeGallery(emptyList()))
        scaledContent(360, 740, 1.3f, true) {
            SettingsHost(model, null)
        }
        compose.waitUntil(5_000) { model.uiState.value.status == PreferencesStatus.Ready }
        compose.waitForIdle()
        compose.onNodeWithText("默认画面").assertIsDisplayed()
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        capture("360x740-dark-font13-settings-home")

        scaledContent(360, 740, 2f, false) {
            SettingsHost(model, SettingsPage.Picture)
        }
        compose.waitForIdle()
        compose.onNodeWithText("当前生效尺寸：1920×1080").assertExists()
        compose.onNodeWithTag("settings-current-picture-size").performScrollTo().assertIsDisplayed()
        capture("360x740-light-font2-settings-picture")
    }

    @androidx.compose.runtime.Composable
    private fun SettingsHost(model: AppSettingsViewModel, initial: SettingsPage?) {
        // AppSettingsScreen 自身收集 uiState；宿主仅维护设置子页返回栈。
        val section = androidx.compose.runtime.remember { mutableStateOf(initial) }
        AppSettingsScreen(
            model = model,
            versionName = "1.0",
            navigation = {},
            onSection = { section.value = it },
            section = section.value,
            onBack = { section.value = null },
        )
    }

    private class FakeGallery(private val videos: List<GalleryVideo>) : GalleryVideos {
        private val signal = MutableSharedFlow<Unit>()
        override val changes: Flow<Unit> = signal.onSubscription { emit(Unit) }
        override suspend fun list(): List<GalleryVideo> = videos
        override suspend fun delete(uri: String): Boolean = true
        override suspend fun hide(uri: String) = Unit
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun find(uri: String): GalleryVideo? = videos.firstOrNull { it.uri == uri }
    }

    private class FakePreferences(var saved: ProjectDefaults = ProjectDefaults()) : AppPreferencesRepository {
        private val prefs = MutableStateFlow(AppPreferences())
        override val preferences: Flow<AppPreferences> = prefs
        override suspend fun saveAppearance(appearance: Appearance) {
            prefs.value = prefs.value.copy(appearance = appearance)
        }

        override suspend fun saveExportFolder(folder: String) {
            prefs.value = prefs.value.copy(output = prefs.value.output.copy(folder = folder))
        }

        override suspend fun loadDefaults(): ProjectDefaults = saved
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults {
            saved = update(saved)
            return saved
        }

        override suspend fun legacyFrameRateFps(): Int? = null
    }
}
