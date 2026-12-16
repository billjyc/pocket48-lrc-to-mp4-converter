package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityResolution
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector

/** 导出授权评估结果：复用协调器缓存与 [ExportPolicyResolver]，不另建策略矩阵。 */
internal sealed interface ExportAuthorization {
    data class Authorized(
        val warningRequired: Boolean,
        val resolution: CapabilityResolution.Resolved,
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
        val collection = environmentCollector.collect()
        val registryVersion = coordinator.currentRegistryVersion()
        val previousEnvironment = lastEnvironment
        if (previousEnvironment != null && previousEnvironment != collection) {
            coordinator.invalidateEnvironment()
        } else if (lastRegistryVersion != null && lastRegistryVersion != registryVersion) {
            coordinator.invalidateRegistryVersion()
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
        if (resolution !is CapabilityResolution.Resolved) {
            return ExportAuthorization.Denied("设备能力策略已过期，请重试")
        }
        if (!coordinator.isCurrent(resolution.token)) {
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
        )
    }
}
