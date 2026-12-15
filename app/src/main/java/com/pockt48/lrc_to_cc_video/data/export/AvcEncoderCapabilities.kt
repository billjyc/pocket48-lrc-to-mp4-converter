package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Log

internal data class AvcSurfaceEncoder(
    val info: MediaCodecInfo,
    val video: MediaCodecInfo.VideoCapabilities,
) {
    fun supports(width: Int, height: Int, fps: Int): Boolean =
        width % video.widthAlignment == 0 && height % video.heightAlignment == 0 &&
            video.areSizeAndRateSupported(width, height, fps.toDouble())
}

/**
 * AVC Surface 编码器扫描结果：保留查询失败的编码器名，供能力查询区分“明确不支持”与“查询失败”。
 * [enumerationFailed] 表示编码器列表本身无法枚举。
 */
internal data class AvcSurfaceEncoderScan(
    val encoders: List<AvcSurfaceEncoder>,
    val failedCodecNames: List<String>,
    val enumerationFailed: Boolean,
)

/** 现有导出路径使用：仅返回成功查询到的 AVC Surface 编码器（行为保持不变）。 */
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

/** 能力查询/环境采集使用：保留枚举失败与单个编码器查询失败信息，不把失败吞成空列表。 */
internal fun scanAvcSurfaceEncoders(): AvcSurfaceEncoderScan {
    val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    val infos = try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    } catch (error: RuntimeException) {
        Log.w("AvcEncoderCapabilities", "Could not enumerate codecs", error)
        return AvcSurfaceEncoderScan(emptyList(), emptyList(), enumerationFailed = true)
    }
    val encoders = mutableListOf<AvcSurfaceEncoder>()
    val failed = mutableListOf<String>()
    for (candidate in infos) {
        if (!candidate.isEncoder || mime !in candidate.supportedTypes) continue
        try {
            val caps = candidate.getCapabilitiesForType(mime)
            if (MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in caps.colorFormats) {
                caps.videoCapabilities?.let { encoders += AvcSurfaceEncoder(candidate, it) }
            }
        } catch (error: RuntimeException) {
            Log.w("AvcEncoderCapabilities", "Could not query ${candidate.name}", error)
            failed += candidate.name
        }
    }
    return AvcSurfaceEncoderScan(encoders, failed, enumerationFailed = false)
}

/**
 * 编码器硬件属性判定。`MediaCodecInfo.isHardwareAccelerated` 自 API 29 起可用；
 * API 28 返回 null，调用方必须按环境不完整/查询失败处理，不能猜测。
 */
internal fun AvcSurfaceEncoder.hardwareAcceleratedOrNull(): Boolean? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated else null
