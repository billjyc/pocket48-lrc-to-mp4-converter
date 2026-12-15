package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import kotlin.ConsistentCopyVisibility

/**
 * 第二层验证缓存 Key：DeviceIdentity + DeviceEnvironmentFingerprint + OutputSpec + ExportMode + RegistryVersion。
 * 使用结构化值相等语义；环境指纹中的编码器集合在构造时做防御性快照。
 */
@ConsistentCopyVisibility
internal data class VerificationCacheKey private constructor(
    val device: DeviceIdentity,
    val environment: DeviceEnvironmentFingerprint,
    val spec: OutputSpec,
    val mode: ExportMode,
    val registryVersion: RegistryVersion,
) {
    companion object {
        fun of(
            device: DeviceIdentity,
            environment: DeviceEnvironmentFingerprint,
            spec: OutputSpec,
            mode: ExportMode,
            registryVersion: RegistryVersion,
        ): VerificationCacheKey = VerificationCacheKey(
            device = device,
            environment = environment.copy(avcEncoders = environment.avcEncoders.toList()),
            spec = spec,
            mode = mode,
            registryVersion = registryVersion,
        )
    }
}
