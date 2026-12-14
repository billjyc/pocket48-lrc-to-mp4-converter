package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import android.os.SystemClock
import android.util.Log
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
 * UX-02-Patch-3 带旋转元数据的预览夹具用例。
 *
 * 三个夹具都由 `region_marks.mp4`（编码 540×960，上黄 / 下青 / 左红 / 右绿）用
 * `ffmpeg -display_rotation N -c copy` 生成，只有 side data 不同：
 * - `region_marks_rotated.mp4`（90，Media3 读为 270）：显示 960×540，画面「绿顶 / 红底 / 黄左 / 青右」。
 * - `region_marks_rotated_180.mp4`（180）：显示 540×960，画面「青顶 / 黄底 / 绿左 / 红右」。
 * - `region_marks_rotated_270.mp4`（270，Media3 读为 90）：显示 960×540，画面「红顶 / 绿底 / 青左 / 黄右」。
 *
 * 用例：
 * 1. [recordsRotatedIdentityBaseline]：固定尺寸 TextureView + identity Matrix，锁定
 *    「Media3 在 TextureView 上已自动应用旋转」这一前提——它决定预览 Matrix 无需再叠加
 *    基础旋转矩阵。
 * 2. [rotatedSourcePreviewMatchesExportGeometry] / [rotated180SourcePreviewMatchesExportGeometry] /
 *    [rotated270SourcePreviewMatchesExportGeometry] / [rotatedSourceCropPreviewClipsToRegion]：走生产链路
 *    `MonitorCanvas` + `VideoSurfaceLayer`，断言各旋转角的内容矩形按显示尺寸计算、方向正确，与导出
 *    `VideoRegionExportTest.rotatedSourceUsesItsDisplayedOrientation` 几何一致；`Crop` 组验证视口内
 *    只显示窗口中心区域。
 * 3. [rotatedSourceCropClipsRegionOverflowingTheLeft] / [rotatedSourceCropClipsRegionOverflowingTheRight] /
 *    [rotatedSourceCropClipsRegionOverflowingTheTop] / [rotatedSourceCropClipsRegionOverflowingTheBottom]：
 *    `Crop` + 视频区域单侧越出画布。视口按「区域 ∩ 画布」收窄并贴住对应画布边，越出部分的内容被裁掉；
 *    每个用例都逐标记核对位置（由 [cropMarkerBounds] 推出期望着色带矩形），因为「裁掉越界内容」与
 *    「内容整体错位」在并集边界上看不出差别。
 *
 * 注意：`measureOnCanvas` 只扫描视图矩形，纹理画到视图外时它看不到，因此每个用例另外用
 * [markerPixelsOutside] 扫描整块画布，断言视口之外不出现视频像素（Crop 下内容矩形比视口大，
 * 全靠 `VideoSurfaceLayer` 的轮廓裁剪把纹理收进视口）。
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class Ux02RotatedPreviewTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-rotated-${UUID.randomUUID()}")
    private val outputSize = VideoSize.LANDSCAPE_MEDIUM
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
        compose.runOnUiThread { player = ExoVideoPlayer(context) }
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { player.release() }
        directory.deleteRecursively()
    }

    @Test
    fun recordsRotatedIdentityBaseline() {
        val rotated = prepare(ROTATED_90.fixture)
        // 夹具必须确实带旋转元数据，否则本用例退化，无法证明前提。
        assertEquals(960, rotated.metadata.displayWidth)
        assertEquals(540, rotated.metadata.displayHeight)
        assertTrue("夹具应带非零旋转元数据", rotated.metadata.rotationDegrees != 0)

        val results = JSONArray()
        for ((label, widthPx, heightPx) in listOf(
            Triple("landscape-640x360", 640, 360),
            Triple("portrait-100x421", 100, 421),
        )) {
            val surface = attachSurface(widthPx, heightPx)
            compose.runOnUiThread {
                player.attachSurface(surface)
                player.play()
                surface.setTransform(Matrix())
            }
            val shot = awaitMarkerShot(surface, label)
            val markers = measureInView(shot, surface)
            FileOutputStream(File(context.filesDir, "ux02-rotated-$label.png")).use { out ->
                shot.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            shot.recycle()

            val format = onMain { player.currentVideoFormat() }
            assertTrue("Media3 应读到非零旋转元数据", (format?.rotationDegrees ?: 0) != 0)
            // identity 下 Media3 已旋转为横屏：绿在上、红在下、黄在左、青在右。
            assertAbove(markers, Marker.Green, Marker.Red, label)
            assertLeftOf(markers, Marker.Yellow, Marker.Cyan, label)

            results.put(JSONObject().put("group", label).put("videoFormat", JSONObject()
                .put("width", format?.width ?: -1)
                .put("height", format?.height ?: -1)
                .put("rotationDegrees", format?.rotationDegrees ?: -1)))
            removeSurface(surface)
            compose.runOnUiThread { player.detachSurface() }
        }
        File(context.filesDir, "ux02-rotated-baseline.json").writeText(results.toString(2))
    }

    @Test
    fun rotatedSourcePreviewMatchesExportGeometry() = assertPreviewGeometry(ROTATED_90)

    @Test
    fun rotated180SourcePreviewMatchesExportGeometry() = assertPreviewGeometry(ROTATED_180)

    @Test
    fun rotated270SourcePreviewMatchesExportGeometry() = assertPreviewGeometry(ROTATED_270)

    @Test
    fun rotatedSourceCropPreviewClipsToRegion() = assertPreviewGeometry(ROTATED_90_CROP)

    @Test
    fun rotatedSourceCropClipsRegionOverflowingTheLeft() = assertPreviewGeometry(ROTATED_90_CROP_OVERFLOW_LEFT)

    @Test
    fun rotatedSourceCropClipsRegionOverflowingTheRight() = assertPreviewGeometry(ROTATED_90_CROP_OVERFLOW_RIGHT)

    @Test
    fun rotatedSourceCropClipsRegionOverflowingTheTop() = assertPreviewGeometry(ROTATED_90_CROP_OVERFLOW_TOP)

    @Test
    fun rotatedSourceCropClipsRegionOverflowingTheBottom() = assertPreviewGeometry(ROTATED_90_CROP_OVERFLOW_BOTTOM)

    /** 载入夹具并等待播放器就绪。每个用例只载入自己需要的旋转夹具。 */
    private fun prepare(fixture: String): VideoAsset {
        val loaded = load(fixture)
        asset = loaded
        compose.runOnUiThread { player.load(loaded) }
        await("播放器未进入 Ready") { player.status.value.state == VideoPlayerStatus.PlaybackState.Ready }
        return loaded
    }

    /**
     * 生产链路几何断言：内容矩形按 [asset] 的显示尺寸（旋转交换后）计算，标记方向与
     * `ffmpeg` 旋转结果一致，内容矩形之外必须是背景色。
     */
    private fun assertPreviewGeometry(case: RotationCase) {
        val rotated = prepare(case.fixture)
        assertEquals("${case.evidence} 旋转角度", case.rotationDegrees, rotated.metadata.rotationDegrees)
        assertEquals("${case.evidence} 显示宽度", case.displayWidth, rotated.metadata.displayWidth)
        assertEquals("${case.evidence} 显示高度", case.displayHeight, rotated.metadata.displayHeight)

        val region = case.region
        val fit = case.fit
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
        compose.runOnUiThread { style = style.copy(videoRegion = region, videoFitMode = fit) }
        compose.waitForIdle()
        compose.runOnUiThread { player.play() }

        val expected = visibleRect(region, fit)
        val view = awaitTextureView()
        awaitViewSize(view, expected)
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val shot = awaitMarkerShot(view, case.evidence)
        val markers = measureOnCanvas(shot, view)
        val overflow = markerPixelsOutside(shot, expected)
        saveShot(shot, "ux02-rotated-${case.evidence}.png")
        val union = unionBounds(markers)
        shot.recycle()

        assertNear("${case.evidence} 内容左边界", expected.left, union.left)
        assertNear("${case.evidence} 内容上边界", expected.top, union.top)
        assertNear("${case.evidence} 内容右边界", expected.right, union.right)
        assertNear("${case.evidence} 内容下边界", expected.bottom, union.bottom)
        assertAbove(markers, case.upper, case.lower, case.evidence)
        val leftMarker = case.left
        val rightMarker = case.right
        if (leftMarker != null && rightMarker != null) {
            assertLeftOf(markers, leftMarker, rightMarker, case.evidence)
        }
        // Crop 组逐标记核对：色带经内容矩形的缩放/平移后必须落在算出的位置上，裁到视口外的不应出现。
        // 只比并集边界无法区分「内容整体错位」与「越界部分被裁掉」，越界方向的用例尤其需要它。
        if (fit == VideoFitMode.Crop) {
            val content = videoContentBounds(
                videoRegionBounds(region, outputSize.width, outputSize.height),
                asset.metadata.displayWidth,
                asset.metadata.displayHeight,
                fit,
            )
            val expectedMarkers = cropMarkerBounds(content, expected)
            expectedMarkers.forEach { (marker, bounds) ->
                assertBounds("${case.evidence} $marker", bounds, requireBounds(markers, marker, case.evidence))
            }
            Marker.entries.filter { it != Marker.Unknown && it !in expectedMarkers }.forEach { marker ->
                assertTrue("${case.evidence}：视口内不应出现 $marker", markers[marker] == null)
            }
        }
        // 内容矩形之外必须是背景蓝，证明视频没有错位铺满整个画布。
        assertEquals("${case.evidence} 内容矩形外应露出背景", outsideSampleCount(expected), 0)
        // 视口之外不能有视频像素：Crop 下内容矩形比视口大，纹理必须被视图轮廓裁掉。
        assertEquals("${case.evidence} 视口外不应出现视频像素", 0, overflow)
        Log.i(
            TAG,
            "${case.evidence} rotation=${case.rotationDegrees} fit=$fit expected=$expected measured=$union " +
                "view=(${location[0]},${location[1]}) ${view.width}x${view.height} " +
                "overflowOutsideWindow=$overflow " +
                "markers=" + markers.entries.joinToString { "${it.key}=${it.value}" },
        )
    }

    /** 把截图存到应用私有目录，便于 `adb exec-out run-as ... cat` 取回。 */
    private fun saveShot(shot: Bitmap, name: String) {
        FileOutputStream(File(context.filesDir, name)).use { out ->
            shot.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    /**
     * 统计画布上落在 [visible] 之外的标记像素数量（每 2 个输出像素采一点）。
     *
     * [measureOnCanvas] 只扫描视图矩形，视口外的溢出因此完全不可见；这里扫描整块画布把它暴露出来。
     * 视口边界按 [EDGE_TOLERANCE_PX] 放宽，避免截图取值与浮点坐标取整带来的 1～2 像素假溢出。
     */
    private fun markerPixelsOutside(shot: Bitmap, visible: PictureBounds): Int {
        val origin = canvasOrigin()
        val scale = physicalPerOutputPx
        var count = 0
        var y = 0
        while (y < outputSize.height) {
            val screenY = (origin.y + y * scale).toInt()
            if (screenY in 0 until shot.height) {
                var x = 0
                while (x < outputSize.width) {
                    val screenX = (origin.x + x * scale).toInt()
                    val inside = x >= visible.left - EDGE_TOLERANCE_PX &&
                        x < visible.left + visible.width + EDGE_TOLERANCE_PX &&
                        y >= visible.top - EDGE_TOLERANCE_PX &&
                        y < visible.top + visible.height + EDGE_TOLERANCE_PX
                    if (!inside && screenX in 0 until shot.width &&
                        classify(shot.getPixel(screenX, screenY)) != Marker.Unknown
                    ) {
                        count++
                    }
                    x += 2
                }
            }
            y += 2
        }
        return count
    }

    /**
     * 一个旋转夹具的期望：旋转后显示尺寸、视频区域、适配方式、画面上/下/左/右四个标记。
     *
     * `Crop` 组的标记位置由 [cropMarkerBounds] 按夹具色带推出，[left] / [right] 为空表示该方向
     * 被裁到视口之外，此时只核对上下标记与逐标记期望。
     */
    private data class RotationCase(
        val fixture: String,
        val evidence: String,
        val rotationDegrees: Int,
        val displayWidth: Int,
        val displayHeight: Int,
        val fit: VideoFitMode,
        val upper: Marker,
        val lower: Marker,
        val region: NormalizedRect = DEFAULT_REGION,
        val left: Marker? = null,
        val right: Marker? = null,
    )

    private fun assertAbove(markers: Map<Marker, Bounds>, upper: Marker, lower: Marker, label: String) {
        val top = requireBounds(markers, upper, label)
        val bottom = requireBounds(markers, lower, label)
        assertTrue("$label：${upper} 应在 ${lower} 上方（${top.centerY} vs ${bottom.centerY}）", top.centerY < bottom.centerY)
    }

    private fun assertLeftOf(markers: Map<Marker, Bounds>, left: Marker, right: Marker, label: String) {
        val l = requireBounds(markers, left, label)
        val r = requireBounds(markers, right, label)
        assertTrue("$label：${left} 应在 ${right} 左侧（${l.centerX} vs ${r.centerX}）", l.centerX < r.centerX)
    }

    private fun requireBounds(markers: Map<Marker, Bounds>, marker: Marker, label: String): Bounds =
        requireNotNull(markers[marker]) { "$label 未出现 ${marker} 标记" }

    private fun unionBounds(markers: Map<Marker, Bounds>): Bounds {
        val present = markers.filterKeys { it != Marker.Unknown }.values
        return Bounds(
            left = present.minOf { it.left },
            top = present.minOf { it.top },
            right = present.maxOf { it.right },
            bottom = present.maxOf { it.bottom },
        )
    }

    /** 视口之外仍须是背景色的采样点数；落在视口内的采样点不参与判定（如区域贴住画布上边时）。 */
    private fun outsideSampleCount(visible: PictureBounds): Int {
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: return 0
        val origin = canvasOrigin()
        val scale = physicalPerOutputPx
        val points = listOf(
            8f to 8f,
            outputSize.width - 8f to 8f,
            8f to outputSize.height - 8f,
            outputSize.width - 8f to outputSize.height - 8f,
            outputSize.width / 2f to 8f,
        ).filter { (x, y) ->
            x < visible.left || x >= visible.left + visible.width ||
                y < visible.top || y >= visible.top + visible.height
        }
        val background = points.count { (x, y) ->
            val screenX = (origin.x + x * scale).toInt()
            val screenY = (origin.y + y * scale).toInt()
            screenX in 0 until shot.width && screenY in 0 until shot.height && isBackground(shot.getPixel(screenX, screenY))
        }
        shot.recycle()
        return points.size - background
    }

    private fun isBackground(pixel: Int): Boolean {
        val distance = abs((pixel shr 16 and 0xFF) - 0) +
            abs((pixel shr 8 and 0xFF) - 0) +
            abs((pixel and 0xFF) - 255)
        return distance <= 72
    }

    private fun assertNear(message: String, expected: Float, actual: Float, tolerance: Float = 3f) {
        assertTrue("$message：期望 ${expected}±$tolerance，实测 $actual", abs(expected - actual) <= tolerance)
    }

    private fun visibleRect(region: NormalizedRect, fit: VideoFitMode): PictureBounds {
        val regionPx = videoRegionBounds(region, outputSize.width, outputSize.height)
        val content = videoContentBounds(regionPx, asset.metadata.displayWidth, asset.metadata.displayHeight, fit)
        val displayed = when (fit) {
            VideoFitMode.Crop -> PictureBounds(
                regionPx.left.toFloat(), regionPx.top.toFloat(), regionPx.width.toFloat(), regionPx.height.toFloat(),
            )
            VideoFitMode.Fit -> content
        }
        val left = displayed.left.coerceAtLeast(0f)
        val top = displayed.top.coerceAtLeast(0f)
        val right = (displayed.left + displayed.width).coerceAtMost(outputSize.width.toFloat())
        val bottom = (displayed.top + displayed.height).coerceAtMost(outputSize.height.toFloat())
        return PictureBounds(left, top, right - left, bottom - top)
    }

    /**
     * `Crop` 组的逐标记期望：把夹具色带从视频坐标按内容矩形的缩放比与原点搬到输出坐标，再裁到视口；
     * 裁空的标记不出现在结果里。只适用于 90° 夹具（显示 960×540）。
     *
     * 色带取自 `region_marks.mp4`：黄 `x∈[0,120)`、青 `x∈[920,960)`（两条全高竖带），
     * 绿 `[120,920)×[0,270)`、红 `[120,920)×[270,540)`。
     */
    private fun cropMarkerBounds(content: PictureBounds, visible: PictureBounds): Map<Marker, PictureBounds> {
        val metadata = asset.metadata
        require(metadata.displayWidth == 960 && metadata.displayHeight == 540) {
            "色带模型只覆盖 90° 夹具（960×540），当前 ${metadata.displayWidth}×${metadata.displayHeight}"
        }
        val scaleX = content.width / 960f
        val scaleY = content.height / 540f
        val bands = mapOf(
            Marker.Yellow to PictureBounds(0f, 0f, 120f, 540f),
            Marker.Cyan to PictureBounds(920f, 0f, 40f, 540f),
            Marker.Green to PictureBounds(120f, 0f, 800f, 270f),
            Marker.Red to PictureBounds(120f, 270f, 800f, 270f),
        )
        return bands.mapValues { (_, band) ->
            val placed = PictureBounds(
                left = content.left + band.left * scaleX,
                top = content.top + band.top * scaleY,
                width = band.width * scaleX,
                height = band.height * scaleY,
            )
            intersect(placed, visible)
        }.filterValues { it.width > 0f && it.height > 0f }
    }

    private fun intersect(a: PictureBounds, b: PictureBounds): PictureBounds {
        val left = maxOf(a.left, b.left)
        val top = maxOf(a.top, b.top)
        val right = minOf(a.left + a.width, b.left + b.width)
        val bottom = minOf(a.top + a.height, b.top + b.height)
        return PictureBounds(left, top, maxOf(right - left, 0f), maxOf(bottom - top, 0f))
    }

    private fun assertBounds(label: String, expected: PictureBounds, actual: Bounds) {
        assertNear("$label 左边界", expected.left, actual.left)
        assertNear("$label 上边界", expected.top, actual.top)
        assertNear("$label 右边界", expected.left + expected.width, actual.right)
        assertNear("$label 下边界", expected.top + expected.height, actual.bottom)
    }

    /** 把视图内每种标记色换算到画布输出坐标。 */
    private fun measureOnCanvas(shot: Bitmap, view: TextureView): Map<Marker, Bounds> {
        val origin = canvasOrigin()
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val scale = physicalPerOutputPx
        val result = mutableMapOf<Marker, Bounds>()
        for (marker in Marker.entries) {
            if (marker == Marker.Unknown) continue
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            for (y in 0 until view.height) {
                val screenY = location[1] + y
                if (screenY !in 0 until shot.height) continue
                for (x in 0 until view.width) {
                    val screenX = location[0] + x
                    if (screenX !in 0 until shot.width) continue
                    if (classify(shot.getPixel(screenX, screenY)) == marker) {
                        if (screenX < minX) minX = screenX
                        if (screenX > maxX) maxX = screenX
                        if (screenY < minY) minY = screenY
                        if (screenY > maxY) maxY = screenY
                    }
                }
            }
            if (maxX != Int.MIN_VALUE) {
                result[marker] = Bounds(
                    left = (minX - origin.x) / scale,
                    top = (minY - origin.y) / scale,
                    right = (maxX + 1 - origin.x) / scale,
                    bottom = (maxY + 1 - origin.y) / scale,
                )
            }
        }
        return result
    }

    /** 直连视图场景：按视图本地坐标测量每种标记色的外接矩形。 */
    private fun measureInView(shot: Bitmap, view: TextureView): Map<Marker, Bounds> {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val result = mutableMapOf<Marker, Bounds>()
        for (marker in Marker.entries) {
            if (marker == Marker.Unknown) continue
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            for (y in 0 until view.height) {
                val screenY = location[1] + y
                for (x in 0 until view.width) {
                    val screenX = location[0] + x
                    if (classify(shot.getPixel(screenX, screenY)) == marker) {
                        if (screenX < minX) minX = screenX
                        if (screenX > maxX) maxX = screenX
                        if (screenY < minY) minY = screenY
                        if (screenY > maxY) maxY = screenY
                    }
                }
            }
            if (maxX != Int.MIN_VALUE) {
                result[marker] = Bounds(
                    left = (minX - location[0]).toFloat(),
                    top = (minY - location[1]).toFloat(),
                    right = (maxX + 1 - location[0]).toFloat(),
                    bottom = (maxY + 1 - location[1]).toFloat(),
                )
            }
        }
        return result
    }

    private data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
    }

    private fun awaitViewSize(view: TextureView, visible: PictureBounds) {
        val width = visible.width * physicalPerOutputPx
        val height = visible.height * physicalPerOutputPx
        await("视口未更新到 ${width}x$height，实际 ${view.width}x${view.height}") {
            abs(view.width - width) <= 1.5f && abs(view.height - height) <= 1.5f
        }
        Thread.sleep(400)
    }

    private fun awaitMarkerShot(view: TextureView, label: String): Bitmap {
        var result: Bitmap? = null
        await("$label 视图内未渲染出视频标记") {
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
        val left = location[0]
        val top = location[1]
        val right = left + view.width
        val bottom = top + view.height
        if (left < 0 || top < 0 || right > screen.width || bottom > screen.height) return false
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                if (classify(screen.getPixel(x, y)) != Marker.Unknown) return true
                x += 4
            }
            y += 4
        }
        return false
    }

    private fun canvasOrigin(): PointF {
        val node = compose.onNodeWithContentDescription(context.getString(R.string.workspace_preview_canvas))
            .fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val content = requireNotNull(compose.activity.window.decorView.findViewById<ViewGroup>(android.R.id.content))
        val location = IntArray(2)
        content.getChildAt(0).getLocationOnScreen(location)
        return PointF(location[0] + bounds.left, location[1] + bounds.top)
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

    private enum class Marker(val rgb: Int) {
        Red(0xFFFF0000.toInt()),
        Green(0xFF00FF00.toInt()),
        Yellow(0xFFFFFF00.toInt()),
        Cyan(0xFF00FFFF.toInt()),
        Unknown(0),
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

    private fun attachSurface(widthPx: Int, heightPx: Int): TextureView {
        lateinit var view: TextureView
        onMain {
            view = TextureView(compose.activity).apply {
                layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
            }
            compose.activity.addContentView(view, view.layoutParams)
        }
        await("输出面未完成布局") { view.width == widthPx && view.height == heightPx }
        return view
    }

    private fun removeSurface(view: TextureView) {
        val parent = requireNotNull(view.parent as? ViewGroup) { "输出面不在窗口里" }
        onMain { parent.removeView(view) }
    }

    private fun <T> onMain(block: () -> T): T {
        val holder = arrayOfNulls<Any?>(1)
        compose.runOnUiThread { holder[0] = block() }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }

    private fun await(message: String, timeoutMs: Long = 15_000L, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(50L)
        }
        org.junit.Assert.fail("$message（超时 ${timeoutMs}ms）")
    }

    private companion object {
        const val TAG = "Ux02RotatedPreview"

        /** 视口外溢出判定放宽的输出像素数，吸收截图取值与浮点坐标取整误差。 */
        const val EDGE_TOLERANCE_PX = 2f

        /** 完全落在画布内的视频区域：左右各留 25%、上下各留 10%。 */
        val DEFAULT_REGION = NormalizedRect(0.25f, 0.1f, 0.75f, 0.9f)

        /**
         * 编码画面为 540×960（上黄 / 下青 / 左红 / 右绿）。各角度旋转后的方向已用
         * `ffmpeg` 滤镜（transpose=2 / hflip+vflip / transpose=1）交叉验证。
         */
        val ROTATED_90 = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "fit",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Fit,
            upper = Marker.Green,
            lower = Marker.Red,
            left = Marker.Yellow,
            right = Marker.Cyan,
        )

        /**
         * 同夹具 + Crop：显示尺寸横向放大到 1024×576，左右两条色带被视图裁掉，
         * 验证「旋转交换宽高」流入 `Crop` 后的裁剪行为（`Fit` 组验证的是留边）。
         */
        val ROTATED_90_CROP = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "crop",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Crop,
            upper = Marker.Green,
            lower = Marker.Red,
        )

        /**
         * 同夹具 + Crop + 区域左侧越出画布：区域 960×540（1:1，不做缩放），左边界 -160。
         * 视口收窄为「区域 ∩ 画布」= (0,90,800,540)，越出的左侧 160 像素（黄带）应被裁掉，
         * 右侧青带仍在画布内可见，画布 800..1280 露出背景。
         */
        val ROTATED_90_CROP_OVERFLOW_LEFT = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "crop-overflow-left",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Crop,
            upper = Marker.Green,
            lower = Marker.Red,
            region = NormalizedRect(-0.125f, 0.125f, 0.625f, 0.875f),
            left = Marker.Yellow,
        )

        /**
         * 区域右侧越出画布：区域 (480,90)-(1440,630)，视口 (480,90)-(1280,630)。
         * 黄带照常出现在视口左端（480..600），青带（1400..1440）落在画布外不可见。
         */
        val ROTATED_90_CROP_OVERFLOW_RIGHT = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "crop-overflow-right",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Crop,
            upper = Marker.Green,
            lower = Marker.Red,
            region = NormalizedRect(0.375f, 0.125f, 1.125f, 0.875f),
            left = Marker.Yellow,
        )

        /**
         * 区域上侧越出画布：区域 (160,-90)-(1120,450)，视口 (160,0)-(1120,450)。
         * 视频顶部 90 像素被裁掉，四条色带仍在视口内：绿带只剩 0..180（原本 270 高），
         * 这是「裁掉越界内容」与「内容整体下移」唯一可区分的证据。
         */
        val ROTATED_90_CROP_OVERFLOW_TOP = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "crop-overflow-top",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Crop,
            upper = Marker.Green,
            lower = Marker.Red,
            region = NormalizedRect(0.125f, -0.125f, 0.875f, 0.625f),
            left = Marker.Yellow,
            right = Marker.Cyan,
        )

        /**
         * 区域下侧越出画布：区域 (160,270)-(1120,810)，视口 (160,270)-(1120,720)。
         * 视频底部 90 像素被裁掉，红带只剩 540..720（原本 270 高）。
         */
        val ROTATED_90_CROP_OVERFLOW_BOTTOM = RotationCase(
            fixture = "region_marks_rotated.mp4",
            evidence = "crop-overflow-bottom",
            rotationDegrees = 270,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Crop,
            upper = Marker.Green,
            lower = Marker.Red,
            region = NormalizedRect(0.125f, 0.375f, 0.875f, 1.125f),
            left = Marker.Yellow,
            right = Marker.Cyan,
        )

        /** 180° 不交换宽高，画面整体翻转：青顶 / 黄底 / 绿左 / 红右。 */
        val ROTATED_180 = RotationCase(
            fixture = "region_marks_rotated_180.mp4",
            evidence = "fit-180",
            rotationDegrees = 180,
            displayWidth = 540,
            displayHeight = 960,
            fit = VideoFitMode.Fit,
            upper = Marker.Cyan,
            lower = Marker.Yellow,
            left = Marker.Green,
            right = Marker.Red,
        )

        /** 270° 与 90° 一样交换宽高，但方向相反：红顶 / 绿底 / 青左 / 黄右。 */
        val ROTATED_270 = RotationCase(
            fixture = "region_marks_rotated_270.mp4",
            evidence = "fit-270",
            rotationDegrees = 90,
            displayWidth = 960,
            displayHeight = 540,
            fit = VideoFitMode.Fit,
            upper = Marker.Red,
            lower = Marker.Green,
            left = Marker.Cyan,
            right = Marker.Yellow,
        )
    }
}
