package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal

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
 * - 同账号、同操作标识、同请求快照且未终结时复用原键；
 * - 修改参数或用户发起新操作（已成功的 Retry/Cancel）才生成新键；
 * - 401、408、429、5xx、可重试业务错误、网络异常与 2xx 响应解析失败都保留待恢复记录；
 * - 确定性 4xx 业务失败移除记录，避免后续新操作被旧键绑定。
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
        val existing = journal.load(scope, journalKey)
        if (
            existing != null &&
            existing.kind == kind &&
            existing.requestSnapshot == requestSnapshot &&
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
        val key = keyGenerator()
        require(AiJsonCodec.isValidIdempotencyKey(key)) { "生成的幂等键非法" }
        val record = AiOperationRecord(
            operationId = operationId,
            kind = kind,
            idempotencyKey = key,
            requestSnapshot = requestSnapshot,
            state = AiOperationState.Pending,
            jobId = null,
            updatedAtMs = clock(),
        )
        journal.save(scope, journalKey, record)
        return AiOperationTicket(
            journalKey = journalKey,
            operationId = operationId,
            kind = kind,
            idempotencyKey = key,
            requestSnapshot = requestSnapshot,
            reused = false,
        )
    }

    suspend fun succeeded(scope: AiAccountScope, ticket: AiOperationTicket, jobId: String?) {
        val current = journal.load(scope, ticket.journalKey)
        val record = AiOperationRecord(
            operationId = ticket.operationId,
            kind = ticket.kind,
            idempotencyKey = ticket.idempotencyKey,
            requestSnapshot = ticket.requestSnapshot,
            state = AiOperationState.Succeeded,
            jobId = jobId ?: current?.jobId,
            updatedAtMs = clock(),
        )
        journal.save(scope, ticket.journalKey, record)
    }

    suspend fun failed(scope: AiAccountScope, ticket: AiOperationTicket, failure: AiFailure) {
        if (shouldResolve(failure)) journal.remove(scope, ticket.journalKey)
    }

    private fun journalKey(kind: AiOperationKind, operationId: String): String = "${kind.name}:$operationId"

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
        is AiFailure.LocalStorage,
        -> false
    }

    private companion object {
        /** 同一操作成功后重放仍复用原键与请求，防止响应丢失/重复点击创建第二个任务或上传对象。 */
        val REPLAYABLE_AFTER_SUCCESS = setOf(
            AiOperationKind.UploadGrant,
            AiOperationKind.CreateJob,
            AiOperationKind.ReanalyzeHighlights,
        )
    }
}
