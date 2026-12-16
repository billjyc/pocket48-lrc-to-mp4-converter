package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaCodecInfo
import android.media.metrics.LogSessionId
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Clock
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameCache
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPlan
import com.pockt48.lrc_to_cc_video.data.export.engine.PreviousFrameEffect
import com.pockt48.lrc_to_cc_video.data.export.engine.SinglePendingDecoderFactory
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import java.io.File
import java.util.concurrent.atomic.AtomicReference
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

internal data class BootstrapRunHooks(
    val onEncodingStarted: suspend () -> Unit = {},
    val onProgress: (Int) -> Unit = {},
)

internal data class BootstrapPipelineResult(
    val taskId: String,
    val requestedCodecName: String,
    val capturedVideoCodecName: String?,
    val capturedAudioCodecName: String?,
    val captureSource: String,
    val elapsedMs: Long,
)

/**
 * Bootstrap 专用 Media3 渲染/编码管线（仅 debug 源集）。
 *
 * - 复用生产渲染与合成原语：`ExportPlan`、`CommentRenderer`、`CompositionPlan`、`PreviousFrameEffect`、
 *   `SinglePendingDecoderFactory`，并保持与生产 `Media3ExportEngine` 相同的效果/合成构造与编码参数。
 * - 独立测试捕获机制：通过 `EncoderSelector` 只请求目标编码器，用包装的 `Codec.EncoderFactory`
 *   捕获 `Codec.getName()`，并把捕获结果绑定到唯一 `taskId`。
 * - 不修改生产引擎、生产编码器选择、回退与音画同步。
 */
@OptIn(markerClass = [UnstableApi::class])
internal class BootstrapMedia3Pipeline(private val context: Context) {

    suspend fun encode(
        taskId: String,
        requestedCodecName: String,
        plan: ExportPlan,
        fixtureFile: File?,
        fixtureMetadata: VideoMetadata?,
        workDir: File,
        output: File,
        hooks: BootstrapRunHooks,
    ): BootstrapPipelineResult {
        val startedAtMs = SystemClock.elapsedRealtime()
        val videoCaptured = AtomicReference<String?>(null)
        val audioCaptured = AtomicReference<String?>(null)
        val delegate = DefaultEncoderFactory.Builder(context)
            .setVideoEncoderSelector(RequestedVideoEncoderSelector(requestedCodecName))
            .setEnableFallback(false)
            .setEnableFormatFallback(false)
            .build()
        val capturingFactory = CapturingEncoderFactory(delegate, taskId, videoCaptured, audioCaptured)
        if (plan.composition) {
            encodeComposition(
                taskId = taskId,
                plan = plan,
                fixtureFile = requireNotNull(fixtureFile) { "Composition Bootstrap 缺少视频夹具" },
                fixtureMetadata = requireNotNull(fixtureMetadata) { "Composition Bootstrap 缺少夹具元数据" },
                background = solidBackground(plan, workDir),
                output = output,
                encoderFactory = capturingFactory,
                hooks = hooks,
            )
        } else {
            encodePureDanmu(
                taskId = taskId,
                plan = plan,
                background = solidBackground(plan, workDir),
                output = output,
                encoderFactory = capturingFactory,
                hooks = hooks,
            )
        }
        return BootstrapPipelineResult(
            taskId = taskId,
            requestedCodecName = requestedCodecName,
            capturedVideoCodecName = videoCaptured.get(),
            capturedAudioCodecName = audioCaptured.get(),
            captureSource = CAPTURE_SOURCE,
            elapsedMs = SystemClock.elapsedRealtime() - startedAtMs,
        )
    }

    private suspend fun encodePureDanmu(
        taskId: String,
        plan: ExportPlan,
        background: File,
        output: File,
        encoderFactory: Codec.EncoderFactory,
        hooks: BootstrapRunHooks,
    ) {
        try {
            val style = plan.style
            val region = style.commentBounds
            val renderer = CommentRenderer(plan.timeline, style, region.width, region.height)
            val overlay = BootstrapDanmuOverlay(renderer, region, plan.clip.startUs)
                .apply { setCanvasSize(style.size.width, style.size.height) }
            val edited = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(background))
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
            Log.i(TAG, "taskId=$taskId bootstrap pure-danmu encode start")
            runTransformer(
                taskId = taskId,
                output = output,
                overlay = overlay,
                totalUs = plan.durationMs.coerceAtLeast(1) * 1_000L,
                composition = false,
                encoderFactory = encoderFactory,
                hooks = hooks,
            ) { transformer -> transformer.start(edited, output.path) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (background.exists()) background.delete()
            }
        }
    }

    private suspend fun encodeComposition(
        taskId: String,
        plan: ExportPlan,
        fixtureFile: File,
        fixtureMetadata: VideoMetadata,
        background: File,
        output: File,
        encoderFactory: Codec.EncoderFactory,
        hooks: BootstrapRunHooks,
    ) {
        try {
            val compositionPlan = withContext(Dispatchers.IO) {
                CompositionPlan.of(
                    clip = plan.clip,
                    style = plan.style,
                    metadata = fixtureMetadata,
                    // Bootstrap 固定样本起点为 0，与生产 prerollStartUs(0) 一致。
                    videoStartUs = 0L,
                )
            }
            val style = plan.style
            val region = style.commentBounds
            val renderer = CommentRenderer(plan.timeline, style, region.width, region.height)
            val overlay = BootstrapDanmuOverlay(renderer, region, plan.clip.startUs)
                .apply { setCanvasSize(style.size.width, style.size.height) }
            val composition = composition(
                plan = compositionPlan,
                video = Uri.fromFile(fixtureFile),
                background = Uri.fromFile(background),
                overlay = overlay,
            )
            Log.i(TAG, "taskId=$taskId bootstrap composition encode start")
            runTransformer(
                taskId = taskId,
                output = output,
                overlay = overlay,
                totalUs = compositionPlan.durationUs,
                composition = true,
                encoderFactory = encoderFactory,
                hooks = hooks,
            ) { transformer -> transformer.start(composition, output.path) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (background.exists()) background.delete()
            }
        }
    }

    private suspend fun runTransformer(
        taskId: String,
        output: File,
        overlay: BootstrapDanmuOverlay,
        totalUs: Long,
        composition: Boolean,
        encoderFactory: Codec.EncoderFactory,
        hooks: BootstrapRunHooks,
        start: (Transformer) -> Unit,
    ) {
        val main = Dispatchers.Main.immediate
        val transformer = withContext(main) { buildTransformer(composition, encoderFactory) }
        try {
            coroutineScope {
                val progress = launch {
                    val holder = ProgressHolder()
                    var lastPercent = 0
                    while (isActive) {
                        delay(PROGRESS_INTERVAL_MS)
                        val state = withContext(main) { transformer.getProgress(holder) }
                        val sample = if (state == Transformer.PROGRESS_STATE_AVAILABLE && holder.progress in 1..99) {
                            holder.progress
                        } else {
                            val renderedUs = overlay.renderedUs
                            if (renderedUs <= 0L) 0 else ((renderedUs * 100) / totalUs).toInt().coerceIn(0, 99)
                        }
                        lastPercent = sample.coerceAtLeast(lastPercent)
                        hooks.onProgress(lastPercent)
                    }
                }
                try {
                    withContext(main) { start(transformer) }
                    hooks.onEncodingStarted()
                    awaitCompletion(transformer)
                } finally {
                    progress.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                withContext(Dispatchers.Main.immediate) { transformer.cancel() }
                discardOutput(output)
            }
            throw cancelled
        }
        Log.i(TAG, "taskId=$taskId bootstrap encode completed bytes=${output.length()}")
    }

    private fun buildTransformer(composition: Boolean, encoderFactory: Codec.EncoderFactory): Transformer {
        val builder = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(encoderFactory)
        if (composition) {
            builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setAssetLoaderFactory(
                    DefaultAssetLoaderFactory(
                        context,
                        SinglePendingDecoderFactory(DefaultDecoderFactory.Builder(context).build()),
                        Clock.DEFAULT,
                        null,
                    ),
                )
            }
        }
        return builder.build()
    }

    private fun composition(
        plan: CompositionPlan,
        video: Uri,
        background: Uri,
        overlay: BootstrapDanmuOverlay,
    ): Composition {
        fun canvasImage() = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(background)
                .setImageDurationMs(plan.durationMs)
                .build(),
        )
            .setFrameRate(plan.frameRateFps)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        Presentation.createForWidthAndHeight(
                            plan.canvasWidthPx,
                            plan.canvasHeightPx,
                            Presentation.LAYOUT_SCALE_TO_FIT,
                        ),
                    ),
                ),
            )
            .build()
        fun clipped(fromUs: Long, toUs: Long) = MediaItem.Builder()
            .setUri(video)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(fromUs)
                    .setEndPositionUs(toUs)
                    .build(),
            )
            .build()
        val videoItem = EditedMediaItem.Builder(clipped(plan.videoStartUs, plan.videoEndUs))
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        Crop(plan.cropLeft, plan.cropRight, plan.cropBottom, plan.cropTop),
                        FrameCache(2),
                        PreviousFrameEffect(plan.preRollUs, plan.durationUs, plan.frameRateFps),
                    ),
                ),
            )
            .setRemoveAudio(true)
            .build()
        val sequences = mutableListOf(
            EditedMediaItemSequence.withVideoFrom(listOf(canvasImage())),
            EditedMediaItemSequence.withVideoFrom(listOf(videoItem)),
            EditedMediaItemSequence.withVideoFrom(listOf(canvasImage())),
        )
        if (plan.keepAudio) {
            val audio = EditedMediaItem.Builder(clipped(plan.audioStartUs, plan.videoEndUs))
                .setRemoveVideo(true)
                .build()
            sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(audio)))
        }
        val settings = object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>) =
                Size(plan.canvasWidthPx, plan.canvasHeightPx)

            override fun getOverlaySettings(
                inputId: Int,
                presentationTimeUs: Long,
            ): StaticOverlaySettings {
                val builder = StaticOverlaySettings.Builder()
                if (inputId == CLOCK_INPUT_ID) builder.setAlphaScale(0f)
                if (inputId == VIDEO_INPUT_ID) {
                    builder.setBackgroundFrameAnchor(plan.overlayAnchorX, plan.overlayAnchorY)
                        .setScale(plan.scaleX, plan.scaleY)
                }
                return builder.build()
            }
        }
        return Composition.Builder(sequences)
            .setVideoCompositorSettings(settings)
            .setTransmuxAudio(plan.keepAudio)
            .setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(overlay)))))
            .build()
    }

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
                                IllegalStateException("Bootstrap 视频生成失败：${error.message.orEmpty()}", error),
                            )
                        }
                    }
                })
            }
        }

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

    private fun solidBackground(plan: ExportPlan, workDir: File): File {
        workDir.mkdirs()
        val file = File(workDir, "bootstrap-background.png")
        val bitmap = createBitmap(plan.style.size.width, plan.style.size.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(plan.style.background)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private class BootstrapDanmuOverlay(
        private val renderer: CommentRenderer,
        private val region: PixelBounds,
        private val exportStartUs: Long,
    ) : CanvasOverlay(false) {
        @Volatile var renderedUs: Long = -1L
            private set

        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.withSave {
                translate(region.left.toFloat(), region.top.toFloat())
                renderer.draw(this, exportStartUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
            }
            renderedUs = presentationTimeUs
        }
    }

    /** 独立测试选择器：只返回请求的目标编码器，不依赖系统枚举顺序，也不做自动回退。 */
    private class RequestedVideoEncoderSelector(
        private val requestedCodecName: String,
    ) : EncoderSelector {
        override fun selectEncoderInfos(mimeType: String): ImmutableList<MediaCodecInfo> =
            ImmutableList.copyOf(
                EncoderUtil.getSupportedEncoders(mimeType).filter { it.name == requestedCodecName },
            )
    }

    /** 独立测试捕获工厂：包装 `DefaultEncoderFactory`，记录 Media3 实际创建的编码器名并绑定任务 ID。 */
    @OptIn(markerClass = [ExperimentalApi::class])
    private class CapturingEncoderFactory(
        private val delegate: Codec.EncoderFactory,
        private val taskId: String,
        private val videoCaptured: AtomicReference<String?>,
        private val audioCaptured: AtomicReference<String?>,
    ) : Codec.EncoderFactory {
        override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec {
            val codec = delegate.createForVideoEncoding(format, logSessionId)
            val name = codec.getName()
            videoCaptured.set(name)
            Log.i(
                TAG,
                "taskId=$taskId capturedVideoEncoder=$name format=${format.sampleMimeType} " +
                    "${format.width}x${format.height}@${format.frameRate}",
            )
            return codec
        }

        override fun createForAudioEncoding(format: Format, logSessionId: LogSessionId?): Codec {
            val codec = delegate.createForAudioEncoding(format, logSessionId)
            val name = codec.getName()
            audioCaptured.set(name)
            Log.i(TAG, "taskId=$taskId capturedAudioEncoder=$name")
            return codec
        }

        override fun isVideoFormatSupported(format: Format): Boolean = delegate.isVideoFormatSupported(format)

        override fun audioNeedsEncoding(): Boolean = delegate.audioNeedsEncoding()

        override fun videoNeedsEncoding(): Boolean = delegate.videoNeedsEncoding()
    }

    private companion object {
        const val TAG = "BootstrapPipeline"
        const val CAPTURE_SOURCE = "media3 Codec.getName() via Bootstrap CapturingEncoderFactory (debug-only)"
        const val PROGRESS_INTERVAL_MS = 250L
        const val SETTLE_TIMEOUT_MS = 3_000L
        const val SETTLE_INTERVAL_MS = 100L
        const val DELETE_ATTEMPTS = 3
        const val CLOCK_INPUT_ID = 0
        const val VIDEO_INPUT_ID = 1
    }
}
