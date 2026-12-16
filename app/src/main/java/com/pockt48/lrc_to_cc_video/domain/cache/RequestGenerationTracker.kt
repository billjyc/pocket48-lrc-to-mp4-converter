package com.pockt48.lrc_to_cc_video.domain.cache

/**
 * 单调递增的「最新请求」令牌追踪器，用于异步竞态保护。
 *
 * 令牌作用域：
 * - 每个消费者拥有独立 scope；同一 scope 内只有最新令牌为 current，旧请求结果应被丢弃；
 * - 不同消费者 scope 互不失效（一个消费者的新请求或取消不会作废另一消费者在途结果）；
 * - 环境/Registry 版本失效调用 [invalidate]，使所有 scope 的在途令牌同时过期。
 *
 * 令牌号全局单调递增且唯一；[current] 返回最新发放的全局令牌号。
 * 组合的「检查 + 写缓存」原子性由协调器 Mutex 保证。
 */
internal class RequestGenerationTracker {
    private val lock = Any()
    private val defaultScope = Any()
    @Volatile private var sequence = 0L
    private var epoch = 0L
    private val latestByScope = HashMap<Any, TokenRecord>()
    private val tokens = HashMap<Long, TokenRecord>()

    private data class TokenRecord(val id: Long, val scope: Any, val epoch: Long)

    /** 全局最新令牌号（仅诊断用途；有效性必须用 [isCurrent] 校验具体消费者令牌）。 */
    val current: Long get() = sequence

    fun begin(): Long = begin(defaultScope)

    fun begin(scope: Any): Long = synchronized(lock) {
        val id = ++sequence
        latestByScope[scope]?.let { tokens.remove(it.id) }
        val record = TokenRecord(id, scope, epoch)
        latestByScope[scope] = record
        tokens[id] = record
        id
    }

    fun invalidate() = synchronized(lock) {
        epoch++
        sequence++
        latestByScope.clear()
        tokens.clear()
    }

    /** 释放消费者作用域：使其在途令牌立即过期并移除追踪记录，避免生命周期结束后残留。 */
    fun releaseScope(scope: Any) {
        synchronized(lock) {
            latestByScope.remove(scope)?.let { tokens.remove(it.id) }
        }
    }

    fun isCurrent(token: Long): Boolean = synchronized(lock) {
        val record = tokens[token] ?: return false
        val latest = latestByScope[record.scope] ?: return false
        latest.id == token && record.epoch == epoch
    }
}
