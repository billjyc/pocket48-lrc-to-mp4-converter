package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import kotlin.math.roundToLong

/** 审核与片段时间的纯规则：半开区间校验、新结果合并、输入解析与格式化。 */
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
     * 合并新版本 AI 结果：同一 highlightId 保留用户审核状态与修改区间，只更新审计用的推荐区间与结果版本；
     * 新结果中无法匹配的旧审核记录原样保留（不丢失用户数据，也不用于展示）。
     */
    fun merge(previous: List<AiHighlightReview>, result: AiAnalysisResult, nowMs: Long): List<AiHighlightReview> {
        val byId = previous.associateBy { it.highlightId }
        val known = result.highlights.mapTo(HashSet()) { it.id }
        val merged = result.highlights.map { highlight ->
            val old = byId[highlight.id]
            val original = originalOf(highlight)
            val edited = old?.edited?.takeIf { isValidRange(it, result.durationMs) }
            AiHighlightReview(
                highlightId = highlight.id,
                original = original,
                edited = edited,
                status = old?.status ?: AiReviewStatus.Pending,
                sourceResultVersion = result.resultVersion,
                updatedAtMs = if (old == null) nowMs else old.updatedAtMs,
            )
        }
        val orphans = previous.filter { it.highlightId !in known }
        return merged + orphans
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

    /** 把浮点秒转换为毫秒（用于播放位置等来源）。 */
    fun secondsToMs(seconds: Float): Long = (seconds.toDouble() * 1000.0).roundToLong().coerceAtLeast(0L)
}
