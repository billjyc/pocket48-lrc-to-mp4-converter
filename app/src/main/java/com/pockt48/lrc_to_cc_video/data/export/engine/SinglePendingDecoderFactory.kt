package com.pockt48.lrc_to_cc_video.data.export.engine

import android.media.metrics.LogSessionId
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec

/**
 * 把解码器的待处理帧上限降为 1，隔离解码背压，其余实现保持原样。
 *
 * 0 起点素材没有预滚空间，解码器默认缓冲会在启动时吞掉若干帧，
 * 使首帧落到错误的画面（Phase 10.4 G8）。
 */
@RequiresApi(31)
@UnstableApi
internal class SinglePendingDecoderFactory(
    private val factory: Codec.DecoderFactory,
) : Codec.DecoderFactory by factory {
    override fun createForVideoDecoding(
        format: Format,
        outputSurface: Surface,
        requestSdrToneMapping: Boolean,
        logSessionId: LogSessionId?,
    ): Codec {
        val decoder = factory.createForVideoDecoding(
            format,
            outputSurface,
            requestSdrToneMapping,
            logSessionId,
        )
        return object : Codec by decoder {
            override fun getMaxPendingFrameCount() = 1
        }
    }
}
