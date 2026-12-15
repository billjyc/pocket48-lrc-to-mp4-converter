package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult

/**
 * 第二层缓存条目：验证匹配结果 + 推导该结果时使用的声明查询结果。
 * [declaration] 用于等效依赖校验——[VerifiedMatchResult] 依赖声明查询中的编码器集合，
 * 仅凭 Key 命中不足以无条件复用旧匹配结果。
 */
internal data class VerificationCacheEntry(
    val match: VerifiedMatchResult,
    val declaration: CapabilityQueryResult,
)
