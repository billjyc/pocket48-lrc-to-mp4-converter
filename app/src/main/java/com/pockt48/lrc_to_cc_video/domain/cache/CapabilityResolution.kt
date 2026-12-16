package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult

/** 能力查询协调结果。 */
internal sealed interface CapabilityResolution {
    /**
     * 本次请求仍为最新，携带导出策略决议与对应令牌。
     * 同时暴露声明查询结果、验证匹配结果与由领域映射得到的最终能力状态，
     * 供 UI 状态直接消费，避免 UI 层重复实现判断规则。
     */
    data class Resolved(
        val policy: ExportPolicyResolution,
        val token: Long,
        val declaration: CapabilityQueryResult = CapabilityQueryResult.NotQueried,
        val verifiedMatch: VerifiedMatchResult = VerifiedMatchResult.NotMatched,
        val capabilityState: CapabilityState? = null,
    ) : CapabilityResolution

    /** 本次请求已被更新请求取代，结果应被丢弃，不得写入缓存或覆盖当前状态。 */
    data object Superseded : CapabilityResolution
}
