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
    /** 当前分片 URL 的稳定指纹（规范化完整 URL 的 SHA-256），不保留原始签名 URL/查询参数。 */
    val sourceFingerprint: String = "",
    /** 可用时的 HLS Media Sequence；播放列表未声明时按 RFC 8216 默认 0 + index。 */
    val mediaSequence: Long? = null,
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

    /** 移动到设置的相册目录并登记进素材库。 */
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

/** D3-06 续传能力判定：只有权威记录与本地分片都通过校验时才允许“继续下载”。 */
internal enum class ReplayResumeStatus { Checking, Available, NeedsReparse }

internal data class ReplayResumeCheck(
    val status: ReplayResumeStatus,
    val reason: String? = null,
) {
    val resumable: Boolean get() = status == ReplayResumeStatus.Available
}

/** 续传判定所需的只读证据；由 Data 层从权威状态、journal 与分片目录采集。 */
internal data class ReplayResumeEvidence(
    val interruptedId: String?,
    val interruptedResumable: Boolean,
    val journalId: String?,
    val journalLiveId: String?,
    val journalHasSource: Boolean,
    val expectedLiveId: String?,
    val segmentsStructureValid: Boolean,
    val segmentsIntegrityConfirmed: Boolean,
    val segmentCount: Int,
    val journalSegmentCount: Int,
    val segmentFailureReason: String? = null,
)

internal object ReplayResumeRules {
    fun evaluate(requestedId: String, evidence: ReplayResumeEvidence): ReplayResumeCheck {
        if (evidence.interruptedId != requestedId || !evidence.interruptedResumable) {
            return ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, "not_interrupted")
        }
        if (evidence.journalId != requestedId) {
            return ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, "journal_missing")
        }
        if (evidence.journalLiveId.isNullOrBlank() || !evidence.journalHasSource) {
            return ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, "source_missing")
        }
        if (evidence.expectedLiveId != null && evidence.journalLiveId != evidence.expectedLiveId) {
            return ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, "source_mismatch")
        }
        if (!evidence.segmentsStructureValid || evidence.segmentCount <= 0) {
            return ReplayResumeCheck(
                ReplayResumeStatus.NeedsReparse,
                evidence.segmentFailureReason ?: "invalid_segments",
            )
        }
        // 缺少权威完整性证据或校验值不一致时，结构有效也不能开放续传（保守策略）。
        if (!evidence.segmentsIntegrityConfirmed) {
            return ReplayResumeCheck(
                ReplayResumeStatus.NeedsReparse,
                evidence.segmentFailureReason ?: "integrity_unconfirmed",
            )
        }
        if (evidence.journalSegmentCount > 0 && evidence.segmentCount > evidence.journalSegmentCount) {
            return ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, "segment_count_mismatch")
        }
        return ReplayResumeCheck(ReplayResumeStatus.Available)
    }
}

/** 下载失败（播放列表不支持、分片失败、空间不足、封装校验失败等）。 */
internal class ReplayDownloadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
