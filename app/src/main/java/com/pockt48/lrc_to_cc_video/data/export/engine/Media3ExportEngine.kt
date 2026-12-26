package com.pockt48.lrc_to_cc_video.data.export.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Clock
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameCache
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderCapture
import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderControl
import com.pockt48.lrc_to_cc_video.data.export.ExportForegroundInterruptedException
import com.pockt48.lrc_to_cc_video.data.export.SpeechRenderer
import com.pockt48.lrc_to_cc_video.data.export.scanAvcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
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
        encoderControl: ExportEncoderControl,
        onProgress: (Int) -> Unit,
    ): ExportEncoderCapture {
        val videoCaptured = AtomicReference<String?>(null)
        val audioCaptured = AtomicReference<String?>(null)
        plan.concatenation?.let { concatenated ->
            val video = if (plan.composition) {
                val asset = requireNotNull(plan.video) { "完整合成缺少视频素材" }
                CompositionVideo(uriOf(asset.access), asset.metadata)
            } else null
            encodeConcatenated(
                file = file,
                plan = plan,
                concatenated = concatenated,
                video = video,
                images = images,
                encoderControl = encoderControl,
                videoCaptured = videoCaptured,
                audioCaptured = audioCaptured,
                onProgress = onProgress,
            )
            return captureOf(encoderControl, videoCaptured, audioCaptured)
        }
        if (plan.composition) {
            val video = requireNotNull(plan.video) { "完整合成缺少视频素材" }
            encodeComposition(
                file,
                plan,
                CompositionVideo(uriOf(video.access), video.metadata),
                images,
                encoderControl,
                videoCaptured,
                audioCaptured,
                onProgress,
            )
            return captureOf(encoderControl, videoCaptured, audioCaptured)
        }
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
            val region = style.renderCommentBounds
            val renderer = CommentRenderer(plan.timeline, style, region.width, region.height)
            val overlay = DanmuOverlay(renderer, region, plan.clip.startUs)
                .apply { setCanvasSize(style.size.width, style.size.height) }
            val outputDurationMs = (plan.presentationEndUs + 999) / 1_000
            val edited = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(source))
                    .setImageDurationMs(outputDurationMs)
                    .build(),
            )
                // 按计划帧数的结束时间驱动图片输入；只用 durationMs 时 Media3 会按
                // round(duration * fps) 少生成非整秒裁剪的末帧（N1）。
                .setDurationUs(plan.presentationEndUs)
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
            run(
                file = file,
                plan = plan,
                overlay = overlay,
                totalUs = plan.durationMs.coerceAtLeast(1) * 1_000L,
                composition = false,
                onProgress = onProgress,
                encoderControl = encoderControl,
                videoCaptured = videoCaptured,
                audioCaptured = audioCaptured,
            ) { transformer -> transformer.start(edited, file.path) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (source.exists()) source.delete()
            }
        }
        return captureOf(encoderControl, videoCaptured, audioCaptured)
    }

    private fun captureOf(
        control: ExportEncoderControl,
        videoCaptured: AtomicReference<String?>,
        audioCaptured: AtomicReference<String?>,
    ) = ExportEncoderCapture(
        taskId = control.taskId,
        requestedCodecName = control.expectedCodecName,
        capturedVideoCodecName = videoCaptured.get(),
        capturedAudioCodecName = audioCaptured.get(),
        captureSource = EncoderCaptureFactory.CAPTURE_SOURCE,
    )

    /** 素材访问方式转 Media3 可读 URI：私有副本走 file URI，授权引用走 content URI。 */
    private fun uriOf(access: VideoAssetAccess): Uri = when (access) {
        is VideoAssetAccess.Uri -> Uri.parse(access.uri)
        is VideoAssetAccess.File -> Uri.fromFile(File(access.path))
        VideoAssetAccess.Unavailable -> error("视频素材已失效，请重新导入后再导出")
    }

    /**
     * 合成导出：透明图片时钟 → 视频副流 → 不透明背景 → 顶层弹幕。
     *
     * 顺序与 Phase 10.4 冻结的构造一致。视频 item 不调用 `setFrameRate`，否则会先删掉
     * 取帧所需的源帧率，[PreviousFrameEffect] 将失去前驱与后继。音轨单独成序列并直通，
     * 避免转码抹平源时间轴的空洞。
     */
    suspend fun encodeComposition(
        file: File,
        plan: ExportPlan,
        video: CompositionVideo,
        images: BackgroundImageFiles?,
        encoderControl: ExportEncoderControl = ExportEncoderControl(taskId = "", expectedCodecName = null),
        videoCaptured: AtomicReference<String?> = AtomicReference(),
        audioCaptured: AtomicReference<String?> = AtomicReference(),
        onProgress: (Int) -> Unit,
    ) {
        val style = plan.style
        val picture = style.customBackground
        val background = withContext(Dispatchers.IO) {
            if (picture != null) {
                stagedBackground(requireNotNull(images) { "缺少背景图访问器" }.path(picture.image))
            } else {
                solidBackground(style)
            }
        }
        try {
            val compositionPlan = withContext(Dispatchers.IO) {
                CompositionPlan.of(
                    clip = plan.clip,
                    style = style,
                    metadata = video.metadata,
                    videoStartUs = prerollStartUs(video.uri, plan.clip.startUs),
                )
            }
            val region = style.renderCommentBounds
            val renderer = CommentRenderer(plan.timeline, style, region.width, region.height)
            val overlay = DanmuOverlay(
                renderer, region, plan.clip.startUs, style.speech?.let { SpeechRenderer(style) },
            )
                .apply { setCanvasSize(style.size.width, style.size.height) }
            val composition = composition(
                plan = compositionPlan,
                video = video.uri,
                background = Uri.fromFile(background),
                overlay = overlay,
            )
            run(
                file = file,
                plan = plan,
                overlay = overlay,
                totalUs = compositionPlan.durationUs,
                composition = true,
                onProgress = onProgress,
                encoderControl = encoderControl,
                videoCaptured = videoCaptured,
                audioCaptured = audioCaptured,
            ) { transformer -> transformer.start(composition, file.path) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (background.exists()) background.delete()
            }
        }
    }

    /**
     * 多片段合并导出：单次 Composition 渲染 + 单次编码/封装，不拼接压缩文件。
     * - 视频序列按用户顺序放置裁剪后的多个 item（重叠片段重复出现），每段保留预滚与首帧保持；
     * - 音频同样按段顺序串行并统一重编码为 AAC，避免直接复用带间隙的压缩包；
     * - 弹幕层按全局输出 PTS 映射到对应片段的源时间，重建每段弹幕上下文。
     */
    private suspend fun encodeConcatenated(
        file: File,
        plan: ExportPlan,
        concatenated: com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedPlan,
        video: CompositionVideo?,
        images: BackgroundImageFiles?,
        encoderControl: ExportEncoderControl,
        videoCaptured: AtomicReference<String?>,
        audioCaptured: AtomicReference<String?>,
        onProgress: (Int) -> Unit,
    ) {
        val style = plan.style
        val picture = style.customBackground
        val background = withContext(Dispatchers.IO) {
            if (picture != null) {
                stagedBackground(requireNotNull(images) { "缺少背景图访问器" }.path(picture.image))
            } else {
                solidBackground(style)
            }
        }
        try {
            val region = style.renderCommentBounds
            val renderers = concatenated.segments.map { segment ->
                val clip = com.pockt48.lrc_to_cc_video.domain.model.ExportClip(
                    startUs = segment.startUs,
                    endUs = segment.endUs,
                    keepContext = segment.keepContext,
                    frameRateFps = plan.frameRateFps,
                )
                segment to CommentRenderer(clip.comments(plan.timeline), style, region.width, region.height)
            }
            val overlay = ConcatenatedDanmuOverlay(
                renderers, region, concatenated, style.speech?.let { SpeechRenderer(style) },
            )
                .apply { setCanvasSize(style.size.width, style.size.height) }
            if (video == null) {
                // 纯弹幕合并：单张背景图片作为时钟，由弹幕层按全局 PTS 映射各段弹幕。
                val outputDurationMs = (plan.presentationEndUs + 999) / 1_000
                val edited = EditedMediaItem.Builder(
                    MediaItem.Builder()
                        .setUri(Uri.fromFile(background))
                        .setImageDurationMs(outputDurationMs)
                        .build(),
                )
                    .setDurationUs(plan.presentationEndUs)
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
                run(
                    file = file,
                    plan = plan,
                    overlay = overlay,
                    totalUs = concatenated.totalDurationUs.coerceAtLeast(1L),
                    composition = false,
                    onProgress = onProgress,
                    encoderControl = encoderControl,
                    videoCaptured = videoCaptured,
                    audioCaptured = audioCaptured,
                ) { transformer -> transformer.start(edited, file.path) }
                return
            }
            val segmentPlans = withContext(Dispatchers.IO) {
                concatenated.segments.map { segment ->
                    val clip = com.pockt48.lrc_to_cc_video.domain.model.ExportClip(
                        startUs = segment.startUs,
                        endUs = segment.endUs,
                        keepContext = segment.keepContext,
                        frameRateFps = plan.frameRateFps,
                    )
                    CompositionPlan.of(
                        clip = clip,
                        style = style,
                        metadata = video.metadata,
                        videoStartUs = prerollStartUs(video.uri, segment.startUs),
                    )
                }
            }
            val geometry = segmentPlans.first()
            fun canvasImage() = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(background))
                    .setImageDurationMs((plan.presentationEndUs + 999) / 1_000)
                    .build(),
            )
                .setDurationUs(plan.presentationEndUs)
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
                        ),
                    ),
                )
                .build()
            fun clipped(fromUs: Long, toUs: Long) = MediaItem.Builder()
                .setUri(video.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionUs(fromUs)
                        .setEndPositionUs(toUs)
                        .build(),
                )
                .build()
            val videoItems = segmentPlans.mapIndexed { index, segmentPlan ->
                EditedMediaItem.Builder(clipped(segmentPlan.videoStartUs, segmentPlan.videoEndUs))
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(
                                Crop(segmentPlan.cropLeft, segmentPlan.cropRight, segmentPlan.cropBottom, segmentPlan.cropTop),
                                FrameCache(2),
                                PreviousFrameEffect(
                                    segmentPlan.preRollUs,
                                    segmentPlan.durationUs,
                                    plan.frameRateFps,
                                    outputStartUs = concatenated.segments[index].outputOffsetUs,
                                ),
                            ),
                        ),
                    )
                    .setRemoveAudio(true)
                    .build()
            }
            val sequences = mutableListOf(
                EditedMediaItemSequence.withVideoFrom(listOf(canvasImage())),
                EditedMediaItemSequence.withVideoFrom(videoItems),
                EditedMediaItemSequence.withVideoFrom(listOf(canvasImage())),
            )
            val keepAudio = plan.audio == com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original
            if (keepAudio) {
                val audioItems = concatenated.segments.audioRuns().map { segment ->
                    EditedMediaItem.Builder(clipped(segment.startUs, segment.endUs).buildUpon().setTag(segment).build())
                        .setRemoveVideo(true)
                        .build()
                }
                sequences.add(EditedMediaItemSequence.withAudioFrom(audioItems))
            }
            val settings = object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>) =
                    Size(geometry.canvasWidthPx, geometry.canvasHeightPx)

                override fun getOverlaySettings(
                    inputId: Int,
                    presentationTimeUs: Long,
                ): StaticOverlaySettings {
                    val builder = StaticOverlaySettings.Builder()
                    if (inputId == CLOCK_INPUT_ID) builder.setAlphaScale(0f)
                    if (inputId == VIDEO_INPUT_ID) {
                        builder.setBackgroundFrameAnchor(geometry.overlayAnchorX, geometry.overlayAnchorY)
                            .setScale(geometry.scaleX, geometry.scaleY)
                    }
                    return builder.build()
                }
            }
            val composition = Composition.Builder(sequences)
                .setVideoCompositorSettings(settings)
                // 合并边界必须统一重编码音频，不能直接透传各段压缩包。
                .setTransmuxAudio(false)
                .setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(overlay)))))
                .build()
            run(
                file = file,
                plan = plan,
                overlay = overlay,
                totalUs = concatenated.totalDurationUs.coerceAtLeast(1L),
                composition = true,
                onProgress = onProgress,
                encoderControl = encoderControl,
                videoCaptured = videoCaptured,
                audioCaptured = audioCaptured,
            ) { transformer -> transformer.start(composition, file.path) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (background.exists()) background.delete()
            }
        }
    }

    private suspend fun run(
        file: File,
        plan: ExportPlan,
        overlay: ProgressOverlay,
        totalUs: Long,
        composition: Boolean,
        onProgress: (Int) -> Unit,
        encoderControl: ExportEncoderControl,
        videoCaptured: AtomicReference<String?>,
        audioCaptured: AtomicReference<String?>,
        start: (Transformer) -> Unit,
    ) {
        val main = Dispatchers.Main.immediate
        val eligibleEncoderNames = if (encoderControl.expectedCodecName == null) {
            withContext(Dispatchers.IO) { eligibleVideoEncoderNames(plan) }
        } else {
            null
        }
        val transformer = withContext(main) {
            transformer(
                composition, encoderControl, eligibleEncoderNames, videoCaptured, audioCaptured,
                concatenateAudio = plan.concatenation != null &&
                    plan.audio == com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original,
            )
        }
        try {
            coroutineScope {
                val progress = launch {
                    val holder = ProgressHolder()
                    var lastPercent = 0
                    while (isActive) {
                        // P2-01：暂停/撤销期间进度循环同样等待准入；系统撤销立即终止编码，不留残片。
                        if (!encoderControl.foregroundGate.awaitAdmission()) {
                            throw ExportForegroundInterruptedException()
                        }
                        delay(PROGRESS_INTERVAL_MS)
                        val state = withContext(main) { transformer.getProgress(holder) }
                        // 静态图片输入时 Transformer 从第一帧起就返回 100，不能当作进度；
                        // 此时改用弹幕层已渲染到的输出时间轴位置，反映真实处理进度且不伪造百分比。
                        val sample = if (state == Transformer.PROGRESS_STATE_AVAILABLE && holder.progress in 1..99) {
                            holder.progress
                        } else {
                            val renderedUs = overlay.renderedUs
                            if (renderedUs <= 0L) 0 else ((renderedUs * 100) / totalUs).toInt().coerceIn(0, 99)
                        }
                        // getProgress 的估算值会抖动（合成路径实测 99 之后回落 98），对外进度必须
                        // 单调，因此只允许持平或上升；是否完成由 Transformer 的 onCompleted 决定。
                        lastPercent = sample.coerceAtLeast(lastPercent)
                        onProgress(lastPercent)
                    }
                }
                try {
                    if (!encoderControl.foregroundGate.awaitAdmission()) {
                        throw ExportForegroundInterruptedException()
                    }
                    withContext(main) { start(transformer) }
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
     * 合成路径关闭编码器回退并隔离解码背压；纯弹幕路径维持既有设置。
     *
     * `DefaultEncoderFactory` 默认开启回退，会把超规格尺寸与不可用 MIME 静默降级成另一个
     * 分辨率或编码格式，且仍以成功返回（Phase 10.4 G6 补测）。合成必须显式关闭，
     * 让不支持的请求以 `ERROR_CODE_ENCODER_INIT_FAILED` 失败而不是交付非预期成片。
     *
     * B-04：路径 A 通过 [EncoderCaptureFactory.requestedVideoEncoderSelector] 限定已验证编码器；
     * 路径 B 通过精确规格可用的编码器集合限定候选（硬件优先），避免 Media3 默认选择落到
     * 不支持精确规格、被自动对齐改尺寸的编码器（N2）。两者均包装捕获工厂记录 `Codec.getName()`。
     */
    private fun transformer(
        composition: Boolean,
        encoderControl: ExportEncoderControl,
        eligibleEncoderNames: List<String>?,
        videoCaptured: AtomicReference<String?>,
        audioCaptured: AtomicReference<String?>,
        concatenateAudio: Boolean,
    ): Transformer {
        val builder = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
        val factoryBuilder = DefaultEncoderFactory.Builder(context)
        if (composition) {
            builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
            factoryBuilder.setEnableFallback(false).setEnableFormatFallback(false)
            if (Build.VERSION.SDK_INT >= 31 || concatenateAudio) {
                val decoder = DefaultDecoderFactory.Builder(context).build()
                val videoDecoder = if (Build.VERSION.SDK_INT >= 31) SinglePendingDecoderFactory(decoder) else decoder
                val standard = DefaultAssetLoaderFactory(context, videoDecoder, Clock.DEFAULT, null)
                builder.setAssetLoaderFactory(
                    if (concatenateAudio) ConcatenatedAudioLoader(context, standard, decoder) else standard,
                )
            }
        }
        val verified = encoderControl.expectedCodecName
        if (verified != null) {
            factoryBuilder.setVideoEncoderSelector(
                EncoderCaptureFactory.requestedVideoEncoderSelector(verified),
            )
            factoryBuilder.setEnableFormatFallback(false)
        } else if (eligibleEncoderNames != null) {
            factoryBuilder.setVideoEncoderSelector(
                EncoderCaptureFactory.allowedVideoEncoderSelector(eligibleEncoderNames),
            )
            factoryBuilder.setEnableFormatFallback(false)
        }
        val delegate = factoryBuilder.build()
        builder.setEncoderFactory(
            EncoderCaptureFactory.capturing(delegate, encoderControl.taskId, videoCaptured, audioCaptured, concatenateAudio),
        )
        return builder.build()
    }

    /** 路径 B 的受控候选：与 Legacy 同口径，只保留精确支持请求宽/高/FPS 的编码器，硬件优先。 */
    private fun eligibleVideoEncoderNames(plan: ExportPlan): List<String> {
        val width = plan.style.size.width
        val height = plan.style.size.height
        val fps = plan.frameRateFps
        return scanAvcSurfaceEncoders().encoders
            .filter { it.supports(width, height, fps) }
            .sortedBy { Build.VERSION.SDK_INT >= 29 && !it.info.isHardwareAccelerated }
            .map { it.info.name }
    }

    private fun composition(
        plan: CompositionPlan,
        video: Uri,
        background: Uri,
        overlay: DanmuOverlay,
    ): Composition {
        fun canvasImage() = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(background)
                .setImageDurationMs(plan.outputDurationMs)
                .build(),
        )
            // 时钟/图片输入必须覆盖完整计划帧数，避免非整秒裁剪时 Media3 少生成末帧。
            .setDurationUs(plan.presentationEndUs)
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
        // 时钟必须是第一路，才能在 getOverlaySettings 里按固定输入序号置为全透明。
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

    /**
     * G3：非零起点在视频 item 内前移 ≥500ms 取前一同步帧预滚；0 起点没有预滚空间，
     * 交给 [SinglePendingDecoderFactory] 消除启动丢帧。
     */
    private fun prerollStartUs(uri: Uri, startUs: Long): Long {
        if (startUs <= 0L) return 0L
        val descriptor = requireNotNull(context.contentResolver.openFileDescriptor(uri, "r")) {
            "无法读取视频素材：$uri"
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(descriptor.fileDescriptor)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("素材没有视频轨道：$uri")
            extractor.selectTrack(track)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var previousUs = -1L
            while (extractor.sampleTime >= 0) {
                val ptsUs = extractor.sampleTime
                if (ptsUs <= startUs) previousUs = maxOf(previousUs, ptsUs)
                if (ptsUs > startUs && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) break
                if (!extractor.advance()) break
            }
            check(previousUs >= 0) { "无法确定 ${startUs}µs 之前的解码起点" }
            extractor.seekTo(
                (previousUs - PREROLL_MARGIN_US).coerceAtLeast(0),
                MediaExtractor.SEEK_TO_PREVIOUS_SYNC,
            )
            val syncUs = extractor.sampleTime
            return if (syncUs in 0..previousUs) syncUs else previousUs
        } finally {
            extractor.release()
            descriptor.close()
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

    private interface ProgressOverlay {
        /** 最近一次绘制的输出时间轴位置，供进度估算使用；-1 表示尚未绘制任何帧。 */
        val renderedUs: Long
    }

    private class DanmuOverlay(
        private val renderer: CommentRenderer,
        private val region: PixelBounds,
        private val exportStartUs: Long,
        private val speech: SpeechRenderer? = null,
    ) : CanvasOverlay(false), ProgressOverlay {
        @Volatile override var renderedUs: Long = -1L
            private set

        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.save()
            canvas.translate(region.left.toFloat(), region.top.toFloat())
            renderer.draw(canvas, exportStartUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
            canvas.restore()
            speech?.prepare(exportStartUs + presentationTimeUs)?.draw(canvas)
            renderedUs = presentationTimeUs
        }
    }

    private class ConcatenatedDanmuOverlay(
        private val renderers: List<Pair<com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedSegment, CommentRenderer>>,
        private val region: PixelBounds,
        private val plan: com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedPlan,
        private val speech: SpeechRenderer?,
    ) : CanvasOverlay(false), ProgressOverlay {
        @Volatile override var renderedUs: Long = -1L
            private set

        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val sourceTimeUs = plan.sourceTimeUs(presentationTimeUs)
            if (sourceTimeUs != null) {
                val segment = plan.segmentAt(presentationTimeUs) ?: plan.segments.last()
                val renderer = renderers.firstOrNull { it.first.clipId == segment.clipId }?.second
                if (renderer != null) {
                    canvas.save()
                    canvas.translate(region.left.toFloat(), region.top.toFloat())
                    renderer.draw(canvas, sourceTimeUs, CommentRenderer.TRANSPARENT)
                    canvas.restore()
                }
                speech?.prepare(sourceTimeUs)?.draw(canvas)
            }
            renderedUs = presentationTimeUs
        }
    }

    private companion object {
        const val TAG = "Media3ExportEngine"
        const val PROGRESS_INTERVAL_MS = 250L
        const val SETTLE_TIMEOUT_MS = 3_000L
        const val SETTLE_INTERVAL_MS = 100L
        const val DELETE_ATTEMPTS = 3
        const val PREROLL_MARGIN_US = 500_000L
        const val CLOCK_INPUT_ID = 0
        const val VIDEO_INPUT_ID = 1
    }
}

/** 合成路径的视频输入：素材由上层解析为可读 [uri]，元数据来自导入期登记。 */
internal data class CompositionVideo(
    val uri: Uri,
    val metadata: VideoMetadata,
)
