package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import kotlin.ConsistentCopyVisibility

/**
 * 第一层声明查询缓存 Key：DeviceIdentity + DeviceEnvironmentFingerprint + OutputSpec。
 * 使用结构化值相等语义，不做字符串拼接；构造时对环境指纹中的编码器集合做防御性快照，
 * 避免外部可变集合被修改后破坏 Key 的 value 相等性。
 */
@ConsistentCopyVisibility
internal data class DeclarationCacheKey private constructor(
    val device: DeviceIdentity,
    val environment: DeviceEnvironmentFingerprint,
    val spec: OutputSpec,
) {
    companion object {
        fun of(
            device: DeviceIdentity,
            environment: DeviceEnvironmentFingerprint,
            spec: OutputSpec,
        ): DeclarationCacheKey = DeclarationCacheKey(
            device = device,
            environment = environment.copy(avcEncoders = environment.avcEncoders.toList()),
            spec = spec,
        )
    }
}
