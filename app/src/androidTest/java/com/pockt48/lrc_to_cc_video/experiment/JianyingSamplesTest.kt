package com.pockt48.lrc_to_cc_video.experiment

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore

import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.1 剪映验证素材导出。
 *
 * 使用完全相同的弹幕时间轴与样式，分别由旧引擎（Mp4Exporter）和 Media3 生成 20 秒成片，
 * 并发布到相册 `Movies/MuKe/`，供人工在剪映里做色度抠图对比。
 */
@UnstableApi
@LargeTest
@RunWith(AndroidJUnit4::class)
class JianyingSamplesTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @SdkSuppress(minSdkVersion = 29)
    @Test
    fun publishSamplesForJianying() {
        val style = VideoStyle(size = VideoSize.MEDIUM, durationMs = 20_000)
        val timeline = List(10) { index ->
            Comment(index * 2_000L + 400, "观众${index % 5}", "剪映抠像验证 Clip ${index} 🍋 长文本测试")
        }
        val clip = ExportClip(0, 20_000_000, true, VideoStyle.FPS)
        val stamp = System.currentTimeMillis()
        val baseline = File(context.cacheDir, "jy-baseline-$stamp.mp4")
        val candidate = File(context.cacheDir, "jy-media3-$stamp.mp4")
        val background = File(context.cacheDir, "jy-bg-$stamp.png").also { file ->
            val bitmap = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(style.background)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
        }
        try {
            runBlocking { Mp4Exporter.encode(baseline, ExportPlan(timeline, style, clip)) {} }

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
            val edited = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(background))
                    .setImageDurationMs(clip.durationUs / 1_000)
                    .build(),
            )
                .setFrameRate(clip.frameRateFps)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                style.size.width, style.size.height, Presentation.LAYOUT_SCALE_TO_FIT,
                            ),
                            OverlayEffect(listOf(overlay)),
                        ),
                    ),
                )
                .build()
            runTransformer(edited, candidate)

            val baselineUri = publish(baseline, "muke-baseline-$stamp.mp4")
            val candidateUri = publish(candidate, "muke-media3-$stamp.mp4")
            assertNotNull("旧引擎成片未发布", baselineUri)
            assertNotNull("Media3 成片未发布", candidateUri)
            println("Jianying samples: baseline=$baselineUri candidate=$candidateUri")
        } finally {
            background.delete()
            baseline.delete()
            candidate.delete()
        }
    }

    private fun publish(file: File, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MuKe")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { output ->
            file.inputStream().use { input -> input.copyTo(output) }
        }
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    private fun runTransformer(edited: EditedMediaItem, output: File) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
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
}
