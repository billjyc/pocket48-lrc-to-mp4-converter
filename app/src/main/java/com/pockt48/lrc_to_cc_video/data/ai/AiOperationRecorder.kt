package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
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
    val attemptId: Long,
)

/**
 * 幂等键与请求快照的记录器（Default 与 Fake Repository 共用）：
 * - 请求发送前落库 Pending，并在实际发送前持久化 dispatched 标记；进程死亡/取消后由
 *   下一次准备识别为不确定结果，禁止自动生成新键重发；
 * - 不确定远端结果（网络、5xx、401、响应解析失败、idempotency_conflict 等）持久化
 *   uncertain 标记，跨进程重启后同键确定性失败仍不丢弃原键；
 * - 同 key 并发请求跟踪在途次数：任一在途请求未结束前不丢弃 Pending 记录；
 * - 成功写回即使记录缺失也通过 CAS 重建 Succeeded 记录；
 * - 所有成功/失败写回校验当前 ticket 与当前记录；迟到响应不得覆盖或删除较新记录；
 * - 已成功状态不得被同一请求的迟到失败回退。
 */
internal class AiOperationRecorder(
    private val journal: AiOperationJournal,
    private val clock: () -> Long,
    private val keyGenerator: () -> String,
) {
    private val flightLock = Any()
    private val activeAttempts = HashMap<String, MutableSet<Long>>()
    private val uncertainKeys = HashSet<String>()
    private var attemptSeq = 0L

    suspend fun prepare(
        scope: AiAccountScope,
        operationId: String,
        kind: AiOperationKind,
        requestSnapshot: String,
    ): AiOperationTicket {
        val journalKey = journalKey(kind, operationId)
        val flightKey = flightKey(scope, journalKey)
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
                        var effective = existing
                        if (
                            existing.state == AiOperationState.Pending &&
                            existing.dispatched &&
                            !hasActive(flightKey)
                        ) {
                            // 上一进程/已取消尝试尚未收到结果：转为持久不确定记录。
                            val promoted = existing.copy(
                                uncertain = true,
                                dispatched = false,
                                updatedAtMs = clock(),
                            )
                            if (!journal.compareAndSet(scope, journalKey, existing, promoted)) continue
                            markUncertain(flightKey)
                            effective = promoted
                        }
                        if (effective.state == AiOperationState.Succeeded) clearUncertain(flightKey)
                        return issueTicket(
                            scope = scope,
                            journalKey = journalKey,
                            operationId = operationId,
                            kind = kind,
                            idempotencyKey = effective.idempotencyKey,
                            requestSnapshot = effective.requestSnapshot,
                            reused = true,
                        )
                    }
                    val key = nextKey()
                    val record = pendingRecord(operationId, kind, key, requestSnapshot)
                    if (journal.compareAndSet(scope, journalKey, existing, record)) {
                        clearUncertain(flightKey)
                        return issueTicket(
                            scope = scope,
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
                    if (isUncertain(flightKey)) {
                        // 曾出现不确定远端结果但记录已缺失时 fail closed，禁止自动生成新键重发。
                        throw IOException("幂等记录状态不确定")
                    }
                    val key = nextKey()
                    val record = pendingRecord(operationId, kind, key, requestSnapshot)
                    if (journal.compareAndSet(scope, journalKey, null, record)) {
                        clearUncertain(flightKey)
                        return issueTicket(
                            scope = scope,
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

    /** 在真正发送远端变更请求前持久化 dispatched 标记；日志不可读或被较新记录替换时 fail closed。 */
    suspend fun dispatched(scope: AiAccountScope, ticket: AiOperationTicket) {
        val flightKey = flightKey(scope, ticket.journalKey)
        var attempt = 0
        while (attempt < MAX_CAS_ATTEMPTS) {
            attempt++
            when (val loaded = journal.load(scope, ticket.journalKey)) {
                is AiJournalLoadResult.Unreadable ->
                    throw IOException("幂等记录不可读：${loaded.reason}")

                AiJournalLoadResult.Missing -> {
                    val record = AiOperationRecord(
                        operationId = ticket.operationId,
                        kind = ticket.kind,
                        idempotencyKey = ticket.idempotencyKey,
                        requestSnapshot = ticket.requestSnapshot,
                        state = AiOperationState.Pending,
                        jobId = null,
                        updatedAtMs = clock(),
                        uncertain = isUncertain(flightKey),
                        dispatched = true,
                    )
                    if (journal.compareAndSet(scope, ticket.journalKey, null, record)) return
                }

                is AiJournalLoadResult.Found -> {
                    val current = loaded.record
                    if (!current.matches(ticket)) throw IOException("幂等记录已被较新操作替换")
                    if (current.state == AiOperationState.Succeeded) return
                    if (current.dispatched) return
                    val updated = current.copy(dispatched = true, updatedAtMs = clock())
                    if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) return
                }
            }
        }
        throw IOException("幂等记录并发更新失败")
    }

    suspend fun succeeded(scope: AiAccountScope, ticket: AiOperationTicket, jobId: String?) {
        val flightKey = flightKey(scope, ticket.journalKey)
        try {
            var attempt = 0
            while (attempt < MAX_CAS_ATTEMPTS) {
                attempt++
                when (val loaded = journal.load(scope, ticket.journalKey)) {
                    is AiJournalLoadResult.Unreadable ->
                        throw IOException("幂等记录不可读：${loaded.reason}")

                    AiJournalLoadResult.Missing -> {
                        // 旧记录已被删除时仍安全重建成功记录；CAS(null) 不会覆盖并发创建的较新记录。
                        val record = AiOperationRecord(
                            operationId = ticket.operationId,
                            kind = ticket.kind,
                            idempotencyKey = ticket.idempotencyKey,
                            requestSnapshot = ticket.requestSnapshot,
                            state = AiOperationState.Succeeded,
                            jobId = jobId,
                            updatedAtMs = clock(),
                            uncertain = false,
                            dispatched = false,
                        )
                        if (journal.compareAndSet(scope, ticket.journalKey, null, record)) {
                            clearUncertain(flightKey)
                            return
                        }
                    }

                    is AiJournalLoadResult.Found -> {
                        val current = loaded.record
                        if (!current.matches(ticket)) return
                        if (current.state == AiOperationState.Succeeded) {
                            if (current.uncertain || current.dispatched) {
                                val cleared = current.copy(
                                    uncertain = false,
                                    dispatched = false,
                                    updatedAtMs = clock(),
                                )
                                if (journal.compareAndSet(scope, ticket.journalKey, current, cleared)) {
                                    clearUncertain(flightKey)
                                    return
                                }
                                continue
                            }
                            if (jobId != null && current.jobId == null) {
                                val updated = current.copy(jobId = jobId, updatedAtMs = clock())
                                if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) {
                                    clearUncertain(flightKey)
                                    return
                                }
                                continue
                            }
                            clearUncertain(flightKey)
                            return
                        }
                        val updated = current.copy(
                            state = AiOperationState.Succeeded,
                            jobId = jobId ?: current.jobId,
                            updatedAtMs = clock(),
                            uncertain = false,
                            dispatched = false,
                        )
                        if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) {
                            clearUncertain(flightKey)
                            return
                        }
                    }
                }
            }
            throw IOException("幂等记录并发更新失败")
        } catch (error: IOException) {
            markUncertain(flightKey)
            throw error
        } finally {
            removeActive(flightKey, ticket.attemptId)
        }
    }

    suspend fun failed(scope: AiAccountScope, ticket: AiOperationTicket, failure: AiFailure) {
        val flightKey = flightKey(scope, ticket.journalKey)
        val hadOthers = removeActive(flightKey, ticket.attemptId)
        if (!shouldResolve(failure)) {
            markUncertain(flightKey)
            persistUncertain(scope, ticket, flightKey)
            return
        }
        if (hadOthers) {
            // 同一幂等键仍有其他在途请求：保留 Pending，由其成功或最后失败决定记录。
            return
        }
        if (isUncertain(flightKey)) return
        try {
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
                        if (current.uncertain) return
                        if (journal.compareAndSet(scope, ticket.journalKey, current, null)) return
                    }
                }
            }
            throw IOException("幂等记录并发更新失败")
        } catch (error: IOException) {
            markUncertain(flightKey)
            throw error
        }
    }

    /** 释放未进入成功/失败记录的预备请求；取消或发送后异常时标记结果不确定。 */
    fun abandon(scope: AiAccountScope, ticket: AiOperationTicket, uncertain: Boolean) {
        val flightKey = flightKey(scope, ticket.journalKey)
        removeActive(flightKey, ticket.attemptId)
        if (uncertain) markUncertain(flightKey)
    }

    private suspend fun persistUncertain(
        scope: AiAccountScope,
        ticket: AiOperationTicket,
        flightKey: String,
    ) {
        try {
            var attempt = 0
            while (attempt < MAX_CAS_ATTEMPTS) {
                attempt++
                when (val loaded = journal.load(scope, ticket.journalKey)) {
                    is AiJournalLoadResult.Unreadable ->
                        throw IOException("幂等记录不可读：${loaded.reason}")

                    AiJournalLoadResult.Missing -> {
                        val record = AiOperationRecord(
                            operationId = ticket.operationId,
                            kind = ticket.kind,
                            idempotencyKey = ticket.idempotencyKey,
                            requestSnapshot = ticket.requestSnapshot,
                            state = AiOperationState.Pending,
                            jobId = null,
                            updatedAtMs = clock(),
                            uncertain = true,
                            dispatched = false,
                        )
                        if (journal.compareAndSet(scope, ticket.journalKey, null, record)) return
                    }

                    is AiJournalLoadResult.Found -> {
                        val current = loaded.record
                        if (!current.matches(ticket)) return
                        if (current.state == AiOperationState.Succeeded) return
                        if (current.uncertain && !current.dispatched) return
                        val updated = current.copy(
                            uncertain = true,
                            dispatched = false,
                            updatedAtMs = clock(),
                        )
                        if (journal.compareAndSet(scope, ticket.journalKey, current, updated)) return
                    }
                }
            }
            throw IOException("幂等记录并发更新失败")
        } catch (error: IOException) {
            markUncertain(flightKey)
            throw error
        }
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
        uncertain = false,
        dispatched = false,
    )

    private fun issueTicket(
        scope: AiAccountScope,
        journalKey: String,
        operationId: String,
        kind: AiOperationKind,
        idempotencyKey: String,
        requestSnapshot: String,
        reused: Boolean,
    ): AiOperationTicket {
        val flightKey = flightKey(scope, journalKey)
        val attemptId = synchronized(flightLock) {
            attemptSeq++
            activeAttempts.getOrPut(flightKey) { mutableSetOf() }.add(attemptSeq)
            attemptSeq
        }
        return AiOperationTicket(
            journalKey = journalKey,
            operationId = operationId,
            kind = kind,
            idempotencyKey = idempotencyKey,
            requestSnapshot = requestSnapshot,
            reused = reused,
            attemptId = attemptId,
        )
    }

    private fun removeActive(flightKey: String, attemptId: Long): Boolean = synchronized(flightLock) {
        val attempts = activeAttempts[flightKey]
        if (attempts == null) {
            false
        } else {
            attempts.remove(attemptId)
            val others = attempts.isNotEmpty()
            if (!others) activeAttempts.remove(flightKey)
            others
        }
    }

    private fun hasActive(flightKey: String): Boolean = synchronized(flightLock) {
        activeAttempts[flightKey]?.isNotEmpty() == true
    }

    private fun markUncertain(flightKey: String) {
        synchronized(flightLock) { uncertainKeys.add(flightKey) }
    }

    private fun clearUncertain(flightKey: String) {
        synchronized(flightLock) { uncertainKeys.remove(flightKey) }
    }

    private fun isUncertain(flightKey: String): Boolean =
        synchronized(flightLock) { flightKey in uncertainKeys }

    private fun flightKey(scope: AiAccountScope, journalKey: String): String =
        "${scope.server.baseUrl}\n${scope.account}\u0000$journalKey"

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
            if (failure.error.code == AiErrorCodes.IdempotencyConflict) {
                false
            } else {
                val status = failure.status
                val transient = status == 401 || status == 408 || status == 429 || status >= 500 || failure.error.retryable
                !transient
            }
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
