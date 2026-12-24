package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange

/** 审核与片段时间的纯规则：半开区间校验、新结果合并、云端/本地合并、输入解析与格式化。 */
internal object AiHighlightReviewRules {
    private val secondsInput = Regex("""\d+(\.\d{1,3})?""")

    /** 半开区间 [startMs, endMs) 必须位于 [0, durationMs] 内且非空。 */
    fun isValidRange(startMs: Long, endMs: Long, durationMs: Long): Boolean =
        startMs >= 0 && endMs > startMs && endMs <= durationMs

    fun isValidRange(range: AiTimeRange, durationMs: Long): Boolean =
        isValidRange(range.startMs, range.endMs, durationMs)

    fun originalOf(highlight: AiHighlight): AiTimeRange = AiTimeRange(highlight.startMs, highlight.endMs)

    /** 取当前有效区间：用户修改优先（仍须合法），其次 AI 推荐；非法返回 null。 */
    fun effectiveRange(highlight: AiHighlight, review: AiHighlightReview?, durationMs: Long): AiTimeRange? {
        review?.edited?.takeIf { isValidRange(it, durationMs) }?.let { return it }
        val original = originalOf(highlight)
        return original.takeIf { isValidRange(it, durationMs) }
    }

    /**
     * 合并新版本 AI 结果：同一 highlightId 保留用户审核状态、修改区间与云端同步元数据，
     * 只更新审计用的推荐区间与结果版本；新结果中无法匹配的旧审核记录原样保留。
     * 即使原片时长变化导致区间暂时越界也保留原始修改值，由有效区间规则回退展示，避免静默丢失。
     */
    fun merge(previous: List<AiHighlightReview>, result: AiAnalysisResult, nowMs: Long): List<AiHighlightReview> {
        val byId = previous.associateBy { it.highlightId }
        val known = result.highlights.mapTo(HashSet()) { it.id }
        val merged = result.highlights.map { highlight ->
            val old = byId[highlight.id]
            val original = originalOf(highlight)
            AiHighlightReview(
                highlightId = highlight.id,
                original = original,
                edited = old?.edited,
                status = old?.status ?: AiReviewStatus.Pending,
                sourceResultVersion = result.resultVersion,
                updatedAtMs = if (old == null) nowMs else old.updatedAtMs,
                reviewVersion = old?.reviewVersion ?: 0L,
                baseResultVersion = old?.baseResultVersion ?: 0L,
                pendingSync = old?.pendingSync ?: false,
                pendingRequestId = old?.pendingRequestId,
            )
        }
        val orphans = previous.filter { it.highlightId !in known }
        return merged + orphans
    }

    /**
     * 恢复优先级：最新云端结果 > 最新有效云端审核 > 本地未同步审核 > AI 原始推荐。
     * 本地 pending 记录只有在与云端同版本或更新版本（reviewVersion >= 云端）时才保留，
     * 旧版本本地编辑不得覆盖更新后的云端记录。
     */
    fun mergeCloud(
        local: List<AiHighlightReview>,
        cloud: List<AiCloudHighlightReview>,
        result: AiAnalysisResult,
        nowMs: Long,
    ): List<AiHighlightReview> {
        val localById = local.associateBy { it.highlightId }
        val cloudById = cloud.associateBy { it.highlightId }
        val selected = ArrayList<AiHighlightReview>()
        val handled = HashSet<String>()
        for (highlight in result.highlights) {
            val localReview = localById[highlight.id]
            val cloudReview = cloudById[highlight.id]
            val chosen = when {
                localReview?.pendingSync == true && cloudReview != null &&
                    localReview.reviewVersion < cloudReview.reviewVersion -> cloudToLocal(cloudReview, highlight, result)
                localReview?.pendingSync == true -> localReview
                cloudReview != null -> cloudToLocal(cloudReview, highlight, result)
                else -> localReview
            }
            if (chosen != null) selected += chosen
            handled += highlight.id
        }
        val orphans = local.filter { it.highlightId !in handled }
        return merge(selected + orphans, result, nowMs)
    }

    fun cloudToLocal(
        cloud: AiCloudHighlightReview,
        highlight: AiHighlight,
        result: AiAnalysisResult,
    ): AiHighlightReview = AiHighlightReview(
        highlightId = cloud.highlightId,
        original = originalOf(highlight),
        edited = cloud.edited,
        status = cloud.status,
        sourceResultVersion = result.resultVersion,
        updatedAtMs = cloud.updatedAtMs,
        reviewVersion = cloud.reviewVersion,
        baseResultVersion = cloud.baseResultVersion,
        pendingSync = false,
        pendingRequestId = null,
    )

    /**
     * 本地新旧记录迁移：云端尚无记录但本地存在人工判断/调整时标记为待同步，
     * 避免老版本已存在的审核记录因升级后没有版本标记而无法上云。
     */
    fun markLegacyPending(local: List<AiHighlightReview>, cloudIds: Set<String>): List<AiHighlightReview> =
        local.map { review ->
            if (
                !review.pendingSync &&
                review.highlightId !in cloudIds &&
                review.reviewVersion == 0L &&
                (review.status != AiReviewStatus.Pending || review.edited != null)
            ) {
                review.copy(pendingSync = true)
            } else {
                review
            }
        }

    /** 纯格式化/解析输入（秒，最多 3 位小数）与毫秒互转。 */
    fun parseSecondsInput(text: String): Long? {
        val trimmed = text.trim()
        if (!secondsInput.matches(trimmed)) return null
        val parts = trimmed.split('.', limit = 2)
        val seconds = parts[0].toLongOrNull() ?: return null
        val fraction = (parts.getOrNull(1).orEmpty() + "000").take(3).toLongOrNull() ?: return null
        return seconds * 1_000 + fraction
    }

    fun formatSecondsInput(ms: Long): String {
        val clamped = ms.coerceAtLeast(0)
        return "${clamped / 1_000}.${(clamped % 1_000).toString().padStart(3, '0')}"
    }
}
