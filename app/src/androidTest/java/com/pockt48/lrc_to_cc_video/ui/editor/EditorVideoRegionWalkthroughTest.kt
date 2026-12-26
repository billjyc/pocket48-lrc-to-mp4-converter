package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * UX-02 应用级走查：把真实的 [ExoVideoPlayer] 与真实素材接进工作台和全屏预览，
 * 验证「组件内可编辑」之外的路径——切换工具页后仍可编辑、拖动期间暂停播放、
 * 只读全屏返回后保留区域与播放进度、草稿恢复的区域是后续编辑的基准。
 *
 * 画布内的视频画面由 SurfaceView 绘制，Compose 截图拿不到，因此断言只看区域与状态；
 * 画面位置由 `VideoRegionExportTest` 的抽帧对照承担。
 */
@RunWith(AndroidJUnit4::class)
class EditorVideoRegionWalkthroughTest {
    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-walkthrough-${UUID.randomUUID()}")
    private val evidenceDirectory = File(context.filesDir, "ux02-evidence")
    private val canvasLabel = "弹幕视频输出区域"
    private val timeline = listOf(Comment(300, "甲", "开场"), Comment(1_200, "乙", "高光"))

    private lateinit var player: ExoVideoPlayer
    private lateinit var asset: VideoAsset
    private lateinit var playback: EditorPlayback
    private var editor by mutableStateOf(EditorUiState())
    private var fullscreen by mutableStateOf(false)
    private val commits = mutableListOf<NormalizedRect>()

    private val preview: (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    @Before
    fun setUp() {
        directory.mkdirs()
        val file = File(directory, FIXTURE)
        instrumentation.context.assets.open("video/$FIXTURE").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        asset = VideoAsset(
            id = "ux02-walkthrough",
            fingerprint = "fixture",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = runBlocking { VideoMetadataReader(context).readFile(file) },
        )
        playback = EditorPlayback(mutableLongStateOf(0L))
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
        editor = EditorUiState(
            ready = true,
            sourceName = "UX-02 走查",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(videoRegion = NormalizedRect.Full),
            video = asset,
            panel = Panel.Canvas,
            canvasTab = CanvasTab.Video,
        )
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    @Test
    fun latePortraitVideoOutsideLandscapeCanvasOffersResetWithoutChangingSavedStyle() {
        val original = editor.style.copy(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoRegion = NormalizedRect(.75f, 0f, 1.75f, 1f),
            videoFitMode = VideoFitMode.Fit,
        )
        editor = editor.copy(style = original, video = null)
        show()
        compose.runOnIdle { editor = editor.copy(video = asset) }
        compose.onNodeWithText("视频在画外，请点重置").assertExists()
        compose.runOnIdle { assertEquals(original, editor.style) }
        compose.onNodeWithText("重置").performClick()
        compose.onNodeWithText("视频在画外，请点重置").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(NormalizedRect.Full), commits)
            val plan = PrepareExportUseCase().invoke(
                timeline = editor.timeline, style = editor.style, video = editor.video, mode = editor.effectiveExportMode,
            )
            assertEquals(NormalizedRect.Full, plan.style.videoRegion)
        }
    }

    @Test
    fun linkedVideoPansDirectlyWithoutOpeningLayout() {
        editor = editor.copy(panel = Panel.Video, canvasTab = CanvasTab.Background)
        show()
        compose.onNodeWithTag("video-pan").performTouchInput {
            down(center)
            moveTo(center + Offset(width * .15f, 0f))
            up()
        }
        compose.runOnIdle {
            assertTrue(commits.single().left > .1f)
            assertEquals(NormalizedRect.Full.width, editor.style.videoRegion.width, .001f)
        }
    }

    @Test
    fun switchingToolsKeepsTheVideoEditableOnTheCanvas() {
        show()

        val canvas = compose.onNodeWithContentDescription(canvasLabel)
        compose.onNodeWithTag("canvas_region").assertExists()
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.onNodeWithTag("canvas_region").assertDoesNotExist()
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithTag("canvas_region").assertExists()
        compose.onNodeWithText("适应").assertExists()
        compose.onNodeWithText("填充").assertExists()
        compose.onNodeWithText("重置").assertExists()

        canvas.performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .15f, 0f))
            up()
        }

        compose.runOnIdle {
            assertTrue("切换工具页后画布拖动没有产生区域提交", commits.isNotEmpty())
            assertTrue("拖动未平移区域：${commits.last()}", commits.last().left > .1f)
        }
    }

    @Test
    fun draggingPausesPlaybackAndResumesOnRelease() {
        show()
        // 夹具只有 2 秒：真实播放会在此期间播完并把 playing 置回 false，
        // 因此关闭自动推进帧，避免等待期间播放结束。
        compose.mainClock.autoAdvance = false
        val durationUs = compose.runOnIdle { editor.durationUs }
        compose.runOnUiThread { playback.toggle(durationUs) }
        compose.mainClock.advanceTimeByFrame()

        val canvas = compose.onNodeWithContentDescription(canvasLabel)
        canvas.performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .1f, 0f))
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertFalse("拖动期间预览必须暂停", playback.playing) }

        canvas.performTouchInput { up() }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertTrue("松手后必须恢复播放", playback.playing) }
        compose.runOnIdle { playback.pause() }
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun fullscreenGesturesNeverWriteRegionAndPreservePlaybackPositionOnReturn() {
        val original = NormalizedRect(.1f, .2f, .9f, .95f)
        editor = editor.copy(style = editor.style.copy(videoRegion = original))
        show()
        compose.runOnIdle { playback.seek(700_000L) }
        compose.onNodeWithContentDescription("全屏预览").performClick()
        compose.onNodeWithTag("canvas_region").assertDoesNotExist()
        compose.onNodeWithText("恢复全画面").assertDoesNotExist()
        compose.onNodeWithContentDescription(canvasLabel).performTouchInput {
            down(center)
            moveTo(center + Offset(width * .12f, height * .06f))
            up()
        }
        capture("fullscreen-read-only")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle {
            assertTrue("全屏拖动不应写入项目", commits.isEmpty())
            assertEquals(original, editor.style.videoRegion)
            assertEquals(700_000L, playback.timeUs())
        }
    }

    @Test
    fun restoredDraftRegionIsTheBaseForFurtherEdits() {
        val restored = NormalizedRect(.1f, .2f, .9f, .95f)
        editor = editor.copy(style = editor.style.copy(videoRegion = restored, videoFitMode = VideoFitMode.Crop))
        show()

        val canvas = compose.onNodeWithContentDescription(canvasLabel)
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithText("填充").assertExists()
        capture("draft-restored-video-region")

        canvas.performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .05f, 0f))
            up()
        }

        compose.runOnIdle {
            val committed = commits.last()
            assertEquals("恢复的区域必须作为平移基准", restored.left + .05f, committed.left, .02f)
            assertEquals("恢复的区域必须保持尺寸", restored.width, committed.width, .02f)
            assertEquals("恢复的适配方式不得被编辑重置", VideoFitMode.Crop, editor.style.videoFitMode)
        }
    }

    @Test
    fun rapidDragThenSwitchFitModeCommitsImmediately() {
        show()

        val canvas = compose.onNodeWithContentDescription(canvasLabel)
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithText("适应").assertExists()

        // 快速连续两次拖动：松手即提交一次，第二次以第一次结果为基准继续，无异步回写窗口。
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .10f, 0f))
            up()
        }
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .05f, 0f))
            up()
        }

        compose.runOnIdle {
            assertTrue("快速拖动后应产生两次提交", commits.size >= 2)
            assertEquals("导出应读取最新已提交区域，而不是中间预览", commits.last(), editor.style.videoRegion)
        }

        // 切换 Fit/Crop：配置快照立即写回状态，导出读取同一快照且不改动区域。
        compose.onNodeWithText("填充").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(VideoFitMode.Crop, editor.style.videoFitMode)
            assertEquals("Fit/Crop 切换不应改动区域", commits.last(), editor.style.videoRegion)
        }
    }

    @Test
    fun rapidDragThenExportPlanUsesTheLatestCommittedRegion() {
        show()

        val canvas = compose.onNodeWithContentDescription(canvasLabel)
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .12f, 0f))
            up()
        }
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .05f, 0f))
            up()
        }

        // 快速拖动后立刻构造导出计划：必须取到最新提交区域，而不是中间预览或旧状态。
        val plan = compose.runOnIdle {
            PrepareExportUseCase().invoke(
                timeline = editor.timeline,
                style = editor.style,
                video = editor.video,
                mode = editor.effectiveExportMode,
            )
        }
        compose.runOnIdle {
            assertEquals("导出计划必须使用最新已提交区域", commits.last(), plan.style.videoRegion)
            assertEquals("导出计划必须保留当前适配方式", editor.style.videoFitMode, plan.style.videoFitMode)
        }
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
                    canvasPanel = { CanvasPanel(editor, pickImage = {}, event = ::onEvent) },
                    videoPlayer = player,
                )
            }
        }
    }

    private fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.PickPanel -> editor = editor.copy(panel = event.panel)
            is EditorUiEvent.StyleChanged -> {
                editor = editor.copy(style = event.value)
                commits += event.value.videoRegion
            }
            else -> Unit
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onNodeWithContentDescription(canvasLabel).captureToImage().asAndroidBitmap()
        evidenceDirectory.mkdirs()
        File(evidenceDirectory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private companion object {
        const val FIXTURE = "region_marks.mp4"
    }
}
