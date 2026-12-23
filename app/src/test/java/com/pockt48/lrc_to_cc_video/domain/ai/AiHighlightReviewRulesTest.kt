package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiHighlightReviewRulesTest {
    private fun highlight(id: String = "h1", startMs: Long = 11_000, endMs: Long = 41_000) = AiHighlight(
        id = id, startMs = startMs, endMs = endMs, title = "回应观众", category = "interaction", score = 82,
        reason = "理由", evidenceSegmentIds = listOf("s1"), evidenceDanmakuIds = emptyList(),
        evidenceExcerpt = null, needsReview = true,
    )

    private fun result(version: Long, highlights: List<AiHighlight>, durationMs: Long = 901_000) = AiAnalysisResult(
        schemaVersion = 1, jobId = "job", resultVersion = version, sourceId = "src",
        sourceFingerprint = "fp", durationMs = durationMs, timeBase = "source_video_ms",
        summary = AiSummary("概述", emptyList()), highlights = highlights,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(), provenance = AiProvenance("asr", "llm", "v1"),
    )

    @Test
    fun halfOpenRangeAcceptsZeroStartExclusiveEndAndRejectsOutOfBounds() {
        assertTrue(AiHighlightReviewRules.isValidRange(0, 1, 901_000))
        assertTrue(AiHighlightReviewRules.isValidRange(0, 901_000, 901_000))
        assertFalse("结束必须严格大于开始", AiHighlightReviewRules.isValidRange(1_000, 1_000, 901_000))
        assertFalse("负数起点非法", AiHighlightReviewRules.isValidRange(-1, 10, 901_000))
        assertFalse("超过原片时长非法", AiHighlightReviewRules.isValidRange(0, 901_001, 901_000))
        assertFalse("结束早于开始非法", AiHighlightReviewRules.isValidRange(10_000, 5_000, 901_000))
    }

    @Test
    fun effectiveRangePrefersValidEditAndFallsBackToOriginalWhenEditInvalid() {
        val highlight = highlight()
        val review = AiHighlightReview(
            highlightId = "h1", original = AiTimeRange(11_000, 41_000), edited = AiTimeRange(12_000, 20_000),
            status = AiReviewStatus.Adopted, sourceResultVersion = 2,
        )
        assertEquals(AiTimeRange(12_000, 20_000), AiHighlightReviewRules.effectiveRange(highlight, review, 901_000))

        val invalidEdit = review.copy(edited = AiTimeRange(12_000, 999_000))
        assertEquals(AiTimeRange(11_000, 41_000), AiHighlightReviewRules.effectiveRange(highlight, invalidEdit, 901_000))

        val invalidHighlight = highlight(startMs = -5, endMs = 10)
        assertNull(AiHighlightReviewRules.effectiveRange(invalidHighlight, null, 901_000))
    }

    @Test
    fun mergePreservesUserStatusAndEditAcrossNewResultVersionAndKeepsOrphans() {
        val previous = listOf(
            AiHighlightReview(
                highlightId = "h1", original = AiTimeRange(11_000, 41_000), edited = AiTimeRange(12_000, 20_000),
                status = AiReviewStatus.Adopted, sourceResultVersion = 1, updatedAtMs = 100,
            ),
            AiHighlightReview(
                highlightId = "removed", original = AiTimeRange(0, 5_000), edited = AiTimeRange(1_000, 2_000),
                status = AiReviewStatus.Rejected, sourceResultVersion = 1, updatedAtMs = 90,
            ),
        )
        val merged = AiHighlightReviewRules.merge(
            previous,
            result(2, listOf(highlight(startMs = 12_000, endMs = 42_000), highlight(id = "h2", startMs = 50_000, endMs = 60_000))),
            nowMs = 200,
        )
        val h1 = merged.single { it.highlightId == "h1" }
        assertEquals(AiTimeRange(12_000, 42_000), h1.original)
        assertEquals(AiTimeRange(12_000, 20_000), h1.edited)
        assertEquals(AiReviewStatus.Adopted, h1.status)
        assertEquals(2L, h1.sourceResultVersion)
        assertEquals(100L, h1.updatedAtMs)
        val h2 = merged.single { it.highlightId == "h2" }
        assertEquals(AiReviewStatus.Pending, h2.status)
        assertNull(h2.edited)
        // 已被新结果移除的候选审核记录保留但不参与展示/导出。
        assertTrue(merged.any { it.highlightId == "removed" && it.status == AiReviewStatus.Rejected })
    }

    @Test
    fun mergePreservesEditedRangeEvenWhenSourceDurationTemporarilyShrinks() {
        val previous = listOf(
            AiHighlightReview(
                highlightId = "h1",
                original = AiTimeRange(11_000, 41_000),
                edited = AiTimeRange(800_000, 900_000),
                status = AiReviewStatus.Adopted,
                sourceResultVersion = 1,
                updatedAtMs = 10,
            ),
        )
        val merged = AiHighlightReviewRules.merge(
            previous,
            result(2, listOf(highlight()), durationMs = 850_000),
            nowMs = 20,
        )
        assertEquals(AiTimeRange(800_000, 900_000), merged.single().edited)
    }

    @Test
    fun mergeCloudAppliesRecoveryPriorityAndRejectsStaleLocalPendingOverwrite() {
        val target = result(3, listOf(highlight(startMs = 11_000, endMs = 41_000)))
        val cloudNewest = AiCloudHighlightReview(
            highlightId = "h1",
            status = AiReviewStatus.Adopted,
            edited = AiTimeRange(12_000, 30_000),
            baseResultVersion = 2,
            resultVersion = 3,
            reviewVersion = 5,
            updatedAtMs = 50,
        )
        val staleLocalPending = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(11_000, 41_000),
            edited = AiTimeRange(15_000, 25_000),
            status = AiReviewStatus.Rejected,
            sourceResultVersion = 2,
            updatedAtMs = 40,
            reviewVersion = 1,
            pendingSync = true,
            pendingRequestId = "op-old",
        )
        val cloudWins = AiHighlightReviewRules.mergeCloud(
            listOf(staleLocalPending),
            listOf(cloudNewest),
            target,
            nowMs = 100,
        ).single()
        assertEquals(AiReviewStatus.Adopted, cloudWins.status)
        assertEquals(AiTimeRange(12_000, 30_000), cloudWins.edited)
        assertEquals(5L, cloudWins.reviewVersion)
        assertEquals(2L, cloudWins.baseResultVersion)
        assertFalse(cloudWins.pendingSync)
        assertNull(cloudWins.pendingRequestId)

        // 本地 pending 与云端同版本（尚未上传的新编辑）优先保留。
        val localPending = staleLocalPending.copy(reviewVersion = 5, edited = AiTimeRange(15_000, 25_000))
        val localWins = AiHighlightReviewRules.mergeCloud(
            listOf(localPending),
            listOf(cloudNewest),
            target,
            nowMs = 100,
        ).single()
        assertEquals(AiTimeRange(15_000, 25_000), localWins.edited)
        assertTrue(localWins.pendingSync)
        assertEquals("op-old", localWins.pendingRequestId)

        // 云端尚无记录时保留本地 pending；云端有记录时覆盖旧本地缓存。
        val noCloud = AiHighlightReviewRules.mergeCloud(
            listOf(localPending),
            emptyList(),
            target,
            nowMs = 100,
        ).single()
        assertEquals(AiTimeRange(15_000, 25_000), noCloud.edited)
        val localCache = staleLocalPending.copy(pendingSync = false, pendingRequestId = null)
        val cloudAuthoritative = AiHighlightReviewRules.mergeCloud(
            listOf(localCache),
            listOf(cloudNewest),
            target,
            nowMs = 100,
        ).single()
        assertEquals(AiTimeRange(12_000, 30_000), cloudAuthoritative.edited)
        assertEquals(5L, cloudAuthoritative.reviewVersion)

        // 缺省高光使用 AI 原始推荐（pending）。保留其它高光。
        val legacy = AiHighlightReviewRules.markLegacyPending(
            listOf(
                AiHighlightReview(
                    highlightId = "h1",
                    original = AiTimeRange(11_000, 41_000),
                    edited = AiTimeRange(12_000, 20_000),
                    status = AiReviewStatus.Adopted,
                    sourceResultVersion = 1,
                ),
            ),
            cloudIds = emptySet(),
        )
        assertTrue(legacy.single().pendingSync)
        val alreadySynced = AiHighlightReviewRules.markLegacyPending(
            listOf(legacy.single().copy(pendingSync = false, reviewVersion = 1)),
            cloudIds = setOf("h1"),
        )
        assertFalse(alreadySynced.single().pendingSync)
    }

    @Test
    fun secondsInputParserAndFormatterRoundTripMilliseconds() {
        assertEquals(324_823L, AiHighlightReviewRules.parseSecondsInput("324.823"))
        assertEquals(12_000L, AiHighlightReviewRules.parseSecondsInput("12"))
        assertEquals(1_500L, AiHighlightReviewRules.parseSecondsInput(" 1.5 "))
        assertNull(AiHighlightReviewRules.parseSecondsInput("-1"))
        assertNull(AiHighlightReviewRules.parseSecondsInput("1.2345"))
        assertNull(AiHighlightReviewRules.parseSecondsInput("abc"))
        assertEquals("324.823", AiHighlightReviewRules.formatSecondsInput(324_823))
        assertEquals("0.050", AiHighlightReviewRules.formatSecondsInput(50))
    }
}
