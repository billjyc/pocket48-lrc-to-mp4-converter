package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution

/** 能力查询协调结果。 */
internal sealed interface CapabilityResolution {
    /** 本次请求仍为最新，携带导出策略决议与对应令牌。 */
    data class Resolved(val policy: ExportPolicyResolution, val token: Long) : CapabilityResolution

    /** 本次请求已被更新请求取代，结果应被丢弃，不得写入缓存或覆盖当前状态。 */
    data object Superseded : CapabilityResolution
}
