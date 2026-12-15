package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.policy.EncoderIdentityNormalizer
import com.pockt48.lrc_to_cc_video.domain.policy.EncoderNormalizationResult
import com.pockt48.lrc_to_cc_video.domain.policy.VerifiedOutputRecordOrder

/**
 * 正式 Registry 一致快照构建：校验 → 规范化 → 排序 → 序列化 → 计算版本 → 发布。
 * 验证失败不发布快照、不生成可用版本；合法空 Registry 与失败明确区分。
 */
internal object RegistrySnapshotBuilder {

    fun build(schemaVersion: Int, records: List<VerifiedOutputRecord>): RegistryBuildResult = try {
        val normalized = validateAndNormalize(records)
        val sorted = VerifiedOutputRecordOrder.sortRecords(normalized)
        val text = RegistrySerializer.canonicalText(schemaVersion, sorted)
        val hash = RegistrySerializer.sha256Hex(text)
        val version = RegistryVersion(schemaVersion, hash)
        val snapshotRecords = sorted.map { snapshotRecord(it) }
        RegistryBuildResult.Success(VerifiedOutputRegistry(version, snapshotRecords))
    } catch (error: RegistryValidationException) {
        RegistryBuildResult.Failure(error.message ?: "无效的 Registry 数据")
    }

    private fun validateAndNormalize(records: List<VerifiedOutputRecord>): List<VerifiedOutputRecord> {
        val normalized = records.map(::normalizeRecord)
        val seen = HashSet<VerifiedOutputRecord>()
        for (record in normalized) {
            if (!seen.add(record)) {
                throw RegistryValidationException("存在完全重复的 VERIFIED 记录")
            }
        }
        return normalized
    }

    private fun normalizeRecord(record: VerifiedOutputRecord): VerifiedOutputRecord {
        val encoders = when (val result = EncoderIdentityNormalizer.normalize(record.environment.avcEncoders)) {
            is EncoderNormalizationResult.Normalized -> result.encoders
            is EncoderNormalizationResult.Conflict ->
                throw RegistryValidationException("编码器身份冲突: ${result.conflictingCodecNames}")
        }
        // 环境完整性（§1.6）。
        if (encoders.isEmpty()) throw RegistryValidationException("环境编码器列表为空")
        if (record.environment.pipelineVersion <= 0) throw RegistryValidationException("pipelineVersion 非法")
        if (record.environment.buildFingerprint == null && record.environment.media3Version == null) {
            throw RegistryValidationException("buildFingerprint 与 media3Version 均为 null")
        }
        // 记录编码器必须属于其规范化环境编码器集合。
        if (record.encoder !in encoders) throw RegistryValidationException("记录编码器不属于环境编码器集合")

        return record.copy(environment = record.environment.copy(avcEncoders = encoders))
    }

    private fun snapshotRecord(record: VerifiedOutputRecord): VerifiedOutputRecord =
        record.copy(environment = record.environment.copy(avcEncoders = record.environment.avcEncoders.toList()))
}
