package com.pockt48.lrc_to_cc_video.data.replay.hls

import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * HLS media playlist 解析（单码率）。
 *
 * 只接受口袋48回放实际使用的形态：MPEG-TS 分片、无加密、无 `EXT-X-MAP`、含 `EXT-X-ENDLIST`。
 * 其他形态一律显式拒绝并给出可定位原因，不做「猜测式兼容」——静默降级会产出不可播放的 MP4。
 *
 * 纯 Kotlin 实现（仅依赖 OkHttp 的 URL 解析），可在 JVM 单测中直接验证。
 */
internal object HlsMediaPlaylist {
    private const val EXTINF = "#EXTINF:"
    private const val MEDIA_SEQUENCE = "#EXT-X-MEDIA-SEQUENCE:"
    private const val ENDLIST = "#EXT-X-ENDLIST"
    private const val STREAM_INF = "#EXT-X-STREAM-INF"
    private const val KEY = "#EXT-X-KEY"
    private const val MAP = "#EXT-X-MAP"

    /** 单条分片时长的合理上限，用于识别被污染的播放列表。 */
    private const val MAX_SEGMENT_DURATION_MS = 10 * 60 * 1000L

    fun parse(text: String, playlistUrl: String): ReplayPlaylist {
        val base = playlistUrl.toHttpUrlOrNull()
            ?: throw ReplayDownloadException("回放播放列表地址无效")
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        if (lines.isEmpty()) throw ReplayDownloadException("回放播放列表为空")

        if (lines.any { it.startsWith(STREAM_INF) }) {
            throw ReplayDownloadException("暂不支持多码率（master）播放列表")
        }
        if (lines.any { it.startsWith(MAP) }) {
            throw ReplayDownloadException("暂不支持 fMP4 分片（EXT-X-MAP）回放")
        }
        val keyLine = lines.firstOrNull { it.startsWith(KEY) }
        if (keyLine != null && !keyLine.contains("METHOD=NONE", ignoreCase = true)) {
            throw ReplayDownloadException("该回放已加密，暂不支持下载")
        }
        if (lines.none { it == ENDLIST }) {
            throw ReplayDownloadException("该回放的播放列表尚未结束（可能仍在直播）")
        }

        val segments = mutableListOf<ReplaySegment>()
        var totalDurationMs = 0L
        var pendingDurationMs = -1L
        var mediaSequence: Long? = null
        for (line in lines) {
            if (line.startsWith(EXTINF)) {
                pendingDurationMs = parseDurationMs(line)
                continue
            }
            if (line.startsWith(MEDIA_SEQUENCE)) {
                val raw = line.removePrefix(MEDIA_SEQUENCE).trim()
                val parsed = raw.toLongOrNull()
                if (parsed == null || parsed < 0L) {
                    throw ReplayDownloadException("回放播放列表媒体序号无效：$raw")
                }
                if (mediaSequence == null) mediaSequence = parsed
                continue
            }
            if (line.startsWith("#")) continue
            if (pendingDurationMs < 0L) continue
            val url: HttpUrl = base.resolve(line)
                ?: throw ReplayDownloadException("回放分片地址无效：$line")
            val index = segments.size
            val segmentSequence = (mediaSequence ?: 0L) + index.toLong()
            val fingerprint = ReplaySegmentIdentity.fingerprint(url)
            segments.add(
                ReplaySegment(
                    index = index,
                    url = url.toString(),
                    durationMs = pendingDurationMs,
                    sourceFingerprint = fingerprint,
                    mediaSequence = segmentSequence,
                ),
            )
            totalDurationMs += pendingDurationMs
            pendingDurationMs = -1L
        }
        if (segments.isEmpty()) throw ReplayDownloadException("回放播放列表中没有可分片下载的内容")
        return ReplayPlaylist(segments = segments, totalDurationMs = totalDurationMs)
    }

    private fun parseDurationMs(extinf: String): Long {
        val raw = extinf.removePrefix(EXTINF).substringBefore(',').trim()
        val seconds = raw.toDoubleOrNull()
            ?: throw ReplayDownloadException("回放分片时长格式无效：$raw")
        if (seconds <= 0.0) throw ReplayDownloadException("回放分片时长异常：$raw")
        val durationMs = (seconds * 1000).toLong()
        if (durationMs > MAX_SEGMENT_DURATION_MS) throw ReplayDownloadException("回放分片时长异常：${durationMs}ms")
        return durationMs
    }
}
