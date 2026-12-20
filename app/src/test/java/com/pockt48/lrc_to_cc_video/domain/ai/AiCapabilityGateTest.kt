package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilityGate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCapabilityGateTest {
    private val capable = AiCapabilities(
        schemaVersion = 1,
        uploadEnabled = true,
        analysisEnabled = true,
        highlightsEnabled = true,
        profiles = emptyList(),
        features = listOf(
            "inline_danmaku",
            "highlights",
            "highlight_reanalysis",
            "highlight_review_budget",
            "unknown_future_feature",
        ),
        maxJsonBytes = 262144,
        maxInlineItems = 2000,
    )

    @Test
    fun missingCapabilitiesDisableAllEntries() {
        val gate = AiCapabilityGate.from(null)
        assertEquals(AiCapabilityGate.Disabled, gate)
        assertFalse(gate.canUpload)
        assertFalse(gate.canAnalyze)
        assertFalse(gate.canRequestHighlights)
        assertFalse(gate.canSubmitInlineDanmaku)
        assertFalse(gate.canReanalyzeHighlights)
        assertFalse(gate.canChooseReviewBudget)
        assertFalse(AiCapabilitiesState.Disabled.gate.canAnalyze)
    }

    @Test
    fun derivesEachFeatureFromServerFlagsAndFeatures() {
        val all = AiCapabilityGate.from(capable)
        assertTrue(all.canUpload)
        assertTrue(all.canAnalyze)
        assertTrue(all.canRequestHighlights)
        assertTrue(all.canSubmitInlineDanmaku)
        assertTrue(all.canReanalyzeHighlights)
        assertTrue(all.canChooseReviewBudget)

        val uploadOnly = AiCapabilityGate.from(
            capable.copy(analysisEnabled = false, highlightsEnabled = false, features = emptyList()),
        )
        assertTrue(uploadOnly.canUpload)
        assertFalse(uploadOnly.canAnalyze)
        assertFalse(uploadOnly.canRequestHighlights)
        assertFalse(uploadOnly.canSubmitInlineDanmaku)

        val summaryOnly = AiCapabilityGate.from(
            capable.copy(features = emptyList()),
        )
        assertTrue(summaryOnly.canAnalyze)
        assertFalse(summaryOnly.canRequestHighlights)
        assertFalse(summaryOnly.canSubmitInlineDanmaku)
        assertFalse(summaryOnly.canReanalyzeHighlights)
        assertFalse(summaryOnly.canChooseReviewBudget)

        val featureWithoutFlag = AiCapabilityGate.from(
            capable.copy(
                highlightsEnabled = false,
                features = listOf("highlights", "highlight_reanalysis", "highlight_review_budget"),
            ),
        )
        assertFalse(featureWithoutFlag.canRequestHighlights)
        assertTrue(featureWithoutFlag.canAnalyze)
        assertFalse(featureWithoutFlag.canReanalyzeHighlights)
        assertFalse(featureWithoutFlag.canChooseReviewBudget)
    }

    @Test
    fun normalizesServiceAddressAndAccountScope() {
        val parsed = AiServiceAddress.parse("  HTTPS://Api.Example.com/  ")
        assertEquals("https://api.example.com", parsed?.baseUrl)
        assertEquals("https://api.example.com/api/mobile/v1", parsed?.mobileApiBaseUrl)

        val withPrefix = AiServiceAddress.parse("https://api.example.com/api/mobile/v1/")
        assertEquals("https://api.example.com", withPrefix?.baseUrl)
        assertEquals("https://api.example.com/api/mobile/v1", withPrefix?.mobileApiBaseUrl)

        val withPath = AiServiceAddress.parse("https://api.example.com/pocket48/")
        assertEquals("https://api.example.com/pocket48/api/mobile/v1", withPath?.mobileApiBaseUrl)

        val withPort = AiServiceAddress.parse("https://api.example.com:8443")
        assertEquals("https://api.example.com:8443", withPort?.baseUrl)

        assertNull(AiServiceAddress.parse("http://api.example.com"))
        assertNull(AiServiceAddress.parse("https://user:pass@api.example.com"))
        assertNull(AiServiceAddress.parse("https://api.example.com?x=1"))
        assertNull(AiServiceAddress.parse("https://api.example.com#frag"))
        assertNull(AiServiceAddress.parse(""))
        assertNull(AiServiceAddress.parse("api.example.com"))

        val scopeA = AiAccountScope.of(requireNotNull(parsed), "  Demo ")
        val scopeB = AiAccountScope.of(requireNotNull(parsed), "demo")
        assertEquals(scopeB, scopeA)
        assertEquals("demo", scopeA.account)
    }
}
