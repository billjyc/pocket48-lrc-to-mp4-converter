package com.pockt48.lrc_to_cc_video.domain.ai.model

internal data class AiAudioProfile(
    val format: String,
    val mime: String,
    val codec: String,
    val sampleRatesHz: List<Int>,
    val channels: List<Int>,
    val maxBytes: Long,
    val maxDurationMs: Long,
)

internal data class AiCapabilities(
    val schemaVersion: Int,
    val uploadEnabled: Boolean,
    val analysisEnabled: Boolean,
    val highlightsEnabled: Boolean,
    val profiles: List<AiAudioProfile>,
    val features: List<String>,
    val maxJsonBytes: Long,
    val maxInlineItems: Int,
)

/**
 * 由 capabilities 派生的功能开关。capabilities 缺失时全部关闭；未知 feature 忽略。
 */
internal data class AiCapabilityGate(
    val canUpload: Boolean,
    val canAnalyze: Boolean,
    val canRequestHighlights: Boolean,
    val canSubmitInlineDanmaku: Boolean,
    val canReanalyzeHighlights: Boolean,
    val canChooseReviewBudget: Boolean,
) {
    companion object {
        val Disabled = AiCapabilityGate(
            canUpload = false,
            canAnalyze = false,
            canRequestHighlights = false,
            canSubmitInlineDanmaku = false,
            canReanalyzeHighlights = false,
            canChooseReviewBudget = false,
        )

        fun from(capabilities: AiCapabilities?): AiCapabilityGate {
            if (capabilities == null) return Disabled
            val canUpload = capabilities.uploadEnabled
            val canAnalyze = canUpload && capabilities.analysisEnabled
            val canRequestHighlights =
                canAnalyze && capabilities.highlightsEnabled && Features.Highlights in capabilities.features
            return AiCapabilityGate(
                canUpload = canUpload,
                canAnalyze = canAnalyze,
                canRequestHighlights = canRequestHighlights,
                canSubmitInlineDanmaku = canAnalyze && Features.InlineDanmaku in capabilities.features,
                canReanalyzeHighlights = canRequestHighlights && Features.HighlightReanalysis in capabilities.features,
                canChooseReviewBudget = canRequestHighlights && Features.HighlightReviewBudget in capabilities.features,
            )
        }
    }

    object Features {
        const val InlineDanmaku = "inline_danmaku"
        const val Highlights = "highlights"
        const val HighlightReanalysis = "highlight_reanalysis"
        const val HighlightReviewBudget = "highlight_review_budget"
    }
}

internal data class AiCapabilitiesState(
    val capabilities: AiCapabilities? = null,
) {
    val gate: AiCapabilityGate
        get() = AiCapabilityGate.from(capabilities)

    companion object {
        val Disabled = AiCapabilitiesState()
    }
}
