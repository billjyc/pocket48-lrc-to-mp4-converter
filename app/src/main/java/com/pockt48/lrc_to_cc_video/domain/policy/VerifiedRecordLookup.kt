package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry

/**
 * VERIFIED 记录查找（Rev.2.2 §4.2 / §4.3 / §4.6）。
 * 查找键：DeviceIdentity + DeviceEnvironmentFingerprint + OutputSpec + ExportMode + RegistryVersion；
 * 记录载荷中的 encoder 不参与查找键，仅在 Matched 结果中作为期望编码器返回。
 */
internal object VerifiedRecordLookup {

    /**
     * @param currentRegistryVersion 当前 App 内置 Registry 的版本；快照版本不一致时旧记录不跨版本复用。
     */
    fun lookup(
        device: DeviceIdentity,
        spec: OutputSpec,
        mode: ExportMode,
        environmentResolution: EnvironmentResolution,
        capabilityQueryResult: CapabilityQueryResult,
        registry: VerifiedOutputRegistry,
        currentRegistryVersion: RegistryVersion,
    ): VerifiedMatchResult {
        val fingerprint = when (environmentResolution) {
            EnvironmentResolution.Pending -> return VerifiedMatchResult.EnvironmentPending
            EnvironmentResolution.Incomplete -> return VerifiedMatchResult.EnvironmentIncomplete
            is EnvironmentResolution.Ready -> environmentResolution.fingerprint
        }
        if (registry.version != currentRegistryVersion) return VerifiedMatchResult.NotMatched

        val keyCandidates = registry.records.filter { record ->
            record.device == device &&
                record.environment == fingerprint &&
                record.spec == spec &&
                record.mode == mode
        }
        // 仅 Supported(encoders) 执行编码器过滤；QueryFailed/NotQueried 不得假装拥有可用编码器列表。
        val candidates = when (capabilityQueryResult) {
            is CapabilityQueryResult.Supported ->
                keyCandidates.filter { record -> record.encoder in capabilityQueryResult.encoders }
            CapabilityQueryResult.NotQueried,
            CapabilityQueryResult.QueryFailed,
            CapabilityQueryResult.Unsupported,
            -> keyCandidates
        }
        val sorted = VerifiedOutputRecordOrder.sortCandidates(candidates)
        return when (sorted.size) {
            0 -> VerifiedMatchResult.NotMatched
            1 -> VerifiedMatchResult.Matched(sorted.single())
            else -> VerifiedMatchResult.Ambiguous(sorted)
        }
    }
}
