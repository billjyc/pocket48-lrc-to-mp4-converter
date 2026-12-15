package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord

/**
 * VERIFIED 记录稳定排序（Rev.2.2 §4.6.6 / §4.7.1）。
 * 比较顺序：device → spec → mode → encoder → verifiedAtUtc → environment → evidenceRef。
 * 同一查找键下 device/spec/mode 相同，实际等价于候选排序：
 * encoder.codecName → encoder.hardwareAccelerated → verifiedAtUtc → environment → evidenceRef。
 */
internal object VerifiedOutputRecordOrder {

    val comparator: Comparator<VerifiedOutputRecord> = Comparator { left, right ->
        compareRecords(left, right)
    }

    /** Ambiguous.candidates 使用与 Registry 记录一致的稳定排序器（§4.6.6）。 */
    fun sortCandidates(candidates: List<VerifiedOutputRecord>): List<VerifiedOutputRecord> =
        candidates.sortedWith(comparator)

    fun sortRecords(records: List<VerifiedOutputRecord>): List<VerifiedOutputRecord> =
        records.sortedWith(comparator)

    private fun compareRecords(left: VerifiedOutputRecord, right: VerifiedOutputRecord): Int {
        compareDevice(left, right).let { if (it != 0) return it }
        compareSpec(left, right).let { if (it != 0) return it }
        compareMode(left, right).let { if (it != 0) return it }
        compareEncoder(left.encoder, right.encoder).let { if (it != 0) return it }
        left.verifiedAtUtc.compareTo(right.verifiedAtUtc).let { if (it != 0) return it }
        compareEnvironment(left.environment, right.environment).let { if (it != 0) return it }
        return left.evidenceRef.compareTo(right.evidenceRef)
    }

    private fun compareDevice(left: VerifiedOutputRecord, right: VerifiedOutputRecord): Int {
        left.device.manufacturer.compareTo(right.device.manufacturer).let { if (it != 0) return it }
        left.device.model.compareTo(right.device.model).let { if (it != 0) return it }
        return left.device.androidApi.compareTo(right.device.androidApi)
    }

    private fun compareSpec(left: VerifiedOutputRecord, right: VerifiedOutputRecord): Int {
        left.spec.width.compareTo(right.spec.width).let { if (it != 0) return it }
        left.spec.height.compareTo(right.spec.height).let { if (it != 0) return it }
        return left.spec.fps.compareTo(right.spec.fps)
    }

    /** 契约未规定 ExportMode 排序细节；使用枚举名 UTF-16 字典序，与输入顺序无关。 */
    private fun compareMode(left: VerifiedOutputRecord, right: VerifiedOutputRecord): Int =
        left.mode.name.compareTo(right.mode.name)

    private fun compareEncoder(left: EncoderIdentity, right: EncoderIdentity): Int {
        val byName = left.codecName.compareTo(right.codecName)
        return if (byName != 0) byName else left.hardwareAccelerated.compareTo(right.hardwareAccelerated)
    }

    private fun compareEnvironment(left: DeviceEnvironmentFingerprint, right: DeviceEnvironmentFingerprint): Int {
        compareNullableStrings(left.buildFingerprint, right.buildFingerprint).let { if (it != 0) return it }
        compareEncoderLists(left.avcEncoders, right.avcEncoders).let { if (it != 0) return it }
        compareNullableStrings(left.media3Version, right.media3Version).let { if (it != 0) return it }
        return left.pipelineVersion.compareTo(right.pipelineVersion)
    }

    private fun compareNullableStrings(left: String?, right: String?): Int = when {
        left == null && right == null -> 0
        left == null -> -1
        right == null -> 1
        else -> left.compareTo(right)
    }

    /** avcEncoders 先按 codecName、再按 hardwareAccelerated 规范化排序后逐项比较。 */
    private fun compareEncoderLists(left: List<EncoderIdentity>, right: List<EncoderIdentity>): Int {
        val leftSorted = EncoderIdentityNormalizer.sortStable(left)
        val rightSorted = EncoderIdentityNormalizer.sortStable(right)
        val common = minOf(leftSorted.size, rightSorted.size)
        for (index in 0 until common) {
            val result = compareEncoder(leftSorted[index], rightSorted[index])
            if (result != 0) return result
        }
        return leftSorted.size.compareTo(rightSorted.size)
    }
}
