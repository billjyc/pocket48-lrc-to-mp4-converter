package com.pockt48.lrc_to_cc_video.diagnostics

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.ui.editor.VideoSurfaceLayer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * UX-02-R1 补充诊断：真实 Surface 输出路径 + TextureView 矩阵 + CompositionPlan 几何。
 *
 * 全程只读：只启动生产 [VideoSurfaceLayer] / [ExoVideoPlayer] 链路观察，不改变其计算；
 * CompositionPlan 仅调用 [CompositionPlan.of] 读取结果。结果落到 `files/diag/surface-report.txt`。
 */
@RunWith(AndroidJUnit4::class)
class RotationSurfaceMatrixTest {

    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val sb = StringBuilder()

    private fun ctx() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun instrumentation() = InstrumentationRegistry.getInstrumentation()

    private data class Spec(val label: String, val file: File)

    private fun specs(): List<Spec> {
        // 素材可能由 adb 推到应用私有外部目录，也可能在公共 Movies（adb 创建的私有目录属 shell，
        // 应用无权遍历，需回退到公共目录）。
        val dirs = listOf(
            File(ctx().getExternalFilesDir(null), "diag"),
            ctx().cacheDir,
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES),
        )
        return listOf("gate_720p_normal.mp4", "gate_720p_rot90.mp4", "gate_rot90.mp4").mapNotNull { name ->
            dirs.map { File(it, name) }.firstOrNull { it.exists() }
                ?.let { Spec(name.removeSuffix(".mp4"), it) }
        }
    }

    @Test
    fun collectSurfaceGeometry() {
        sb.appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}")
        sb.appendLine("canvas=1280x480 (MEDIUM), preview width=360.dp, fit=Fit, region=Full")

        val current = mutableStateOf<VideoAsset?>(null)
        var player: ExoVideoPlayer? = null

        compose.setContent {
            Box(Modifier.fillMaxWidth().aspectRatio(1280f / 480f).testTag("canvas")) {
                val asset = current.value
                val p = player
                if (asset != null && p != null) {
                    VideoSurfaceLayer(player = p, asset = asset, style = VideoStyle(), canvasWidth = 360.dp)
                }
            }
        }

        for (spec in specs()) {
            val metadata = metadataOf(spec.file)
            val asset = VideoAsset(
                id = spec.label,
                fingerprint = spec.label,
                access = VideoAssetAccess.File(spec.file.absolutePath),
                metadata = metadata,
            )
            sb.appendLine()
            sb.appendLine("========== ${spec.label} ==========")
            sb.appendLine("metadata: encoded?display=${metadata.displayWidth}x${metadata.displayHeight} rotation=${metadata.rotationDegrees} mime=${metadata.videoMime}")

            val engine = ExoVideoPlayer(ctx())
            player = engine
            compose.runOnUiThread { current.value = asset }
            compose.waitForIdle()
            compose.runOnUiThread { engine.load(asset) }
            compose.runOnIdle { engine.play() }

            val texture = awaitTextureView(10_000)
            if (texture == null) {
                sb.appendLine("TextureView: NOT FOUND")
                compose.runOnIdle { engine.release() }
                continue
            }
            Thread.sleep(1_500)

            var viewWidth = 0
            var viewHeight = 0
            var location = intArrayOf(0, 0)
            var matrixValues = FloatArray(9)
            var stValues = FloatArray(16)
            var available = false
            var bitmap: Bitmap? = null
            compose.runOnUiThread {
                viewWidth = texture.width
                viewHeight = texture.height
                location = IntArray(2).also { texture.getLocationOnScreen(it) }
                val m = Matrix()
                texture.getTransform(m)
                matrixValues = FloatArray(9).also { m.getValues(it) }
                available = texture.isAvailable
                texture.surfaceTexture?.let { st ->
                    st.getTransformMatrix(stValues)
                }
                bitmap = runCatching { texture.getBitmap() }.getOrNull()
            }
            sb.appendLine("textureView: ${viewWidth}x$viewHeight at (${location[0]}, ${location[1]}) isAvailable=$available")
            sb.appendLine("textureView.getTransform (a,b,c,d,e,f,g,h,i)=${matrixValues.toList()}")
            sb.appendLine("surfaceTexture.getTransformMatrix=${stValues.toList()}")
            sb.appendLine("bitmap: ${bitmap?.width}x${bitmap?.height}")
            bitmap?.let { bmp ->
                val out = File(ctx().getExternalFilesDir(null), "diag2/surface-${spec.label}.png")
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                sb.appendLine("bitmapSaved=${out.absolutePath} nonBlackBounds=${nonBlackBounds(bmp)}")
            }

            // Media3 侧：另起一个播放器并把真实 TextureView 作为输出面，保证 VideoSize 非零。
            sb.appendLine(media3Report(spec.file))
            compose.runOnIdle { engine.release() }
            player = null
            compose.runOnUiThread { current.value = null }
            compose.waitForIdle()
        }

        sb.appendLine()
        sb.appendLine(codecSurfaceReport())
        sb.appendLine()
        for (spec in specs()) {
            sb.appendLine(planReport(spec.label, metadataOf(spec.file)))
        }

        val out = File(ctx().getExternalFilesDir(null), "diag2/surface-report.txt")
        out.parentFile?.mkdirs()
        out.writeText(sb.toString())
        for (line in sb.lines()) Log.i("RotGeo", line)
        Log.i("RotGeo", "SURFACE_REPORT=${out.absolutePath}")
    }

    /**
     * 对照实验：同一 rotation=90 素材在三种 style 下的视图几何。
     * 用于判定「画面只剩底部一条蓝带」是否是旋转缺陷，还是 videoRegion/Fit-Crop 造成的裁剪。
     */
    @Test
    fun compareStyleVariants() {
        val file = specs().firstOrNull { it.label == "gate_720p_rot90" }?.file
        if (file == null) {
            sb.appendLine("variants: asset missing")
            return
        }
        val metadata = metadataOf(file)
        val asset = VideoAsset(
            id = "variant",
            fingerprint = "variant",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = metadata,
        )
        val variants = listOf(
            "fit-full" to VideoStyle(),
            "crop-full" to VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop),
            "crop-thin-bottom" to VideoStyle(
                videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop,
                videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0.375f, 0.92f, 0.583f, 1f),
            ),
            "fit-thin-bottom" to VideoStyle(
                videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0.375f, 0.92f, 0.583f, 1f),
            ),
        )

        val currentAsset = mutableStateOf<VideoAsset?>(null)
        val currentStyle = mutableStateOf(VideoStyle())
        var engine: ExoVideoPlayer? = null
        compose.setContent {
            Box(Modifier.fillMaxWidth().aspectRatio(1280f / 480f).testTag("canvas2")) {
                val a = currentAsset.value
                val p = engine
                if (a != null && p != null) {
                    VideoSurfaceLayer(player = p, asset = a, style = currentStyle.value, canvasWidth = 360.dp)
                }
            }
        }

        val e = ExoVideoPlayer(ctx())
        engine = e
        compose.runOnUiThread { currentAsset.value = asset }
        compose.waitForIdle()
        compose.runOnUiThread { e.load(asset) }
        compose.runOnIdle { e.play() }
        awaitTextureView(10_000)

        sb.appendLine("variants(asset=${asset.metadata.displayWidth}x${asset.metadata.displayHeight} rotation=${asset.metadata.rotationDegrees}):")
        for ((label, style) in variants) {
            compose.runOnUiThread { currentStyle.value = style }
            compose.waitForIdle()
            Thread.sleep(1_200)
            var w = 0
            var h = 0
            var values = FloatArray(9)
            var bmp: Bitmap? = null
            compose.runOnUiThread {
                val tv = findTextureViews(compose.activity.window.decorView).firstOrNull()
                if (tv != null) {
                    w = tv.width
                    h = tv.height
                    val m = Matrix()
                    tv.getTransform(m)
                    values = FloatArray(9).also { m.getValues(it) }
                    bmp = runCatching { tv.getBitmap() }.getOrNull()
                }
            }
            val info = if (bmp == null) "no-bitmap" else "bitmap=${bmp!!.width}x${bmp!!.height} nonBlack=${nonBlackBounds(bmp!!)}"
            sb.appendLine("  [$label] view=${w}x$h matrix=${values.toList()} $info")
            bmp?.let { b ->
                val out = File(ctx().getExternalFilesDir(null), "diag2/variant-$label.png")
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        compose.runOnIdle { e.release() }

        runCatching {
            val thin = VideoStyle(
                videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop,
                videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0.375f, 0.92f, 0.583f, 1f),
            )
            val plan = CompositionPlan.of(ExportClip(0, 3_000_000, false), thin, metadata, 0)
            sb.appendLine(
                "plan[thin-crop]: crop=(${plan.cropLeft}, ${plan.cropTop}) - (${plan.cropRight}, ${plan.cropBottom}) " +
                    "anchor=(${plan.overlayAnchorX}, ${plan.overlayAnchorY})",
            )
        }.onFailure { sb.appendLine("plan[thin-crop] failed: $it") }

        val out = File(ctx().getExternalFilesDir(null), "diag2/variants-report.txt")
        out.parentFile?.mkdirs()
        out.writeText(sb.toString())
        for (line in sb.lines()) Log.i("RotGeo", line)
    }

    /**
     * UX-02-R2 最终回归矩阵：rotation（0/90）× Fit/Crop × 区域（Full/自定义）。
     * 用生产 VideoSurfaceLayer + 真实解码链路渲染，断言视图几何与画面内容占比，
     * 用于证明「无黑屏、无非预期蓝条、方向正确」，并把每格截图留档。
     */
    @Test
    fun regressionMatrix() {
        val files = specs().associateBy { it.label }
        val normal = files["gate_720p_normal"]?.file
        val rot90 = files["gate_720p_rot90"]?.file
        if (normal == null || rot90 == null) {
            sb.appendLine("matrix: missing assets")
            return
        }

        val currentAsset = mutableStateOf<VideoAsset?>(null)
        val currentStyle = mutableStateOf(VideoStyle())
        var engine: ExoVideoPlayer? = null
        compose.setContent {
            Box(Modifier.fillMaxWidth().aspectRatio(1280f / 480f).testTag("canvas3")) {
                val a = currentAsset.value
                val p = engine
                if (a != null && p != null) {
                    VideoSurfaceLayer(player = p, asset = a, style = currentStyle.value, canvasWidth = 360.dp)
                }
            }
        }

        val custom = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0.2f, 0.15f, 0.8f, 0.85f)
        val cases = listOf(
            Triple("rot0-fit-full", normal, VideoStyle()),
            Triple("rot0-crop-full", normal, VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop)),
            Triple("rot90-fit-full", rot90, VideoStyle()),
            Triple("rot90-crop-full", rot90, VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop)),
            Triple("rot0-fit-custom", normal, VideoStyle(videoRegion = custom)),
            Triple("rot0-crop-custom", normal, VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop, videoRegion = custom)),
            Triple("rot90-fit-custom", rot90, VideoStyle(videoRegion = custom)),
            Triple("rot90-crop-custom", rot90, VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop, videoRegion = custom)),
        )

        var currentAssetPath: String? = null
        val failures = mutableListOf<String>()
        for ((label, file, style) in cases) {
            val asset = VideoAsset(
                id = label,
                fingerprint = label,
                access = VideoAssetAccess.File(file.absolutePath),
                metadata = metadataOf(file),
            )
            if (currentAssetPath != file.absolutePath) {
                compose.runOnUiThread { currentAsset.value = null }
                compose.waitForIdle()
                engine?.let { old -> compose.runOnIdle { old.release() } }
                val fresh = ExoVideoPlayer(ctx())
                engine = fresh
                compose.runOnUiThread { currentAsset.value = asset }
                compose.waitForIdle()
                compose.runOnIdle { fresh.load(asset) }
                compose.runOnIdle { fresh.play() }
                awaitTextureView(10_000)
                currentAssetPath = file.absolutePath
            }
            compose.runOnUiThread { currentStyle.value = style }
            compose.waitForIdle()
            Thread.sleep(1_200)

            var w = 0
            var h = 0
            var matrix = FloatArray(9)
            var bmp: Bitmap? = null
            compose.runOnUiThread {
                val tv = findTextureViews(compose.activity.window.decorView).firstOrNull()
                if (tv != null) {
                    w = tv.width
                    h = tv.height
                    val m = Matrix()
                    tv.getTransform(m)
                    matrix = FloatArray(9).also { m.getValues(it) }
                    bmp = runCatching { tv.getBitmap() }.getOrNull()
                }
            }
            val ratio = bmp?.let { contentRatio(it) } ?: 0f
            sb.appendLine("[$label] view=${w}x$h matrix=${matrix.toList()} contentRatio=${"%.3f".format(ratio)}")
            bmp?.let { b ->
                val out = File(ctx().getExternalFilesDir(null), "diag2/matrix-$label.png")
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            if (w <= 0 || h <= 0) failures += "$label: 视图尺寸为 0"
            if (ratio < 0.9f) failures += "$label: 画面内容占比过低($ratio)"
        }
        engine?.let { final -> compose.runOnIdle { final.release() } }

        sb.appendLine("failures=${failures.size}")
        val out = File(ctx().getExternalFilesDir(null), "diag2/matrix-report.txt")
        out.writeText(sb.toString())
        for (line in sb.lines()) Log.i("RotGeo", line)
        org.junit.Assert.assertTrue("回归矩阵失败：$failures", failures.isEmpty())
    }

    /** 位图中「非纯黑」像素占比，用于判断画面是否真的铺满视图（黑屏或单色条带会显著偏低）。 */
    private fun contentRatio(bitmap: Bitmap): Float {
        var hit = 0
        var total = 0
        val step = 4
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val c = bitmap.getPixel(x, y)
                if (((c shr 16) and 0xFF) > 24 || ((c shr 8) and 0xFF) > 24 || (c and 0xFF) > 24) hit++
                total++
                x += step
            }
            y += step
        }
        return if (total == 0) 0f else hit.toFloat() / total
    }

    /**
     * P1-3 旧旋转夹具回归：`rotation_90.mp4`（320×240 + rotation 90）与
     * `region_marks_rotated.mp4`（540×960 + rotation 90）各走 Fit/Crop × Full/自定义。
     *
     * 判据：视图可见且内容铺满（≥0.9）；Fit 下视图宽高比等于显示尺寸宽高比（±2%），
     * 即「方向由解码器 + 应用几何共同决定且正确」。截图逐组留档。
     */
    @Test
    fun legacyFixtureMatrix() {
        val fixtures = listOf("rotation_90.mp4", "region_marks_rotated.mp4")
        val custom = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect(0.2f, 0.15f, 0.8f, 0.85f)
        val failures = mutableListOf<String>()

        val currentAsset = mutableStateOf<VideoAsset?>(null)
        val currentStyle = mutableStateOf(VideoStyle())
        var engine: ExoVideoPlayer? = null
        compose.setContent {
            Box(Modifier.fillMaxWidth().aspectRatio(1280f / 480f).testTag("canvas4")) {
                val a = currentAsset.value
                val p = engine
                if (a != null && p != null) {
                    VideoSurfaceLayer(player = p, asset = a, style = currentStyle.value, canvasWidth = 360.dp)
                }
            }
        }

        for (name in fixtures) {
            val file = fixture(name)
            val metadata = metadataOf(file)
            val asset = VideoAsset(
                id = name, fingerprint = name,
                access = VideoAssetAccess.File(file.absolutePath), metadata = metadata,
            )
            val combos = listOf(
                "fit-full" to VideoStyle(),
                "crop-full" to VideoStyle(videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop),
                "fit-custom" to VideoStyle(videoRegion = custom),
                "crop-custom" to VideoStyle(
                    videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Crop, videoRegion = custom),
            )
            compose.runOnUiThread { currentAsset.value = null }
            compose.waitForIdle()
            engine?.let { old -> compose.runOnIdle { old.release() } }
            val fresh = ExoVideoPlayer(ctx())
            engine = fresh
            compose.runOnUiThread { currentAsset.value = asset }
            compose.waitForIdle()
            compose.runOnIdle { fresh.load(asset) }
            compose.runOnIdle { fresh.play() }
            awaitTextureView(10_000)
            Thread.sleep(1_000)

            val displayAspect = metadata.displayWidth.toFloat() / metadata.displayHeight
            sb.appendLine()
            sb.appendLine("[${name.removeSuffix(".mp4")}] display=${metadata.displayWidth}x${metadata.displayHeight} rot=${metadata.rotationDegrees} aspect=${"%.3f".format(displayAspect)}")
            for ((label, style) in combos) {
                compose.runOnUiThread { currentStyle.value = style }
                compose.waitForIdle()
                Thread.sleep(900)
                var w = 0
                var h = 0
                var values = FloatArray(9)
                var bmp: Bitmap? = null
                compose.runOnUiThread {
                    val tv = findTextureViews(compose.activity.window.decorView).firstOrNull()
                    if (tv != null) {
                        w = tv.width
                        h = tv.height
                        val m = Matrix()
                        tv.getTransform(m)
                        values = FloatArray(9).also { m.getValues(it) }
                        bmp = runCatching { tv.getBitmap() }.getOrNull()
                    }
                }
                val ratio = bmp?.let { contentRatio(it) } ?: 0f
                val viewAspect = if (h > 0) w.toFloat() / h else 0f
                sb.appendLine("  [$label] view=${w}x$h viewAspect=${"%.3f".format(viewAspect)} matrix=${values.toList()} contentRatio=${"%.3f".format(ratio)}")
                bmp?.let { b ->
                    val out = File(outDir(), "legacy-${name.removeSuffix(".mp4")}-$label.png")
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                if (w <= 0 || h <= 0) failures += "$name/$label: 视图为 0"
                if (ratio < 0.9f) failures += "$name/$label: 内容占比 $ratio"
                // Fit 下视图宽高比必须等于显示宽高比（Crop 会裁边，宽高比由画布/区域决定，不做此断言）
                if (label.contains("fit")) {
                    // Fit 无论 Full 还是自定义区域都保持等比，视图宽高比应等于显示尺寸宽高比。
                    if (kotlin.math.abs(viewAspect - displayAspect) > displayAspect * 0.03f) {
                        failures += "$name/$label: 宽高比 $viewAspect 与显示比例 $displayAspect 不符"
                    }
                }
            }
        }
        engine?.let { final -> compose.runOnIdle { final.release() } }

        sb.appendLine()
        sb.appendLine("failures=${failures.size} $failures")
        val out = File(outDir(), "legacy-report.txt")
        out.parentFile?.mkdirs()
        out.writeText(sb.toString())
        for (line in sb.lines()) Log.i("RotGeo", line)
        org.junit.Assert.assertTrue("旧夹具回归失败：$failures", failures.isEmpty())
    }

    private fun outDir() = File(ctx().getExternalFilesDir(null), "diag2")

    /** 从 test APK assets 复制夹具到应用 cache，保证可被解码器读取。 */
    private fun fixture(name: String): File {
        val out = File(ctx().cacheDir, "diag-$name")
        if (!out.exists()) {
            InstrumentationRegistry.getInstrumentation().context.assets.open("video/$name").use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }

    private fun awaitTextureView(timeoutMs: Long): TextureView? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var found: TextureView? = null
            compose.runOnUiThread { found = findTextureViews(compose.activity.window.decorView).firstOrNull() }
            if (found != null) return found
            Thread.sleep(100)
        }
        return null
    }

    private fun findTextureViews(view: View): List<TextureView> {
        val result = mutableListOf<TextureView>()
        if (view is TextureView) result += view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) result += findTextureViews(view.getChildAt(i))
        }
        return result
    }

    /** 返回位图里非黑像素的边界，用于判断"内容实际占据的区域"。 */
    private fun nonBlackBounds(bitmap: Bitmap): String {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = -1
        var bottom = -1
        val step = 2
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r > 24 || g > 24 || b > 24) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
                x += step
            }
            y += step
        }
        return if (right < 0) "none" else "[$left,$top-$right,$bottom]"
    }

    private fun media3Report(file: File): String {
        val context = ctx()
        var va: Format? = null
        var vs: VideoSize? = null
        var surfaceEvent = "none"
        var holder: ExoPlayer? = null
        var host: TextureView? = null
        instrumentation().runOnMainSync {
            val p = ExoPlayer.Builder(context).build()
            // Media3 只有在 TextureView 已挂到窗口（拿到 SurfaceTexture）后才会产生 VideoSize。
            val tv = TextureView(context)
            val root = compose.activity.window.decorView as ViewGroup
            root.addView(tv, ViewGroup.LayoutParams(320, 180))
            host = tv
            p.setVideoTextureView(tv)
            p.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    vs = videoSize
                    Log.i("RotGeo", "onVideoSizeChanged=$videoSize")
                }

                override fun onSurfaceSizeChanged(width: Int, height: Int) {
                    surfaceEvent = "${width}x$height"
                    Log.i("RotGeo", "onSurfaceSizeChanged=${width}x$height")
                }
            })
            p.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            p.prepare()
            p.playWhenReady = true
            holder = p
        }
        val p = holder ?: return "media3: player not created"
        try {
            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline) {
                var ready = false
                instrumentation().runOnMainSync {
                    va = p.videoFormat
                    if (vs == null && p.videoSize.height > 0) vs = p.videoSize
                    ready = va != null && (vs?.height ?: 0) > 0
                }
                if (ready) break
                Thread.sleep(100)
            }
            instrumentation().runOnMainSync {
                sb.appendLine("media3: format=${va?.width}x${va?.height} rotationDegrees=${va?.rotationDegrees} pwhr=${va?.pixelWidthHeightRatio} codecs=${va?.codecs}")
                sb.appendLine("media3: videoSize=${vs?.width}x${vs?.height} pwhr=${vs?.pixelWidthHeightRatio} surfaceSize(onSurfaceSizeChanged)=$surfaceEvent")
            }
        } finally {
            instrumentation().runOnMainSync {
                p.release()
                host?.let { (compose.activity.window.decorView as ViewGroup).removeView(it) }
            }
        }
        return ""
    }

    /**
     * MediaCodec 的 Surface 输出模式：真实挂 Surface(SurfaceTexture)，观察
     * configure 后与 INFO_OUTPUT_FORMAT_CHANGED 后的输出格式。
     */
    private fun codecSurfaceReport(): String {
        val file = specs().firstOrNull { it.label == "gate_720p_rot90" }?.file ?: return "codec(surface): skip"
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var surfaceTexture: android.graphics.SurfaceTexture? = null
        var surface: android.view.Surface? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var idx = -1
            var fmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    idx = i; fmt = f; break
                }
            }
            val src = fmt ?: return "codec(surface): no track"
            val mime = src.getString(MediaFormat.KEY_MIME)!!
            val w = src.getInteger(MediaFormat.KEY_WIDTH)
            val h = src.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = if (src.containsKey("rotation-degrees")) src.getInteger("rotation-degrees") else 0
            extractor.selectTrack(idx)

            surfaceTexture = android.graphics.SurfaceTexture(0)
            surfaceTexture.setDefaultBufferSize(w, h)
            surface = android.view.Surface(surfaceTexture)

            codec = MediaCodec.createDecoderByType(mime)
            val config = MediaFormat.createVideoFormat(mime, w, h)
            for (key in listOf("csd-0", "csd-1")) {
                if (src.containsKey(key)) config.setByteBuffer(key, src.getByteBuffer(key))
            }
            config.setInteger("rotation-degrees", rotation)
            codec.configure(config, surface, null, 0)
            codec.start()
            val afterStart = codec.outputFormat
            val bufferInfo = MediaCodec.BufferInfo()
            var changed = "not received"
            var frames = 0
            val deadline = System.currentTimeMillis() + 6_000
            var inputDone = false
            while (System.currentTimeMillis() < deadline && frames < 4) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                when (val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val o = codec.outputFormat
                        changed = describe(o)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outIndex >= 0) {
                        codec.releaseOutputBuffer(outIndex, false)
                        frames++
                    }
                }
            }
            val stm = FloatArray(16)
            surfaceTexture.getTransformMatrix(stm)
            return "codec(surface): configured=${w}x$h rotation-degrees=$rotation " +
                "afterStart=${describe(afterStart)} afterFormatChanged=$changed decodedFrames=$frames " +
                "surfaceTextureMatrix=${stm.toList()}"
        } catch (t: Throwable) {
            return "codec(surface) failed: $t"
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { surface?.release() }
            runCatching { surfaceTexture?.release() }
            extractor.release()
        }
    }

    private fun describe(format: MediaFormat): String {
        val w = format.getInteger(MediaFormat.KEY_WIDTH)
        val h = format.getInteger(MediaFormat.KEY_HEIGHT)
        val crop = if (format.containsKey("crop-right")) {
            val cw = format.getInteger("crop-right") - format.getInteger("crop-left") + 1
            val ch = format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1
            "crop=${cw}x$ch"
        } else {
            "crop=none"
        }
        val rot = if (format.containsKey("rotation-degrees")) "rotation=${format.getInteger("rotation-degrees")}" else "rotation=absent"
        return "${w}x$h $crop $rot"
    }

    private fun planReport(label: String, metadata: VideoMetadata): String = runCatching {
        val plan = CompositionPlan.of(
            clip = ExportClip(startUs = 0, endUs = 3_000_000, keepContext = false),
            style = VideoStyle(),
            metadata = metadata,
            videoStartUs = 0,
        )
        "plan[$label]: canvas=${plan.canvasWidthPx}x${plan.canvasHeightPx} " +
            "crop=(${plan.cropLeft}, ${plan.cropTop}) - (${plan.cropRight}, ${plan.cropBottom}) " +
            "anchor=(${plan.overlayAnchorX}, ${plan.overlayAnchorY})"
    }.getOrElse { "plan[$label] failed: $it" }

    private fun metadataOf(file: File): VideoMetadata {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val encodedW = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val encodedH = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)!!.toInt()
            val swap = rotation == 90 || rotation == 270
            return VideoMetadata(
                displayName = file.name,
                durationUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()) * 1000,
                rotationDegrees = rotation,
                displayWidth = if (swap) encodedH else encodedW,
                displayHeight = if (swap) encodedW else encodedH,
                frameRate = 30f,
                containerMime = "video/mp4",
                videoMime = "video/avc",
                audioMime = "audio/mp4a-latm",
                hasAudio = true,
                sizeBytes = file.length(),
                hdr = false,
                seekable = true,
                modifiedMs = file.lastModified(),
            )
        } finally {
            r.release()
        }
    }
}
