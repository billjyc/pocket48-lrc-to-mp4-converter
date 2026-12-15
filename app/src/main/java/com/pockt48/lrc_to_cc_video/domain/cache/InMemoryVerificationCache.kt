package com.pockt48.lrc_to_cc_video.domain.cache

/** 进程内第二层缓存，非线程安全；必须由协调器 Mutex 串行化访问。 */
internal class InMemoryVerificationCache : VerificationCache {
    private val entries = LinkedHashMap<VerificationCacheKey, VerificationCacheEntry>()

    override val size: Int get() = entries.size

    override fun get(key: VerificationCacheKey): VerificationCacheEntry? = entries[key]

    override fun put(key: VerificationCacheKey, value: VerificationCacheEntry) {
        entries[key] = value
    }

    override fun clear() = entries.clear()
}
