package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity

/** 编码器列表规范化结果：正常规范化列表或身份冲突。 */
internal sealed interface EncoderNormalizationResult {
    /** 去重并按稳定规则排序后的编码器列表。 */
    data class Normalized(val encoders: List<EncoderIdentity>) : EncoderNormalizationResult

    /** 同名但硬件属性不同：环境视为不完整，不生成有效指纹、不复用 VERIFIED。 */
    data class Conflict(val conflictingCodecNames: List<String>) : EncoderNormalizationResult
}

/** EncoderIdentity 去重、冲突判断与稳定排序（Rev.2.2 §6.2）。 */
internal object EncoderIdentityNormalizer {

    /** codecName 升序 → hardwareAccelerated 升序（false < true），不依赖输入顺序。 */
    val encoderComparator: Comparator<EncoderIdentity> = Comparator { left, right ->
        val byName = left.codecName.compareTo(right.codecName)
        if (byName != 0) byName else left.hardwareAccelerated.compareTo(right.hardwareAccelerated)
    }

    /** 仅稳定排序，供指纹比较与候选排序复用。 */
    fun sortStable(encoders: List<EncoderIdentity>): List<EncoderIdentity> =
        encoders.sortedWith(encoderComparator)

    fun normalize(encoders: List<EncoderIdentity>): EncoderNormalizationResult {
        val conflicts = encoders.groupBy { it.codecName }
            .filterValues { variants ->
                variants.any { it.hardwareAccelerated } && variants.any { !it.hardwareAccelerated }
            }
            .keys
            .sorted()
        if (conflicts.isNotEmpty()) return EncoderNormalizationResult.Conflict(conflicts)

        val deduplicated = encoders.distinct()
        return EncoderNormalizationResult.Normalized(sortStable(deduplicated))
    }
}
