package com.pockt48.lrc_to_cc_video.ui.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-02 真机验收（任务 B / D）：真实 ExoPlayer 解码 + 真实 AiPreviewScreen 布局。
 * 断言预览 Surface 的宽高比与视频显示尺寸（含旋转元数据）一致、画面标记色方向正确、
 * 定位到原片绝对毫秒、暂停/继续/重新打开后位置正确，并保存设备截图与布局证据。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai02PreviewDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ai02-preview-${UUID.randomUUID()}").apply { mkdirs() }
    private val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/preview").apply { mkdirs() }
    private lateinit var player: ExoVideoPlayer
    private val state = mutableStateOf(AiWorkspaceUiState())
    private var showPreview by mutableStateOf(true)
    private var narrowWidth by mutableStateOf(false)

    @Before
    fun setUp() {
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    private data class Marker(val fx: Float, val fy: Float, val expected: PreviewColor)
    private data class PreviewCase(
        val name: String,
        val fixture: String,
        val targetStartMs: Long = 500L,
        val targetEndMs: Long = 1_500L,
        val expectedRotation: Int = 0,
        val expectedDisplayWidth: Int = 0,
        val expectedDisplayHeight: Int = 0,
        val markers: List<Marker> = emptyList(),
    )

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitFor(message: String, timeoutMs: Long = 15_000L, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (predicate()) return
            // Compose 仪器化测试的帧时钟需要显式推进，否则在等待循环里 LaunchedEffect 不会重组。
            runCatching { compose.waitForIdle() }
            if (predicate()) return
            SystemClock.sleep(50)
        }
        throw AssertionError("$message（超时 ${timeoutMs}ms）")
    }

    private fun stage(fixture: String): File {
        val target = File(directory, fixture)
        if (!target.isFile) {
            instrumentation.context.assets.open("video/$fixture").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return target
    }

    private fun asset(fixture: String): VideoAsset {
        val file = stage(fixture)
        return VideoAsset(
            id = fixture,
            fingerprint = "preview-fixture-$fixture",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = runBlocking { VideoMetadataReader(context).readFile(file) },
        )
    }

    private fun previewState(asset: VideoAsset, startMs: Long, endMs: Long): AiWorkspaceUiState =
        AiTestStates.resultsState().copy(
            screen = AiScreen.Preview,
            source = AiSourceUi(asset = asset),
            preview = AiPreviewUi(
                target = AiPreviewTarget("定位片段", startMs, endMs, highlightId = "h1"),
                prepared = true,
            ),
        )

    private fun show() {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(
                    modifier = if (narrowWidth) Modifier.width(260.dp) else Modifier.fillMaxWidth(),
                ) {
                    if (showPreview) {
                        AiPreviewScreen(
                            state = state.value,
                            onEvent = {},
                            onPickVideo = {},
                            videoPlayer = player,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun currentPositionUs(): Long {
        var position = 0L
        onMain { position = player.currentPositionUs() }
        return position
    }

    private fun previewTexture(): TextureView? {
        var found: TextureView? = null
        onMain {
            found = findTextureView(compose.activity.window.decorView)
        }
        return found
    }

    private fun findTextureView(view: View): TextureView? {
        if (view is TextureView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findTextureView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun surfaceSize(view: TextureView): Pair<Int, Int> {
        var width = 0
        var height = 0
        onMain {
            width = view.width
            height = view.height
        }
        return width to height
    }

    private fun surfaceLocation(view: TextureView): Pair<Int, Int> {
        var x = 0
        var y = 0
        onMain {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            x = location[0]
            y = location[1]
        }
        return x to y
    }

    private fun awaitReadyAndPosition(asset: VideoAsset, targetMs: Long) {
        waitFor("播放器未进入 Ready：${player.status.value}") {
            player.status.value.state == VideoPlayerStatus.PlaybackState.Ready
        }
        waitFor(
            "未定位到目标时间 ${targetMs}ms，实际 ${currentPositionUs()}us status=${player.status.value} " +
                "preview=${state.value.preview} asset=${state.value.source.asset?.id}",
        ) {
            abs(currentPositionUs() - targetMs * 1_000L) <= 20_000L
        }
        waitFor("预览 Surface 未就绪") {
            previewTexture()?.let { it.isAvailable && it.width > 0 && it.height > 0 } == true
        }
    }

    private fun capture(): Bitmap =
        checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "无法获取设备截图" }

    private fun save(bitmap: Bitmap, name: String): File {
        val file = File(evidence, name)
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        return file
    }

    private fun sample(shot: Bitmap, view: TextureView, fx: Float, fy: Float): PreviewColor {
        val (left, top) = surfaceLocation(view)
        val (width, height) = surfaceSize(view)
        val centerX = (left + width * fx).toInt().coerceIn(0, shot.width - 1)
        val centerY = (top + height * fy).toInt().coerceIn(0, shot.height - 1)
        var r = 0
        var g = 0
        var b = 0
        var count = 0
        for (dy in -2..2) for (dx in -2..2) {
            val x = (centerX + dx).coerceIn(0, shot.width - 1)
            val y = (centerY + dy).coerceIn(0, shot.height - 1)
            val pixel = shot.getPixel(x, y)
            r += Color.red(pixel)
            g += Color.green(pixel)
            b += Color.blue(pixel)
            count++
        }
        return classify(Color.rgb(r / count, g / count, b / count))
    }

    private fun classify(color: Int): PreviewColor {
        val candidates = PreviewColor.entries.filter { it != PreviewColor.Unknown && it != PreviewColor.Other }
        val nearest = candidates.minByOrNull { distance(color, it.rgb) } ?: return PreviewColor.Other
        return if (distance(color, nearest.rgb) <= 130.0) nearest else PreviewColor.Other
    }

    private fun distance(color: Int, reference: Int): Double {
        val dr = (Color.red(color) - Color.red(reference)).toDouble()
        val dg = (Color.green(color) - Color.green(reference)).toDouble()
        val db = (Color.blue(color) - Color.blue(reference)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun renderAndVerify(case: PreviewCase, evidenceNote: String = "") {
        val video = asset(case.fixture)
        val metadata = video.metadata
        assertEquals("${case.name} 旋转元数据", case.expectedRotation, metadata.rotationDegrees)
        if (case.expectedDisplayWidth > 0) {
            assertEquals("${case.name} 显示宽", case.expectedDisplayWidth, metadata.displayWidth)
            assertEquals("${case.name} 显示高", case.expectedDisplayHeight, metadata.displayHeight)
        }
        val displayAspect = metadata.displayWidth.toFloat() / metadata.displayHeight
        onMain { state.value = previewState(video, case.targetStartMs, case.targetEndMs) }
        show()
        awaitReadyAndPosition(video, case.targetStartMs)
        val view = checkNotNull(previewTexture()) { "未找到预览 TextureView" }
        var ratio = 0f
        waitFor("预览 Surface 尺寸未稳定") {
            val (w, h) = surfaceSize(view)
            if (w <= 0 || h <= 0) return@waitFor false
            ratio = w.toFloat() / h
            abs(ratio - displayAspect) <= 0.02f
        }
        val actualRatio = ratio
        assertTrue(
            "${case.name} 预览比例应为 $displayAspect，实际 $actualRatio（Surface ${surfaceSize(view)}）",
            abs(actualRatio - displayAspect) <= 0.02f,
        )
        // 等待真实帧绘制并核对标记色/非黑画面。
        var shot: Bitmap? = null
        var samples = emptyList<Pair<Marker, PreviewColor>>()
        waitFor("预览画面未绘制出预期内容", timeoutMs = 12_000L) {
            val current = capture()
            shot?.recycle()
            shot = current
            samples = case.markers.map { marker -> marker to sample(current, view, marker.fx, marker.fy) }
            if (case.markers.isEmpty()) {
                val (left, top) = surfaceLocation(view)
                val (width, height) = surfaceSize(view)
                var nonBlack = 0
                for (fy in listOf(0.3f, 0.5f, 0.7f)) for (fx in listOf(0.3f, 0.5f, 0.7f)) {
                    val x = (left + width * fx).toInt().coerceIn(0, current.width - 1)
                    val y = (top + height * fy).toInt().coerceIn(0, current.height - 1)
                    val p = current.getPixel(x, y)
                    if (Color.red(p) + Color.green(p) + Color.blue(p) > 90) nonBlack++
                }
                nonBlack >= 6
            } else {
                samples.all { (marker, actual) -> actual == marker.expected }
            }
        }
        samples.forEach { (marker, actual) ->
            assertEquals(
                "${case.name} 标记 ($marker.fx,$marker.fy) 应为 ${marker.expected}，实际 $actual",
                marker.expected,
                actual,
            )
        }
        val saved = save(checkNotNull(shot), "${case.name}.png")
        val (left, top) = surfaceLocation(view)
        val (width, height) = surfaceSize(view)
        File(evidence, "${case.name}.txt").writeText(
            "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                "fixture=${case.fixture} rotationDegrees=${metadata.rotationDegrees} " +
                "encoded=${metadata.displayName} display=${metadata.displayWidth}x${metadata.displayHeight}\n" +
                "surfaceBounds=[$left,$top][${left + width},${top + height}] surface=${width}x$height " +
                "ratio=${"%.4f".format(actualRatio)} expectedRatio=${"%.4f".format(displayAspect)} " +
                "positionUs=${currentPositionUs()} targetMs=${case.targetStartMs}\n" +
                "markers=${samples.joinToString { "${it.first.expected}->${it.second}" }}\n" +
                "screenshot=${saved.name} $evidenceNote\n",
        )
        println("AI02_PREVIEW ${case.name} rotation=${metadata.rotationDegrees} surface=${width}x$height ratio=$actualRatio markers=$samples")
    }

    @Test
    fun portrait916KeepsAspectWithPillarboxAndSurvivesSizeChange() {
        val video = asset("region_marks.mp4")
        assertEquals(0, video.metadata.rotationDegrees)
        val displayAspect = 540f / 960f
        onMain { state.value = previewState(video, 500L, 1_500L) }
        show()
        awaitReadyAndPosition(video, 500L)
        val view = checkNotNull(previewTexture())
        var fullWidth = 0
        waitFor("9:16 预览比例未稳定") {
            val (w, h) = surfaceSize(view)
            if (w <= 0 || h <= 0) return@waitFor false
            fullWidth = w
            abs(w.toFloat() / h - displayAspect) <= 0.02f
        }
        val (w1, h1) = surfaceSize(view)
        assertTrue("9:16 视图应保持竖屏比例：${w1}x$h1", abs(w1.toFloat() / h1 - displayAspect) <= 0.02f)
        var shot = capture()
        waitFor("9:16 画面未绘制") {
            shot.recycle()
            shot = capture()
            sample(shot, view, 0.5f, 0.06f) == PreviewColor.Yellow &&
                sample(shot, view, 0.25f, 0.5f) == PreviewColor.Red &&
                sample(shot, view, 0.75f, 0.5f) == PreviewColor.Green
        }
        val fullShot = save(shot, "portrait-9x16.png")
        val positionBefore = currentPositionUs()
        // 预览区域宽度变化：不拉伸、不改变定位时间戳。
        compose.runOnUiThread { narrowWidth = true }
        compose.waitForIdle()
        waitFor("窄屏布局后 Surface 未更新") {
            val (w, h) = surfaceSize(view)
            w in 1 until fullWidth && h > 0 && abs(w.toFloat() / h - displayAspect) <= 0.02f
        }
        SystemClock.sleep(200)
        val (w2, h2) = surfaceSize(view)
        assertTrue("窄屏下 9:16 比例不变：${w2}x$h2", abs(w2.toFloat() / h2 - displayAspect) <= 0.02f)
        assertTrue("尺寸变化后定位时间戳不得漂移：before=$positionBefore after=${currentPositionUs()}", abs(currentPositionUs() - positionBefore) <= 20_000L)
        val narrowShot = capture()
        val narrowFile = save(narrowShot, "portrait-9x16-narrow.png")
        File(evidence, "portrait-size-change.txt").writeText(
            "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                "full=${w1}x$h1 ratio=${"%.4f".format(w1.toFloat() / h1)} narrow=${w2}x$h2 ratio=${"%.4f".format(w2.toFloat() / h2)} " +
                "positionBefore=$positionBefore positionAfter=${currentPositionUs()} screenshots=${fullShot.name},${narrowFile.name}",
        )
    }

    @Test
    fun landscape169FillsWidthWithoutStretch() {
        renderAndVerify(
            PreviewCase(
                name = "landscape-16x9",
                fixture = "region_marks_landscape.mp4",
                expectedRotation = 0,
                expectedDisplayWidth = 960,
                expectedDisplayHeight = 540,
                markers = listOf(
                    Marker(0.5f, 0.25f, PreviewColor.Red),
                    Marker(0.5f, 0.75f, PreviewColor.Green),
                ),
            ),
        )
    }

    @Test
    fun video4x3WithoutRotationMetadataKeepsAspect() {
        renderAndVerify(
            PreviewCase(
                name = "video-4x3-no-rotation",
                fixture = "sample_h264_aac.mp4",
                expectedRotation = 0,
                expectedDisplayWidth = 320,
                expectedDisplayHeight = 240,
            ),
        )
    }

    @Test
    fun rotation90MetadataRotatesOrientationAndKeepsTimeline() {
        renderAndVerify(
            PreviewCase(
                name = "rotation-90",
                fixture = "region_marks_rotated.mp4",
                expectedRotation = 270,
                expectedDisplayWidth = 960,
                expectedDisplayHeight = 540,
                markers = listOf(
                    Marker(0.5f, 0.25f, PreviewColor.Green),
                    Marker(0.5f, 0.75f, PreviewColor.Red),
                    Marker(0.08f, 0.5f, PreviewColor.Yellow),
                    Marker(0.96f, 0.5f, PreviewColor.Cyan),
                ),
            ),
        )
    }

    @Test
    fun rotation270MetadataRotatesOrientationAndKeepsTimeline() {
        renderAndVerify(
            PreviewCase(
                name = "rotation-270",
                fixture = "region_marks_rotated_270.mp4",
                expectedRotation = 90,
                expectedDisplayWidth = 960,
                expectedDisplayHeight = 540,
                markers = listOf(
                    Marker(0.5f, 0.25f, PreviewColor.Red),
                    Marker(0.5f, 0.75f, PreviewColor.Green),
                    Marker(0.02f, 0.5f, PreviewColor.Cyan),
                    Marker(0.94f, 0.5f, PreviewColor.Yellow),
                ),
            ),
        )
    }

    @Test
    fun nonzeroHighlightTargetSeeksLongSourceAndRendersCorrectFrame() {
        val video = asset("drift_30s.mp4")
        assertEquals(0, video.metadata.rotationDegrees)
        assertEquals(640, video.metadata.displayWidth)
        assertEquals(360, video.metadata.displayHeight)
        onMain { state.value = previewState(video, 11_000L, 41_000L) }
        show()
        awaitReadyAndPosition(video, 11_000L)
        val view = checkNotNull(previewTexture())
        val (width, height) = surfaceSize(view)
        assertTrue("长视频 16:9 预览比例应正确：${width}x$height", abs(width.toFloat() / height - 16f / 9f) <= 0.02f)
        var shot = capture()
        // 源首帧为红闪；定位到 11s 应为蓝底，证明非零起点定位与画面一致。
        waitFor("11s 定位应显示蓝底画面") {
            shot.recycle()
            shot = capture()
            sample(shot, view, 0.5f, 0.5f) == PreviewColor.Blue
        }
        val saved = save(shot, "nonzero-highlight-11000ms.png")
        val position = currentPositionUs()
        assertTrue("高光非零起点应定位在 11s：$position", abs(position - 11_000_000L) <= 40_000L)
        File(evidence, "nonzero-target.txt").writeText(
            "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                "fixture=drift_30s.mp4 targetMs=11000 positionUs=$position surface=${width}x$height " +
                "centerColor=Blue screenshot=${saved.name}",
        )
    }

    @Test
    fun chapterHighlightTargetsPausePlayAndReopenStayAligned() {
        val video = asset("color_switch.mp4")
        assertEquals(0, video.metadata.rotationDegrees)
        // 高光目标 500ms：片段前 1s 为红色。
        onMain { state.value = previewState(video, 500L, 1_500L) }
        show()
        awaitReadyAndPosition(video, 500L)
        val view = checkNotNull(previewTexture())
        var shot = capture()
        waitFor("500ms 应显示红色画面") {
            shot.recycle()
            shot = capture()
            sample(shot, view, 0.5f, 0.5f) == PreviewColor.Red
        }
        val highlightShot = save(shot, "position-highlight-500ms.png")
        val highlightPos = currentPositionUs()
        assertTrue("高光定位应在 500ms 附近：$highlightPos", abs(highlightPos - 500_000L) <= 20_000L)

        // 章节目标 1500ms：片段后 1s 为蓝色。
        onMain { state.value = previewState(video, 1_500L, 2_000L) }
        compose.waitForIdle()
        waitFor("章节目标应重新定位到 1500ms") { abs(currentPositionUs() - 1_500_000L) <= 20_000L }
        var chapterShot = capture()
        waitFor("1500ms 应显示蓝色画面") {
            chapterShot.recycle()
            chapterShot = capture()
            sample(chapterShot, view, 0.5f, 0.5f) == PreviewColor.Blue
        }
        val chapterFile = save(chapterShot, "position-chapter-1500ms.png")
        val chapterPos = currentPositionUs()
        assertTrue("章节定位应在 1500ms 附近：$chapterPos", abs(chapterPos - 1_500_000L) <= 20_000L)

        // 回到高光目标 500ms 后播放→暂停→再定位起点，位置与画面保持一致。
        onMain { state.value = previewState(video, 500L, 1_500L) }
        compose.waitForIdle()
        waitFor("切回高光目标应定位到 500ms") { abs(currentPositionUs() - 500_000L) <= 20_000L }
        compose.onNodeWithTag("ai-preview-locate").performClick()
        waitFor("定位起点应回到 500ms") { abs(currentPositionUs() - 500_000L) <= 20_000L }
        compose.onNodeWithTag("ai-preview-play").performClick()
        waitFor("播放应推进位置", timeoutMs = 8_000L) {
            waitPlaybackAdvanced()
        }
        compose.onNodeWithTag("ai-preview-play").performClick()
        SystemClock.sleep(200)
        val pausedPos = currentPositionUs()
        assertTrue("暂停后位置应停留在 1s 之后：$pausedPos", pausedPos >= 1_000_000L && pausedPos < 2_000_000L)
        assertTrue("暂停后不应继续前进", abs(currentPositionUs() - pausedPos) <= 60_000L)
        var pausedShot = capture()
        waitFor("暂停画面应为蓝色") {
            pausedShot.recycle()
            pausedShot = capture()
            sample(pausedShot, view, 0.5f, 0.5f) == PreviewColor.Blue
        }
        val pausedFile = save(pausedShot, "position-paused.png")
        compose.onNodeWithTag("ai-preview-locate").performClick()
        waitFor("暂停后再次定位起点仍应回到 500ms") { abs(currentPositionUs() - 500_000L) <= 20_000L }
        val relocatedPosition = currentPositionUs()
        var relocatedShot = capture()
        waitFor("重新定位后应回到红色画面") {
            relocatedShot.recycle()
            relocatedShot = capture()
            sample(relocatedShot, view, 0.5f, 0.5f) == PreviewColor.Red
        }

        // 关闭并重新打开预览：重新定位到同一目标时间。
        compose.runOnUiThread { showPreview = false }
        compose.waitForIdle()
        SystemClock.sleep(250)
        compose.runOnUiThread {
            state.value = previewState(video, 1_500L, 2_000L)
            showPreview = true
        }
        compose.waitForIdle()
        awaitReadyAndPosition(video, 1_500L)
        val reopenedView = checkNotNull(previewTexture())
        var reopenedShot = capture()
        waitFor("重新打开预览应定位到 1500ms 蓝色画面") {
            reopenedShot.recycle()
            reopenedShot = capture()
            sample(reopenedShot, reopenedView, 0.5f, 0.5f) == PreviewColor.Blue
        }
        val reopenedFile = save(reopenedShot, "position-reopened.png")
        File(evidence, "positioning.txt").writeText(
            "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                "highlightTargetMs=500 positionUs=$highlightPos screenshot=${highlightShot.name}\n" +
                "chapterTargetMs=1500 positionUs=$chapterPos screenshot=${chapterFile.name}\n" +
                "afterPlayPause positionUs=$pausedPos screenshot=${pausedFile.name}\n" +
                "relocatedToMs=500 positionUs=$relocatedPosition\n" +
                "reopenedTargetMs=1500 positionUs=${currentPositionUs()} screenshot=${reopenedFile.name}",
        )
    }

    private fun waitPlaybackAdvanced(): Boolean {
        val position = currentPositionUs()
        return position >= 1_200_000L
    }

    private enum class PreviewColor(val rgb: Int) {
        Red(0xFFFF0000.toInt()),
        Green(0xFF00FF00.toInt()),
        Blue(0xFF0000FF.toInt()),
        Yellow(0xFFFFFF00.toInt()),
        Cyan(0xFF00FFFF.toInt()),
        Black(0xFF000000.toInt()),
        Other(0),
        Unknown(0),
    }
}
