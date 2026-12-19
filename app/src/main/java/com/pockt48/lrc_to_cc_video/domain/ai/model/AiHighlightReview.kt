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
 * 单个高光的本地审核记录：
 * - [original] 保存当前结果版本的 AI 推荐区间（审计信息）；
 * - [edited] 仅保存用户修改后的区间（null 表示沿用推荐区间）；
 * - [sourceResultVersion] 记录该记录对应的分析结果版本。
 */
internal data class AiHighlightReview(
    val highlightId: String,
    val original: AiTimeRange,
    val edited: AiTimeRange? = null,
    val status: AiReviewStatus = AiReviewStatus.Pending,
    val sourceResultVersion: Long = 0L,
    val updatedAtMs: Long = 0L,
) {
    val effective: AiTimeRange get() = edited ?: original
    val modified: Boolean get() = edited != null && edited != original
}
