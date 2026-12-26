package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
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
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UE-04 UI 证据截图（测试夹具状态；不代表真实服务或真实视频验收）。 */
class Ue04EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ue04-evidence")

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

    private fun state(
        panel: Panel = Panel.Style,
        durationMs: Int = 0,
        clips: List<ProjectClip> = emptyList(),
    ): EditorUiState {
        val timeline = listOf(
            Comment(1_000, "小满", "今天的天空好温柔"),
            Comment(12_000, "阿梨", "好想去海边吹吹风"),
            Comment(25_000, "夏至", "刚好赶上日落啦"),
        )
        return EditorUiState(
            ready = true,
            projectId = "ue04-evidence",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, durationMs = durationMs),
            exportRange = ExportRange(),
            video = if (durationMs == 0) video else null,
            panel = panel,
            clips = clips,
        )
    }

    private fun boundAi(editor: EditorUiState): AiWorkspaceUiState {
        val base = AiTestStates.resultsState()
        return base.copy(
            projectId = editor.projectId,
            projectScope = base.activeScope,
            source = base.source.copy(asset = editor.video),
        )
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun captureWorkspaceAiHighlightLocate() {
        val editor = mutableStateOf(state(panel = Panel.Ai))
        val ai = boundAi(editor.value)
        val details = mutableStateOf(false)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                if (details.value) {
                    AiResultsScreen(ai, onEvent = { if (it == AiEvent.Back) details.value = false })
                } else EditorWorkspaceScreen(
                    state = editor.value,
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
                    onOpenAiWorkspace = { details.value = true },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo()
        compose.waitForIdle()
        capture("01-ai-panel-result-entries")
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("ai-preview-h1").performScrollTo()
        compose.waitForIdle()
        capture("02-ai-highlight-preview-action")
    }

    @Test
    fun captureWorkspaceClipLocate() {
        val clips = listOf(
            ProjectClip(
                id = "clip-1",
                title = "海边的第一束光",
                range = ExportRange(5_000_000L, 8_000_000L),
                selected = true,
                assetId = "video-1",
                fingerprint = "fp-1",
            ),
        )
        val editor = mutableStateOf(state(panel = Panel.Clips, clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                EditorWorkspaceScreen(
                    state = editor.value,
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
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("clip.clip-1.locate").performScrollTo().performClick()
        compose.waitForIdle()
        capture("03-clip-preview-banner")
        compose.onNodeWithTag("playback.exitPreview").performClick()
        compose.waitForIdle()
    }

    @Test
    fun captureFullscreenTimelineAndZoomedDanmuTimeline() {
        val editor = state(durationMs = 600_000)
        val playback = EditorPlayback(mutableLongStateOf(300_000_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                FullscreenEditorPreview(
                    state = editor,
                    createPreview = preview(),
                    playback = playback,
                    onBack = {},
                )
            }
        }
        compose.waitForIdle()
        capture("04-fullscreen-timeline")
    }

    @Test
    fun captureZoomedWorkspaceTimeline() {
        val editor = state(durationMs = 600_000)
        val playback = EditorPlayback(mutableLongStateOf(300_000_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                EditorWorkspaceScreen(
                    state = editor,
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
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("timeline.seek").performTouchInput {
            pinch(
                start0 = center - Offset(60f, 0f),
                end0 = center - Offset(140f, 0f),
                start1 = center + Offset(60f, 0f),
                end1 = center + Offset(140f, 0f),
            )
        }
        compose.waitForIdle()
        capture("05-timeline-zoomed")
    }

    @Test
    fun captureLongerVideoTailTimeline() {
        val editor = mutableStateOf(state(panel = Panel.Clips))
        val playback = EditorPlayback(mutableLongStateOf(1_810_000_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                EditorWorkspaceScreen(
                    state = editor.value,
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
                )
            }
        }
        compose.waitForIdle()
        capture("06-video-tail-30m10s")
    }
}
