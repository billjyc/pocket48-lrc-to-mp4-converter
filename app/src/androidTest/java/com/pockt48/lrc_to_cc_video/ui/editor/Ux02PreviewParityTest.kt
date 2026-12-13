package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-02-Patch 预览/导出统一快照：用与导出完全相同的配置（LANDSCAPE_MEDIUM 1280×720、
 * 同一竖屏夹具、同一 region、同一 Fit/Crop、同一背景、同一 1s 播放时刻）渲染真实
 * TextureView 预览，由宿主 `adb exec-out screencap` 抓设备级截图，并落一份配置 JSON，
 * 供与 `VideoRegionExportTest` 的导出抽帧做像素级对照。
 */
@RunWith(AndroidJUnit4::class)
class Ux02PreviewParityTest {
    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-parity-${UUID.randomUUID()}")
    private val signalDir = File(context.filesDir, "ux02-parity")
    private val canvasLabel = "弹幕视频输出区域"
    private val timeline = listOf(Comment(300, "甲", "开场"))

    private lateinit var player: ExoVideoPlayer
    private lateinit var portrait: VideoAsset
    private lateinit var playback: EditorPlayback
    private var editor by mutableStateOf(EditorUiState())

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
        portrait = load("region_marks.mp4")
        playback = EditorPlayback(mutableLongStateOf(0L))
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
        editor = EditorUiState(
            ready = true,
            sourceName = "UX-02 Parity",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLUE),
            video = portrait,
        )
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    @Test
    fun captureFourParitySnapshots() {
        show()
        settle()

        // A 正常 Fit
        snapshot("A", NormalizedRect.Full, VideoFitMode.Fit)
        // B 正常 Crop（左半区）
        snapshot("B", NormalizedRect(0f, 0.125f, 0.5f, 0.875f), VideoFitMode.Crop)
        // C 严重局部越界 Crop（只剩 8% 在画布内）
        snapshot("C", NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f), VideoFitMode.Crop)
        // D 部分越界 Fit（内容只剩右侧条带）
        snapshot("D", NormalizedRect(-0.5f, 0f, 0.3f, 1f), VideoFitMode.Fit)

        File(signalDir, "current.txt").writeText("DONE")
    }

    private fun show() {
        compose.setContent {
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
                onFullscreen = {},
                videoPlayer = player,
            )
        }
    }

    private fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.StyleChanged -> editor = editor.copy(style = event.value)
            else -> Unit
        }
    }

    private fun snapshot(group: String, region: NormalizedRect, fit: VideoFitMode) {
        editor = editor.copy(style = editor.style.copy(videoRegion = region, videoFitMode = fit))
        compose.waitForIdle()
        // seek 到 1s 并暂停，等待真实帧解码渲染后再通知宿主截图。
        compose.runOnIdle { playback.seek(1_000_000L) }
        compose.waitForIdle()
        Thread.sleep(1_200)
        writeConfig(group, region, fit)
        File(signalDir, "current.txt").writeText(group)
        Thread.sleep(3_500)
    }

    private fun writeConfig(group: String, region: NormalizedRect, fit: VideoFitMode) {
        val json = JSONObject()
            .put("group", group)
            .put("videoFile", "region_marks.mp4")
            .put("rotationDegrees", 0)
            .put("displayWidth", 540)
            .put("displayHeight", 960)
            .put("playbackTimeUs", 1_000_000L)
            .put("canvasWidth", VideoSize.LANDSCAPE_MEDIUM.width)
            .put("canvasHeight", VideoSize.LANDSCAPE_MEDIUM.height)
            .put("background", "BLUE")
            .put("videoFitMode", fit.name)
            .put("videoRegion", JSONObject()
                .put("left", region.left.toDouble())
                .put("top", region.top.toDouble())
                .put("right", region.right.toDouble())
                .put("bottom", region.bottom.toDouble()))
        File(signalDir, "$group.json").writeText(json.toString(2))
    }

    private fun settle() {
        compose.waitForIdle()
        Thread.sleep(1_200)
    }

    private fun load(name: String): VideoAsset {
        val file = File(directory, name)
        instrumentation.context.assets.open("video/$name").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        return VideoAsset(
            id = name,
            fingerprint = "fixture-$name",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = runBlocking { VideoMetadataReader(context).readFile(file) },
        )
    }
}
