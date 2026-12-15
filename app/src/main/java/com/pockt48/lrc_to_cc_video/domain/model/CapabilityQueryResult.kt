package com.pockt48.lrc_to_cc_video.domain.model

/** 声明能力查询结果（四态），不含验证维度。 */
internal sealed interface CapabilityQueryResult {
    data object NotQueried : CapabilityQueryResult
    data object QueryFailed : CapabilityQueryResult
    data object Unsupported : CapabilityQueryResult
    data class Supported(val encoders: List<EncoderIdentity>) : CapabilityQueryResult
}
