package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.cache.DeclarationEquivalence
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity

/** 单个 AVC Surface 编码器对目标规格的观测结果。 */
internal data class AvcEncoderObservation(
    val identity: EncoderIdentity,
    val supportsRequestedSpec: Boolean,
)

/**
 * 一次 AVC Surface 编码器扫描结果（纯数据）。
 * [failedCodecNames] 记录查询失败的编码器；[enumerationFailed] 表示编码器列表本身无法枚举。
 */
internal data class AvcEncoderScan(
    val observations: List<AvcEncoderObservation> = emptyList(),
    val failedCodecNames: List<String> = emptyList(),
    val enumerationFailed: Boolean = false,
)

/**
 * 声明能力四态映射（Rev.2.2 §3.1 / §3.4）：
 * - 枚举失败 / 部分失败且无确切支持证据 → QueryFailed；
 * - 有确切支持证据的编码器 → Supported(规范化编码器集合)（即使其他编码器查询失败）；
 * - 完整扫描且无失败、无支持编码器 → Unsupported。
 * 不把异常/空列表直接当作 Unsupported。
 */
internal object CapabilityQueryEvaluator {

    fun evaluate(scan: AvcEncoderScan): CapabilityQueryResult = when {
        scan.enumerationFailed -> CapabilityQueryResult.QueryFailed
        scan.observations.any { it.supportsRequestedSpec } -> CapabilityQueryResult.Supported(
            DeclarationEquivalence.normalizeEncoders(
                scan.observations.filter { it.supportsRequestedSpec }.map { it.identity },
            ),
        )
        scan.failedCodecNames.isNotEmpty() -> CapabilityQueryResult.QueryFailed
        else -> CapabilityQueryResult.Unsupported
    }
}
