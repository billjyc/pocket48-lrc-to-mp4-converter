package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem as DanmakuItem

/** 高光排序：默认保持服务端推荐顺序，可切换为按原片开始时间。 */
internal enum class AiHighlightSort { Recommended, StartTime }

internal enum class AiEvidenceMode(val wireValue: String) {
    Reuse("reuse"),
    None("none"),
}

internal enum class AiPreferenceMark { Neutral, Prefer, Avoid }

/** 未知分类统一归为 `other`，保证标题、理由等可阅读内容不丢失。 */
internal object AiHighlightCategories {
    const val Other = "other"

    val known: List<AiHighlightCategory> = AiHighlightCategory.entries

    fun groupKey(raw: String): String =
        if (AiHighlightCategory.fromWire(raw) != null) raw else Other

    fun labelKey(raw: String): String? = AiHighlightCategory.fromWire(raw)?.wireValue
}

internal object AiHighlightRules {
    /** 原片绝对毫秒到播放器微秒的唯一转换入口，仅执行一次，不叠加任何偏移。 */
    fun seekPositionUs(sourceVideoMs: Long): Long = sourceVideoMs.coerceAtLeast(0L) * 1_000L

    fun isValidRange(startMs: Long, endMs: Long, sourceDurationMs: Long): Boolean =
        startMs >= 0L && endMs > startMs && (sourceDurationMs <= 0L || endMs <= sourceDurationMs)

    fun isPlayable(highlight: AiHighlight, sourceDurationMs: Long): Boolean =
        isValidRange(highlight.startMs, highlight.endMs, sourceDurationMs)

    fun isPlayable(chapter: AiSummaryChapter, sourceDurationMs: Long): Boolean =
        isValidRange(chapter.startMs, chapter.endMs, sourceDurationMs)

    fun durationMs(startMs: Long, endMs: Long): Long = (endMs - startMs).coerceAtLeast(0L)

    fun sorted(highlights: List<AiHighlight>, sort: AiHighlightSort): List<AiHighlight> = when (sort) {
        AiHighlightSort.Recommended -> highlights
        AiHighlightSort.StartTime -> highlights.sortedBy { it.startMs }
    }

    /** filterKey 为 null 表示全部；未知分类合并为 `other`。 */
    fun filtered(highlights: List<AiHighlight>, filterKey: String?): List<AiHighlight> =
        if (filterKey == null) highlights
        else highlights.filter { AiHighlightCategories.groupKey(it.category) == filterKey }

    fun filterKeys(highlights: List<AiHighlight>): List<String> =
        highlights.map { AiHighlightCategories.groupKey(it.category) }.distinct()
}

internal object AiReviewBudgetRules {
    /** 审核时长上限占原片时长的百分比；档位是上限，不是固定候选数量。 */
    fun coveragePercent(budget: AiReviewBudget): Int = when (budget) {
        AiReviewBudget.Compact -> 10
        AiReviewBudget.Standard -> 20
        AiReviewBudget.Extended -> 30
    }

    fun maxReviewDurationMs(budget: AiReviewBudget, sourceDurationMs: Long): Long =
        (sourceDurationMs.coerceAtLeast(0L) * coveragePercent(budget) / 100L)
}

internal object AiPreferenceRules {
    fun markOf(preferences: AiPreferences, category: AiHighlightCategory): AiPreferenceMark = when {
        category in preferences.prefer -> AiPreferenceMark.Prefer
        category in preferences.avoid -> AiPreferenceMark.Avoid
        else -> AiPreferenceMark.Neutral
    }

    /** 中性 → 偏好 → 减少 → 中性；prefer 与 avoid 始终互斥且去重。 */
    fun cycle(preferences: AiPreferences, category: AiHighlightCategory): AiPreferences {
        val nextPrefer = preferences.prefer.toMutableList()
        val nextAvoid = preferences.avoid.toMutableList()
        when (markOf(preferences, category)) {
            AiPreferenceMark.Neutral -> nextPrefer += category
            AiPreferenceMark.Prefer -> {
                nextPrefer -= category
                nextAvoid += category
            }
            AiPreferenceMark.Avoid -> nextAvoid -= category
        }
        return AiPreferences(
            reviewBudget = preferences.reviewBudget,
            prefer = nextPrefer.distinct(),
            avoid = nextAvoid.distinct(),
        ).normalized()
    }

    /** 防御性归一：从 avoid 中移除同时出现在 prefer 的类别。 */
    fun AiPreferences.normalized(): AiPreferences {
        val preferSet = prefer.distinct()
        return copy(prefer = preferSet, avoid = avoid.distinct().filterNot { it in preferSet })
    }
}

internal data class AiDanmakuItemGroup(
    val label: String,
    val count: Int,
)

internal data class AiDanmakuStats(
    val submittedCount: Int,
    val validCount: Int,
    val invalidCount: Int,
    val buckets: List<Int>,
    val keywords: List<AiDanmakuItemGroup>,
) {
    val hasValidData: Boolean get() = validCount > 0
}

internal object AiDanmakuRules {
    const val BUCKET_COUNT = 15
    private const val MAX_KEYWORD_LENGTH = 12
    private const val MAX_KEYWORDS = 5

    /** 提交快照的原始时间先加服务端约定偏移，得到原片绝对毫秒；越界项过滤不展示。 */
    fun calibrate(danmaku: AiDanmaku.Inline, sourceDurationMs: Long): List<CalibratedItem> =
        danmaku.items.mapNotNull { item ->
            val sourceMs = item.timeMs + danmaku.offsetMs
            if (sourceMs < 0L || (sourceDurationMs > 0L && sourceMs >= sourceDurationMs)) null
            else CalibratedItem(item, sourceMs)
        }

    fun summarize(danmaku: AiDanmaku.Inline, sourceDurationMs: Long): AiDanmakuStats {
        val valid = calibrate(danmaku, sourceDurationMs)
        val buckets = IntArray(BUCKET_COUNT)
        if (sourceDurationMs > 0L) {
            for (entry in valid) {
                val index = ((entry.sourceMs * BUCKET_COUNT) / sourceDurationMs)
                    .toInt().coerceIn(0, BUCKET_COUNT - 1)
                buckets[index] += 1
            }
        }
        val tokens = LinkedHashMap<String, Int>()
        for (entry in valid) {
            for (token in tokenize(entry.item.text)) {
                tokens[token] = (tokens[token] ?: 0) + 1
            }
        }
        val keywords = tokens.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(MAX_KEYWORDS)
            .map { AiDanmakuItemGroup(it.key, it.value) }
        return AiDanmakuStats(
            submittedCount = danmaku.items.size,
            validCount = valid.size,
            invalidCount = danmaku.items.size - valid.size,
            buckets = buckets.toList(),
            keywords = keywords,
        )
    }

    private fun tokenize(text: String): List<String> =
        text.split(TOKEN_SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_KEYWORD_LENGTH }

    private val TOKEN_SEPARATORS = Regex("[\\s\\p{Punct}，。！？、；：,.!?;:]+")

    data class CalibratedItem(val item: DanmakuItem, val sourceMs: Long)
}

internal object AiResultRules {
    /** 当前结果是否可展示高光重排入口：能力开放且存在完整结果。 */
    fun canReanalyze(
        canReanalyzeHighlights: Boolean,
        result: AiAnalysisResult?,
    ): Boolean = canReanalyzeHighlights && result != null && result.resultVersion > 0L

    fun isPaidScanRequired(code: String?): Boolean = code == PAID_SCAN_REQUIRED

    const val PAID_SCAN_REQUIRED = "paid_scan_required"
}
