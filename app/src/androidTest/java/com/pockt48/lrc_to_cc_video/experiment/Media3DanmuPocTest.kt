package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.1 Media3 PoC. Isolated from the production export path: Media3 is an
 * androidTest-only dependency and nothing here is referenced by the app itself.
 *
 * Deliverable A (CanvasOverlay) of `requirements/Phase9.1_Media3_PoC.md`.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class Media3DanmuPocTest {

    @Test
    fun staticImageInputWithCanvasOverlayRendersDanmu() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val style = VideoStyle(size = VideoSize.SMALL, durationMs = 4_000)
        val comments = listOf(
            Comment(200, "观众甲", "Media3 PoC 第一条弹幕"),
            Comment(1_200, "", "同一时轴的第二条留言"),
        )
        val timeline = style.timeline(comments)
        val clip = ExportClip(0, style.duration(timeline) * 1_000, true, VideoStyle.FPS)

        val background = File(context.cacheDir, "poc-background.png")
        writeSolidBackground(background, style.size.width, style.size.height, style.background)
        val output = File(context.cacheDir, "poc-media3-${System.currentTimeMillis()}.mp4")
        val retriever = MediaMetadataRetriever()
        try {
            val region = style.commentBounds
            val overlay = DanmuCanvasOverlay(
                renderer = CommentRenderer(timeline, style, region.width, region.height),
                region = region,
                exportStartUs = clip.startUs,
            ).apply { setCanvasSize(style.size.width, style.size.height) }

            val effects = Effects(
                emptyList(),
                listOf(
                    Presentation.createForWidthAndHeight(
                        style.size.width, style.size.height, Presentation.LAYOUT_SCALE_TO_FIT,
                    ),
                    OverlayEffect(listOf(overlay)),
                ),
            )
            val item = MediaItem.Builder()
                .setUri(Uri.fromFile(background))
                .setImageDurationMs(clip.durationUs / 1_000)
                .build()
            val edited = EditedMediaItem.Builder(item)
                .setFrameRate(clip.frameRateFps)
                .setEffects(effects)
                .build()

            val startedAt = System.nanoTime()
            runTransformer(context, edited, output)
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            assertTrue("Transformer 未生成输出文件", output.length() > 0)
            val video = readVideoTrack(output)
            assertEquals("输出应为 H.264", MediaFormat.MIMETYPE_VIDEO_AVC, video.format.getString(MediaFormat.KEY_MIME))
            assertEquals(style.size.width, video.format.getInteger(MediaFormat.KEY_WIDTH))
            assertEquals(style.size.height, video.format.getInteger(MediaFormat.KEY_HEIGHT))
            assertNull("纯弹幕输出不应包含音轨", readAudioTrackMime(output))
            assertTrue("样本时间戳必须单调递增", video.monotonic)
            assertTrue(
                "帧数 ${video.sampleCount} 与计划 ${clip.frameCount} 不一致",
                kotlin.math.abs(video.sampleCount - clip.frameCount) <= 1,
            )

            retriever.setDataSource(output.path)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val frameDurationMs = 1_000L / clip.frameRateFps
            assertTrue(
                "时长 $durationMs ms 与计划 ${clip.durationUs / 1_000} ms 误差超过一帧",
                kotlin.math.abs(durationMs - clip.durationUs / 1_000) <= frameDurationMs + 1,
            )

            val frame = checkNotNull(
                retriever.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST),
            )
            try {
                assertEquals(style.size.width, frame.width)
                val drawn = countNonBackgroundPixels(frame, style.background)
                assertTrue("画布叠加层未绘制弹幕，非背景像素 $drawn", drawn > 200)
            } finally {
                frame.recycle()
            }
            println(
                "Media3 PoC: ${video.sampleCount} 帧, ${clip.durationUs / 1_000} ms, " +
                    "Transformer 耗时 ${elapsedMs} ms, ${output.length()} 字节",
            )
        } finally {
            retriever.release()
            background.delete()
            output.delete()
        }
    }

    private fun runTransformer(
        context: android.content.Context,
        edited: EditedMediaItem,
        output: File,
    ) {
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
        assertTrue("Transformer 未在 180 秒内结束", latch.await(180, TimeUnit.SECONDS))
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

    private data class VideoTrack(
        val format: MediaFormat,
        val sampleCount: Int,
        val monotonic: Boolean,
    )

    private fun readVideoTrack(file: File): VideoTrack {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") != true) continue
                extractor.selectTrack(index)
                var previous = -1L
                var count = 0
                var monotonic = true
                while (true) {
                    val timeUs = extractor.sampleTime
                    if (timeUs < 0) break
                    if (timeUs <= previous) monotonic = false
                    previous = timeUs
                    count++
                    if (!extractor.advance()) break
                }
                return VideoTrack(format, count, monotonic)
            }
            error("输出文件没有视频轨道")
        } finally {
            extractor.release()
        }
    }

    private fun readAudioTrackMime(file: File): String? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (index in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") == true) return mime
            }
            return null
        } finally {
            extractor.release()
        }
    }

    private fun writeSolidBackground(file: File, width: Int, height: Int, color: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun countNonBackgroundPixels(frame: Bitmap, background: Int): Int {
        val pixels = IntArray(frame.width * frame.height)
        frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        return pixels.count { it != background }
    }
}
