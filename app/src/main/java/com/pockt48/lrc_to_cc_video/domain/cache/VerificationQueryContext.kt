package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry

/**
 * 第二层验证查询上下文：同一次解析中的缓存 Key、Registry 不可变快照与已确定的声明查询结果。
 * 声明结果必须与 L1 缓存/本次解析一致，禁止在验证查询中再次独立查询声明能力。
 */
internal data class VerificationQueryContext(
    val key: VerificationCacheKey,
    val registry: VerifiedOutputRegistry,
    val declaration: CapabilityQueryResult,
)
