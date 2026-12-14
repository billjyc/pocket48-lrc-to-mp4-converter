package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-02-Patch-3 identity 基线：把 `region_marks.mp4`（540×960，左红右绿上黄下青）渲染到
 * 不同宽高比的固定尺寸 TextureView，`setTransform(Matrix())`（identity）后抓设备截图，
 * 记录视图实测/布局尺寸、`getTransform()` 矩阵、Media3 `VideoFormat` 与视频标记像素边界。
 *
 * 目的：确认 identity 下视频是「按视图尺寸拉伸铺满」还是「等比留边（letterbox）」，为
 * Matrix 基础坐标系修正是否成立提供真实像素证据。结果写入 `filesDir/ux02-identity-baseline.json`。
 */
@RunWith(AndroidJUnit4::class)
class Ux02IdentityBaselineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "ux02-identity-${UUID.randomUUID()}")
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var player: ExoVideoPlayer

    @Before
    fun setUp() {
        directory.mkdirs()
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        onMain { player = ExoVideoPlayer(context) }
    }

    @After
    fun tearDown() {
        onMain { player.release() }
        scenario.close()
        directory.deleteRecursively()
    }

    @Test
    fun recordsIdentityBaselineForWideAndNarrowViews() {
        val asset = load("region_marks.mp4")
        onMain { player.load(asset) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }

        val results = JSONArray()
        // 宽视图（16:9）与窄视图（≈C 组比例）：两者宽高比都偏离视频 9:16，能区分「拉伸铺满」与「等比留边」。
        for ((label, widthPx, heightPx) in listOf(
            Triple("wide-640x360", 640, 360),
            Triple("narrow-100x421", 100, 421),
        )) {
            val surface = attachSurface(widthPx, heightPx)
            onMain {
                player.attachSurface(surface)
                player.play()
                surface.setTransform(Matrix())
            }
            val json = measure(surface, label)
            Log.i(TAG, "identity[$label] $json")
            results.put(json)
            removeSurface(surface)
            onMain { player.detachSurface() }
        }

        val out = File(context.filesDir, "ux02-identity-baseline.json")
        out.writeText(results.toString(2))
        Log.i(TAG, "identity baseline written to ${out.absolutePath}")
    }

    private fun measure(surface: TextureView, label: String): JSONObject {
        // 轮询截图直到视图内出现视频标记色，再把这张图作为测量基线。
        val shot = awaitMarkerShot(surface, label)
        val bounds = markerBounds(shot, surface)
        val location = IntArray(2)
        onMain { surface.getLocationOnScreen(location) }

        val matrix = surface.getTransform(null)
        val matrixValues = FloatArray(9)
        matrix.getValues(matrixValues)

        val videoFormat = onMain { player.currentVideoFormat() }

        FileOutputStream(File(context.filesDir, "ux02-identity-$label.png")).use { out ->
            shot.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        shot.recycle()

        val json = JSONObject()
            .put("group", label)
            .put("viewMeasuredWidth", surface.width)
            .put("viewMeasuredHeight", surface.height)
            .put("viewLayoutWidth", (surface.layoutParams as ViewGroup.LayoutParams).width)
            .put("viewLayoutHeight", (surface.layoutParams as ViewGroup.LayoutParams).height)
            .put("viewOnScreenX", location[0])
            .put("viewOnScreenY", location[1])
            .put("matrix", JSONArray(matrixValues.toList()))
            .put(
                "videoFormat",
                JSONObject()
                    .put("width", videoFormat?.width ?: -1)
                    .put("height", videoFormat?.height ?: -1)
                    .put("rotationDegrees", videoFormat?.rotationDegrees ?: -1)
                    .put("pixelWidthHeightRatio", (videoFormat?.pixelWidthHeightRatio ?: Float.NaN).toDouble()),
            )
            .put(
                "markerBoundsView",
                bounds?.let { JSONArray(listOf(it[0], it[1], it[2], it[3])) } ?: JSONObject.NULL,
            )
        return json
    }

    /** 反复截图直到视图内出现至少一个标记色像素，返回该截图。 */
    private fun awaitMarkerShot(surface: TextureView, label: String): Bitmap {
        var shot: Bitmap? = null
        await("$label 视图未绘制出视频标记") {
            val current = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
            val found = hasMarker(current, surface)
            if (found) {
                shot = current
            } else {
                current.recycle()
            }
            found
        }
        return requireNotNull(shot)
    }

    private fun hasMarker(screen: Bitmap, surface: TextureView): Boolean {
        val location = IntArray(2)
        onMain { surface.getLocationOnScreen(location) }
        val left = location[0]
        val top = location[1]
        val right = left + surface.width
        val bottom = top + surface.height
        if (left < 0 || top < 0 || right > screen.width || bottom > screen.height) return false
        val step = 4
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                if (classify(screen.getPixel(x, y)) != Marker.Unknown) return true
                x += step
            }
            y += step
        }
        return false
    }

    /** 返回视图内标记像素的最小外接矩形 [left, top, right, bottom]（视图本地坐标，含右/下边界）。 */
    private fun markerBounds(screen: Bitmap, surface: TextureView): IntArray? {
        val location = IntArray(2)
        onMain { surface.getLocationOnScreen(location) }
        val viewLeft = location[0]
        val viewTop = location[1]
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        val step = 2
        var y = viewTop
        while (y < viewTop + surface.height) {
            var x = viewLeft
            while (x < viewLeft + surface.width) {
                if (classify(screen.getPixel(x, y)) != Marker.Unknown) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }
        if (minX == Int.MAX_VALUE) return null
        return intArrayOf(minX - viewLeft, minY - viewTop, maxX - viewLeft, maxY - viewTop)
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
        val activity = requireNotNull(activityOf(scenario)) { "测试宿主 Activity 不可用" }
        lateinit var view: TextureView
        onMain {
            view = TextureView(activity).apply {
                layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
            }
            activity.addContentView(view, view.layoutParams)
        }
        await("输出面未完成布局") { view.width == widthPx && view.height == heightPx }
        return view
    }

    private fun removeSurface(view: TextureView) {
        val parent = requireNotNull(view.parent as? ViewGroup) { "输出面不在窗口里" }
        onMain { parent.removeView(view) }
    }

    private fun activityOf(scenario: ActivityScenario<ComponentActivity>): ComponentActivity? {
        var activity: ComponentActivity? = null
        scenario.onActivity { activity = it }
        return activity
    }

    private fun <T> onMain(block: () -> T): T {
        val holder = arrayOfNulls<Any?>(1)
        instrumentation.runOnMainSync { holder[0] = block() }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }

    private fun awaitStatus(message: String, predicate: (VideoPlayerStatus) -> Boolean) {
        await("$message，最终状态 ${player.status.value}") { predicate(player.status.value) }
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
        const val TAG = "Ux02IdentityBaseline"
    }
}
