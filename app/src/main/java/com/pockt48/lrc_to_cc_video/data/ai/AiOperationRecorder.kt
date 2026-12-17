package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import java.io.IOException

internal data class AiOperationTicket(
    val journalKey: String,
    val operationId: String,
    val kind: AiOperationKind,
    val idempotencyKey: String,
    val requestSnapshot: String,
    val reused: Boolean,
)

/**
 * 幂等键与请求快照的记录器（Default 与 Fake Repository 共用）：
 * - 请求发送前先落库 Pending 记录；
 * - 记录不可读或损坏时抛出 [IOException]，调用方不得生成新键重发不确定请求；
 * - 同账号、同操作标识、同请求快照且未终结时复用原键；
 * - 修改参数或用户发起新操作（已成功的 Retry/Cancel）才通过 CAS 生成新键；
 * - 所有成功/失败写回都校验 ticket 的键、请求快照与操作标识，迟到响应不得覆盖或删除较新记录；
 * - 已成功状态不得被同一请求的迟到失败回退；
 * - 401、408、429、5xx、可重试业务错误、网络异常与 2xx 响应解析失败都保留待恢复记录；
 * - 确定性 4xx 业务失败仅在记录仍为当前 Pending 时移除。
 */
internal class AiOperationRecorder(
    private val journal: AiOperationJournal,
    private val clock: () -> Long,
    private val keyGenerator: () -> String,
) {
    suspend fun prepare(
        scope: AiAccountScope,
        operationId: String,
        kind: AiOperationKind,
        requestSnapshot: String,
    ): AiOperationTicket {
        val journalKey = journalKey(kind, operationId)
        var attempt = 0
        while (attempt < MAX_CAS_ATTEMPTS) {
            attempt++
            when (val loaded = journal.load(scope, journalKey)) {
                is AiJournalLoadResult.Unreadable ->
                    throw IOException("幂等记录不可读：${loaded.reason}")

                is AiJournalLoadResult.Found -> {
                    val existing = loaded.record
                    if (!AiJsonCodec.isValidIdempotencyKey(existing.idempotencyKey)) {
                        throw IOException("幂等记录损坏")
                    }
                    if (
                        existing.matches(kind, operationId, requestSnapshot) &&
                        (existing.state == AiOperationState.Pending || kind in REPLAYABLE_AFTER_SUCCESS)
                    ) {
                        return AiOperationTicket(
                            journalKey = journalKey,
                            operationId = operationId,
                            kind = kind,
                            idempotencyKey = existing.idempotencyKey,
                            requestSnapshot = existing.requestSnapshot,
                            reused = true,
                        )
                    }
                    val key = nextKey()
                    val record = pendingRecord(operationId, kind, key, requestSnapshot)
                    if (journal.compareAndSet(scope, journalKey, existing, record)) {
                        return AiOperationTicket(
                            journalKey = journalKey,
                            operationId = operationId,
                            kind = kind,
                            idempotencyKey = key,
                            requestSnapshot = requestSnapshot,
                            reused = false,
                        )
                    }
                }

                AiJournalLoadResult.Missing -> {
                    val key = nextKey()
                    val record = pendingRecord(operationId, kind, key, requestSnapshot)
                    if (journal.compareAndSet(scope, journalKey, null, record)) {
                        return AiOperationTicket(
                            journalKey = journalKey,
                            operationId = operationId,
                            kind = kind,
                            idempotencyKey = key,
                            requestSnapshot = requestSnapshot,
                            reused = false,
                        )
                    }
                }
            }
        }
        throw IOException("幂等记录并发更新失败")
    }

    suspend fun succeeded(scope: AiAccountScope, ticket: AiOperationTicket, jobId: String?) {
        var attempt = 0
        while (attempt < MAX_CAS_ATTEMPTS) {
            attempt++
            when (val loaded = journal.load(scope, ticket.journalKey)) {
                is AiJournalLoadResult.Unreadable ->
                    throw IOException("幂等记录不可读：${loaded.reason}")

                AiJournalLoadResult.Missing -> return

                is AiJournalLoadResult.Found -> {
                    val current = loaded.record
                    if (!current.matches(ticket)) return
                    if (current.state == AiOperationState.Succeeded) {
                        if (jobId != null && current.jobId == null) {
                            val updated = current.copy(jobId = jobId, updatedAtMs = clock())
                            if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) return
                            continue
                        }
                        return
                    }
                    val updated = current.copy(
                        state = AiOperationState.Succeeded,
                        jobId = jobId ?: current.jobId,
                        updatedAtMs = clock(),
                    )
                    if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) return
                }
            }
        }
        throw IOException("幂等记录并发更新失败")
    }

    suspend fun failed(scope: AiAccountScope, ticket: AiOperationTicket, failure: AiFailure) {
        if (!shouldResolve(failure)) return
        var attempt = 0
        while (attempt < MAX_CAS_ATTEMPTS) {
            attempt++
            when (val loaded = journal.load(scope, ticket.journalKey)) {
                is AiJournalLoadResult.Unreadable ->
                    throw IOException("幂等记录不可读：${loaded.reason}")

                AiJournalLoadResult.Missing -> return

                is AiJournalLoadResult.Found -> {
                    val current = loaded.record
                    if (!current.matches(ticket)) return
                    if (current.state == AiOperationState.Succeeded) return
                    if (journal.compareAndSet(scope, ticket.journalKey, current, null)) return
                }
            }
        }
        throw IOException("幂等记录并发更新失败")
    }

    private fun pendingRecord(
        operationId: String,
        kind: AiOperationKind,
        idempotencyKey: String,
        requestSnapshot: String,
    ) = AiOperationRecord(
        operationId = operationId,
        kind = kind,
        idempotencyKey = idempotencyKey,
        requestSnapshot = requestSnapshot,
        state = AiOperationState.Pending,
        jobId = null,
        updatedAtMs = clock(),
    )

    private fun nextKey(): String {
        val key = keyGenerator()
        if (!AiJsonCodec.isValidIdempotencyKey(key)) throw IOException("生成的幂等键非法")
        return key
    }

    private fun journalKey(kind: AiOperationKind, operationId: String): String = "${kind.name}:$operationId"

    private fun AiOperationRecord.matches(
        kind: AiOperationKind,
        operationId: String,
        requestSnapshot: String,
    ): Boolean = this.kind == kind &&
        this.operationId == operationId &&
        this.requestSnapshot == requestSnapshot

    private fun AiOperationRecord.matches(ticket: AiOperationTicket): Boolean = kind == ticket.kind &&
        operationId == ticket.operationId &&
        idempotencyKey == ticket.idempotencyKey &&
        requestSnapshot == ticket.requestSnapshot

    private fun shouldResolve(failure: AiFailure): Boolean = when (failure) {
        is AiFailure.Api -> {
            val status = failure.status
            val transient = status == 401 || status == 408 || status == 429 || status >= 500 || failure.error.retryable
            !transient
        }
        is AiFailure.InvalidRequest -> true
        is AiFailure.Network,
        is AiFailure.InvalidResponse,
        is AiFailure.NotAuthenticated,
        is AiFailure.CapabilityDisabled,
        AiFailure.SessionChanged,
        is AiFailure.LocalStorage,
        -> false
    }

    private companion object {
        const val MAX_CAS_ATTEMPTS = 8

        /** 同一操作成功后重放仍复用原键与请求，防止响应丢失/重复点击创建第二个任务或上传对象。 */
        val REPLAYABLE_AFTER_SUCCESS = setOf(
            AiOperationKind.UploadGrant,
            AiOperationKind.CreateJob,
            AiOperationKind.ReanalyzeHighlights,
        )
    }
}
