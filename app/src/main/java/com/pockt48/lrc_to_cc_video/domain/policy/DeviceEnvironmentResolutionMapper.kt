package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution

/**
 * 环境采集产物映射（Rev.2.2 §3.4 / §6.2）：
 * 编码器列表规范化成功 → Ready（规范化排序后的指纹）；
 * 同名不同硬件属性冲突或环境字段不完整 → Incomplete（不生成有效指纹）。
 *
 * 环境完整判定（冻结契约）：
 * - avcEncoders 非空；
 * - pipelineVersion > 0；
 * - buildFingerprint 或 media3Version 至少其一非 null；
 * - 编码器身份不存在冲突。
 */
internal object DeviceEnvironmentResolutionMapper {

    fun resolve(
        buildFingerprint: String?,
        rawEncoders: List<EncoderIdentity>,
        media3Version: String?,
        pipelineVersion: Int,
    ): EnvironmentResolution {
        if (rawEncoders.isEmpty()) return EnvironmentResolution.Incomplete
        if (pipelineVersion <= 0) return EnvironmentResolution.Incomplete
        if (buildFingerprint == null && media3Version == null) return EnvironmentResolution.Incomplete

        return when (val normalized = EncoderIdentityNormalizer.normalize(rawEncoders)) {
            is EncoderNormalizationResult.Normalized -> EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(
                    buildFingerprint = buildFingerprint,
                    avcEncoders = normalized.encoders,
                    media3Version = media3Version,
                    pipelineVersion = pipelineVersion,
                ),
            )
            is EncoderNormalizationResult.Conflict -> EnvironmentResolution.Incomplete
        }
    }
}
