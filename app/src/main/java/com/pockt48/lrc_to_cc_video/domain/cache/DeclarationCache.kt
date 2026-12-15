package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult

/** 第一层声明查询缓存：保存声明查询结果（与 ExportMode / RegistryVersion 无关）。 */
internal interface DeclarationCache {
    val size: Int

    fun get(key: DeclarationCacheKey): CapabilityQueryResult?
    fun put(key: DeclarationCacheKey, value: CapabilityQueryResult)
    fun clear()
}
