package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * 采集 UX-02 编辑态的真机渲染证据。
 *
 * 视频画面由 `SurfaceView` 承载，Compose 截图拿不到，因此这里只记录选中框、把手与快捷操作条的
 * 真实渲染结果；视频位置与裁剪由 [com.pockt48.lrc_to_cc_video.data.export.engine.VideoRegionExportTest]
 * 的导出抽帧负责对照。
 */
class Ux02EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ux02-evidence")

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    @Test
    fun unselectedVideoShowsNoEditingChrome() {
        val evidence = Evidence(selected = false)
        show(evidence)
        capture("video-unselected")
    }

    @Test
    fun selectedVideoShowsFrameAndHandles() {
        val evidence = Evidence(selected = true)
        show(evidence)
        capture("video-selected")
    }

    @Test
    fun draggingMovesTheSelectionFrame() {
        val evidence = Evidence(selected = true)
        show(evidence)
        compose.onNodeWithTag(CANVAS).performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .12f, height * .08f))
            up()
        }
        capture("video-dragged")
    }

    @Test
    fun pinchingShrinksTheSelectionFrame() {
        val evidence = Evidence(selected = true)
        show(evidence)
        compose.onNodeWithTag(CANVAS).performTouchInput {
            val middle = center
            down(0, middle + Offset(-120f, 0f))
            down(1, middle + Offset(120f, 0f))
            moveTo(0, middle + Offset(-50f, 0f))
            moveTo(1, middle + Offset(50f, 0f))
            up(0)
            up(1)
        }
        capture("video-scaled")
    }

    @Test
    fun overflowingSelectionIsClippedByTheCanvas() {
        val evidence = Evidence(
            selected = true,
            region = NormalizedRect(-.12f, .15f, .5f, .7f),
        )
        show(evidence)
        capture("video-overflow")
    }

    @Test
    fun fitAndCropActionsStayVisibleWhileSelected() {
        val evidence = Evidence(selected = true, region = NormalizedRect(.1f, .1f, .9f, .9f))
        evidence.fit = VideoFitMode.Crop
        show(evidence)
        capture("video-fit-crop-bar")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag(CANVAS).captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class Evidence(
        selected: Boolean = false,
        region: NormalizedRect = NormalizedRect.Full,
    ) {
        var selected by mutableStateOf(selected)
        var region by mutableStateOf(region)
        var fit by mutableStateOf(VideoFitMode.Fit)
        val style get() = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoRegion = region,
            videoFitMode = fit,
        )
    }

    private fun show(evidence: Evidence) {
        compose.setContent {
            LrcToCcVideoTheme {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF0E1310)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            .background(Color(0xFF243029)).testTag(CANVAS),
                    ) {
                        VideoRegionEditorOverlay(
                            region = evidence.region,
                            selected = evidence.selected,
                            canvasWidth = 360.dp,
                            outputSize = VideoSize.LANDSCAPE_MEDIUM,
                            onSelectionChange = { evidence.selected = it },
                            onRegionPreview = { evidence.region = it },
                            onRegionCommit = { evidence.region = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    VideoSelectionBar(
                        style = evidence.style,
                        onEvent = { event ->
                            if (event is EditorUiEvent.StyleChanged) {
                                evidence.region = event.value.videoRegion
                                evidence.fit = event.value.videoFitMode
                            }
                        },
                        onReset = {
                            evidence.region = NormalizedRect.Full
                            evidence.fit = VideoFitMode.Fit
                        },
                        onDeselect = { evidence.selected = false },
                    )
                }
            }
        }
    }

    private companion object {
        const val CANVAS = "ux02-evidence-canvas"
    }
}
