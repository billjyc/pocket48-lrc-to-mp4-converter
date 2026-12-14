package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color
import android.graphics.PointF
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-02-Patch-3 四组真实像素断言。
 *
 * 用生产链路（[MonitorCanvas] + [VideoSurfaceLayer]）把 `region_marks.mp4`（540×960：
 * y∈[0,120) 黄、y∈[920,960) 青、中间带 x<270 红 / x≥270 绿）渲染到 1280×720 画布，
 * 抓设备截图后按画布宽度换算回输出像素，断言视频标记的绝对边界与内部色带分界。
 *
 * 期望值来自 `videoRegionBounds` + `videoContentBounds` 与夹具几何，独立于预览矩阵：
 * - A Full/Fit：内容 405×720 居中 (437.5,0)；黄带高 90；红绿分界 x=640。
 * - B (0,.125,.5,.875)/Crop：可见区 (0,90)-(640,630) 被铺满；红绿分界 x=320。
 * - C (-.5,.2,.08,.8)/Crop：只剩右侧 103×432 竖直条带，且必须是视频像素（无红/黄/青）。
 * - D (-.5,0,.3,1)/Fit：右侧条带 74.5 宽、720 高，顶部黄带 90。
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class Ux02MatrixPixelTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-matrix-${UUID.randomUUID()}")
    private val outputSize = VideoSize.LANDSCAPE_MEDIUM

    /** 画布在屏幕上占 360dp；`p` = 物理像素/输出像素 ≈ 0.98，测量分辨率约 1 输出像素。 */
    private val canvasWidth = 360.dp
    private val physicalPerOutputPx = context.resources.displayMetrics.density * canvasWidth.value / outputSize.width

    private lateinit var player: ExoVideoPlayer
    private lateinit var asset: VideoAsset
    private var style by mutableStateOf(
        VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.BLUE),
    )

    private val solidBlue: PreviewFrame = object : PreviewFrame {
        override fun draw(canvas: AndroidCanvas, mock: Boolean) = Unit

        override fun drawBackground(canvas: AndroidCanvas, mock: Boolean) {
            canvas.drawColor(VideoStyle.BLUE)
        }
    }

    @Before
    fun setUp() {
        directory.mkdirs()
        asset = load("region_marks.mp4")
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
        compose.runOnUiThread { player.load(asset) }
        await("播放器未进入 Ready") { player.status.value.state == VideoPlayerStatus.PlaybackState.Ready }
        compose.setContent {
            Box(Modifier.size(canvasWidth, canvasWidth * 9f / 16f)) {
                MonitorCanvas(
                    outputSize = outputSize,
                    frame = remember { mutableStateOf<PreviewFrame?>(solidBlue) },
                    simulate = false,
                    heightLimit = 240.dp,
                    video = { _, width -> VideoSurfaceLayer(player, asset, style, width, style.videoRegion) },
                )
            }
        }
        compose.runOnUiThread { player.play() }
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    @Test
    fun previewMatrixMatchesExportGeometryForFourGroups() {
        val results = JSONArray()

        // A：正常 Fit，内容矩形即可见矩形。
        val a = capture("A", NormalizedRect.Full, VideoFitMode.Fit)
        results.put(a.json)
        assertNear("A 标记左边界", a.visible.left, a.metrics.left)
        assertNear("A 标记上边界", a.visible.top, a.metrics.top)
        assertNear("A 标记右边界", a.visible.right, a.metrics.right)
        assertNear("A 标记下边界", a.visible.bottom, a.metrics.bottom)
        assertNear("A 黄带底边", 90f, a.metrics.yellowBottom)
        assertNear("A 红绿分界", 640f, a.metrics.redRight)

        // B：正常 Crop，可见区必须被视频铺满（旧矩阵只剩 241/540 高）。
        val b = capture("B", NormalizedRect(0f, 0.125f, 0.5f, 0.875f), VideoFitMode.Crop)
        results.put(b.json)
        assertNear("B 标记左边界", b.visible.left, b.metrics.left)
        assertNear("B 标记上边界", b.visible.top, b.metrics.top)
        assertNear("B 标记右边界", b.visible.right, b.metrics.right)
        assertNear("B 标记下边界", b.visible.bottom, b.metrics.bottom)
        assertNear("B 红绿分界", 320f, b.metrics.redRight)
        assertEquals("B 不应出现黄带", 0, b.metrics.count(Marker.Yellow))
        assertEquals("B 不应出现青带", 0, b.metrics.count(Marker.Cyan))

        // C：严重越界 Crop，旧实现完全没画面，现在必须渲染出右侧条带。
        val c = capture("C", NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f), VideoFitMode.Crop)
        results.put(c.json)
        assertTrue("C 未渲染出任何视频标记", c.metrics.count(Marker.Green) > 0)
        assertNear("C 标记左边界", c.visible.left, c.metrics.left)
        assertNear("C 标记上边界", c.visible.top, c.metrics.top)
        assertNear("C 标记右边界", c.visible.right, c.metrics.right)
        assertNear("C 标记下边界", c.visible.bottom, c.metrics.bottom)
        assertEquals("C 不应出现红带", 0, c.metrics.count(Marker.Red))
        assertEquals("C 不应出现黄带", 0, c.metrics.count(Marker.Yellow))
        assertEquals("C 不应出现青带", 0, c.metrics.count(Marker.Cyan))

        // D：部分越界 Fit，左侧条带宽度必须收敛到 74.5（旧实现 79）。
        val d = capture("D", NormalizedRect(-0.5f, 0f, 0.3f, 1f), VideoFitMode.Fit)
        results.put(d.json)
        assertNear("D 标记左边界", d.visible.left, d.metrics.left)
        assertNear("D 标记上边界", d.visible.top, d.metrics.top)
        assertNear("D 标记右边界", d.visible.right, d.metrics.right)
        assertNear("D 标记下边界", d.visible.bottom, d.metrics.bottom)
        assertNear("D 宽度", 74.5f, d.metrics.right - d.metrics.left)
        assertNear("D 黄带底边", 90f, d.metrics.yellowBottom)
        assertEquals("D 不应出现红带", 0, d.metrics.count(Marker.Red))

        File(context.filesDir, "ux02-matrix-pixel.json").writeText(results.toString(2))
    }

    private fun capture(group: String, region: NormalizedRect, fit: VideoFitMode): GroupResult {
        compose.runOnUiThread { style = style.copy(videoRegion = region, videoFitMode = fit) }
        compose.waitForIdle()
        val visible = visibleRect(region, fit)
        val view = awaitTextureView()
        awaitViewSize(view, visible)
        val shot = awaitMarkerShot(view, group)
        val metrics = measure(shot, view)
        save(group, shot, visible, metrics)
        shot.recycle()
        return GroupResult(group, visible, metrics, metrics.toJson(group, visible))
    }

    /** 与 [VideoSurfaceLayer] 同一口径的可见矩形 V（输出像素）。 */
    private fun visibleRect(region: NormalizedRect, fit: VideoFitMode): PictureBounds {
        val regionPx = videoRegionBounds(region, outputSize.width, outputSize.height)
        val content = videoContentBounds(
            regionPx,
            asset.metadata.displayWidth,
            asset.metadata.displayHeight,
            fit,
        )
        val displayed = when (fit) {
            VideoFitMode.Crop -> PictureBounds(
                regionPx.left.toFloat(),
                regionPx.top.toFloat(),
                regionPx.width.toFloat(),
                regionPx.height.toFloat(),
            )
            VideoFitMode.Fit -> content
        }
        val left = displayed.left.coerceAtLeast(0f)
        val top = displayed.top.coerceAtLeast(0f)
        val right = (displayed.left + displayed.width).coerceAtMost(outputSize.width.toFloat())
        val bottom = (displayed.top + displayed.height).coerceAtMost(outputSize.height.toFloat())
        return PictureBounds(left, top, right - left, bottom - top)
    }

    private fun awaitViewSize(view: TextureView, visible: PictureBounds) {
        val width = visible.width * physicalPerOutputPx
        val height = visible.height * physicalPerOutputPx
        await("视口未更新到 ${width}x$height，实际 ${view.width}x${view.height}") {
            abs(view.width - width) <= 1.5f && abs(view.height - height) <= 1.5f
        }
        // 尺寸变化后等播放器把新尺寸的帧画上去，避免抓到重构中途的旧帧。
        Thread.sleep(400)
    }

    private fun awaitMarkerShot(view: TextureView, group: String): Bitmap {
        var result: Bitmap? = null
        await("$group 视图内未渲染出视频标记") {
            val current = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
            if (hasMarker(current, view)) {
                result = current
                true
            } else {
                current.recycle()
                false
            }
        }
        return requireNotNull(result)
    }

    private fun hasMarker(screen: Bitmap, view: TextureView): Boolean {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val step = 4
        var y = location[1]
        while (y < location[1] + view.height) {
            var x = location[0]
            while (x < location[0] + view.width) {
                if (x in 0 until screen.width && y in 0 until screen.height &&
                    classify(screen.getPixel(x, y)) != Marker.Unknown
                ) {
                    return true
                }
                x += step
            }
            y += step
        }
        return false
    }

    /** 把视图区域内的标记像素换算到画布输出坐标并统计边界。 */
    private fun measure(shot: Bitmap, view: TextureView): Metrics {
        val origin = canvasOrigin()
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val scale = physicalPerOutputPx
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var maxYellowY = Int.MIN_VALUE
        var maxRedX = Int.MIN_VALUE
        val counts = mutableMapOf<Marker, Int>()
        for (y in 0 until view.height) {
            val screenY = location[1] + y
            if (screenY < 0 || screenY >= shot.height) continue
            for (x in 0 until view.width) {
                val screenX = location[0] + x
                if (screenX < 0 || screenX >= shot.width) continue
                val marker = classify(shot.getPixel(screenX, screenY))
                if (marker == Marker.Unknown) continue
                counts[marker] = (counts[marker] ?: 0) + 1
                if (screenX < minX) minX = screenX
                if (screenX > maxX) maxX = screenX
                if (screenY < minY) minY = screenY
                if (screenY > maxY) maxY = screenY
                if (marker == Marker.Yellow && screenY > maxYellowY) maxYellowY = screenY
                if (marker == Marker.Red && screenX > maxRedX) maxRedX = screenX
            }
        }
        return Metrics(
            left = if (maxX == Int.MIN_VALUE) Float.NaN else (minX - origin.x) / scale,
            top = if (maxY == Int.MIN_VALUE) Float.NaN else (minY - origin.y) / scale,
            right = if (maxX == Int.MIN_VALUE) Float.NaN else (maxX + 1 - origin.x) / scale,
            bottom = if (maxY == Int.MIN_VALUE) Float.NaN else (maxY + 1 - origin.y) / scale,
            yellowBottom = if (maxYellowY == Int.MIN_VALUE) 0f else (maxYellowY + 1 - origin.y) / scale,
            redRight = if (maxRedX == Int.MIN_VALUE) 0f else (maxRedX + 1 - origin.x) / scale,
            counts = counts,
        )
    }

    /** 画布（1280×720 输出坐标的原点）在屏幕上的位置。 */
    private fun canvasOrigin(): PointF {
        val node = compose.onNodeWithContentDescription(context.getString(R.string.workspace_preview_canvas))
            .fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val content = requireNotNull(compose.activity.window.decorView.findViewById<ViewGroup>(android.R.id.content))
        val location = IntArray(2)
        content.getChildAt(0).getLocationOnScreen(location)
        return PointF(location[0] + bounds.left, location[1] + bounds.top)
    }

    private fun classify(color: Int): Marker {
        val nearest = Marker.entries.minByOrNull { distance(color, it.rgb) } ?: return Marker.Unknown
        return if (distance(color, nearest.rgb) <= 120.0) nearest else Marker.Unknown
    }

    private fun distance(color: Int, reference: Int): Double {
        val dr = (Color.red(color) - Color.red(reference)).toDouble()
        val dg = (Color.green(color) - Color.green(reference)).toDouble()
        val db = (Color.blue(color) - Color.blue(reference)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun assertNear(message: String, expected: Float, actual: Float, tolerance: Float = 3f) {
        assertTrue("$message：期望 ${expected}±$tolerance，实测 $actual", abs(expected - actual) <= tolerance)
    }

    private fun awaitTextureView(): TextureView {
        var found: TextureView? = null
        await("未找到已布局的 TextureView") {
            found = findTextureView(compose.activity.window.decorView)
            found != null
        }
        return requireNotNull(found)
    }

    private fun findTextureView(view: View): TextureView? {
        if (view is TextureView && view.width > 0 && view.height > 0) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findTextureView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun save(group: String, shot: Bitmap, visible: PictureBounds, metrics: Metrics) {
        FileOutputStream(File(context.filesDir, "ux02-matrix-$group.png")).use { out ->
            shot.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val json = metrics.toJson(group, visible)
        File(context.filesDir, "ux02-matrix-$group.json").writeText(json.toString(2))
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

    private fun await(message: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        assertTrue(message, condition())
    }

    private data class GroupResult(
        val group: String,
        val visible: PictureBounds,
        val metrics: Metrics,
        val json: JSONObject,
    )

    private class Metrics(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val yellowBottom: Float,
        val redRight: Float,
        val counts: Map<Marker, Int>,
    ) {
        fun count(marker: Marker): Int = counts[marker] ?: 0

        fun toJson(group: String, visible: PictureBounds): JSONObject = JSONObject()
            .put("group", group)
            .put("visible", boundsJson(visible.left, visible.top, visible.right, visible.bottom))
            .put("marker", if (right.isNaN()) JSONObject.NULL else boundsJson(left, top, right, bottom))
            .put("yellowBottom", yellowBottom.toDouble())
            .put("redRight", redRight.toDouble())
            .put("counts", JSONObject().apply { counts.forEach { (k, v) -> put(k.name, v) } })

        private fun boundsJson(left: Float, top: Float, right: Float, bottom: Float): JSONArray =
            JSONArray(listOf(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble()))
    }

    private enum class Marker(val rgb: Int) {
        Red(0xFFFF0000.toInt()),
        Green(0xFF00FF00.toInt()),
        Yellow(0xFFFFFF00.toInt()),
        Cyan(0xFF00FFFF.toInt()),
        Unknown(0),
    }
}
