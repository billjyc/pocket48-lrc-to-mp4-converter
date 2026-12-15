package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult

/**
 * 声明查询结果 × 验证匹配结果 → 最终能力状态（Rev.2.2 §3.3 双维度表）。
 * Ambiguous 组合在 §9.2 中标记为「待判定」，五态枚举无对应值，返回 null，不静默映射为其他状态。
 */
internal object CapabilityStateMapper {

    fun derive(
        capabilityQueryResult: CapabilityQueryResult,
        verifiedMatchResult: VerifiedMatchResult,
    ): CapabilityState? = when (capabilityQueryResult) {
        CapabilityQueryResult.NotQueried -> CapabilityState.NotQueried
        CapabilityQueryResult.QueryFailed -> CapabilityState.QueryFailed
        CapabilityQueryResult.Unsupported -> CapabilityState.Unsupported
        is CapabilityQueryResult.Supported -> when (verifiedMatchResult) {
            is VerifiedMatchResult.Matched -> CapabilityState.Available
            VerifiedMatchResult.NotMatched,
            VerifiedMatchResult.EnvironmentPending,
            VerifiedMatchResult.EnvironmentIncomplete,
            -> CapabilityState.Unverified
            is VerifiedMatchResult.Ambiguous -> null
        }
    }
}
