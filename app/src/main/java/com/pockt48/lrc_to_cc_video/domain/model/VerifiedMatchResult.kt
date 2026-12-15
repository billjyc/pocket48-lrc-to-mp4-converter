package com.pockt48.lrc_to_cc_video.domain.model

/** VERIFIED 记录查找结果（五态）。 */
internal sealed interface VerifiedMatchResult {
    data object EnvironmentPending : VerifiedMatchResult
    data object EnvironmentIncomplete : VerifiedMatchResult
    data object NotMatched : VerifiedMatchResult
    data class Matched(val record: VerifiedOutputRecord) : VerifiedMatchResult
    data class Ambiguous(val candidates: List<VerifiedOutputRecord>) : VerifiedMatchResult
}
