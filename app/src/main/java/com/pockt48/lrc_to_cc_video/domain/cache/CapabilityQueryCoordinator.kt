package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.policy.ExportPolicyResolver
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 能力查询协调器：串联两层缓存、当前 Registry 版本来源与导出策略解析，并提供异步竞态保护与原子性。
 *
 * - 耗时查询（[queryDeclaration] / [queryVerification]）在 Mutex 之外执行，禁止持锁等待。
 * - 令牌生成、缓存读取/写入、失效清除等短时状态操作由单一 [Mutex] 串行化。
 * - L2 条目记录其依赖的声明查询结果，读缓存时做等效依赖校验，避免声明编码器集合变化后复用旧匹配。
 */
internal class CapabilityQueryCoordinator(
    private val declarationCache: DeclarationCache,
    private val verificationCache: VerificationCache,
    private val registryVersionSource: RegistryVersionSource,
    private val tracker: RequestGenerationTracker = RequestGenerationTracker(),
) {
    private val mutex = Mutex()

    fun currentToken(): Long = tracker.current

    fun isCurrent(token: Long): Boolean = tracker.isCurrent(token)

    /** 环境变化：两层缓存全部失效，并使在途请求过期。 */
    suspend fun invalidateEnvironment() {
        mutex.withLock {
            declarationCache.clear()
            verificationCache.clear()
            tracker.invalidate()
        }
    }

    /** RegistryVersion 变化：仅第二层失效（第一层可复用），并使在途请求过期。 */
    suspend fun invalidateRegistryVersion() {
        mutex.withLock {
            verificationCache.clear()
            tracker.invalidate()
        }
    }

    suspend fun resolve(
        device: DeviceIdentity,
        environment: EnvironmentResolution,
        spec: OutputSpec,
        mode: ExportMode,
        specCategory: SpecCategory,
        queryDeclaration: suspend (DeclarationCacheKey) -> CapabilityQueryResult,
        queryVerification: suspend (VerificationCacheKey) -> VerifiedMatchResult,
    ): CapabilityResolution {
        val token = mutex.withLock { tracker.begin() }

        val ready = environment as? EnvironmentResolution.Ready
            ?: return resolveWithoutReadyEnvironment(token, spec, specCategory, environment)

        val declarationKey = DeclarationCacheKey.of(device, ready.fingerprint, spec)
        val cachedDeclaration = mutex.withLock { declarationCache.get(declarationKey) }
        val rawDeclaration = cachedDeclaration ?: queryDeclaration(declarationKey)
        val declaration = DeclarationEquivalence.snapshot(rawDeclaration)

        val declarationAccepted = mutex.withLock {
            if (!tracker.isCurrent(token)) {
                false
            } else {
                if (shouldCacheDeclaration(declaration)) declarationCache.put(declarationKey, declaration)
                true
            }
        }
        if (!declarationAccepted) return CapabilityResolution.Superseded

        // Unsupported 前置硬禁止：不依赖验证匹配，直接 Block，无需查询/写入第二层。
        if (declaration == CapabilityQueryResult.Unsupported) {
            return CapabilityResolution.Resolved(
                policy = ExportPolicyResolver.resolve(
                    fps = spec.fps,
                    specCategory = specCategory,
                    environmentResolution = environment,
                    capabilityQueryResult = declaration,
                    verifiedMatchResult = VerifiedMatchResult.NotMatched,
                ),
                token = token,
            )
        }

        val verificationKey = mutex.withLock {
            VerificationCacheKey.of(device, ready.fingerprint, spec, mode, registryVersionSource.current)
        }
        val cachedVerification = mutex.withLock { verificationCache.get(verificationKey) }
        val rawVerification = if (cachedVerification != null &&
            DeclarationEquivalence.equivalent(cachedVerification.declaration, declaration)
        ) {
            cachedVerification.match
        } else {
            queryVerification(verificationKey)
        }
        val verification = snapshotMatch(rawVerification)

        val verificationAccepted = mutex.withLock {
            when {
                !tracker.isCurrent(token) -> false
                registryVersionSource.current != verificationKey.registryVersion -> false
                else -> {
                    verificationCache.put(verificationKey, VerificationCacheEntry(verification, declaration))
                    true
                }
            }
        }
        if (!verificationAccepted) return CapabilityResolution.Superseded

        return CapabilityResolution.Resolved(
            policy = ExportPolicyResolver.resolve(
                fps = spec.fps,
                specCategory = specCategory,
                environmentResolution = environment,
                capabilityQueryResult = declaration,
                verifiedMatchResult = verification,
            ),
            token = token,
        )
    }

    /** 失败不长期缓存：NotQueried / QueryFailed 允许后续重新查询；Supported / Unsupported 才复用。 */
    private fun shouldCacheDeclaration(result: CapabilityQueryResult): Boolean = when (result) {
        CapabilityQueryResult.NotQueried,
        CapabilityQueryResult.QueryFailed,
        -> false
        CapabilityQueryResult.Unsupported,
        is CapabilityQueryResult.Supported,
        -> true
    }

    private fun snapshotMatch(result: VerifiedMatchResult): VerifiedMatchResult = when (result) {
        is VerifiedMatchResult.Ambiguous -> VerifiedMatchResult.Ambiguous(result.candidates.toList())
        else -> result
    }

    private fun resolveWithoutReadyEnvironment(
        token: Long,
        spec: OutputSpec,
        specCategory: SpecCategory,
        environment: EnvironmentResolution,
    ): CapabilityResolution.Resolved {
        // 环境未就绪：不缓存、不复用 VERIFIED，直接按环境状态解析。
        val matchResult = when (environment) {
            EnvironmentResolution.Pending -> VerifiedMatchResult.EnvironmentPending
            EnvironmentResolution.Incomplete -> VerifiedMatchResult.EnvironmentIncomplete
            is EnvironmentResolution.Ready -> error("Ready 环境不应进入此分支")
        }
        return CapabilityResolution.Resolved(
            policy = ExportPolicyResolver.resolve(
                fps = spec.fps,
                specCategory = specCategory,
                environmentResolution = environment,
                capabilityQueryResult = CapabilityQueryResult.NotQueried,
                verifiedMatchResult = matchResult,
            ),
            token = token,
        )
    }
}
