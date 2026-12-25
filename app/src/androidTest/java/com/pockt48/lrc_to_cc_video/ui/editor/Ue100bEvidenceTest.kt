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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** UE100-B 统一导出/合并确认/部分失败恢复脱敏证据截图。 */
@RunWith(AndroidJUnit4::class)
class Ue100bEvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ue100b-evidence")

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    private val video = VideoAsset(
        id = "video-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "海边日落.mp4",
            durationUs = 60_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = 123_456L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private val clips = listOf(
        ProjectClip("c1", "海边的第一束光", ExportRange(5_000_000L, 10_000_000L, true), true, video.id, video.fingerprint),
        ProjectClip("c2", "和大家聊旅行", ExportRange(15_000_000L, 22_000_000L, true), true, video.id, video.fingerprint),
        ProjectClip("c3", "晚风里的合唱", ExportRange(30_000_000L, 38_000_000L, true), true, video.id, video.fingerprint),
    )

    private fun state(batch: ProjectExportBatch? = null): EditorUiState {
        val timeline = listOf(
            Comment(12_000L, "小满", "今天的天空好温柔"),
            Comment(25_000L, "阿梨", "好想去海边吹吹风"),
        )
        return EditorUiState(
            ready = true,
            projectId = "ue100b-evidence",
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 60_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.Composition,
            frameRateFps = 30,
            video = video,
            panel = Panel.Clips,
            clips = clips,
            projectExport = batch,
            projectExportVisible = batch != null,
        )
    }

    private fun show(
        initialState: EditorUiState,
        darkTheme: Boolean = true,
        fontScale: Float = 1f,
        compact: Boolean = false,
    ) {
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.fillMaxSize()) {
                        Box(if (compact) Modifier.requiredWidth(360.dp) else Modifier.fillMaxSize()) {
                            EditorWorkspaceScreen(
                                state = initialState,
                                createPreview = { _, _ ->
                                    PreviewPainter {
                                        object : PreviewFrame {
                                            override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                                        }
                                    }
                                },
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
                                onExportRequest = {},
                                onFullscreen = {},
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
    fun captureExportSettings() {
        show(state())
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.start").performScrollTo()
        capture("01-export-settings")
    }

    @Test
    fun captureMergeConfirm() {
        show(state())
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("所选片段").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("合并为一个").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.start").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.merge.confirm").performScrollTo()
        capture("02-merge-confirm")
    }

    @Test
    fun capturePartialFailure() {
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "ue100b-evidence",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem("c1", "c1", 1, "海边的第一束光", 5_000_000L, 10_000_000L, 5_000_000L, "a.mp4", ProjectExportItemStatus.Succeeded, 100, outputUri = "content://saved/a", filename = "海边的傍晚_01_海边的第一束光.mp4"),
                ProjectExportItem("c2", "c2", 2, "和大家聊旅行", 15_000_000L, 22_000_000L, 7_000_000L, "b.mp4", ProjectExportItemStatus.Failed, 0, message = "存储空间不足", retryable = true),
                ProjectExportItem("c3", "c3", 3, "晚风里的合唱", 30_000_000L, 38_000_000L, 8_000_000L, "c.mp4", ProjectExportItemStatus.Succeeded, 100, outputUri = "content://saved/c", filename = "海边的傍晚_03_晚风里的合唱.mp4"),
            ),
        )
        show(state(batch))
        compose.onNodeWithTag("export.batch.retry").performScrollTo()
        capture("03-partial-failure")
    }

    @Test
    fun captureCompactLightLargeFont() {
        show(state(), darkTheme = false, fontScale = 1.3f, compact = true)
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.start").performScrollTo()
        capture("04-export-settings-compact-light")
    }
}
