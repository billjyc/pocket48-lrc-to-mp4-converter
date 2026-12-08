package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

internal object Mp4Exporter {
    fun encode(
        file: File,
        plan: ExportPlan,
        job: Job,
        onProgress: (Int) -> Unit,
    ) {
        val style = plan.style
        val (width, height) = style.size.let { it.width to it.height }
        val fps = plan.frameRateFps
        val frames = plan.frameCount
        val (codec, input) = createEncoder(plan)
        try {
            EncoderSurface(input, width, height).use { surface ->
                val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                var bitmapToRelease: Bitmap? = null
                try {
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmapToRelease = bitmap
                    val canvas = Canvas(bitmap)
                    val renderer = CommentRenderer(plan.timeline, style)
                    val output = EncoderOutput(codec, muxer)
                    var previousUs = -1L
                    var progress = -1
                    for (frame in 0 until frames) {
                        job.ensureActive()
                        output.drain(0)
                        val timestamp = frame * 1_000_000 / fps
                        val redraw = renderer.needsRedraw(previousUs, timestamp)
                        if (redraw) renderer.draw(canvas, timestamp)
                        surface.submit(if (redraw) bitmap else null, timestamp)
                        previousUs = timestamp
                        val next = ((frame + 1) * 99 / frames).toInt()
                        if (next != progress) {
                            progress = next
                            onProgress(progress)
                        }
                    }

                    codec.signalEndOfInputStream()
                    var lastOutput = SystemClock.elapsedRealtime()
                    while (!output.ended) {
                        job.ensureActive()
                        if (output.drain(10_000)) lastOutput = SystemClock.elapsedRealtime()
                        check(SystemClock.elapsedRealtime() - lastOutput < 15_000) { "编码器响应超时" }
                    }
                    output.finish(frames * 1_000_000 / fps)
                } finally {
                    bitmapToRelease?.recycle()
                    muxer.release()
                }
            }
        } finally {
            input.release()
            codec.release()
        }
    }

    private fun createEncoder(plan: ExportPlan): Pair<MediaCodec, Surface> {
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
        val candidates = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter {
            it.isEncoder && mime in it.supportedTypes && runCatching {
                val caps = it.getCapabilitiesForType(mime)
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in caps.colorFormats &&
                    (caps.videoCapabilities?.areSizeAndRateSupported(width, height, fps.toDouble()) == true)
            }.getOrDefault(false)
        }.sortedBy { if (Build.VERSION.SDK_INT >= 29) !it.isHardwareAccelerated else false }
        var failure: Exception? = null
        for (candidate in candidates) {
            var codec: MediaCodec? = null
            var surface: Surface? = null
            try {
                codec = MediaCodec.createByCodecName(candidate.name)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec.createInputSurface()
                codec.start()
                return codec to surface
            } catch (error: Exception) {
                failure = error
                surface?.release()
                codec?.release()
            }
        }
        throw IllegalStateException("设备无法编码 ${style.size} / ${fps} FPS 的 H.264 视频", failure)
    }

    private class EncoderOutput(private val codec: MediaCodec, private val muxer: MediaMuxer) {
        private val info = MediaCodec.BufferInfo()
        private var track = -1
        private var samples = 0L
        var ended = false
            private set

        @Suppress("DEPRECATION") // Older codecs can still report a buffer-table change.
        fun drain(timeoutUs: Long): Boolean {
            var received = false
            while (!ended) {
                when (val index = codec.dequeueOutputBuffer(info, if (received) 0 else timeoutUs)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> return received
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(track == -1) { "编码器重复切换输出格式" }
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    }
                    MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> {
                        check(index >= 0) { "编码器返回无效缓冲区" }
                        try {
                            ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                val data = checkNotNull(codec.getOutputBuffer(index))
                                info.flags = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                                muxer.writeSampleData(track, data, info)
                                samples++
                            }
                        } finally {
                            codec.releaseOutputBuffer(index, false)
                        }
                    }
                }
                received = true
            }
            return received
        }

        fun finish(durationUs: Long) {
            check(samples > 0) { "编码器没有生成视频帧" }
            info.set(0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            muxer.writeSampleData(track, ByteBuffer.allocateDirect(0), info)
            muxer.stop()
        }
    }
}
