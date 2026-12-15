package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult

/** 进程内第一层缓存，单消费者、非线程安全（竞态由协调器串行化处理）。 */
internal class InMemoryDeclarationCache : DeclarationCache {
    private val entries = LinkedHashMap<DeclarationCacheKey, CapabilityQueryResult>()

    override val size: Int get() = entries.size

    override fun get(key: DeclarationCacheKey): CapabilityQueryResult? = entries[key]

    override fun put(key: DeclarationCacheKey, value: CapabilityQueryResult) {
        entries[key] = value
    }

    override fun clear() = entries.clear()
}
