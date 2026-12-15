package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.policy.EncoderIdentityNormalizer

/**
 * 声明查询结果的规范化与等效判断。
 * [CapabilityQueryResult.Supported] 的编码器集合只做「集合成员」过滤，顺序与重复不影响结果，
 * 因此等效比较需先排序去重。
 */
internal object DeclarationEquivalence {

    /** 排序 + 去重，用于缓存等价比较与防御性快照。 */
    fun normalizeEncoders(encoders: List<EncoderIdentity>): List<EncoderIdentity> =
        EncoderIdentityNormalizer.sortStable(encoders.distinct())

    fun snapshot(result: CapabilityQueryResult): CapabilityQueryResult = when (result) {
        is CapabilityQueryResult.Supported ->
            CapabilityQueryResult.Supported(normalizeEncoders(result.encoders))
        CapabilityQueryResult.NotQueried,
        CapabilityQueryResult.QueryFailed,
        CapabilityQueryResult.Unsupported,
        -> result
    }

    fun equivalent(left: CapabilityQueryResult, right: CapabilityQueryResult): Boolean =
        snapshot(left) == snapshot(right)
}
