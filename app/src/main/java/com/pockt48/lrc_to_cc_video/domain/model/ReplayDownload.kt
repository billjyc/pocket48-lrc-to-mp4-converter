package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 一次回放下载的媒体来源。`playlistUrl` 是 HLS media playlist（单码率），
 * 已通过口袋48 `getLiveOne` 的 `playStreamPath` 校验。
 */
internal data class ReplayMediaSource(
    val liveId: String,
    val playlistUrl: String,
    val title: String,
    val streamerName: String,
    /** 直播开始时间（毫秒）。仅用于展示，不参与弹幕时间轴。 */
    val startedAtMs: Long,
    /** 封面地址；口袋48 `getLiveOne` 的封面字段待实测确认，暂为 null。 */
    val coverUrl: String? = null,
) {
    val displayName: String
        get() = listOf(title, streamerName).filter { it.isNotBlank() }.joinToString("_").ifBlank { "回放 $liveId" }
}

/** 已解析的 media playlist。 */
internal data class ReplayPlaylist(
    val segments: List<ReplaySegment>,
    val totalDurationMs: Long,
)

internal data class ReplaySegment(
    val index: Int,
    val url: String,
    val durationMs: Long,
)

/** 下载任务的阶段，与 UI 文案一一对应。 */
internal enum class ReplayDownloadStage {
    /** 解析播放列表、磁盘预检。 */
    Preparing,

    /** 下载 TS 分片。 */
    Downloading,

    /** 按顺序拼接分片为单个 TS。 */
    Assembling,

    /** FFmpeg stream copy 封装为 MP4。 */
    Remuxing,

    /** 校验输出 MP4 的轨道、帧数与时长。 */
    Verifying,

    /** 登记进素材库。 */
    Publishing,
}

/**
 * 下载进度。
 *
 * [totalBytes] 只有在服务端给出 Content-Length 或分片长度已知时才非空；
 * 未知时 UI 必须显示不确定进度，不得伪造百分比。
 */
internal data class ReplayDownloadProgress(
    val stage: ReplayDownloadStage,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    /** true 表示 totalBytes 来自分片时长比例估算，UI 必须标注「约」。 */
    val totalBytesEstimated: Boolean = false,
    val completedSegments: Int = 0,
    val segmentCount: Int = 0,
    val processedMediaUs: Long = 0L,
    val totalMediaUs: Long = 0L,
) {
    /** 仅在总量已知时返回 0..1，否则返回 null（不确定进度）。 */
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0L }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }
}

/** 下载任务状态。 */
internal sealed interface ReplayDownloadState {
    data object Idle : ReplayDownloadState

    data class Working(
        val id: String,
        val source: ReplayMediaSource,
        val progress: ReplayDownloadProgress,
        val cancelling: Boolean = false,
    ) : ReplayDownloadState

    data class Saved(
        val id: String,
        val assetId: String,
        val displayName: String,
        val bytes: Long,
    ) : ReplayDownloadState

    data class Failed(val id: String, val message: String) : ReplayDownloadState

    data class Cancelled(val id: String) : ReplayDownloadState

    /**
     * 进程被杀或服务中断。已下载的分片保留，[resumable] 为 true 时可从断点继续。
     */
    data class Interrupted(val id: String, val resumable: Boolean) : ReplayDownloadState
}

/** 下载失败（播放列表不支持、分片失败、空间不足、封装校验失败等）。 */
internal class ReplayDownloadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
