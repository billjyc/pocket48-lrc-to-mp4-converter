package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.util.Log
import android.view.Surface
import androidx.core.graphics.withSave
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.locks.LockSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

internal object Mp4Exporter {
    suspend fun encode(file: File, plan: ExportPlan, onProgress: (Int) -> Unit) {
        encode(file, plan, null, null, onProgress)
    }

    suspend fun encode(file: File, plan: ExportPlan, images: BackgroundImageFiles?, onProgress: (Int) -> Unit) {
        encode(file, plan, images, null, onProgress)
    }

    /**
     * 编码并返回实际使用的视频编码器名（来自已创建 [MediaCodec] 实例的 `getName()`）。
     * [expectedCodecName] 非空时为路径 A：只允许该编码器，不匹配候选时直接失败，不静默回退。
     */
    internal suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        expectedCodecName: String?,
        onProgress: (Int) -> Unit,
        foregroundGate: ExportForegroundGate = ExportForegroundGate.Allow,
    ): String = withContext(Dispatchers.IO) {
        encodeOnWorker(file, plan, images, expectedCodecName, onProgress, foregroundGate)
    }

    private suspend fun encodeOnWorker(
        file: File, plan: ExportPlan, images: BackgroundImageFiles?,
        expectedCodecName: String?, onProgress: (Int) -> Unit,
        foregroundGate: ExportForegroundGate,
    ): String {
        checkWorkingSpace(file)
        val selected = createEncoder(plan, expectedCodecName)
        val codec = selected.codec
        val input = selected.surface
        withCleanup(codec::release) {
            withCleanup(input::release) {
                supervisorScope {
                    val progress = EncoderProgress(plan.frameCount)
                    // Surface input and synchronous codec output are independent. The writer
                    // exclusively owns output buffers and the muxer until it returns.
                    val output = async(Dispatchers.IO) {
                        try {
                            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            withCleanup(muxer::release) {
                                drain(codec, muxer, plan, progress, coroutineContext.job, onProgress)
                            }
                        } catch (error: Throwable) {
                            progress.failed(error)
                            if (error is Exception && error !is CancellationException) {
                                tryCleanup(error) { discardWhileProducerStops(codec, coroutineContext.job) }
                            }
                            throw error
                        }
                    }
                    try {
                        render(file, input, plan, images, progress, coroutineContext.job, foregroundGate)
                        progress.checkHealthy()
                        codec.signalEndOfInputStream()
                        output.await()
                    } finally {
                        // Leave the codec alive until all acquired output buffers have returned.
                        withContext(NonCancellable) { output.cancelAndJoin() }
                    }
                }
            }
        }
        return selected.codecName
    }

    private suspend fun render(
        file: File, input: Surface, plan: ExportPlan, images: BackgroundImageFiles?,
        progress: EncoderProgress, job: Job, foregroundGate: ExportForegroundGate,
    ) {
        val style = plan.style
        val width = style.size.width
        val height = style.size.height
        val custom = style.customBackground
        val composition = custom?.let { BackgroundComposition(it, style.size) }
        val region = style.commentBounds
        val layerWidth = if (custom == null) width else region.width
        val layerHeight = if (custom == null) height else region.height
        EncoderSurface(input, width, height, composition?.region).use { surface ->
            if (custom != null && composition != null) {
                job.ensureActive()
                val image = checkNotNull(images).decode(custom.image, maxOf(width, height))
                withCleanup(image::recycle) {
                    val background = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    withCleanup(background::recycle) {
                        composition.drawBackground(Canvas(background), image)
                        job.ensureActive()
                        surface.setBackground(background)
                    }
                }
            }
            val layer = if (layerWidth > 0 && layerHeight > 0) {
                Bitmap.createBitmap(layerWidth, layerHeight, Bitmap.Config.ARGB_8888)
            } else null
            withCleanup({ layer?.recycle() }) {
                val canvas = layer?.let(::Canvas)
                val renderer = if (region.width > 0 && region.height > 0) {
                    CommentRenderer(plan.timeline, style, region.width, region.height)
                } else null
                var previousUs = -1L
                for (frame in 0 until plan.frameCount) {
                    // P2-01：每帧提交前在安全边界等待前台准入；临时失焦挂起，系统撤销/用户取消立即中断。
                    if (!foregroundGate.awaitAdmission()) {
                        throw ExportForegroundInterruptedException()
                    }
                    do {
                        job.ensureActive()
                        progress.checkHealthy()
                        if (progress.hasInputCapacity(frame)) break
                        LockSupport.parkNanos(2_000_000)
                    } while (true)
                    if (frame % 120 == 0L) checkWorkingSpace(file)
                    val projectTimeUs = plan.clip.projectTimeUs(frame)
                    val redraw = canvas != null && (frame == 0L || renderer?.needsRedraw(previousUs, projectTimeUs) == true)
                    if (redraw && canvas != null) {
                        if (custom == null) {
                            canvas.drawColor(style.background)
                            canvas.withSave {
                                translate(region.left.toFloat(), region.top.toFloat())
                                renderer?.draw(this, projectTimeUs, Color.TRANSPARENT)
                            }
                        } else {
                            checkNotNull(layer).eraseColor(Color.TRANSPARENT)
                            renderer?.draw(canvas, projectTimeUs, Color.TRANSPARENT)
                        }
                    }
                    surface.submit(if (redraw) layer else null, plan.presentationTimeUs(frame))
                    previousUs = projectTimeUs
                }
            }
        }
    }

    @Suppress("DEPRECATION") // Older codecs can still report a buffer-table change.
    private fun drain(
        codec: MediaCodec,
        muxer: MediaMuxer,
        plan: ExportPlan,
        progress: EncoderProgress,
        job: Job,
        onProgress: (Int) -> Unit,
    ) {
        val info = MediaCodec.BufferInfo()
        var track = -1
        var lastProgress = -1
        while (true) {
            job.ensureActive()
            progress.checkHealthy()
            when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(track == -1) { "编码器重复切换输出格式" }
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                else -> {
                    check(index >= 0) { "编码器返回无效缓冲区：$index" }
                    val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    withCleanup({ codec.releaseOutputBuffer(index, false) }) {
                        job.ensureActive()
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            check(track >= 0) { "编码器在输出视频格式前返回了样本" }
                            check(info.flags and MediaCodec.BUFFER_FLAG_PARTIAL_FRAME == 0) {
                                "编码器返回了无法封装的半帧数据"
                            }
                            check(info.presentationTimeUs in 0 until plan.presentationEndUs) { "编码器返回了超出时长的时间戳" }
                            val data = checkNotNull(codec.getOutputBuffer(index)) { "编码器未返回样本数据" }
                            check(info.offset >= 0 && info.offset.toLong() + info.size <= data.capacity()) {
                                "编码器返回的样本超出缓冲区"
                            }
                            data.limit(info.offset + info.size)
                            data.position(info.offset)
                            info.flags = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                            muxer.writeSampleData(track, data, info)
                            val percent = progress.sampleWritten()
                            if (percent != lastProgress) {
                                lastProgress = percent
                                onProgress(percent)
                            }
                        }
                    }
                    if (ended) break
                }
            }
        }
        job.ensureActive()
        check(progress.writtenFrames == plan.frameCount) {
            "编码帧数不匹配：预计 ${plan.frameCount}，实际 ${progress.writtenFrames}"
        }
        info.set(0, 0, plan.presentationEndUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        muxer.writeSampleData(track, ByteBuffer.allocateDirect(0), info)
        muxer.stop()
    }

    private fun discardWhileProducerStops(codec: MediaCodec, job: Job) {
        // Free output slots when the muxer fails while EGL is still submitting a frame.
        val info = MediaCodec.BufferInfo()
        val start = System.nanoTime()
        while (job.isActive && System.nanoTime() - start < 2_000_000_000L) {
            val index = codec.dequeueOutputBuffer(info, 10_000)
            if (index >= 0) {
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    private fun checkWorkingSpace(file: File) {
        val directory = checkNotNull(file.parentFile) { "找不到编码缓存目录" }
        check(directory.usableSpace >= 16L * 1024 * 1024) { "编码缓存空间不足，请释放存储空间后重试" }
    }

    private data class SelectedEncoder(
        val codec: MediaCodec,
        val surface: Surface,
        val codecName: String,
    )

    private fun createEncoder(plan: ExportPlan, expectedCodecName: String?): SelectedEncoder {
        val style = plan.style
        val width = style.size.width
        val height = style.size.height
        val fps = plan.frameRateFps
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_BIT_RATE, width * height * 4)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val failure = if (expectedCodecName != null) {
            IllegalStateException("设备无法使用已验证编码器 $expectedCodecName 编码 ${style.size} / $fps FPS 的 H.264 视频")
        } else {
            IllegalStateException("设备无法编码 ${style.size} / $fps FPS 的 H.264 视频")
        }
        val eligible = avcSurfaceEncoders().filter { it.supports(width, height, fps) }
            .map { it.info }
            .sortedBy { Build.VERSION.SDK_INT >= 29 && !it.isHardwareAccelerated }
        // 路径 A 只保留已验证编码器，候选为空或启动失败时 Fail Closed，不回退到其他编码器。
        val candidates = if (expectedCodecName != null) {
            eligible.filter { it.name == expectedCodecName }
        } else {
            eligible
        }
        for (candidate in candidates) {
            var codec: MediaCodec? = null
            var surface: Surface? = null
            try {
                codec = MediaCodec.createByCodecName(candidate.name)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec.createInputSurface()
                codec.start()
                val actualName = codec.name
                Log.i(TAG, "Encoding with requested=${candidate.name} actual=$actualName: ${width}x${height} at $fps FPS")
                return SelectedEncoder(codec, surface, actualName)
            } catch (error: Throwable) {
                tryCleanup(error) { surface?.release() }
                tryCleanup(error) { codec?.release() }
                if (error is CancellationException || error is Error) throw error
                Log.w(TAG, "Could not start ${candidate.name}", error)
                failure.addSuppressed(error)
            }
        }
        throw failure
    }

    private inline fun <T> withCleanup(close: () -> Unit, block: () -> T): T {
        val result = try {
            block()
        } catch (error: Throwable) {
            tryCleanup(error, close)
            throw error
        }
        close()
        return result
    }

    private inline fun tryCleanup(failure: Throwable, close: () -> Unit) {
        try {
            close()
        } catch (cleanup: Throwable) {
            if (cleanup !== failure) failure.addSuppressed(cleanup)
            Log.w(TAG, "Could not release an encoding resource", cleanup)
        }
    }

    private const val TAG = "Mp4Exporter"
}
