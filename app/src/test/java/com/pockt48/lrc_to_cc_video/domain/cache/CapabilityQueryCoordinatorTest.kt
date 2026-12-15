package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.ambiguous
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.deviceA
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.encoderA
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.encoderB
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.fingerprint
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.matched
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.ready
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.record
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.secondRecord
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.spec1080p30
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.spec720p30
import com.pockt48.lrc_to_cc_video.domain.cache.CacheTestFixtures.version1
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 两层缓存失效规则、异步竞态保护与待决语义保持。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CapabilityQueryCoordinatorTest {

    private val declarationCache = InMemoryDeclarationCache()
    private val verificationCache = InMemoryVerificationCache()
    private val registryVersionSource = MutableRegistryVersionSource(version1)
    private val declarationKey = DeclarationCacheKey.of(deviceA, fingerprint, spec720p30)
    private val verificationKey = VerificationCacheKey.of(deviceA, fingerprint, spec720p30, ExportMode.Composition, version1)

    private fun coordinator() = CapabilityQueryCoordinator(
        declarationCache = declarationCache,
        verificationCache = verificationCache,
        registryVersionSource = registryVersionSource,
    )

    private suspend fun resolve(
        coordinator: CapabilityQueryCoordinator,
        spec: OutputSpec = spec720p30,
        mode: ExportMode = ExportMode.Composition,
        environment: EnvironmentResolution = ready,
        queryDeclaration: suspend (DeclarationCacheKey) -> CapabilityQueryResult =
            { CapabilityQueryResult.Supported(listOf(encoderA)) },
        queryVerification: suspend (VerificationCacheKey) -> VerifiedMatchResult = { matched },
    ): CapabilityResolution = coordinator.resolve(
        device = deviceA,
        environment = environment,
        spec = spec,
        mode = mode,
        specCategory = SpecCategory.StandardPreset,
        queryDeclaration = queryDeclaration,
        queryVerification = queryVerification,
    )

    @Test
    fun environmentChangeInvalidatesBothCaches() = runTest {
        val coordinator = coordinator()
        resolve(coordinator)

        assertEquals(1, declarationCache.size)
        assertEquals(1, verificationCache.size)

        coordinator.invalidateEnvironment()

        assertEquals(0, declarationCache.size)
        assertEquals(0, verificationCache.size)
    }

    @Test
    fun registryVersionChangeInvalidatesOnlyVerificationCache() = runTest {
        val coordinator = coordinator()
        resolve(coordinator)

        assertEquals(1, declarationCache.size)
        assertEquals(1, verificationCache.size)

        coordinator.invalidateRegistryVersion()

        assertEquals(1, declarationCache.size)
        assertEquals(0, verificationCache.size)
    }

    @Test
    fun differentSpecOrModeMissesBothCacheLayers() = runTest {
        val coordinator = coordinator()
        resolve(coordinator, spec = spec720p30, mode = ExportMode.Composition)

        var declarationQueries = 0
        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec1080p30,
            mode = ExportMode.PureDanmu,
            queryDeclaration = { declarationQueries++; CapabilityQueryResult.Supported(listOf(encoderA)) },
            queryVerification = { verificationQueries++; matched },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(1, declarationQueries)
        assertEquals(1, verificationQueries)
    }

    @Test
    fun pendingAndIncompleteEnvironmentsAreNotCached() = runTest {
        val coordinator = coordinator()

        val pending = resolve(coordinator, environment = EnvironmentResolution.Pending)
        assertTrue(pending is CapabilityResolution.Resolved)
        assertEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
            (pending as CapabilityResolution.Resolved).policy,
        )

        val incomplete = resolve(coordinator, environment = EnvironmentResolution.Incomplete)
        assertTrue(incomplete is CapabilityResolution.Resolved)
        assertEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.Block),
            (incomplete as CapabilityResolution.Resolved).policy,
        )

        assertEquals(0, declarationCache.size)
        assertEquals(0, verificationCache.size)
    }

    @Test
    fun staleDeclarationResultIsSupersededWhenNewerRequestCompletesFirst() = runTest {
        val coordinator = coordinator()
        val deferredA = CompletableDeferred<CapabilityQueryResult>()
        val deferredB = CompletableDeferred<CapabilityQueryResult>()

        val a = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferredA.await() }) }
        val b = async { resolve(coordinator, spec = spec1080p30, queryDeclaration = { deferredB.await() }) }

        runCurrent()
        deferredB.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferredA.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        assertTrue(b.await() is CapabilityResolution.Resolved)
        assertEquals(CapabilityResolution.Superseded, a.await())
    }

    @Test
    fun staleUnsupportedDoesNotBlockCurrentDifferentSpec() = runTest {
        val coordinator = coordinator()
        val deferredA = CompletableDeferred<CapabilityQueryResult>()
        val deferredB = CompletableDeferred<CapabilityQueryResult>()

        val a = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferredA.await() }) }
        val b = async { resolve(coordinator, spec = spec1080p30, queryDeclaration = { deferredB.await() }) }

        runCurrent()
        deferredB.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferredA.complete(CapabilityQueryResult.Unsupported)
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, a.await())
        assertEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            (b.await() as CapabilityResolution.Resolved).policy,
        )
    }

    @Test
    fun aToBToASwitchKeepsOnlyTheLatestARequestCurrent() = runTest {
        val coordinator = coordinator()
        val deferredA1 = CompletableDeferred<CapabilityQueryResult>()
        val deferredB = CompletableDeferred<CapabilityQueryResult>()
        val deferredA2 = CompletableDeferred<CapabilityQueryResult>()

        val a1 = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferredA1.await() }) }
        val b = async { resolve(coordinator, spec = spec1080p30, queryDeclaration = { deferredB.await() }) }
        val a2 = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferredA2.await() }) }

        runCurrent()
        deferredB.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferredA1.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferredA2.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, a1.await())
        assertEquals(CapabilityResolution.Superseded, b.await())
        assertTrue(a2.await() is CapabilityResolution.Resolved)
    }

    @Test
    fun sameSpecRepeatedRequestsOutOfOrderKeepOnlyTheLatest() = runTest {
        val coordinator = coordinator()
        val deferred1 = CompletableDeferred<CapabilityQueryResult>()
        val deferred2 = CompletableDeferred<CapabilityQueryResult>()

        val first = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferred1.await() }) }
        val second = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferred2.await() }) }

        runCurrent()
        deferred2.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferred1.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, first.await())
        assertTrue(second.await() is CapabilityResolution.Resolved)
    }

    @Test
    fun staleResultReturnedAfterInvalidationDoesNotRepopulateCache() = runTest {
        val coordinator = coordinator()
        val deferredA = CompletableDeferred<CapabilityQueryResult>()
        val deferredB = CompletableDeferred<CapabilityQueryResult>()

        val a = async { resolve(coordinator, spec = spec720p30, queryDeclaration = { deferredA.await() }) }
        runCurrent()

        coordinator.invalidateEnvironment()
        val b = async { resolve(coordinator, spec = spec1080p30, queryDeclaration = { deferredB.await() }) }
        runCurrent()

        deferredB.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()
        deferredA.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, a.await())
        assertTrue(b.await() is CapabilityResolution.Resolved)

        val staleKey = DeclarationCacheKey.of(deviceA, fingerprint, spec720p30)
        val currentKey = DeclarationCacheKey.of(deviceA, fingerprint, spec1080p30)
        assertEquals(null, declarationCache.get(staleKey))
        assertEquals(CapabilityQueryResult.Supported(listOf(encoderA)), declarationCache.get(currentKey))
    }

    @Test
    fun cachePreservesAmbiguousAndPendingDecisionSemantics() = runTest {
        val coordinator = coordinator()
        var verificationQueries = 0

        val first = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryDeclaration = { CapabilityQueryResult.Supported(listOf(encoderA, encoderB)) },
            queryVerification = { verificationQueries++; ambiguous },
        )

        assertTrue(first is CapabilityResolution.Resolved)
        val firstPolicy = (first as CapabilityResolution.Resolved).policy
        assertTrue(firstPolicy is ExportPolicyResolution.PendingDecision)
        assertEquals(
            "ambiguous-encoder-match",
            (firstPolicy as ExportPolicyResolution.PendingDecision).decisionId,
        )

        val verificationKey = VerificationCacheKey.of(
            deviceA, fingerprint, spec720p30, ExportMode.Composition, version1,
        )
        assertEquals(ambiguous, verificationCache.get(verificationKey)?.match)

        val second = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryDeclaration = { error("声明查询不应重复执行") },
            queryVerification = { error("验证查找不应重复执行"); ambiguous },
        )

        assertEquals(firstPolicy, (second as CapabilityResolution.Resolved).policy)
        assertEquals(1, verificationQueries)
        assertEquals(ambiguous, verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun registryVersionChangeMidFlightSupersedesTheStaleVerification() = runTest {
        val coordinator = coordinator()
        val deferredVerification = CompletableDeferred<VerifiedMatchResult>()

        val a = async {
            resolve(
                coordinator,
                spec = spec720p30,
                queryDeclaration = { CapabilityQueryResult.Supported(listOf(encoderA)) },
                queryVerification = { deferredVerification.await() },
            )
        }
        runCurrent()

        registryVersionSource.current = RegistryVersion(1, "hash-2")
        coordinator.invalidateRegistryVersion()
        deferredVerification.complete(matched)
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, a.await())
        // 声明查询不依赖 RegistryVersion，仍可复用；验证结果因版本变化被丢弃，不落缓存。
        assertEquals(1, declarationCache.size)
        assertEquals(0, verificationCache.size)
    }

    @Test
    fun supportedEncoderSetChangeDoesNotReuseStaleMatch() = runTest {
        val coordinator = coordinator()
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA, encoderB)))
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = matched, // Matched(recordA)
            declaration = CapabilityQueryResult.Supported(listOf(encoderA, encoderB)),
        ))
        // L1 更新为 Supported(B)。
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderB)))

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; VerifiedMatchResult.Matched(secondRecord) },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(1, verificationQueries)
        assertEquals(VerifiedMatchResult.Matched(secondRecord), verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun sameNormalizedDeclarationDoesNotSpuriouslyInvalidate() = runTest {
        val coordinator = coordinator()
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA, encoderB)))
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = ambiguous,
            declaration = CapabilityQueryResult.Supported(listOf(encoderA, encoderB)),
        ))
        // 顺序不同的等价集合。
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderB, encoderA)))

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; error("不应重复匹配") },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(0, verificationQueries)
        assertEquals(ambiguous, verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun supportedToUnsupportedDoesNotReuseStaleMatch() = runTest {
        val coordinator = coordinator()
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA, encoderB)))
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = matched,
            declaration = CapabilityQueryResult.Supported(listOf(encoderA, encoderB)),
        ))
        declarationCache.put(declarationKey, CapabilityQueryResult.Unsupported)

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; matched },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), (result as CapabilityResolution.Resolved).policy)
        assertEquals(0, verificationQueries)
    }

    @Test
    fun queryFailedToSupportedDoesNotReuseStaleMatch() = runTest {
        val coordinator = coordinator()
        declarationCache.put(declarationKey, CapabilityQueryResult.QueryFailed)
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = ambiguous,
            declaration = CapabilityQueryResult.QueryFailed,
        ))
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA)))

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; matched },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(1, verificationQueries)
        assertEquals(matched, verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun notQueriedToSupportedDoesNotReuseStaleMatch() = runTest {
        val coordinator = coordinator()
        declarationCache.put(declarationKey, CapabilityQueryResult.NotQueried)
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = ambiguous,
            declaration = CapabilityQueryResult.NotQueried,
        ))
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA)))

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; matched },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(1, verificationQueries)
        assertEquals(matched, verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun ambiguousToMatchedIsRederivedWhenDeclarationChanges() = runTest {
        val coordinator = coordinator()
        // 旧声明 QueryFailed（不按编码器过滤）：两条候选 → Ambiguous。
        declarationCache.put(declarationKey, CapabilityQueryResult.QueryFailed)
        verificationCache.put(verificationKey, VerificationCacheEntry(
            match = ambiguous,
            declaration = CapabilityQueryResult.QueryFailed,
        ))
        // 新声明 Supported(A)：过滤后仅剩 A → Matched(recordA)。
        declarationCache.put(declarationKey, CapabilityQueryResult.Supported(listOf(encoderA)))

        var verificationQueries = 0
        val result = resolve(
            coordinator,
            spec = spec720p30,
            mode = ExportMode.Composition,
            queryVerification = { verificationQueries++; matched },
        )

        assertTrue(result is CapabilityResolution.Resolved)
        assertEquals(1, verificationQueries)
        assertEquals(matched, verificationCache.get(verificationKey)?.match)
    }

    @Test
    fun failedDeclarationResultsAreNotCached() = runTest {
        val coordinator = coordinator()

        resolve(coordinator, queryDeclaration = { CapabilityQueryResult.NotQueried })
        assertEquals(0, declarationCache.size)

        resolve(coordinator, queryDeclaration = { CapabilityQueryResult.QueryFailed })
        assertEquals(0, declarationCache.size)

        resolve(coordinator, queryDeclaration = { CapabilityQueryResult.Supported(listOf(encoderA)) })
        assertEquals(1, declarationCache.size)

        coordinator.invalidateEnvironment()
        resolve(coordinator, queryDeclaration = { CapabilityQueryResult.Unsupported })
        assertEquals(1, declarationCache.size)
        assertEquals(CapabilityQueryResult.Unsupported, declarationCache.get(declarationKey))
    }

    @Test
    fun cancelledRequestDoesNotPolluteCache() = runTest {
        val coordinator = coordinator()
        val deferred = CompletableDeferred<CapabilityQueryResult>()

        val job = launch { resolve(coordinator, queryDeclaration = { deferred.await() }) }
        runCurrent()
        job.cancel()
        runCurrent()

        assertTrue(job.isCancelled)
        assertEquals(0, declarationCache.size)
        assertEquals(0, verificationCache.size)
    }

    @Test
    fun registryVersionAToBToAKeepsOnlyLatestValid() = runTest {
        val coordinator = coordinator()
        val deferredA = CompletableDeferred<VerifiedMatchResult>()

        val a = async {
            resolve(coordinator, spec = spec720p30, queryVerification = { deferredA.await() })
        }
        runCurrent()

        registryVersionSource.current = RegistryVersion(1, "hash-2")
        coordinator.invalidateRegistryVersion()
        registryVersionSource.current = RegistryVersion(1, "hash-1")
        coordinator.invalidateRegistryVersion()

        deferredA.complete(matched)
        runCurrent()

        assertEquals(CapabilityResolution.Superseded, a.await())
    }

    @Test
    fun cachedDeclarationIsSnapshottedAgainstMutableLeak() = runTest {
        val coordinator = coordinator()
        val mutableEncoders = mutableListOf(encoderA, encoderB)

        resolve(coordinator, queryDeclaration = { CapabilityQueryResult.Supported(mutableEncoders) })

        mutableEncoders.clear()
        mutableEncoders.add(encoderB)

        assertEquals(
            CapabilityQueryResult.Supported(listOf(encoderA, encoderB)),
            declarationCache.get(declarationKey),
        )
    }

    @Test
    fun cachedAmbiguousCandidatesAreSnapshottedAgainstMutableLeak() = runTest {
        val coordinator = coordinator()
        val mutableCandidates = mutableListOf(record, secondRecord)

        resolve(coordinator, queryVerification = { VerifiedMatchResult.Ambiguous(mutableCandidates) })

        mutableCandidates.clear()

        val cached = verificationCache.get(verificationKey)?.match
        assertTrue(cached is VerifiedMatchResult.Ambiguous)
        assertEquals(listOf(record, secondRecord), (cached as VerifiedMatchResult.Ambiguous).candidates)
    }

    private class MutableRegistryVersionSource(initial: RegistryVersion) : RegistryVersionSource {
        override var current: RegistryVersion = initial
    }
}
