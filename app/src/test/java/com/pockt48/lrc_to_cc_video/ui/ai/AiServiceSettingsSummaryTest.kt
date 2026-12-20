package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilityGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AiServiceSettingsSummaryTest {
    private fun capabilities(
        uploadEnabled: Boolean = true,
        analysisEnabled: Boolean = true,
        highlightsEnabled: Boolean = true,
        features: List<String> = listOf("inline_danmaku", "highlights", "highlight_reanalysis"),
    ) = AiCapabilities(
        schemaVersion = 1,
        uploadEnabled = uploadEnabled,
        analysisEnabled = analysisEnabled,
        highlightsEnabled = highlightsEnabled,
        profiles = emptyList(),
        features = features,
        maxJsonBytes = 262144,
        maxInlineItems = 2000,
    )

    private fun summary(
        canUpload: Boolean,
        canAnalyze: Boolean,
        canRequestHighlights: Boolean,
        canReanalyzeHighlights: Boolean,
    ) = aiServiceCapabilitySummary(
        AiCapabilityGate(
            canUpload = canUpload,
            canAnalyze = canAnalyze,
            canRequestHighlights = canRequestHighlights,
            canSubmitInlineDanmaku = false,
            canReanalyzeHighlights = canReanalyzeHighlights,
            canChooseReviewBudget = false,
        ),
    )

    @Test
    fun allCapabilitiesShowAllAvailable() {
        assertEquals(
            "服务能力：上传、分析、高光与重新推荐可用",
            summary(canUpload = true, canAnalyze = true, canRequestHighlights = true, canReanalyzeHighlights = true),
        )
    }

    @Test
    fun reanalysisClosedIsReportedAsNotOpenInsteadOfAvailable() {
        // Issue #120：正式服务端返回 highlights 但不含 highlight_reanalysis。
        val gate = AiCapabilityGate.from(capabilities(features = listOf("inline_danmaku", "highlights")))
        assertFalse(gate.canReanalyzeHighlights)
        val text = aiServiceCapabilitySummary(gate)
        assertEquals("服务能力：上传、分析、高光可用（重新推荐未开放）", text)
    }

    @Test
    fun eachCapabilityCombinationIsReflectedIndependently() {
        assertEquals(
            "服务能力：上传、分析可用（高光、重新推荐未开放）",
            summary(canUpload = true, canAnalyze = true, canRequestHighlights = false, canReanalyzeHighlights = false),
        )
        assertEquals(
            "服务能力：上传可用（分析、高光、重新推荐未开放）",
            summary(canUpload = true, canAnalyze = false, canRequestHighlights = false, canReanalyzeHighlights = false),
        )
        assertEquals(
            "服务能力：上传、分析、高光可用（重新推荐未开放）",
            summary(canUpload = true, canAnalyze = true, canRequestHighlights = true, canReanalyzeHighlights = false),
        )
        // 异常组合也不得把未开放能力显示为可用。
        assertEquals(
            "服务能力：上传、分析、重新推荐可用（高光未开放）",
            summary(canUpload = true, canAnalyze = true, canRequestHighlights = false, canReanalyzeHighlights = true),
        )
        assertEquals(
            "服务能力：上传或分析能力未开放，AI 入口不可用",
            summary(canUpload = false, canAnalyze = false, canRequestHighlights = false, canReanalyzeHighlights = false),
        )
    }

    @Test
    fun summaryFollowsCapabilitiesGateDerivation() {
        assertEquals(
            "服务能力：上传或分析能力未开放，AI 入口不可用",
            aiServiceCapabilitySummary(AiCapabilityGate.from(null)),
        )
        assertEquals(
            "服务能力：上传可用（分析、高光、重新推荐未开放）",
            aiServiceCapabilitySummary(
                AiCapabilityGate.from(
                    capabilities(
                        analysisEnabled = false,
                        highlightsEnabled = false,
                        features = emptyList(),
                    ),
                ),
            ),
        )
        assertEquals(
            "服务能力：上传、分析可用（高光、重新推荐未开放）",
            aiServiceCapabilitySummary(AiCapabilityGate.from(capabilities(features = emptyList()))),
        )
        assertEquals(
            "服务能力：上传、分析可用（高光、重新推荐未开放）",
            aiServiceCapabilitySummary(
                AiCapabilityGate.from(
                    capabilities(highlightsEnabled = false, features = listOf("highlights", "highlight_reanalysis")),
                ),
            ),
        )
        assertEquals(
            "服务能力：上传、分析、高光与重新推荐可用",
            aiServiceCapabilitySummary(AiCapabilityGate.from(capabilities())),
        )
    }
}
