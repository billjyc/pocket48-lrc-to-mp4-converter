package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Final Gate 设备级截图采集：用真实 [ExoVideoPlayer] + 真实素材把视频画面画进 SurfaceView，
 * 再由宿主侧 `adb exec-out screencap` 抓取完整屏幕。Compose 的 `captureToImage` 拿不到
 * SurfaceView，因此这里只负责「渲染到某状态 → 写标记文件 → 停留等待宿主截图」。
 *
 * 每个场景都 seek 到 1s（夹具 2s，取稳定中间帧）并暂停，宿主据此与 `VideoRegionExportTest`
 * 的导出抽帧（同样 1s）对照。场景顺序与标记名见 [captureAllScenarios]。
 */
@RunWith(AndroidJUnit4::class)
class Ux02FinalGateScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-finalgate-${UUID.randomUUID()}")
    private val signalDir = File(context.filesDir, "ux02-screenshot")
    private val canvasLabel = "弹幕视频输出区域"
    private val timeline = listOf(Comment(300, "甲", "开场"))

    private lateinit var player: ExoVideoPlayer
    private lateinit var portrait: VideoAsset
    private lateinit var rotated: VideoAsset
    private lateinit var playback: EditorPlayback
    private var editor by mutableStateOf(EditorUiState())
    private var fullscreen by mutableStateOf(false)

    private val preview: (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                override fun drawBackground(canvas: android.graphics.Canvas, mock: Boolean) {
                    canvas.drawColor(VideoStyle.BLUE)
                }
                override fun drawComments(canvas: android.graphics.Canvas) = Unit
            }
        }
    }

    @Before
    fun setUp() {
        directory.mkdirs()
        signalDir.mkdirs()
        portrait = load("region_marks.mp4", "ux02-portrait")
        rotated = load("region_marks_rotated.mp4", "ux02-rotated")
        playback = EditorPlayback(mutableLongStateOf(0L))
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
        editor = EditorUiState(
            ready = true,
            sourceName = "UX-02 Final Gate",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(videoRegion = NormalizedRect.Full, videoFitMode = VideoFitMode.Fit),
            video = portrait,
        )
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    @Test
    fun captureAllScenarios() {
        show()
        settle()

        // 1. 正常 Fit，未选中（无编辑 chrome）。
        editor = base(VideoFitMode.Fit, NormalizedRect.Full, portrait)
        signal("01-fit-unselected")

        // 2. 正常 Fit，选中（蓝框 + 八把手）。
        tapAt(.5f, .5f)
        signal("02-fit-selected")

        // 3. 正常 Crop，左半区，选中（上下文条「画面适配/裁剪填满」）。
        editor = base(VideoFitMode.Crop, NormalizedRect(0f, 0.125f, 0.5f, 0.875f), portrait)
        tapAt(.25f, .5f)
        signal("03-crop-selected")

        // 4. 视频拖动后。
        editor = base(VideoFitMode.Fit, NormalizedRect.Full, portrait)
        tapAt(.5f, .5f)
        dragBy(.12f, .08f)
        signal("04-video-dragged")

        // 5. 视频缩放后（双指内收）。
        editor = base(VideoFitMode.Fit, NormalizedRect.Full, portrait)
        tapAt(.5f, .5f)
        pinchIn()
        signal("05-video-scaled")

        // 6. 严重局部越界（区域只剩 8% 落在画布内）。
        editor = base(VideoFitMode.Crop, NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f), portrait)
        tapAt(.04f, .5f)
        signal("06-video-overflow")

        // 7. 旋转 90 度源。
        editor = base(VideoFitMode.Fit, NormalizedRect(0.25f, 0.1f, 0.75f, 0.9f), rotated)
        tapAt(.5f, .5f)
        signal("07-rotated-source")

        // 8. 视频素材面板（视频工具页）。
        editor = base(VideoFitMode.Fit, NormalizedRect.Full, portrait)
        compose.onNodeWithText("视频").performClick()
        signal("08-video-panel")

        // 9. 全屏预览编辑。
        editor = base(VideoFitMode.Fit, NormalizedRect.Full, portrait)
        fullscreen = true
        compose.waitForIdle()
        tapAt(.5f, .5f)
        signal("09-fullscreen-edit")

        File(signalDir, "current.txt").writeText("DONE")
    }

    private fun show() {
        compose.setContent {
            if (fullscreen) {
                FullscreenEditorPreview(
                    state = editor,
                    createPreview = preview,
                    playback = playback,
                    onBack = { fullscreen = false },
                    videoPlayer = player,
                    onEvent = ::onEvent,
                )
            } else {
                EditorWorkspaceScreen(
                    state = editor,
                    createPreview = preview,
                    playback = playback,
                    onEvent = ::onEvent,
                    onBack = {},
                    onTemplate = {},
                    onLibrary = {},
                    loadImage = { _, _ -> error("旧尺寸画布不应请求背景图") },
                    loadVideoThumbnail = { _, _ -> null },
                    outputChoices = WorkspaceOutput(null, editor.style.size, emptyList(), setOf(editor.style.size)),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = { fullscreen = true },
                    videoPlayer = player,
                )
            }
        }
    }

    private fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.StyleChanged -> editor = editor.copy(style = event.value)
            else -> Unit
        }
    }

    private fun base(mode: VideoFitMode, region: NormalizedRect, asset: VideoAsset) = editor.copy(
        style = editor.style.copy(videoRegion = region, videoFitMode = mode),
        video = asset,
    )

    private fun tapAt(fx: Float, fy: Float) {
        compose.onNodeWithContentDescription(canvasLabel).performTouchInput {
            down(Offset(width * fx, height * fy))
            up()
        }
    }

    private fun dragBy(fx: Float, fy: Float) {
        compose.onNodeWithContentDescription(canvasLabel).performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * fx, height * fy))
            up()
        }
    }

    private fun pinchIn() {
        compose.onNodeWithContentDescription(canvasLabel).performTouchInput {
            val middle = center
            down(0, middle + Offset(-120f, 0f))
            down(1, middle + Offset(120f, 0f))
            moveTo(0, middle + Offset(-50f, 0f))
            moveTo(1, middle + Offset(50f, 0f))
            up(0)
            up(1)
        }
    }

    private fun settle() {
        compose.waitForIdle()
        Thread.sleep(1_200)
    }

    private fun signal(name: String) {
        compose.runOnIdle { playback.seek(1_000_000L) }
        compose.waitForIdle()
        // 给播放器一点时间解码并渲染目标帧，宿主随后据此截取。
        Thread.sleep(700)
        File(signalDir, "current.txt").writeText(name)
        Thread.sleep(3_500)
    }

    private fun load(assetName: String, id: String): VideoAsset {
        val file = File(directory, assetName)
        instrumentation.context.assets.open("video/$assetName").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        return VideoAsset(
            id = id,
            fingerprint = "fixture-$assetName",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = runBlocking { VideoMetadataReader(context).readFile(file) },
        )
    }
}
