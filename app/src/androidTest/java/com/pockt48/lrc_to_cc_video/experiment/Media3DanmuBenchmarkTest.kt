package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.1 candidate benchmark. Same LRC density, same style, same resolution and
 * frame rate as [com.pockt48.lrc_to_cc_video.data.export.ExportClipBenchmarkTest].
 *
 * Run with:
 * `-e media3Size 1280x480 -e media3Minutes 1`
 *
 * Media3 stays a debug/androidTest dependency; this class is never referenced by the app.
 */
@UnstableApi
@LargeTest
@RunWith(AndroidJUnit4::class)
class Media3DanmuBenchmarkTest {

    @Test
    fun measuresMedia3CanvasOverlayPipeline() {
        val arguments = InstrumentationRegistry.getArguments()
        val sizeName = arguments.getString("media3Size")
        val rangeName = arguments.getString("media3Range")
        assumeTrue(sizeName != null && rangeName != null)
        val size = when (sizeName) {
            "1280x480" -> VideoSize.MEDIUM
            "1280x720" -> VideoSize.LANDSCAPE_MEDIUM
            "1920x1080" -> VideoSize.LANDSCAPE_LARGE
            else -> error("未知分辨率：$sizeName")
        }
        // 与 ExportClipBenchmarkTest 完全相同的 6 分钟时间轴与区间语义。
        val (startUs, endUs) = when (rangeName) {
            "early" -> 15_000_000L to 75_000_000L
            "five" -> 45_000_000L to 345_000_000L
            "long" -> 0L to 1_800_000_000L
            else -> error("未知区间：$rangeName")
        }
        val minutes = if (rangeName == "long") 30 else 6
        val timeline = List(minutes * 30) { index ->
            Comment(index * 2_000L + 400, "观众 ${index % 9}", "直播片段测试 · Clip export ${index % 7} 🍋")
        }
        val style = VideoStyle(size = size, durationMs = minutes * 60_000)
        val projectDurationUs = style.duration(timeline) * 1_000
        val clip = ExportClip(startUs, endUs.coerceAtMost(projectDurationUs), true, VideoStyle.FPS)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val background = File(context.cacheDir, "media3-bench-$sizeName.png")
        val output = File(context.cacheDir, "media3-bench-$sizeName-$rangeName.mp4")
        writeSolidBackground(background, size.width, size.height)
        try {
            val region = style.commentBounds
            val overlay = DanmuCanvasOverlay(
                renderer = CommentRenderer(timeline, style, region.width, region.height),
                region = region,
                exportStartUs = clip.startUs,
            ).apply { setCanvasSize(size.width, size.height) }
            val item = MediaItem.Builder()
                .setUri(Uri.fromFile(background))
                .setImageDurationMs(clip.durationUs / 1_000)
                .build()
            val edited = EditedMediaItem.Builder(item)
                .setFrameRate(clip.frameRateFps)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                size.width, size.height, Presentation.LAYOUT_SCALE_TO_FIT,
                            ),
                            OverlayEffect(listOf(overlay)),
                        ),
                    ),
                )
                .build()
            val started = SystemClock.elapsedRealtime()
            runTransformer(context, edited, output)
            val elapsedMs = SystemClock.elapsedRealtime() - started
            val metrics = readMetrics(output)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putString(
                    "media3Benchmark",
                    "$sizeName,$rangeName,$elapsedMs,${metrics.frames},${output.length()}," +
                        "${metrics.width}x${metrics.height},${metrics.bitrate}",
                )
            })
        } finally {
            background.delete()
            output.delete()
        }
    }

    private data class Metrics(
        val frames: Int,
        val width: Int,
        val height: Int,
        val bitrate: Int,
    )

    private fun readMetrics(file: File): Metrics {
        assertTrue("未生成输出文件", file.length() > 0)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") != true) continue
                extractor.selectTrack(index)
                var frames = 0
                while (extractor.sampleTime >= 0L) {
                    frames++
                    if (!extractor.advance()) break
                }
                return Metrics(
                    frames = frames,
                    width = format.getInteger(MediaFormat.KEY_WIDTH),
                    height = format.getInteger(MediaFormat.KEY_HEIGHT),
                    bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        format.getInteger(MediaFormat.KEY_BIT_RATE)
                    } else {
                        0
                    },
                )
            }
            error("输出文件没有视频轨道")
        } finally {
            extractor.release()
        }
    }

    private fun runTransformer(context: android.content.Context, edited: EditedMediaItem, output: File) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, result: ExportResult) {
                    latch.countDown()
                }

                override fun onError(
                    composition: androidx.media3.transformer.Composition,
                    result: ExportResult,
                    error: ExportException,
                ) {
                    failure = error
                    latch.countDown()
                }
            })
            .build()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { transformer.start(edited, output.path) }
        assertTrue("Transformer 未在 60 分钟内结束", latch.await(60, TimeUnit.MINUTES))
        failure?.let { throw AssertionError("Transformer 失败：${it.message}", it) }
    }

    private class DanmuCanvasOverlay(
        private val renderer: CommentRenderer,
        private val region: PixelBounds,
        private val exportStartUs: Long,
    ) : CanvasOverlay(false) {
        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.save()
            canvas.translate(region.left.toFloat(), region.top.toFloat())
            renderer.draw(canvas, exportStartUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
            canvas.restore()
        }
    }

    private fun writeSolidBackground(file: File, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(VideoStyle.GREEN)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }
}
