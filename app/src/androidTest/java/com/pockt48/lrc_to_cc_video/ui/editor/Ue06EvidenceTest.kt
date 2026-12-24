package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UE-06 片段面板脱敏证据截图（测试夹具数据）。 */
class Ue06EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ue06-evidence")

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

    private fun editor(clips: List<ProjectClip>): EditorUiState {
        val timeline = listOf(
            Comment(12_000, "小满", "今天的天空好温柔"),
            Comment(25_000, "阿梨", "好想去海边吹吹风"),
        )
        return EditorUiState(
            ready = true,
            projectId = "ue06-evidence",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 60_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.Composition,
            panel = Panel.Clips,
            clips = clips,
        )
    }

    private fun clips(): List<ProjectClip> = listOf(
        ProjectClip(
            id = "ai-1",
            title = "片段 1",
            range = ExportRange(11_000_000L, 41_000_000L, keepContext = true),
            selected = true,
            recommendationRef = "ai:opaque",
            origin = ClipOrigin.AiHighlight,
            originalRange = ExportRange(11_000_000L, 41_000_000L, keepContext = true),
            sourceResultVersion = 2L,
        ),
        ProjectClip(
            id = "manual-1",
            title = "片段 2",
            range = ExportRange(5_000_000L, 18_000_000L, keepContext = true),
            selected = true,
        ),
        ProjectClip(
            id = "ai-edited",
            title = "本地调整片段",
            range = ExportRange(30_000_000L, 42_000_000L, keepContext = true),
            selected = false,
            recommendationRef = "ai:opaque-2",
            origin = ClipOrigin.AiHighlight,
            originalRange = ExportRange(28_000_000L, 45_000_000L, keepContext = true),
            sourceResultVersion = 2L,
        ),
    )

    private fun show(
        clips: List<ProjectClip>,
        fontScale: Float = 1f,
        compact: Boolean = false,
        darkTheme: Boolean = true,
        onClickTag: String? = null,
    ) {
        val state = editor(clips)
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.fillMaxSize()) {
                        Box(if (compact) Modifier.requiredWidth(360.dp) else Modifier.fillMaxSize()) {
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
                                onFullscreen = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        onClickTag?.let {
            compose.onNodeWithTag(it).performScrollTo().performClick()
            compose.waitForIdle()
        }
    }

    private fun capture(name: String, dialog: Boolean = false) {
        val image = if (dialog) {
            compose.onNodeWithTag("clip-edit-dialog").captureToImage()
        } else {
            compose.onRoot().captureToImage()
        }
        image.asAndroidBitmap().let { bitmap ->
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun captureEmptyClips() {
        show(emptyList())
        compose.onNodeWithTag("clips-empty").assertIsDisplayed()
        compose.waitForIdle()
        capture("01-clips-empty")
    }

    @Test
    fun captureMixedClips() {
        show(clips())
        compose.onNodeWithTag("clip.ai-1.row").performScrollTo()
        compose.waitForIdle()
        capture("02-clips-mixed-list")
    }

    @Test
    fun captureClipEditDialog() {
        show(clips(), onClickTag = "clip.ai-1.edit")
        capture("03-clip-edit-dialog", dialog = true)
    }

    @Test
    fun captureReorderedSelectedList() {
        show(
            listOf(
                clips()[1],
                clips()[0],
                clips()[2].copy(selected = true),
            ),
        )
        compose.onNodeWithTag("clips-total-duration").performScrollTo()
        compose.waitForIdle()
        capture("04-clips-order-selection")
    }

    @Test
    fun captureCompactLargeFontClips() {
        show(clips(), fontScale = 1.3f, compact = true)
        compose.onNodeWithTag("clip.manual-1.row").performScrollTo()
        compose.waitForIdle()
        capture("05-clips-compact-large-font")
    }

    @Test
    fun captureCompactLargeFontClipsLight() {
        show(clips(), fontScale = 1.3f, compact = true, darkTheme = false)
        compose.onNodeWithTag("clip.manual-1.row").performScrollTo()
        compose.waitForIdle()
        capture("06-clips-compact-large-font-light")
    }
}
