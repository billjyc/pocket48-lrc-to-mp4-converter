package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.ui.test.performClick
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UE-05 UI 证据截图（测试夹具状态；不代表真实服务或真实直播内容）。 */
class Ue05EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ue05-evidence")

    private val video = VideoAsset(
        id = "asset-1",
        fingerprint = "fp-main",
        access = VideoAssetAccess.Uri("content://video/main"),
        metadata = VideoMetadata(
            displayName = "海边日落.mp4",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 1080,
            displayHeight = 1920,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 123_456_789L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    private fun editor(): EditorUiState {
        val timeline = listOf(
            Comment(12_000, "小满", "今天的天空好温柔"),
            Comment(25_000, "阿梨", "好想去海边吹吹风"),
        )
        return EditorUiState(
            ready = true,
            projectId = "ue05-evidence",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 60_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.Composition,
            video = video,
            panel = Panel.Ai,
        )
    }

    private fun bound(ai: AiWorkspaceUiState, editor: EditorUiState): AiWorkspaceUiState =
        ai.copy(
            projectId = editor.projectId,
            projectScope = ai.activeScope,
            source = ai.source.copy(asset = editor.video),
        )

    private fun show(ai: AiWorkspaceUiState, fontScale: Float = 1f, compact: Boolean = false) {
        val editorState = editor()
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            if (compact) Modifier.requiredWidth(360.dp) else Modifier.fillMaxSize(),
                        ) {
                            EditorWorkspaceScreen(
                                state = editorState,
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
                                onFullscreen = {},
                                aiState = ai,
                                onAiEvent = { _: AiEvent -> },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun captureConsentPanel() {
        val state = editor()
        show(bound(AiTestStates.consentState(agreed = false), state))
        compose.onNodeWithTag("ai-panel-consent-fee").assertIsDisplayed()
        compose.waitForIdle()
        capture("01-ai-consent")
    }

    @Test
    fun captureUploadProgressPanel() {
        val state = editor()
        show(bound(AiTestStates.transferState(), state))
        compose.onNodeWithTag("ai-panel-progress").assertIsDisplayed()
        compose.waitForIdle()
        capture("02-ai-upload-progress")
    }

    @Test
    fun captureRunningPanel() {
        val state = editor()
        val running = AiJobStatus(
            schemaVersion = 1,
            jobId = "job_demo",
            status = AiJobState.Highlighting,
            revision = 3L,
            resultVersion = 0L,
            progress = 62,
            modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Running),
            warnings = emptyList(),
            error = null,
        )
        val ai = bound(
            AiTestStates.baseState(loggedIn = true).copy(
                screen = null,
                job = AiJobUi(jobId = "job_demo", status = running),
            ),
            state,
        )
        show(ai)
        compose.onNodeWithTag("ai-panel-progress").assertIsDisplayed()
        compose.waitForIdle()
        capture("03-ai-running")
    }

    @Test
    fun capturePartialFailurePanel() {
        val state = editor()
        show(bound(AiTestStates.partialState(), state))
        compose.onNodeWithTag("ai-panel-partial").performScrollTo()
        compose.waitForIdle()
        capture("04-ai-partial")
    }

    @Test
    fun captureResultEntriesPanel() {
        val state = editor()
        show(bound(AiTestStates.resultsState(), state))
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo()
        compose.waitForIdle()
        capture("05-ai-result-entries")
    }

    @Test
    fun captureNoRecommendationAndCompactConsent() {
        val state = editor()
        show(bound(AiTestStates.emptyHighlightsState(), state))
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-no-recommendation").performScrollTo()
        compose.waitForIdle()
        capture("06-ai-no-recommendation")
    }

    @Test
    fun captureCompactLargeFontConsent() {
        val state = editor()
        show(bound(AiTestStates.consentState(agreed = true), state), fontScale = 1.3f, compact = true)
        val action = compose.onNodeWithTag("ai-panel-open-consent").assertIsDisplayed()
        val initialBounds = action.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("ai-panel-consent-fee").performScrollTo().assertIsDisplayed()
        assertEquals(initialBounds, action.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        compose.waitForIdle()
        capture("07-ai-consent-compact")
    }
}
