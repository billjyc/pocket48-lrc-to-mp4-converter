package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.policy.DeviceEnvironmentResolutionMapper

/** 环境采集原始结果（纯数据）。[incomplete] 表示采集不完整（API 兼容或编码器查询失败）。 */
internal data class EnvironmentScan(
    val buildFingerprint: String?,
    val encoders: List<EncoderIdentity>,
    val media3Version: String?,
    val pipelineVersion: Int,
    val incomplete: Boolean = false,
)

/** 环境采集结果映射：不完整环境一律 Incomplete，不生成有效指纹、不复用 VERIFIED。 */
internal object EnvironmentResolutionEvaluator {

    fun evaluate(scan: EnvironmentScan): EnvironmentResolution =
        if (scan.incomplete) {
            EnvironmentResolution.Incomplete
        } else {
            DeviceEnvironmentResolutionMapper.resolve(
                buildFingerprint = scan.buildFingerprint,
                rawEncoders = scan.encoders,
                media3Version = scan.media3Version,
                pipelineVersion = scan.pipelineVersion,
            )
        }

    /** 供测试/诊断读取的 Ready 指纹（非 Ready 返回 null）。 */
    fun fingerprintOf(resolution: EnvironmentResolution): DeviceEnvironmentFingerprint? =
        (resolution as? EnvironmentResolution.Ready)?.fingerprint
}
