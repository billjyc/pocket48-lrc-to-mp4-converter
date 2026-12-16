package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.policy.CapabilityStateMapper
import com.pockt48.lrc_to_cc_video.domain.policy.ExportPolicyResolver
import com.pockt48.lrc_to_cc_video.domain.policy.VerifiedRecordLookup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 能力查询协调器：串联两层缓存、当前 Registry 不可变快照与导出策略解析，并提供异步竞态保护与原子性。
 *
 * - 耗时查询（[queryDeclaration] / [queryVerification]）在 Mutex 之外执行，禁止持锁等待。
 * - 令牌生成、缓存读取/写入、失效清除等短时状态操作由单一 [Mutex] 串行化。
 * - L2 条目记录其依赖的声明查询结果，读缓存时做等效依赖校验，避免声明编码器集合变化后复用旧匹配。
 * - 验证查询上下文同时携带 Registry 快照与本次已确定的声明结果；声明结果与 L1 保持一致，
 *   且默认匹配直接复用 [VerifiedRecordLookup]。
 */
internal class CapabilityQueryCoordinator(
    private val declarationCache: DeclarationCache,
    private val verificationCache: VerificationCache,
    private val registryVersionSource: RegistryVersionSource,
    private val tracker: RequestGenerationTracker = RequestGenerationTracker(),
) {
    private val mutex = Mutex()
    private val invalidationEpoch = MutableStateFlow(0L)
    /** 全局失效信号：环境或 Registry 变化使已发布/在途结果过期时递增，供消费者联动失效状态。 */
    val invalidations: StateFlow<Long> = invalidationEpoch.asStateFlow()

    /** 仅诊断用途的全局最新令牌号；有效性判断必须使用消费者自身令牌调用 [isCurrent]。 */
    fun currentToken(): Long = tracker.current

    fun isCurrent(token: Long): Boolean = tracker.isCurrent(token)

    /** 当前内置 Registry 版本；仅用于变更检测，不改变版本与记录同源读取的规则。 */
    fun currentRegistryVersion(): RegistryVersion = registryVersionSource.current

    /** 环境变化：两层缓存全部失效，并使在途请求过期。 */
    suspend fun invalidateEnvironment() {
        mutex.withLock {
            declarationCache.clear()
            verificationCache.clear()
            tracker.invalidate()
            invalidationEpoch.value = invalidationEpoch.value + 1
        }
    }

    /** RegistryVersion 变化：仅第二层失效（第一层可复用），并使在途请求过期。 */
    suspend fun invalidateRegistryVersion() {
        mutex.withLock {
            verificationCache.clear()
            tracker.invalidate()
            invalidationEpoch.value = invalidationEpoch.value + 1
        }
    }

    /** 消费者生命周期结束：释放其令牌作用域，使该消费者在途结果全部过期。 */
    fun releaseScope(scope: Any) {
        tracker.releaseScope(scope)
    }

    suspend fun resolve(
        device: DeviceIdentity,
        environment: EnvironmentResolution,
        spec: OutputSpec,
        mode: ExportMode,
        specCategory: SpecCategory,
        queryDeclaration: suspend (DeclarationCacheKey) -> CapabilityQueryResult,
        queryVerification: (suspend (VerificationQueryContext) -> VerifiedMatchResult)? = null,
        queryDeclarationWithoutEnvironment: (suspend (DeviceIdentity, OutputSpec) -> CapabilityQueryResult)? = null,
        scope: Any? = null,
    ): CapabilityResolution {
        val token = mutex.withLock { tracker.begin(scope ?: DEFAULT_SCOPE) }

        val ready = environment as? EnvironmentResolution.Ready
            ?: return resolveWithoutReadyEnvironment(
                token = token,
                device = device,
                environment = environment,
                spec = spec,
                specCategory = specCategory,
                queryDeclarationWithoutEnvironment = queryDeclarationWithoutEnvironment,
            )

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
            return resolved(
                policy = ExportPolicyResolver.resolve(
                    fps = spec.fps,
                    specCategory = specCategory,
                    environmentResolution = environment,
                    capabilityQueryResult = declaration,
                    verifiedMatchResult = VerifiedMatchResult.NotMatched,
                ),
                token = token,
                declaration = declaration,
                verifiedMatch = VerifiedMatchResult.NotMatched,
            )
        }

        // Registry 版本与记录一次性取自同一个不可变快照，避免 TOCTOU。
        val snapshot = mutex.withLock { registryVersionSource.currentSnapshot }
        val verificationKey = VerificationCacheKey.of(device, ready.fingerprint, spec, mode, snapshot.version)
        val cachedVerification = mutex.withLock { verificationCache.get(verificationKey) }
        val rawVerification = if (cachedVerification != null &&
            DeclarationEquivalence.equivalent(cachedVerification.declaration, declaration)
        ) {
            cachedVerification.match
        } else {
            val context = VerificationQueryContext(
                key = verificationKey,
                registry = snapshot,
                declaration = declaration,
            )
            val verificationQuery = queryVerification
            if (verificationQuery != null) verificationQuery(context) else lookupVerification(context)
        }
        val verification = snapshotMatch(rawVerification)

        val verificationAccepted = mutex.withLock {
            when {
                !tracker.isCurrent(token) -> false
                registryVersionSource.currentSnapshot.version != verificationKey.registryVersion -> false
                else -> {
                    verificationCache.put(verificationKey, VerificationCacheEntry(verification, declaration))
                    true
                }
            }
        }
        if (!verificationAccepted) return CapabilityResolution.Superseded

        return resolved(
            policy = ExportPolicyResolver.resolve(
                fps = spec.fps,
                specCategory = specCategory,
                environmentResolution = environment,
                capabilityQueryResult = declaration,
                verifiedMatchResult = verification,
            ),
            token = token,
            declaration = declaration,
            verifiedMatch = verification,
        )
    }

    private fun resolved(
        policy: ExportPolicyResolution,
        token: Long,
        declaration: CapabilityQueryResult,
        verifiedMatch: VerifiedMatchResult,
    ): CapabilityResolution.Resolved = CapabilityResolution.Resolved(
        policy = policy,
        token = token,
        declaration = declaration,
        verifiedMatch = verifiedMatch,
        capabilityState = CapabilityStateMapper.derive(declaration, verifiedMatch),
    )

    /** 默认验证匹配：复用 [VerifiedRecordLookup]，使用同一快照与本次声明结果。 */
    private fun lookupVerification(context: VerificationQueryContext): VerifiedMatchResult =
        VerifiedRecordLookup.lookup(
            device = context.key.device,
            spec = context.key.spec,
            mode = context.key.mode,
            environmentResolution = EnvironmentResolution.Ready(context.key.environment),
            capabilityQueryResult = context.declaration,
            registry = context.registry,
            currentRegistryVersion = context.key.registryVersion,
        )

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

    private suspend fun resolveWithoutReadyEnvironment(
        token: Long,
        device: DeviceIdentity,
        spec: OutputSpec,
        specCategory: SpecCategory,
        environment: EnvironmentResolution,
        queryDeclarationWithoutEnvironment: (suspend (DeviceIdentity, OutputSpec) -> CapabilityQueryResult)?,
    ): CapabilityResolution {
        // 环境未就绪：不缓存、不复用 VERIFIED，直接按环境状态解析。
        val matchResult = when (environment) {
            EnvironmentResolution.Pending -> VerifiedMatchResult.EnvironmentPending
            EnvironmentResolution.Incomplete -> VerifiedMatchResult.EnvironmentIncomplete
            is EnvironmentResolution.Ready -> error("Ready 环境不应进入此分支")
        }
        // Unsupported 前置硬禁止可独立于环境采集得到：若调用方提供直接声明查询，先判定 Unsupported。
        val directDeclaration = if (queryDeclarationWithoutEnvironment != null) {
            queryDeclarationWithoutEnvironment(device, spec)
        } else {
            CapabilityQueryResult.NotQueried
        }
        if (!mutex.withLock { tracker.isCurrent(token) }) return CapabilityResolution.Superseded

        val declaration = directDeclaration
        return resolved(
            policy = ExportPolicyResolver.resolve(
                fps = spec.fps,
                specCategory = specCategory,
                environmentResolution = environment,
                capabilityQueryResult = declaration,
                verifiedMatchResult = matchResult,
            ),
            token = token,
            declaration = declaration,
            verifiedMatch = matchResult,
        )
    }

    private companion object {
        /** 未显式指定消费者作用域时共享的默认作用域（保持既有调用语义）。 */
        val DEFAULT_SCOPE = Any()
    }
}
