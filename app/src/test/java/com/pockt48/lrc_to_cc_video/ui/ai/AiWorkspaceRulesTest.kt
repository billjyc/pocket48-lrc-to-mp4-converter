package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.AiDanmakuRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightCategories
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceMark
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiReviewBudgetRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWorkspaceRulesTest {
    @Test
    fun seekPositionConvertsSourceMillisecondsToMicrosecondsExactlyOnce() {
        assertEquals(11_000_000L, AiHighlightRules.seekPositionUs(11_000L))
        assertEquals(0L, AiHighlightRules.seekPositionUs(0L))
        assertEquals(0L, AiHighlightRules.seekPositionUs(-500L))
    }

    @Test
    fun highlightRangeValidationRejectsOutOfBoundsAndReversedRanges() {
        assertTrue(AiHighlightRules.isValidRange(11_000L, 41_000L, 901_000L))
        assertFalse(AiHighlightRules.isValidRange(-1L, 41_000L, 901_000L))
        assertFalse(AiHighlightRules.isValidRange(41_000L, 41_000L, 901_000L))
        assertFalse(AiHighlightRules.isValidRange(50_000L, 41_000L, 901_000L))
        assertFalse(AiHighlightRules.isValidRange(11_000L, 902_000L, 901_000L))
        assertTrue(AiHighlightRules.isPlayable(chapter(11_000L, 15_000L), 901_000L))
        assertFalse(AiHighlightRules.isPlayable(chapter(11_000L, 950_000L), 901_000L))
    }

    @Test
    fun highlightsDefaultToServerOrderAndSupportTimeSortAndCategoryFilter() {
        val first = highlight("h1", "interaction", 11_000L, 41_000L, score = 82)
        val second = highlight("h2", "singing", 5_000L, 9_000L, score = 90)
        val third = highlight("h3", "future_category", 20_000L, 25_000L, score = 60)
        val all = listOf(first, second, third)
        assertEquals(listOf("h1", "h2", "h3"), AiHighlightRules.sorted(all, AiHighlightSort.Recommended).map { it.id })
        assertEquals(listOf("h2", "h1", "h3"), AiHighlightRules.sorted(all, AiHighlightSort.StartTime).map { it.id })
        assertEquals(listOf("h1"), AiHighlightRules.filtered(all, "interaction").map { it.id })
        assertEquals(
            listOf("h3"),
            AiHighlightRules.filtered(all, AiHighlightCategories.Other).map { it.id },
        )
        assertEquals(AiHighlightCategories.Other, AiHighlightCategories.groupKey("future_category"))
        assertEquals(listOf("interaction", "singing", "other"), AiHighlightRules.filterKeys(all))
    }

    @Test
    fun reviewBudgetsLimitCoverageToTenTwentyThirtyPercent() {
        assertEquals(10, AiReviewBudgetRules.coveragePercent(AiReviewBudget.Compact))
        assertEquals(20, AiReviewBudgetRules.coveragePercent(AiReviewBudget.Standard))
        assertEquals(30, AiReviewBudgetRules.coveragePercent(AiReviewBudget.Extended))
        assertEquals(90_100L, AiReviewBudgetRules.maxReviewDurationMs(AiReviewBudget.Compact, 901_000L))
        assertEquals(180_200L, AiReviewBudgetRules.maxReviewDurationMs(AiReviewBudget.Standard, 901_000L))
        assertEquals(270_300L, AiReviewBudgetRules.maxReviewDurationMs(AiReviewBudget.Extended, 901_000L))
    }

    @Test
    fun categoryPreferenceCyclesNeutralPreferAvoidAndStaysExclusive() {
        var preferences = AiPreferences()
        assertEquals(AiPreferenceMark.Neutral, AiPreferenceRules.markOf(preferences, AiHighlightCategory.Singing))
        preferences = AiPreferenceRules.cycle(preferences, AiHighlightCategory.Singing)
        assertEquals(AiPreferenceMark.Prefer, AiPreferenceRules.markOf(preferences, AiHighlightCategory.Singing))
        preferences = AiPreferenceRules.cycle(preferences, AiHighlightCategory.Singing)
        assertEquals(AiPreferenceMark.Avoid, AiPreferenceRules.markOf(preferences, AiHighlightCategory.Singing))
        assertTrue(preferences.prefer.isEmpty())
        assertTrue(preferences.avoid.contains(AiHighlightCategory.Singing))
        preferences = AiPreferenceRules.cycle(preferences, AiHighlightCategory.Singing)
        assertEquals(AiPreferenceMark.Neutral, AiPreferenceRules.markOf(preferences, AiHighlightCategory.Singing))
        assertTrue(preferences.prefer.isEmpty() && preferences.avoid.isEmpty())

        var mixed = AiPreferences()
        mixed = AiPreferenceRules.cycle(mixed, AiHighlightCategory.Humor)
        mixed = AiPreferenceRules.cycle(mixed, AiHighlightCategory.Singing)
        mixed = AiPreferenceRules.cycle(mixed, AiHighlightCategory.Humor)
        assertEquals(listOf(AiHighlightCategory.Singing), mixed.prefer)
        assertEquals(listOf(AiHighlightCategory.Humor), mixed.avoid)
        assertTrue((mixed.prefer intersect mixed.avoid.toSet()).isEmpty())
    }

    @Test
    fun danmakuStatsCalibrateSubmittedSnapshotAndFilterInvalidItems() {
        val inline = AiDanmaku.Inline(
            offsetMs = -200L,
            items = listOf(
                AiDanmakuItem("d1", 12_200L, "示例", "好听"),
                AiDanmakuItem("d2", 100L, "越界", "太早"),
                AiDanmakuItem("d3", 902_000L, "越界", "太晚"),
                AiDanmakuItem("d4", 300_000L, "观众", "好听 好听"),
            ),
        )
        val stats = AiDanmakuRules.summarize(inline, 901_000L)
        assertEquals(4, stats.submittedCount)
        assertEquals(2, stats.validCount)
        assertEquals(2, stats.invalidCount)
        assertEquals(AiDanmakuRules.BUCKET_COUNT, stats.buckets.size)
        assertEquals(1, stats.buckets[0])
        assertTrue(stats.hasValidData)
        // 校准后的原片时间：12200 - 200 = 12000，落在第一个桶（12000*15/901000 = 0）。
        val calibrated = AiDanmakuRules.calibrate(inline, 901_000L)
        assertEquals(listOf(12_000L, 299_800L), calibrated.map { it.sourceMs })
        assertEquals("好听", stats.keywords.first().label)
        assertEquals(3, stats.keywords.first().count)

        val invalidOnly = AiDanmaku.Inline(offsetMs = 0L, items = listOf(AiDanmakuItem("x", 950_000L, "a", "b")))
        assertFalse(AiDanmakuRules.summarize(invalidOnly, 901_000L).hasValidData)
    }

    @Test
    fun paidScanRequiredCodeIsRecognized() {
        assertTrue(AiResultRules.isPaidScanRequired("paid_scan_required"))
        assertFalse(AiResultRules.isPaidScanRequired("version_conflict"))
        assertFalse(AiResultRules.isPaidScanRequired(null))
    }

    @Test
    fun uploadStepsMarkActiveStageAndOnlyReportUploadPercentageWhenBytesAreKnown() {
        val extract = AiSteps.upload(
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState.Working(
                taskId = "t1",
                stage = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Extracting,
            ),
        )
        assertEquals(AiStepStatus.Active, extract[0].status)
        assertEquals(AiStepStatus.Pending, extract[1].status)

        val uploading = AiSteps.upload(
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState.Working(
                taskId = "t1",
                stage = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading,
                processedBytes = 4_800_000L,
                totalBytes = 12_000_000L,
            ),
        )
        assertEquals(AiStepStatus.Done, uploading[2].status)
        assertEquals(AiStepStatus.Active, uploading[3].status)
        assertTrue(uploading[3].detail.contains("MB") && uploading[3].detail.contains("/"))

        val failed = AiSteps.upload(
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState.Failed(
                taskId = "t1",
                error = com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError("e", "网络失败", true),
                retryable = true,
                stage = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Verifying,
            ),
        )
        assertEquals(AiStepStatus.Failed, failed[4].status)
        assertEquals("网络失败", failed[4].detail)
    }

    @Test
    fun labelsAndFormattingRenderExpectedCategoryAndBudgetNames() {
        assertEquals("精选", AiLabels.budget(AiReviewBudget.Compact))
        assertEquals("标准", AiLabels.budget(AiReviewBudget.Standard))
        assertEquals("丰富", AiLabels.budget(AiReviewBudget.Extended))
        assertEquals("搞笑", AiLabels.category("humor"))
        assertEquals("其他", AiLabels.category("unknown"))
        assertEquals("00:11", AiFormat.time(11_000L))
        assertEquals("15:01", AiFormat.time(901_000L))
        assertEquals("00:11–00:41", AiFormat.range(11_000L, 41_000L))
        assertEquals("30 秒", AiFormat.seconds(30_000L))
    }

    @Test
    fun partialFailureLabelsAndNoticesFollowActualModuleAndRetryability() {
        fun status(summary: AiModuleState, highlights: AiModuleState, retryable: Boolean) = AiJobStatus(
            schemaVersion = 1,
            jobId = "job",
            status = AiJobState.PartialFailed,
            revision = 1,
            resultVersion = 0,
            progress = null,
            modules = AiModules(AiModuleState.Completed, summary, highlights),
            warnings = emptyList(),
            error = AiErrorInfo("e", "分析阶段失败", retryable, "req"),
        )

        val summaryFailed = status(AiModuleState.Failed, AiModuleState.Pending, retryable = false)
        val highlightsFailed = status(AiModuleState.Completed, AiModuleState.Failed, retryable = false)
        val highlightsRetryable = status(AiModuleState.Completed, AiModuleState.Failed, retryable = true)
        assertEquals("部分完成 · 总结失败", AiHomePresentation.partialStatusLabel(summaryFailed))
        assertEquals("部分完成 · 高光未完成", AiHomePresentation.partialStatusLabel(highlightsFailed))
        assertEquals("部分完成 · 高光待重试", AiHomePresentation.partialStatusLabel(highlightsRetryable))
        assertEquals(
            "分析阶段失败；已生成的总结不受影响，可查看现有结果。",
            AiFailureText.partialNotice("分析阶段失败", completedSummary = true, retryable = false),
        )
        assertTrue(
            AiFailureText.partialNotice("分析阶段失败", completedSummary = true, retryable = true)
                .contains("可重试失败模块"),
        )
        assertEquals(
            "总结仍可查看，本次未生成高光结果。原因：分析阶段失败",
            AiFailureText.highlightsUnavailable(retryable = false, errorMessage = "分析阶段失败"),
        )
        assertEquals(
            "总结仍可查看，待高光重试完成后更新。原因：分析阶段失败",
            AiFailureText.highlightsUnavailable(retryable = true, errorMessage = "分析阶段失败"),
        )
    }

    private fun highlight(id: String, category: String, start: Long, end: Long, score: Int) = AiHighlight(
        id = id,
        startMs = start,
        endMs = end,
        title = "标题 $id",
        category = category,
        score = score,
        reason = "理由",
        evidenceSegmentIds = emptyList(),
        evidenceDanmakuIds = emptyList(),
        evidenceExcerpt = null,
        needsReview = true,
    )

    private fun chapter(start: Long, end: Long) = AiSummaryChapter(start, end, "章节", "说明")
}
