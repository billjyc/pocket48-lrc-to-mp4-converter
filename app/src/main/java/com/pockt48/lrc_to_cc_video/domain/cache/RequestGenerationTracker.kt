package com.pockt48.lrc_to_cc_video.domain.cache

import java.util.concurrent.atomic.AtomicLong

/**
 * 单调递增的「最新请求」令牌追踪器，用于异步竞态保护。
 * 每次发起新请求返回新令牌；只有最新令牌仍为 current，旧请求结果应被丢弃。
 *
 * [begin] 用于发起新请求；[invalidate] 用于环境/版本变化等状态失效，使全部在途请求过期。
 * 基于 [AtomicLong]，单个令牌操作线程安全；组合的「检查 + 写缓存」原子性由协调器 Mutex 保证。
 */
internal class RequestGenerationTracker {
    private val latest = AtomicLong(0)

    val current: Long get() = latest.get()

    fun begin(): Long = latest.incrementAndGet()

    fun invalidate() {
        latest.incrementAndGet()
    }

    fun isCurrent(token: Long): Boolean = token == latest.get()
}
