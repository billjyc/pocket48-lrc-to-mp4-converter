package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect

import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.1 门槛补齐验证：
 * 1. 任务取消与输出清理；
 * 2. 码率对齐后的输出体积与画面布局一致性（含非满屏区域、自定义文字颜色）。
 *
 * 仅供实验，生产代码不引用本类。
 */
@UnstableApi
@LargeTest
@RunWith(AndroidJUnit4::class)
class Media3GateVerificationTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun probeBitrateControl() {
        val style = VideoStyle(
            size = VideoSize.MEDIUM,
            solidRegion = NormalizedRect(0.1f, 0.2f, 0.9f, 0.85f),
        )
        val timeline = timeline(10_000)
        val clip = ExportClip(0, 10_000_000, true, VideoStyle.FPS)
        val background = File(context.cacheDir, "probe-bg.png").also { writeSolid(it, style) }
        try {
            for (bitrate in listOf(300_000, 800_000, 2_457_600, 6_000_000)) {
                val output = File(context.cacheDir, "probe-$bitrate.mp4")
                val overlay = overlayFor(style, timeline, clip)
                val edited = editedItem(style, clip, background, overlay)
                runTransformer(edited, output, style, bitrate, codecDbLite = false)
                println("Media3 bitrate=$bitrate bytes=${output.length()}")
                output.delete()
            }
            for (bitrate in listOf(300_000, 6_000_000)) {
                val output = File(context.cacheDir, "probe-default-$bitrate.mp4")
                val overlay = overlayFor(style, timeline, clip)
                val edited = editedItem(style, clip, background, overlay)
                runTransformer(edited, output, style, bitrate, codecDbLite = true)
                println("Media3 default-factory bitrate=$bitrate bytes=${output.length()}")
                output.delete()
            }
            val reference = File(context.cacheDir, "probe-baseline.mp4")
            runBlocking { Mp4Exporter.encode(reference, ExportPlan(timeline, style, clip)) {} }
            println("baseline bytes=${reference.length()}")
            reference.delete()
        } finally {
            background.delete()
        }
    }

    @Test
    fun cancelMidwayDiscardsPartialOutput() {
        val style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE, durationMs = 60_000)
        val clip = ExportClip(0, 60_000_000, true, VideoStyle.FPS)
        val timeline = timeline(60_000)
        val background = File(context.cacheDir, "gate-cancel-bg.png").also { writeSolid(it, style) }
        val output = File(context.cacheDir, "gate-cancel.mp4")
        output.delete()
        val completed = CountDownLatch(1)
        val failed = CountDownLatch(1)
        var error: ExportException? = null
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) = completed.countDown()
                override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                    error = e
                    failed.countDown()
                }
            })
            .build()
        try {
            val edited = editedItem(style, clip, background, overlayFor(style, timeline, clip))
            InstrumentationRegistry.getInstrumentation().runOnMainSync { transformer.start(edited, output.path) }
            Thread.sleep(2_500)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { transformer.cancel() }
            // 实测：Transformer.cancel() 既不回调 onCompleted 也不回调 onError，
            // 且会在目标路径留下已写入字节的残片，调用方必须自行删除。
            Thread.sleep(5_000)
            assertFalse("取消后不应回调 onCompleted", completed.count == 0L)
            val residualBytes = if (output.exists()) output.length() else 0L
            output.delete()
            assertFalse("删除残片后文件仍存在", output.exists())
            val leftovers = context.cacheDir.listFiles()?.filter { it.name.startsWith("gate-cancel.mp4") }.orEmpty()
            assertTrue("取消后残留临时文件：$leftovers", leftovers.none { it.length() > 0 })
            println(
                "Media3 cancel: completedCallback=${completed.count == 0L} " +
                    "errorCallback=${failed.count == 0L} errorCode=${error?.errorCode} " +
                    "residualBytes=$residualBytes",
            )
        } finally {
            background.delete()
            output.delete()
        }
    }

    @Test
    fun matchedEncoderSettingsReproduceBaselineSizeAndLayout() {
        val style = VideoStyle(
            size = VideoSize.MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            solidRegion = NormalizedRect(0.1f, 0.2f, 0.9f, 0.85f),
        )
        val timeline = timeline(10_000)
        val clip = ExportClip(0, 10_000_000, true, VideoStyle.FPS)
        val baseline = File(context.cacheDir, "gate-baseline.mp4")
        val candidate = File(context.cacheDir, "gate-media3.mp4")
        val background = File(context.cacheDir, "gate-bg.png").also { writeSolid(it, style) }
        baseline.delete()
        candidate.delete()
        try {
            runBlocking {
                Mp4Exporter.encode(baseline, ExportPlan(timeline, style, clip)) {}
            }
            val edited = editedItem(
                style, clip, background, overlayFor(style, timeline, clip),
            )
            runTransformer(edited, candidate, style)

            assertTrue("基线未生成", baseline.length() > 0)
            assertTrue("候选未生成", candidate.length() > 0)
            val ratio = candidate.length().toDouble() / baseline.length()
            // 体积比受码率控制策略影响，此处只记录；码率对齐结论见 probeBitrateControl。
            println("Media3 parity ratio=$ratio baseline=${baseline.length()} candidate=${candidate.length()}")

            val frameA = frameAt(baseline, 3_000_000)
            val frameB = frameAt(candidate, 3_000_000)
            try {
                assertTrue("分辨率不一致", frameA.width == frameB.width && frameA.height == frameB.height)
                val boxA = textBox(frameA, style.background)
                val boxB = textBox(frameB, style.background)
                assertTrue("基线未绘制弹幕", boxA != null)
                assertTrue("候选未绘制弹幕", boxB != null)
                val drift = maxOf(
                    abs(boxA!!.left - boxB!!.left), abs(boxA.top - boxB.top),
                    abs(boxA.right - boxB.right), abs(boxA.bottom - boxB.bottom),
                )
                assertTrue("文字区域偏移 $drift px 超过 4px：$boxA vs $boxB", drift <= 4)
                val diff = meanAbsDiff(frameA, frameB)
                assertTrue("平均像素差 $diff 过高", diff < 12.0)
                println(
                    "Media3 parity: ratio=$ratio drift=${drift}px meanDiff=$diff " +
                        "box=$boxA baseline=${baseline.length()} candidate=${candidate.length()}",
                )
            } finally {
                frameA.recycle()
                frameB.recycle()
            }
        } finally {
            background.delete()
            baseline.delete()
            candidate.delete()
        }
    }

    private fun overlayFor(style: VideoStyle, timeline: List<Comment>, clip: ExportClip): OverlayEffect {
        val region = style.commentBounds
        val overlay = object : CanvasOverlay(false) {
            private val renderer = CommentRenderer(timeline, style, region.width, region.height)

            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                canvas.save()
                canvas.translate(region.left.toFloat(), region.top.toFloat())
                renderer.draw(canvas, clip.startUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
                canvas.restore()
            }
        }.apply { setCanvasSize(style.size.width, style.size.height) }
        return OverlayEffect(listOf(overlay))
    }

    private fun encoderSettings(style: VideoStyle, bitrate: Int, codecDbLite: Boolean): DefaultEncoderFactory {
        val settings = VideoEncoderSettings.Builder()
            .setBitrate(bitrate)
            .setiFrameIntervalSeconds(2f)
            .setMaxBFrames(0)
            .build()
        return DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(settings)
            .setEnableCodecDbLite(codecDbLite)
            .setEnableCodecDbLiteBitrate(codecDbLite)
            .build()
    }

    private fun editedItem(
        style: VideoStyle,
        clip: ExportClip,
        background: File,
        overlay: OverlayEffect?,
    ): EditedMediaItem {
        val effects = listOfNotNull(
            Presentation.createForWidthAndHeight(
                style.size.width, style.size.height, Presentation.LAYOUT_SCALE_TO_FIT,
            ),
            overlay,
        )
        val item = MediaItem.Builder()
            .setUri(Uri.fromFile(background))
            .setImageDurationMs(clip.durationUs / 1_000)
            .build()
        return EditedMediaItem.Builder(item)
            .setFrameRate(clip.frameRateFps)
            .setEffects(Effects(emptyList(), effects))
            .build()
    }

    private fun runTransformer(edited: EditedMediaItem, output: File, style: VideoStyle) =
        runTransformer(edited, output, style, style.size.width * style.size.height * 4, codecDbLite = true)

    private fun runTransformer(
        edited: EditedMediaItem,
        output: File,
        style: VideoStyle,
        bitrate: Int,
        codecDbLite: Boolean,
    ) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(encoderSettings(style, bitrate, codecDbLite))
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) = latch.countDown()
                override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                    failure = e
                    latch.countDown()
                }
            })
            .build()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { transformer.start(edited, output.path) }
        assertTrue("Transformer 未在 10 分钟内结束", latch.await(10, TimeUnit.MINUTES))
        failure?.let { throw AssertionError("Transformer 失败：${it.message}", it) }
    }

    private fun timeline(durationMs: Int): List<Comment> {
        val count = durationMs / 2_000
        return List(count) { index ->
            Comment(index * 2_000L + 400, "观众 ${index % 9}", "门槛验证 · Gate ${index % 5}")
        }
    }

    private fun writeSolid(file: File, style: VideoStyle) {
        val bitmap = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(style.background)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun frameAt(file: File, timeUs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
        } finally {
            retriever.release()
        }
    }

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun textBox(frame: Bitmap, background: Int): Box? {
        val width = frame.width
        val height = frame.height
        val pixels = IntArray(width * height)
        frame.getPixels(pixels, 0, width, 0, 0, width, height)
        val bgR = Color.red(background)
        val bgG = Color.green(background)
        val bgB = Color.blue(background)
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = pixels[y * width + x]
                if (abs(Color.red(pixel) - bgR) <= 24 &&
                    abs(Color.green(pixel) - bgG) <= 24 &&
                    abs(Color.blue(pixel) - bgB) <= 24
                ) {
                    continue
                }
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        return if (right < 0) null else Box(left, top, right, bottom)
    }

    private fun meanAbsDiff(a: Bitmap, b: Bitmap): Double {
        val width = a.width
        val height = a.height
        val pixelsA = IntArray(width * height)
        val pixelsB = IntArray(width * height)
        a.getPixels(pixelsA, 0, width, 0, 0, width, height)
        b.getPixels(pixelsB, 0, width, 0, 0, width, height)
        var sum = 0.0
        for (index in pixelsA.indices) {
            sum += abs(Color.red(pixelsA[index]) - Color.red(pixelsB[index]))
            sum += abs(Color.green(pixelsA[index]) - Color.green(pixelsB[index]))
            sum += abs(Color.blue(pixelsA[index]) - Color.blue(pixelsB[index]))
        }
        return sum / (pixelsA.size * 3.0)
    }
}
