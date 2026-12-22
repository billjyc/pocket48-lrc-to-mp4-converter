package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity

internal sealed interface AiStatusApplyResult {
    data class Accepted(val snapshot: AiJobSnapshot) : AiStatusApplyResult
    data class Stale(val snapshot: AiJobSnapshot) : AiStatusApplyResult
    data class Rejected(val reason: String, val snapshot: AiJobSnapshot?) : AiStatusApplyResult
}

internal sealed interface AiResultApplyResult {
    data class Accepted(val snapshot: AiJobSnapshot) : AiResultApplyResult
    data class Stale(val snapshot: AiJobSnapshot) : AiResultApplyResult
    data class Rejected(val reason: String, val snapshot: AiJobSnapshot) : AiResultApplyResult
}

/**
 * 任务状态与结果的纯领域合并规则：
 * - 只接受同一任务、revision 不落后、result_version 不倒退的状态；
 * - 结果版本只前进，旧结果不得覆盖新结果；
 * - 校验 job_id、来源身份/时长、schema_version 与 time_base；
 * - 结果落后于状态时标记待同步，同时保留已有旧结果。
 */
internal object AiJobSnapshotRules {
    private const val SUPPORTED_SCHEMA_VERSION = 1
    private const val SOURCE_TIME_BASE = "source_video_ms"

    fun applyStatus(
        existing: AiJobSnapshot?,
        status: AiJobStatus,
        expectedSource: AiSourceIdentity?,
        nowMs: Long,
    ): AiStatusApplyResult {
        if (existing != null && existing.jobId != status.jobId) {
            return AiStatusApplyResult.Rejected("job_id 不一致", existing)
        }
        if (existing != null && expectedSource != null && existing.source != null && existing.source != expectedSource) {
            return AiStatusApplyResult.Rejected("来源身份不一致", existing)
        }
        if (existing == null) {
            val pending = status.resultVersion > 0
            return AiStatusApplyResult.Accepted(
                AiJobSnapshot(
                    jobId = status.jobId,
                    status = status,
                    source = expectedSource,
                    result = null,
                    resultVersion = 0,
                    resultSyncPending = pending,
                    updatedAtMs = nowMs,
                ),
            )
        }
        val knownResultVersion = maxOf(
            existing.status.resultVersion,
            existing.resultVersion,
            existing.result?.resultVersion ?: 0,
        )
        if (status.revision < existing.status.revision) return AiStatusApplyResult.Stale(existing)
        if (status.revision == existing.status.revision && status.resultVersion < existing.status.resultVersion) {
            return AiStatusApplyResult.Stale(existing)
        }
        // revision 增加但 result_version 倒退同样视为不可信旧口径，禁止回退结果版本指针。
        if (status.resultVersion < knownResultVersion) return AiStatusApplyResult.Stale(existing)
        val storedResultVersion = maxOf(existing.resultVersion, existing.result?.resultVersion ?: 0)
        val pending = if (existing.result == null) {
            status.resultVersion > 0
        } else {
            status.resultVersion > existing.result.resultVersion
        }
        val snapshot = existing.copy(
            status = status,
            source = existing.source ?: expectedSource,
            resultVersion = storedResultVersion,
            resultSyncPending = pending,
            updatedAtMs = nowMs,
        )
        return AiStatusApplyResult.Accepted(snapshot)
    }

    fun applyResult(
        existing: AiJobSnapshot,
        result: AiAnalysisResult,
        nowMs: Long,
    ): AiResultApplyResult {
        if (existing.jobId != result.jobId) {
            return AiResultApplyResult.Rejected("job_id 不一致", existing)
        }
        if (result.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return AiResultApplyResult.Rejected("schema_version 不受支持", existing)
        }
        if (result.timeBase != SOURCE_TIME_BASE) {
            return AiResultApplyResult.Rejected("time_base 不受支持", existing)
        }
        val expectedSource = existing.source ?: existing.result?.let(AiSourceIdentity::from)
        if (expectedSource != null) {
            val actual = AiSourceIdentity.from(result)
            if (actual != expectedSource) {
                return AiResultApplyResult.Rejected("来源身份或时长不一致", existing)
            }
        }
        val storedResultVersion = existing.latestResultVersion
        if (existing.result != null) {
            if (result.resultVersion <= storedResultVersion) return AiResultApplyResult.Stale(existing)
        } else if (result.resultVersion < storedResultVersion) {
            return AiResultApplyResult.Stale(existing)
        }
        val snapshot = existing.copy(
            result = result,
            resultVersion = maxOf(storedResultVersion, result.resultVersion),
            source = expectedSource ?: AiSourceIdentity.from(result),
            resultSyncPending = existing.status.resultVersion > result.resultVersion,
            updatedAtMs = nowMs,
        )
        return AiResultApplyResult.Accepted(snapshot)
    }

    /** 服务端已声明更新的 result_version，或本地尚无完整结果时需要补拉结果。 */
    fun needsResultFetch(snapshot: AiJobSnapshot): Boolean =
        snapshot.resultSyncPending || (snapshot.result == null && snapshot.status.resultVersion > 0)

    /** 结果拉取失败时保留旧快照并标记待同步。 */
    fun markResultPending(snapshot: AiJobSnapshot, nowMs: Long): AiJobSnapshot =
        if (snapshot.resultSyncPending) snapshot else snapshot.copy(resultSyncPending = true, updatedAtMs = nowMs)

    /**
     * D3 Review P1-02 存储层兜底：拒绝旧 revision、旧结果版本或丢失已有结果的快照覆盖新持久化状态。
     * 正常的同 revision 结果同步（resultSyncPending/resultVersion 前进）仍然允许写入。
     */
    fun acceptsSnapshotWrite(existing: AiJobSnapshot?, incoming: AiJobSnapshot): Boolean {
        if (existing == null) return true
        if (existing.jobId != incoming.jobId) return false
        if (incoming.status.revision < existing.status.revision) return false
        if (incoming.latestResultVersion < existing.latestResultVersion) return false
        val existingResult = existing.result
        val incomingResult = incoming.result
        if (existingResult != null && incomingResult == null &&
            incoming.resultVersion <= existing.resultVersion &&
            incoming.status.resultVersion <= existing.status.resultVersion
        ) {
            return false
        }
        return true
    }

    /** 已取得结果版本与状态声明的 result_version 是否一致；不一致时需重新刷新状态。 */
    fun isResultConsistentWithStatus(snapshot: AiJobSnapshot): Boolean {
        val result = snapshot.result ?: return snapshot.status.resultVersion <= 0
        return snapshot.status.resultVersion == result.resultVersion
    }
}
