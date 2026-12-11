package com.pockt48.lrc_to_cc_video.data.export.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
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
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Media3 生产候选实现。
 *
 * 复用现有 LRC 时间轴、[CommentRenderer] 布局与 [ExportPlan] 时间映射，
 * 只替换「渲染 + 编码 + 封装」这一段。
 */
@OptIn(markerClass = [UnstableApi::class])
@Singleton
internal class Media3ExportEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ExportEngine {

    override suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        onProgress: (Int) -> Unit,
    ) {
        val style = plan.style
        val picture = style.customBackground
        val source = withContext(Dispatchers.IO) {
            if (picture != null) {
                stagedBackground(requireNotNull(images) { "缺少背景图访问器" }.path(picture.image))
            } else {
                solidBackground(style)
            }
        }
        try {
            val region = style.commentBounds
            val renderer = CommentRenderer(plan.timeline, style, region.width, region.height)
            val overlay = DanmuOverlay(renderer, region, plan.clip.startUs)
                .apply { setCanvasSize(style.size.width, style.size.height) }
            val edited = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(source))
                    .setImageDurationMs(plan.durationMs)
                    .build(),
            )
                .setFrameRate(plan.frameRateFps)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                style.size.width,
                                style.size.height,
                                Presentation.LAYOUT_SCALE_TO_FIT,
                            ),
                            OverlayEffect(listOf(overlay)),
                        ),
                    ),
                )
                .build()
            run(file, edited, overlay, plan.durationMs.coerceAtLeast(1) * 1_000L, onProgress)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (source.exists()) source.delete()
            }
        }
    }

    private suspend fun run(
        file: File,
        edited: EditedMediaItem,
        overlay: DanmuOverlay,
        totalUs: Long,
        onProgress: (Int) -> Unit,
    ) {
        val main = Dispatchers.Main.immediate
        val transformer = withContext(main) {
            Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).build()
        }
        try {
            coroutineScope {
                val progress = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        delay(PROGRESS_INTERVAL_MS)
                        val state = withContext(main) { transformer.getProgress(holder) }
                        // 静态图片输入时 Transformer 从第一帧起就返回 100，不能当作进度；
                        // 此时改用弹幕层已渲染到的输出时间轴位置，反映真实处理进度且不伪造百分比。
                        val percent = if (state == Transformer.PROGRESS_STATE_AVAILABLE && holder.progress in 1..99) {
                            holder.progress
                        } else {
                            val renderedUs = overlay.renderedUs
                            if (renderedUs <= 0L) 0 else ((renderedUs * 100) / totalUs).toInt().coerceIn(0, 99)
                        }
                        onProgress(percent)
                    }
                }
                try {
                    withContext(main) { transformer.start(edited, file.path) }
                    awaitCompletion(transformer)
                } finally {
                    progress.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            // Transformer.cancel() 不回调监听器，并会留下已写入字节的残片，必须自行清理。
            // 注意：`withContext(NonCancellable + X)` 的块虽会执行，但返回时向已取消的父协程
            // 恢复仍会抛 CancellationException，从而跳过后续语句；整段清理必须包在同一个
            // NonCancellable 块内。
            withContext(NonCancellable) {
                withContext(Dispatchers.Main.immediate) { transformer.cancel() }
                discardOutput(file)
            }
            throw cancelled
        }
    }

    /**
     * 取消后 Media3 仍可能继续写出残片，删除必须等写入停止。
     * 轮询文件大小直至稳定（或超时），删除后再次确认未被重新创建。
     */
    private suspend fun discardOutput(file: File) = withContext(Dispatchers.IO) {
        val deadline = SystemClock.elapsedRealtime() + SETTLE_TIMEOUT_MS
        var lastSize = -1L
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(SETTLE_INTERVAL_MS)
            val size = if (file.exists()) file.length() else -1L
            if (size >= 0 && size == lastSize) break
            lastSize = size
        }
        repeat(DELETE_ATTEMPTS) {
            if (file.exists() && !file.delete()) Log.w(TAG, "Could not delete cancelled output ${file.name}")
            if (!file.exists()) return@withContext
            delay(SETTLE_INTERVAL_MS)
        }
        if (file.exists()) Log.w(TAG, "Cancelled output still present: ${file.name}")
    }

    /**
     * Transformer 的所有访问都必须在创建它的应用线程（此处为主线程）上执行，
     * 包括 `addListener`，否则抛 `IllegalStateException: Accessed on the wrong thread`。
     */
    private suspend fun awaitCompletion(transformer: Transformer) =
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        result: ExportResult,
                        error: ExportException,
                    ) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                IllegalStateException("视频生成失败：${error.message.orEmpty()}", error),
                            )
                        }
                    }
                })
            }
        }

    /**
     * Media3 的 `DefaultAssetLoader` 依赖文件扩展名判断 MIME 类型，
     * 而 [BackgroundImageFiles] 的存储文件名不带扩展名，直接交给 Media3 会得到
     * `Asset loader error`。此处按文件头嗅探真实格式并复制成带扩展名的临时文件。
     */
    private fun stagedBackground(source: File): File {
        val target = File(context.cacheDir, "engine-bg-${System.nanoTime()}.${sniffImageExtension(source)}")
        source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun sniffImageExtension(file: File): String {
        val header = ByteArray(12)
        val count = file.inputStream().use { it.read(header) }
        fun at(index: Int) = if (index < count) header[index].toInt() and 0xff else -1
        return when {
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4e && at(3) == 0x47 -> "png"
            at(0) == 0xff && at(1) == 0xd8 && at(2) == 0xff -> "jpg"
            at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
                at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50 -> "webp"
            at(4) == 0x66 && at(5) == 0x74 && at(6) == 0x79 && at(7) == 0x70 -> "heic"
            else -> "png"
        }
    }

    private fun solidBackground(style: VideoStyle): File {
        val file = File(context.cacheDir, "engine-solid-${System.nanoTime()}.png")
        val bitmap = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(style.background)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private class DanmuOverlay(
        private val renderer: CommentRenderer,
        private val region: PixelBounds,
        private val exportStartUs: Long,
    ) : CanvasOverlay(false) {
        /** 最近一次绘制的输出时间轴位置，供进度估算使用；-1 表示尚未绘制任何帧。 */
        @Volatile var renderedUs: Long = -1L
            private set

        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.save()
            canvas.translate(region.left.toFloat(), region.top.toFloat())
            renderer.draw(canvas, exportStartUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
            canvas.restore()
            renderedUs = presentationTimeUs
        }
    }

    private companion object {
        const val TAG = "Media3ExportEngine"
        const val PROGRESS_INTERVAL_MS = 250L
        const val SETTLE_TIMEOUT_MS = 3_000L
        const val SETTLE_INTERVAL_MS = 100L
        const val DELETE_ATTEMPTS = 3
    }
}
