package com.pockt48.lrc_to_cc_video.domain.ai.model

/** 本地人工审核状态；与 AI 原始推荐（AiHighlight.needsReview）独立，不回写原始结果。 */
internal enum class AiReviewStatus(val wire: String) {
    Pending("pending"),
    Adopted("adopted"),
    Rejected("rejected"),
    ;

    companion object {
        fun fromWire(value: String?): AiReviewStatus? = entries.firstOrNull { it.wire == value }
    }
}

/** 原片绝对时间半开区间 [startMs, endMs)。 */
internal data class AiTimeRange(
    val startMs: Long,
    val endMs: Long,
) {
    val durationMs: Long get() = endMs - startMs
}

/**
 * 单个高光的审核记录：
 * - [original] 保存当前结果版本的 AI 推荐区间（审计信息）；
 * - [edited] 仅保存用户修改后的区间（null 表示沿用推荐区间）；
 * - [sourceResultVersion] 记录该记录对应的分析结果版本；
 * - [reviewVersion] 为云端审核记录版本；0 表示尚未同步到云端；
 * - [pendingSync]/[pendingRequestId] 标记本地离线编辑与稳定幂等键，网络恢复后重试同步。
 */
internal data class AiHighlightReview(
    val highlightId: String,
    val original: AiTimeRange,
    val edited: AiTimeRange? = null,
    val status: AiReviewStatus = AiReviewStatus.Pending,
    val sourceResultVersion: Long = 0L,
    val updatedAtMs: Long = 0L,
    val reviewVersion: Long = 0L,
    val baseResultVersion: Long = 0L,
    val pendingSync: Boolean = false,
    val pendingRequestId: String? = null,
) {
    val effective: AiTimeRange get() = edited ?: original
    val modified: Boolean get() = edited != null && edited != original
}

/** 云端逐条高光审核记录（D1）。 */
internal data class AiCloudHighlightReview(
    val highlightId: String,
    val status: AiReviewStatus,
    val edited: AiTimeRange? = null,
    val baseResultVersion: Long,
    val resultVersion: Long,
    val reviewVersion: Long,
    val updatedAtMs: Long,
    val conflict: String? = null,
)

/** 云端审核列表快照。 */
internal data class AiCloudReviewSnapshot(
    val jobId: String,
    val resultVersion: Long,
    val reviews: List<AiCloudHighlightReview>,
)

/** 单条审核记录更新请求。 */
internal data class AiCloudReviewUpdate(
    val expectedReviewVersion: Long,
    val baseResultVersion: Long,
    val status: AiReviewStatus,
    val edited: AiTimeRange? = null,
)

/** 批量审核更新中的单条增量（base_result_version 位于批次顶层）。 */
internal data class AiCloudReviewBatchItem(
    val highlightId: String,
    val expectedReviewVersion: Long,
    val status: AiReviewStatus,
    val edited: AiTimeRange? = null,
)

/** 批量审核状态提交请求；服务端原子事务处理，任一冲突则整批回滚。 */
internal data class AiCloudReviewBatchUpdate(
    val baseResultVersion: Long,
    val reviews: List<AiCloudReviewBatchItem>,
)
