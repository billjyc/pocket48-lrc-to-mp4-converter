package com.pockt48.lrc_to_cc_video.domain.ai.model

internal enum class AiJobState(val wireValue: String) {
    Queued("queued"),
    Transcribing("transcribing"),
    Normalizing("normalizing"),
    Summarizing("summarizing"),
    Highlighting("highlighting"),
    Completed("completed"),
    Failed("failed"),
    PartialFailed("partial_failed"),
    Cancelling("cancelling"),
    Cancelled("cancelled"),
    ;

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == PartialFailed || this == Cancelled

    companion object {
        fun fromWire(value: String): AiJobState? = entries.firstOrNull { it.wireValue == value }
    }
}

internal enum class AiModuleState(val wireValue: String) {
    Pending("pending"),
    Running("running"),
    Completed("completed"),
    Failed("failed"),
    Skipped("skipped"),
    Cancelled("cancelled"),
    ;

    companion object {
        fun fromWire(value: String): AiModuleState? = entries.firstOrNull { it.wireValue == value }
    }
}

internal enum class AiHighlightCategory(val wireValue: String) {
    Humor("humor"),
    Singing("singing"),
    Interaction("interaction"),
    Opinion("opinion"),
    Announcement("announcement"),
    Emotion("emotion"),
    ;

    companion object {
        fun fromWire(value: String): AiHighlightCategory? = entries.firstOrNull { it.wireValue == value }
    }
}

internal enum class AiReviewBudget(val wireValue: String) {
    Compact("compact"),
    Standard("standard"),
    Extended("extended"),
    ;

    companion object {
        fun fromWire(value: String): AiReviewBudget? = entries.firstOrNull { it.wireValue == value }
    }
}

internal data class AiModules(
    val transcript: AiModuleState,
    val summary: AiModuleState,
    val highlights: AiModuleState,
)

/** 业务错误与任务内错误共用的 Error 模型。 */
internal data class AiErrorInfo(
    val code: String,
    val message: String,
    val retryable: Boolean,
    val requestId: String,
)

internal data class AiJobStatus(
    val schemaVersion: Int,
    val jobId: String,
    val status: AiJobState,
    val revision: Long,
    val resultVersion: Long,
    val progress: Int?,
    val modules: AiModules,
    val warnings: List<String>,
    val error: AiErrorInfo?,
)

internal data class AiSummaryChapter(
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String,
)

internal data class AiSummary(
    val overview: String,
    val chapters: List<AiSummaryChapter>,
)

internal data class AiHighlight(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    /** OpenAPI 中为 1–128 字符自由字符串，不限定前六类。 */
    val category: String,
    val score: Int,
    val reason: String,
    val evidenceSegmentIds: List<String>,
    val evidenceDanmakuIds: List<String>,
    val evidenceExcerpt: String?,
    val needsReview: Boolean,
)

internal data class AiProvenance(
    val asrModel: String,
    val llmModel: String,
    val promptVersion: String,
)

internal data class AiAnalysisResult(
    val schemaVersion: Int,
    val jobId: String,
    val resultVersion: Long,
    val sourceId: String,
    val sourceFingerprint: String,
    val durationMs: Long,
    val timeBase: String,
    val summary: AiSummary,
    val highlights: List<AiHighlight>,
    val modules: AiModules,
    val warnings: List<String>,
    val provenance: AiProvenance,
)

internal data class AiSource(
    val sourceId: String,
    val sourceFingerprint: String,
    val durationMs: Long,
    /** AI-04：可选直播 ID；旧服务端不识别时由客户端按兼容策略省略。 */
    val liveId: String? = null,
)

internal data class AiAudio(
    val audioSha256: String,
    val durationMs: Long,
    val audioOffsetMs: Long,
    val format: String,
)

internal data class AiDanmakuItem(
    val id: String,
    val timeMs: Long,
    val nickname: String,
    val text: String,
)

/** danmaku 判别联合：Create 仅允许 [Inline] / [None]，Reanalysis 另允许 [Reuse]。 */
internal sealed interface AiDanmaku {
    val mode: String

    data class Inline(
        val offsetMs: Long,
        val items: List<AiDanmakuItem>,
    ) : AiDanmaku {
        override val mode: String get() = "inline"
    }

    data object None : AiDanmaku {
        override val mode: String get() = "none"
    }

    data object Reuse : AiDanmaku {
        override val mode: String get() = "reuse"
    }
}

internal data class AiCreateOptions(
    val language: String,
    val highlights: Boolean,
)

internal data class AiCreateJobRequest(
    val schemaVersion: Int,
    val uploadId: String,
    val source: AiSource,
    val audio: AiAudio,
    val danmaku: AiDanmaku,
    val options: AiCreateOptions,
)

internal data class AiPreferences(
    val reviewBudget: AiReviewBudget = AiReviewBudget.Standard,
    val prefer: List<AiHighlightCategory> = emptyList(),
    val avoid: List<AiHighlightCategory> = emptyList(),
)

internal data class AiReanalysisRequest(
    val baseResultVersion: Long,
    val preferences: AiPreferences,
    val danmaku: AiDanmaku,
    val allowPaidScan: Boolean = false,
)

internal data class AiSourceIdentity(
    val sourceId: String,
    val sourceFingerprint: String,
    val durationMs: Long,
) {
    companion object {
        fun from(source: AiSource): AiSourceIdentity =
            AiSourceIdentity(source.sourceId, source.sourceFingerprint, source.durationMs)

        fun from(result: AiAnalysisResult): AiSourceIdentity =
            AiSourceIdentity(result.sourceId, result.sourceFingerprint, result.durationMs)
    }
}
