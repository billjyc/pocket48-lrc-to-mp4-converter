package com.pockt48.lrc_to_cc_video.data.export.engine

import android.media.MediaCodecInfo
import android.media.metrics.LogSessionId
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import com.google.common.collect.ImmutableList
import java.util.concurrent.atomic.AtomicReference

/**
 * 生产编码器选择与身份捕获（B-04），复用 B-02.5 Bootstrap 已验证的 Media3 机制：
 *
 * - 路径 A：通过 [RequestedVideoEncoderSelector] 限定已验证编码器，关闭回退，避免静默降级；
 * - 路径 B：通过 [AllowedVideoEncoderSelector] 限定在设备当前规格可用编码器集合内，仅记录实际编码器；
 * - [CapturingEncoderFactory] 包装 [Codec.EncoderFactory]，捕获 `Codec.getName()` 并绑定任务 ID。
 */
@OptIn(markerClass = [UnstableApi::class])
internal object EncoderCaptureFactory {
    /** 捕获实际创建的编码器名，写入给定 [videoCaptured]/[audioCaptured]。 */
    @OptIn(markerClass = [ExperimentalApi::class])
    fun capturing(
        delegate: Codec.EncoderFactory,
        taskId: String,
        videoCaptured: AtomicReference<String?>,
        audioCaptured: AtomicReference<String?>,
        concatenateAudio: Boolean,
    ): Codec.EncoderFactory = CapturingEncoderFactory(delegate, taskId, videoCaptured, audioCaptured, concatenateAudio)

    /** 仅返回目标编码器，不依赖系统枚举顺序，也不自动回退。 */
    fun requestedVideoEncoderSelector(codecName: String): EncoderSelector =
        RequestedVideoEncoderSelector(codecName)

    /**
     * 仅允许给定编码器列表，并严格保持调用方给定的优先顺序（硬件优先、同类型保持枚举顺序）。
     * 列表为空时返回空候选，由 Media3 直接失败，避免回退到未声明或不支持精确规格的编码器。
     */
    fun allowedVideoEncoderSelector(allowedCodecNamesInOrder: List<String>): EncoderSelector =
        AllowedVideoEncoderSelector(allowedCodecNamesInOrder)

    @OptIn(markerClass = [ExperimentalApi::class])
    private class CapturingEncoderFactory(
        private val delegate: Codec.EncoderFactory,
        private val taskId: String,
        private val videoCaptured: AtomicReference<String?>,
        private val audioCaptured: AtomicReference<String?>,
        private val concatenateAudio: Boolean,
    ) : Codec.EncoderFactory {
        override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec {
            val codec = delegate.createForVideoEncoding(format, logSessionId)
            val name = codec.getName()
            videoCaptured.set(name)
            Log.i(TAG, "taskId=$taskId capturedVideoEncoder=$name format=${format.sampleMimeType} ${format.width}x${format.height}")
            return codec
        }

        override fun createForAudioEncoding(format: Format, logSessionId: LogSessionId?): Codec {
            val codec = delegate.createForAudioEncoding(format, logSessionId)
            val name = codec.getName()
            audioCaptured.set(name)
            Log.i(TAG, "taskId=$taskId capturedAudioEncoder=$name")
            return if (concatenateAudio && name == "c2.android.aac.encoder") {
                ConcatenatedAacEncoder(codec, format)
            } else {
                codec
            }
        }

        override fun isVideoFormatSupported(format: Format): Boolean = delegate.isVideoFormatSupported(format)

        override fun audioNeedsEncoding(): Boolean = delegate.audioNeedsEncoding()

        override fun videoNeedsEncoding(): Boolean = delegate.videoNeedsEncoding()
    }

    private class RequestedVideoEncoderSelector(
        private val requestedCodecName: String,
    ) : EncoderSelector {
        override fun selectEncoderInfos(mimeType: String): ImmutableList<MediaCodecInfo> =
            ImmutableList.copyOf(
                EncoderUtil.getSupportedEncoders(mimeType).filter { it.name == requestedCodecName },
            )
    }

    private class AllowedVideoEncoderSelector(
        private val allowedCodecNamesInOrder: List<String>,
    ) : EncoderSelector {
        override fun selectEncoderInfos(mimeType: String): ImmutableList<MediaCodecInfo> {
            if (allowedCodecNamesInOrder.isEmpty()) return ImmutableList.of()
            val supported = EncoderUtil.getSupportedEncoders(mimeType).associateBy { it.name }
            return ImmutableList.copyOf(
                allowedCodecNamesInOrder.mapNotNull { supported[it] },
            )
        }
    }

    private const val TAG = "EncoderCaptureFactory"
    const val CAPTURE_SOURCE = "media3 Codec.getName() via production CapturingEncoderFactory"
}
