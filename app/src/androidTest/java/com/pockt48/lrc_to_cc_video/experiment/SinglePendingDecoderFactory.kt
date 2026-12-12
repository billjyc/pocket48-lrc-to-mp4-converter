package com.pockt48.lrc_to_cc_video.experiment

import android.media.metrics.LogSessionId
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec

/** Isolate decoder backpressure while leaving the Media3 codec implementation unchanged. */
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
        val decoder = factory.createForVideoDecoding(format, outputSurface, requestSdrToneMapping, logSessionId)
        return object : Codec by decoder {
            override fun getMaxPendingFrameCount() = 1
        }
    }
}
