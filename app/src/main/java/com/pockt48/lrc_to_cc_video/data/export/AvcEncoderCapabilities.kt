package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.util.Log

internal data class AvcSurfaceEncoder(
    val info: MediaCodecInfo,
    val video: MediaCodecInfo.VideoCapabilities,
) {
    fun supports(width: Int, height: Int, fps: Int): Boolean =
        width % video.widthAlignment == 0 && height % video.heightAlignment == 0 &&
            video.areSizeAndRateSupported(width, height, fps.toDouble())
}

internal fun avcSurfaceEncoders(): List<AvcSurfaceEncoder> {
    val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.mapNotNull { candidate ->
        if (!candidate.isEncoder || mime !in candidate.supportedTypes) return@mapNotNull null
        try {
            val caps = candidate.getCapabilitiesForType(mime)
            if (MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in caps.colorFormats) {
                caps.videoCapabilities?.let { AvcSurfaceEncoder(candidate, it) }
            } else null
        } catch (error: RuntimeException) {
            Log.w("AvcEncoderCapabilities", "Could not query ${candidate.name}", error)
            null
        }
    }
}
