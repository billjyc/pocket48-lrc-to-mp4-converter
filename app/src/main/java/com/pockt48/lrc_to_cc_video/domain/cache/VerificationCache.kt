package com.pockt48.lrc_to_cc_video.domain.cache

/** 第二层验证缓存：保存验证匹配结果及其依赖的声明查询结果（Matched / Ambiguous 等语义不丢失）。 */
internal interface VerificationCache {
    val size: Int

    fun get(key: VerificationCacheKey): VerificationCacheEntry?
    fun put(key: VerificationCacheKey, value: VerificationCacheEntry)
    fun clear()
}
