package com.pockt48.lrc_to_cc_video.data.export.engine

import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * 用生产引擎 [Media3ExportEngine.encodeComposition] 跑真机合成，核对区域几何与产物。
 *
 * 夹具为 10.4 门禁的 B 样本（`files/g104/b.mp4`，540×960 竖屏）。命令见 02-gates.md。
 */
@UnstableApi
class CompositionEngineTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "g104")

    /** 左侧半区：与 10.4 冻结构造同一区域，用于对照已签收的 x=0…639。 */
    @Test
    fun exportsLeftHalfRegion() = export("left", NormalizedRect(0f, 0.125f, 0.5f, 0.875f))

    /** 右下角区域：验证锚点公式对非零左边界与下边界同样成立。 */
    @Test
    fun exportsBottomRightRegion() = export("right", NormalizedRect(0.5f, 0.5f, 1f, 1f))

    private fun export(name: String, region: NormalizedRect) {
        val id = args.getString("compositionEngine")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val fixture = File(dir, "b.mp4")
        assumeTrue("缺少夹具 ${fixture.path}", fixture.isFile && fixture.length() == 150_125_644L)
        val output = File(dir, "$id-$name.mp4")
        check(!output.exists()) { "产物已存在，换新 ID：${output.path}" }

        val metadata = metadataOf(fixture)
        val clip = ExportClip(1_012_345, 4_012_345, keepContext = true)
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = VideoStyle.BLUE,
            videoRegion = region,
            videoFitMode = VideoFitMode.Crop,
            videoKeepAudio = true,
        )
        val plan = ExportPlan(timeline = emptyList(), style = style, clip = clip)
        val progresses = mutableListOf<Int>()
        val engine = Media3ExportEngine(context)
        try {
            runBlocking {
                engine.encodeComposition(
                    file = output,
                    plan = plan,
                    video = CompositionVideo(Uri.fromFile(fixture), metadata),
                    images = null,
                ) { progress -> progresses += progress }
            }
        } catch (e: Exception) {
            output.delete()
            throw e
        }

        assertTrue("产物为空：${output.path}", output.isFile && output.length() > 0)
        assertTrue("进度未上报", progresses.isNotEmpty())
        assertEquals("进度必须单调递增：$progresses", progresses.sorted(), progresses)
        assertTrue("进度越界：$progresses", progresses.all { it in 0..100 })

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.path)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("时长异常：$durationMs", abs(durationMs - 3_000L) <= 120L)
            val frame = requireNotNull(
                retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC),
            ) { "无法解码 ${output.path}" }
            val canvasWidth = frame.width
            val canvasHeight = frame.height
            assertEquals(1280, canvasWidth)
            assertEquals(720, canvasHeight)
            val bounds = videoRegionBounds(region, canvasWidth, canvasHeight)
            val inside = samplePoints(bounds.left, bounds.top, bounds.right, bounds.bottom, inset = 12)
            val outside = outsidePoints(bounds, canvasWidth, canvasHeight)
            val insideBackground = inside.count { isBackground(frame.getPixel(it.first, it.second)) }
            val outsideBackground = outside.count { isBackground(frame.getPixel(it.first, it.second)) }
            File(dir, "$id-$name.txt").writeText(
                "size=${output.length()} durationMs=$durationMs progresses=${progresses.size}\n" +
                    "region=$bounds inside=$insideBackground/${inside.size} " +
                    "outsideBackground=$outsideBackground/${outside.size}\n",
            )
            assertEquals("区域内出现背景色，几何越界：$inside", 0, insideBackground)
            assertEquals("区域外未露出背景色：$outside", outside.size, outsideBackground)
        } finally {
            retriever.release()
        }
        output.delete()
    }

    private fun isBackground(pixel: Int): Boolean {
        val distance = abs((pixel shr 16 and 0xFF) - 0) +
            abs((pixel shr 8 and 0xFF) - 0) +
            abs((pixel and 0xFF) - 255)
        return distance <= 72
    }

    private fun samplePoints(left: Int, top: Int, right: Int, bottom: Int, inset: Int): List<Pair<Int, Int>> {
        val xs = listOf(left + inset, (left + right) / 2, right - inset)
        val ys = listOf(top + inset, (top + bottom) / 2, bottom - inset)
        return xs.flatMap { x -> ys.map { y -> x to y } }
    }

    private fun outsidePoints(
        bounds: PixelBounds,
        width: Int,
        height: Int,
    ): List<Pair<Int, Int>> {
        val candidates = listOf(
            8 to 8,
            width - 8 to 8,
            8 to height - 8,
            width - 8 to height - 8,
            width / 2 to 8,
            width / 2 to height - 8,
            8 to height / 2,
            width - 8 to height / 2,
        )
        return candidates.filter { (x, y) ->
            x !in bounds.left until bounds.right || y !in bounds.top until bounds.bottom
        }.also { require(it.isNotEmpty()) }
    }

    private fun metadataOf(file: File): VideoMetadata {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            var rotation = 0
            var videoMime: String? = null
            var audioMime: String? = null
            var width = 0
            var height = 0
            var frameRate: Float? = null
            var durationUs = 0L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME)
                durationUs = maxOf(durationUs, format.optionalLong(MediaFormat.KEY_DURATION))
                if (mime?.startsWith("video/") == true) {
                    videoMime = mime
                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    rotation = format.optionalInt(MediaFormat.KEY_ROTATION)
                    frameRate = format.optionalInt(MediaFormat.KEY_FRAME_RATE).takeIf { it > 0 }?.toFloat()
                } else if (mime?.startsWith("audio/") == true) {
                    audioMime = mime
                }
            }
            require(videoMime != null) { "夹具缺少视频轨道" }
            val rotated = rotation % 180 != 0
            return VideoMetadata(
                displayName = file.name,
                durationUs = durationUs,
                rotationDegrees = rotation,
                displayWidth = if (rotated) height else width,
                displayHeight = if (rotated) width else height,
                frameRate = frameRate,
                containerMime = "video/mp4",
                videoMime = videoMime,
                audioMime = audioMime,
                hasAudio = audioMime != null,
                sizeBytes = file.length(),
                hdr = false,
                seekable = true,
                modifiedMs = file.lastModified(),
            )
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.optionalInt(key: String) = if (containsKey(key)) getInteger(key) else 0

    private fun MediaFormat.optionalLong(key: String) = if (containsKey(key)) getLong(key) else 0L
}
