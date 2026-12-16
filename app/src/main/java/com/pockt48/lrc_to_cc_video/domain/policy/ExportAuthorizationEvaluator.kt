package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityResolution
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector

/** 导出授权评估结果：复用协调器缓存与 [ExportPolicyResolver]，不另建策略矩阵。 */
internal sealed interface ExportAuthorization {
    data class Authorized(
        val warningRequired: Boolean,
        val resolution: CapabilityResolution.Resolved,
        val authorizationContext: ExportAuthorizationContext,
    ) : ExportAuthorization

    data class Denied(
        val message: String,
        val resolution: CapabilityResolution.Resolved? = null,
    ) : ExportAuthorization
}

/**
 * 导出前独立能力与策略校验（EditorViewModel Generate 与 ExportCoordinator 共用）：
 * 每次评估都重新采集设备环境并读取当前 Registry 快照，不信任 UI/调用方传入的旧策略。
 * 消费者 scope 与令牌确保并发/失效/取消时旧结果不能授权当前导出。
 */
internal class ExportAuthorizationEvaluator(
    private val coordinator: CapabilityQueryCoordinator,
    private val environmentCollector: DeviceEnvironmentCollector,
    private val declarationQuery: DeclarationCapabilityQuery,
    private val scope: Any = Any(),
) {
    private var lastEnvironment: DeviceEnvironmentCollection? = null
    private var lastRegistryVersion: RegistryVersion? = null

    suspend fun authorize(spec: OutputSpec, mode: ExportMode): ExportAuthorization {
        // 执行层独立帧率合法性：冻结集合外（如非法历史 29fps）一律拒绝，Custom 规格不能绕过。
        if (spec.fps !in OutputPresets.FRAME_RATES) {
            return ExportAuthorization.Denied("输出帧率无效，请重新选择帧率后再导出")
        }
        val invalidationEpochBeforeCollect = coordinator.invalidations.value
        val collection = environmentCollector.collect()
        val invalidationEpochAfterCollect = coordinator.invalidations.value
        if (invalidationEpochAfterCollect != invalidationEpochBeforeCollect) {
            // 采集期间发生全局失效：本次快照可能来自失效前环境，直接丢弃并拒绝，不得基于旧环境签发授权。
            lastEnvironment = null
            lastRegistryVersion = null
            return ExportAuthorization.Denied("设备能力策略已过期，请重试")
        }
        val registryVersion = coordinator.currentRegistryVersion()
        val previousEnvironment = lastEnvironment
        val invalidatedBySelf = when {
            previousEnvironment != null && previousEnvironment != collection -> {
                coordinator.invalidateEnvironment()
                true
            }
            lastRegistryVersion != null && lastRegistryVersion != registryVersion -> {
                coordinator.invalidateRegistryVersion()
                true
            }
            else -> false
        }
        val resolutionEpoch = coordinator.invalidations.value
        if (resolutionEpoch != invalidationEpochAfterCollect + (if (invalidatedBySelf) 1 else 0)) {
            // 与本评估自身失效交错的外部失效：丢弃本次快照，避免使用失效前环境。
            lastEnvironment = null
            lastRegistryVersion = null
            return ExportAuthorization.Denied("设备能力策略已过期，请重试")
        }
        lastEnvironment = collection
        lastRegistryVersion = registryVersion

        val resolution = coordinator.resolve(
            device = collection.device,
            environment = collection.resolution,
            spec = spec,
            mode = mode,
            specCategory = SpecCategoryClassifier.categoryOf(spec),
            queryDeclaration = { key -> declarationQuery.query(key.spec) },
            queryDeclarationWithoutEnvironment = { _, querySpec -> declarationQuery.query(querySpec) },
            scope = scope,
        )
        if (coordinator.invalidations.value != resolutionEpoch) {
            lastEnvironment = null
            lastRegistryVersion = null
            return ExportAuthorization.Denied("设备能力策略已过期，请重试")
        }
        if (resolution !is CapabilityResolution.Resolved) {
            return ExportAuthorization.Denied("设备能力策略已过期，请重试")
        }
        if (!coordinator.isCurrent(resolution.token)) {
            return ExportAuthorization.Denied("设备能力策略已过期，请重试", resolution)
        }
        // 解析期间 Registry 版本变化说明结果基于旧快照，必须重新评估。
        if (coordinator.currentRegistryVersion() != registryVersion) {
            return ExportAuthorization.Denied("设备能力策略已过期，请重试", resolution)
        }
        val policy = resolution.policy
        if (!ExportPolicyGate.permitsExecution(policy)) {
            return ExportAuthorization.Denied(
                ExportPolicyGate.denialMessage(spec, collection.resolution, policy, resolution.declaration),
                resolution,
            )
        }
        return ExportAuthorization.Authorized(
            warningRequired = ExportPolicyGate.requiresWarning(policy),
            resolution = resolution,
            authorizationContext = ExportAuthorizationContext(
                device = collection.device,
                environmentResolution = collection.resolution,
                registryVersion = registryVersion,
                policy = policy,
                declaration = resolution.declaration,
                verifiedMatch = resolution.verifiedMatch,
            ),
        )
    }
}
