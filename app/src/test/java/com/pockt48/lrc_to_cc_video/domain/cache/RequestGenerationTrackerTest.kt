package com.pockt48.lrc_to_cc_video.domain.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 最新请求令牌追踪器：A→B→A 与乱序返回判定。 */
class RequestGenerationTrackerTest {

    @Test
    fun tokensIncreaseMonotonicallyAndOnlyLatestIsCurrent() {
        val tracker = RequestGenerationTracker()

        val a = tracker.begin()
        val b = tracker.begin()

        assertEquals(1L, a)
        assertEquals(2L, b)
        assertEquals(2L, tracker.current)
        assertFalse(tracker.isCurrent(a))
        assertTrue(tracker.isCurrent(b))
    }

    @Test
    fun aThenBThenAAgainMakesTheSecondAATheOnlyCurrentToken() {
        val tracker = RequestGenerationTracker()

        val firstA = tracker.begin()
        val b = tracker.begin()
        val secondA = tracker.begin()

        assertFalse(tracker.isCurrent(firstA))
        assertFalse(tracker.isCurrent(b))
        assertTrue(tracker.isCurrent(secondA))
        assertEquals(3L, tracker.current)
    }

    @Test
    fun sameKeyRepeatedRequestsAreStillDistinguishedByToken() {
        val tracker = RequestGenerationTracker()

        val first = tracker.begin()
        val second = tracker.begin()

        assertNotEqualTokens(first, second)
        assertFalse(tracker.isCurrent(first))
        assertTrue(tracker.isCurrent(second))
    }

    @Test
    fun concurrentBeginTokensAreUniqueAndMonotonic() {
        val tracker = RequestGenerationTracker()
        val executor = java.util.concurrent.Executors.newFixedThreadPool(8)
        val tokens = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
        try {
            val tasks = (1..8).map {
                executor.submit {
                    repeat(500) { tokens.add(tracker.begin()) }
                }
            }
            tasks.forEach { it.get() }
        } finally {
            executor.shutdownNow()
        }

        assertEquals(4_000, tokens.size)
        assertEquals(4_000L, tracker.current)
        assertTrue(tracker.isCurrent(4_000L))
        assertEquals(1, tokens.filter { tracker.isCurrent(it) }.size)
    }

    @Test
    fun scopedTokensInvalidateOnlyWithinTheirOwnConsumerScope() {
        val tracker = RequestGenerationTracker()
        val scopeA = Any()
        val scopeB = Any()

        val a1 = tracker.begin(scopeA)
        val b = tracker.begin(scopeB)
        assertTrue(tracker.isCurrent(a1))
        assertTrue(tracker.isCurrent(b))

        val a2 = tracker.begin(scopeA)
        assertFalse(tracker.isCurrent(a1))
        assertTrue(tracker.isCurrent(a2))
        assertTrue(tracker.isCurrent(b))
        assertTrue("全局最新令牌不应替代消费者自身令牌校验", tracker.isCurrent(b) && tracker.current != b)

        tracker.invalidate()
        assertFalse(tracker.isCurrent(a2))
        assertFalse(tracker.isCurrent(b))
        val afterInvalidate = tracker.begin(scopeA)
        assertTrue(tracker.isCurrent(afterInvalidate))
    }

    @Test
    fun releasingScopeInvalidatesItsTokenAndRemovesTrackingRecord() {
        val tracker = RequestGenerationTracker()
        val scopeA = Any()
        val scopeB = Any()
        val a = tracker.begin(scopeA)
        val b = tracker.begin(scopeB)

        tracker.releaseScope(scopeA)

        assertFalse(tracker.isCurrent(a))
        assertTrue(tracker.isCurrent(b))
        val nextA = tracker.begin(scopeA)
        assertTrue(tracker.isCurrent(nextA))
        assertTrue(tracker.isCurrent(b))
    }

    private fun assertNotEqualTokens(left: Long, right: Long) {
        assertFalse(left == right)
    }
}
