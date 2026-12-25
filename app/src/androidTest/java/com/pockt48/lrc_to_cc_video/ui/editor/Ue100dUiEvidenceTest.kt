package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** P1-04 统一编辑器 UI 矩阵与无障碍语义走查（脱敏夹具，输出截图供人工对照设计稿）。 */
@RunWith(AndroidJUnit4::class)
class Ue100dUiEvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.getExternalFilesDir(null), "ue100-d-evidence/screenshots").apply { mkdirs() }

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    private val video = VideoAsset(
        id = "video-ue100d",
        fingerprint = "fp-ue100d",
        access = VideoAssetAccess.File("/data/user/0/test/files/video-ue100d.mp4"),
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

    private fun editorState(panel: Panel): EditorUiState {
        val timeline = listOf(
            Comment(12_000, "小满", "今天的天空好温柔"),
            Comment(25_000, "阿梨", "好想去海边吹吹风"),
        )
        val clips = listOf(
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
        return EditorUiState(
            ready = true,
            projectId = "ue100d-ui",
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
                projectId = "ue100d-ui",
                request = EditorCapabilityRequest(
                    "ue100d-ui", 1L, com.pockt48.lrc_to_cc_video.domain.model.OutputSpec(1280, 720, 30), ExportMode.Composition,
                ),
                spec = com.pockt48.lrc_to_cc_video.domain.model.OutputSpec(1280, 720, 30),
                policy = com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution.Resolved(
                    com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy.Allow,
                ),
            ),
        )
    }

    private fun boundAi(base: AiWorkspaceUiState, editor: EditorUiState): AiWorkspaceUiState = base.copy(
        projectId = editor.projectId,
        projectScope = base.activeScope,
        source = base.source.copy(asset = editor.video),
    )

    private fun show(
        width: Int,
        height: Int,
        fontScale: Float,
        dark: Boolean,
        state: EditorUiState,
        aiState: AiWorkspaceUiState? = null,
        onExportRequest: ((com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice) -> Unit)? = null,
    ) {
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = dark) {
                val density = LocalDensity.current
                val windowInfo = LocalWindowInfo.current
                // 逻辑画布固定为矩阵要求的 dp 尺寸；超出测试窗口时等比缩小 density 以便完整截图与命中。
                val windowWidthDp = with(density) { windowInfo.containerSize.width.toDp().value }
                val windowHeightDp = with(density) { windowInfo.containerSize.height.toDp().value }
                val scale = minOf(1f, windowWidthDp / width, windowHeightDp / height)
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density * scale, fontScale),
                ) {
                    Box(
                        Modifier.requiredWidth(width.dp).requiredHeight(height.dp)
                            .consumeWindowInsets(WindowInsets.systemBars),
                    ) {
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
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String, tag: String? = null) {
        val image = if (tag != null) compose.onNodeWithTag(tag).captureToImage() else compose.onRoot().captureToImage()
        val bitmap = image.asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertWorkspaceCoreReachable() {
        compose.onNodeWithTag("workspace.preview").assertIsDisplayed()
        compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").assertIsDisplayed()
        listOf("video", "ai", "template", "style", "canvas", "clips").forEach { key ->
            compose.onNodeWithTag("workspace.panel.$key").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val unlabeled = nodes.map { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
            val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            text.ifBlank { description }
        }.filter { it.isBlank() }
        assertTrue("统一工作台存在无可朗读语义的可点击节点：${unlabeled.size}", unlabeled.isEmpty())
    }

    @Test
    fun small360LightStylePanelAndAllEntriesReachable() {
        show(360, 740, 1f, false, editorState(Panel.Style))
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.waitForIdle()
        capture("360x740-light-font1-style")
    }

    @Test
    fun small360DarkClipsAtLargeFontsAndClipsReachable() {
        show(360, 740, 2f, true, editorState(Panel.Clips))
        assertWorkspaceCoreReachable()
        capture("360x740-dark-font2-clips")
        compose.onNodeWithTag("clip.ai-1.edit").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clips-new").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun small360LightClipsAtFont13And20() {
        show(360, 740, 1.3f, false, editorState(Panel.Clips))
        assertWorkspaceCoreReachable()
        capture("360x740-light-font13-clips")
        compose.onNodeWithTag("clip.ai-1.edit").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun small360LightStyleAtFont20() {
        show(360, 740, 2f, false, editorState(Panel.Style))
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("editor-parameters").assertIsDisplayed()
        capture("360x740-light-font2-style")
    }

    @Test
    fun normal390DarkClipsAndCanvasScreenshots() {
        show(390, 844, 1f, true, editorState(Panel.Clips))
        assertWorkspaceCoreReachable()
        capture("390x844-dark-font1-clips")
    }

    @Test
    fun normal390DarkCanvas() {
        show(390, 844, 1f, true, editorState(Panel.Canvas))
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.waitForIdle()
        capture("390x844-dark-font1-canvas")
    }

    @Test
    fun normal390LightAiResult() {
        val editor = editorState(Panel.Ai)
        val ai = boundAi(AiTestStates.resultsState(), editor)
        show(390, 844, 1f, false, editor, aiState = ai)
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        capture("390x844-light-font1-ai-result")
    }

    @Test
    fun normal390LightExportSettings() {
        show(390, 844, 1f, false, editorState(Panel.Clips), onExportRequest = {})
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.sheet.surface").assertIsDisplayed()
        capture("390x844-light-font1-export-settings")
    }

    @Test
    fun landscape844x390ClipsKeepsPreviewTimelineAndPanels() {
        show(844, 390, 1f, true, editorState(Panel.Clips))
        assertWorkspaceCoreReachable()
        capture("844x390-landscape-dark-clips")
        compose.onNodeWithTag("clip.ai-1.edit").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aiConsentLightScreenshot() {
        val editor = editorState(Panel.Ai)
        val ai = boundAi(AiTestStates.consentState(agreed = true), editor)
        show(390, 844, 1f, false, editor, aiState = ai)
        assertWorkspaceCoreReachable()
        compose.onNodeWithTag("ai-panel-consent").assertIsDisplayed()
        capture("390x844-light-font1-ai-consent")
        compose.onNodeWithTag("ai-panel-open-consent").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-consent-fee").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-open-consent").assertIsDisplayed()
    }

    @Test
    fun batchPartialFailureSheetDarkLargeFont() {
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "ue100d-ui",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    itemId = "clip-ai-1",
                    clipId = "ai-1",
                    index = 1,
                    title = "片段 1",
                    startUs = 11_000_000L,
                    endUs = 41_000_000L,
                    durationUs = 30_000_000L,
                    outputName = "海边的傍晚_01_片段1.mp4",
                    status = ProjectExportItemStatus.Succeeded,
                    progress = 100,
                    filename = "海边的傍晚_01_片段1.mp4",
                    outputUri = "content://media/external/video/media/1",
                ),
                ProjectExportItem(
                    itemId = "clip-manual-1",
                    clipId = "manual-1",
                    index = 2,
                    title = "手动补录片段",
                    startUs = 5_000_000L,
                    endUs = 18_500_000L,
                    durationUs = 13_500_000L,
                    outputName = "海边的傍晚_02_手动补录片段.mp4",
                    status = ProjectExportItemStatus.Failed,
                    progress = 100,
                    message = "存储空间不足，请清理后重试",
                    retryable = true,
                ),
            ),
        )
        val state = editorState(Panel.Clips).copy(projectExport = batch, projectExportVisible = true)
        show(360, 740, 1.3f, true, state)
        compose.onNodeWithTag("export.batch.surface").assertIsDisplayed()
        capture("360x740-dark-font13-batch-partial")
    }

    @Test
    fun fullscreenPreviewDarkScreenshot() {
        val state = editorState(Panel.Clips)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.requiredWidth(390.dp).requiredHeight(844.dp)) {
                    FullscreenEditorPreview(
                        state = state,
                        createPreview = preview(),
                        playback = playback,
                        onBack = {},
                        onEvent = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("返回").assertIsDisplayed()
        capture("390x844-dark-font1-fullscreen")
    }

    @Test
    fun clipEditDialogTimeInputsReachableAtLargeFont() {
        show(360, 740, 2f, true, editorState(Panel.Clips))
        compose.onNodeWithTag("clip.ai-1.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-start").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-end").performScrollTo().assertIsDisplayed().performTextReplacement("00:00:39.500")
        compose.onNodeWithTag("clip-edit-save").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-cancel").assertIsDisplayed()
        capture("360x740-dark-font2-clip-edit-dialog", tag = "clip-edit-dialog")
    }

    @Test
    fun homeRecentProjectsLightScreenshot() {
        val recent = listOf(
            RecentImport("海边的傍晚", CommentSource.Link("https://h5.48.cn/2019appshare/memberLiveShare/?id=123456"), aspectLabel = "16:9", projectId = "p1", lastEditedAt = 1_900_000_003_000L),
            RecentImport("本地视频剪辑", CommentSource.File("content://ue100d-home"), aspectLabel = "9:16", projectId = "p2", lastEditedAt = 1_900_000_002_000L),
            RecentImport("同名项目", CommentSource.File("content://ue100d-c"), aspectLabel = "16:9", projectId = "p3", lastEditedAt = 1_900_000_001_000L),
        )
        val state = EditorUiState(ready = true, recentImports = recent)
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = false) {
                Box(Modifier.requiredWidth(390.dp).requiredHeight(844.dp)) {
                    ImportScreen(
                        state = state,
                        onEvent = {},
                        onEdit = {},
                        onTask = {},
                        onHelp = {},
                        navigation = {},
                        onTemplates = {},
                        onNewTemplate = {},
                        templates = emptyList(),
                        onApplyTemplate = {},
                        loadImage = { _, _ -> error("unexpected") },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("workspace-home-content").assertIsDisplayed()
        capture("390x844-light-font1-home-recent")
    }
}
