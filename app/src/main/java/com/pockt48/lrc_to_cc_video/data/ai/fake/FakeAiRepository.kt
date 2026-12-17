package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.data.ai.AiOperationRecorder
import com.pockt48.lrc_to_cc_video.data.ai.AiOperationTicket
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.AiJobSnapshotRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultApplyResult
import com.pockt48.lrc_to_cc_video.domain.ai.AiStatusApplyResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.model.normalizeAiAccount
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 基于 phase11-examples.json 的可重复离线 Fake Repository。
 *
 * 登录后读取 Status/Result：总结可读、高光失败；retryJob 后返回 StatusV2/ResultV2，
 * 版本从 1 前进到 2。所有快照与幂等记录按账号隔离，logout 后不跨账号可见。
 * 不发起任何真实网络请求，也不用于生产真实任务展示。
 */
internal class FakeAiRepository(
    private val examples: Phase11Examples,
    credentials: Map<String, String> = mapOf("demo" to "example"),
    initialCapabilities: AiCapabilities? = examples.capabilities,
    private val clock: () -> Long = System::currentTimeMillis,
    private val keyGenerator: () -> String = { UUID.randomUUID().toString() },
) : AiRepository {
    private val users: Map<String, String> = credentials.mapKeys { normalizeAiAccount(it.key) }
    private val credentialStore = InMemoryAiCredentialStore()
    private val snapshotStore = InMemoryAiSnapshotStore()
    private val journal = InMemoryAiOperationJournal()
    private val operations = AiOperationRecorder(journal, clock, keyGenerator)

    private val sessionState = MutableStateFlow<AiSessionState>(AiSessionState.LoggedOut)
    override val session: StateFlow<AiSessionState> = sessionState

    private val capabilitiesState = MutableStateFlow(AiCapabilitiesState.Disabled)
    override val capabilities: StateFlow<AiCapabilitiesState> = capabilitiesState

    private val stateMutex = Mutex()
    private val snapshotMutex = Mutex()
    private val operationMutex = Mutex()

    private var serverCapabilities: AiCapabilities? = initialCapabilities
    private var activeToken: String? = null
    private var highlightsRetried = false

    override suspend fun restoreSession() {
        val stored = credentialStore.load()
        stateMutex.withLock {
            if (stored == null) {
                activeToken = null
                sessionState.value = AiSessionState.LoggedOut
                capabilitiesState.value = AiCapabilitiesState.Disabled
                return@withLock
            }
            if (stored.expiresAtMs <= clock()) {
                activeToken = null
                sessionState.value = AiSessionState.Expired(stored.scope, stored.expiresAtMs)
                capabilitiesState.value = AiCapabilitiesState.Disabled
                credentialStore.clear()
                return@withLock
            }
            activeToken = stored.accessToken
            sessionState.value = AiSessionState.Active(stored.scope, stored.expiresAtMs)
            capabilitiesState.value = AiCapabilitiesState(serverCapabilities)
        }
    }

    override suspend fun login(
        server: AiServiceAddress,
        username: String,
        password: String,
    ): AiCallResult<AiSessionState.Active> {
        try {
            AiJsonCodec.encodeLogin(AiLoginRequest(username, password))
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "登录参数非法"))
        }
        val account = normalizeAiAccount(username)
        if (account.isEmpty() || users[account] != password) {
            return AiCallResult.Failure(
                AiFailure.Api(
                    401,
                    fakeError(AiErrorCodes.InvalidCredentials, "用户名或密码错误", retryable = false),
                ),
            )
        }
        val scope = AiAccountScope(server, account)
        val expiresAtMs = clock() + DAY_MS
        val token = "fake-token-$account"
        credentialStore.save(StoredAiCredentials(scope, token, expiresAtMs))
        stateMutex.withLock {
            activeToken = token
            sessionState.value = AiSessionState.Active(scope, expiresAtMs)
            capabilitiesState.value = AiCapabilitiesState(serverCapabilities)
        }
        return AiCallResult.Success(AiSessionState.Active(scope, expiresAtMs))
    }

    override suspend fun logout(): AiCallResult<Unit> {
        credentialStore.clear()
        stateMutex.withLock {
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
        }
        return AiCallResult.Success(Unit)
    }

    override suspend fun refreshCapabilities(): AiCallResult<AiCapabilities> {
        val scope = when (val active = activeScope()) {
            is AiCallResult.Failure -> return active
            is AiCallResult.Success -> active.value
        }
        val current = serverCapabilities
        if (current == null) {
            stateMutex.withLock {
                if (sessionState.value.scopeOrNull == scope) {
                    capabilitiesState.value = AiCapabilitiesState.Disabled
                }
            }
            return AiCallResult.Failure(
                AiFailure.Api(503, fakeError("capabilities_unavailable", "能力信息不可用", retryable = true)),
            )
        }
        stateMutex.withLock {
            if (sessionState.value.scopeOrNull == scope) {
                capabilitiesState.value = AiCapabilitiesState(current)
            }
        }
        return AiCallResult.Success(current)
    }

    override suspend fun declareAudioUpload(
        operationId: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> {
        if (operationId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("操作标识为空"))
        return authorizedCall { scope ->
            val gate = capabilitiesState.value.gate
            if (!gate.canUpload) return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("upload"))
            val body = try {
                AiJsonCodec.encodeDeclare(declare)
            } catch (error: AiContractException) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "上传声明非法"))
            }
            val ticket = prepareOperation(scope, operationId, AiOperationKind.UploadGrant, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            operations.succeeded(scope, (ticket as AiCallResult.Success).value, null)
            AiCallResult.Success(examples.grant)
        }
    }

    override suspend fun completeAudioUpload(uploadId: String): AiCallResult<AiVerifiedUpload> =
        authorizedCall {
            if (!capabilitiesState.value.gate.canUpload) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("upload"))
            }
            AiCallResult.Success(examples.verified)
        }

    override suspend fun discardAudioUpload(uploadId: String): AiCallResult<Unit> =
        authorizedCall { AiCallResult.Success(Unit) }

    override suspend fun createJob(
        operationId: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> {
        if (operationId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("操作标识为空"))
        return authorizedCall { scope ->
            val gate = capabilitiesState.value.gate
            if (!gate.canAnalyze) return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            val caps = capabilitiesState.value.capabilities
                ?: return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            if (request.options.highlights && !gate.canRequestHighlights) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("highlights"))
            }
            val danmaku = request.danmaku
            if (danmaku is AiDanmaku.Inline) {
                if (!gate.canSubmitInlineDanmaku) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("inline_danmaku"))
                }
                if (danmaku.items.size > caps.maxInlineItems) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("弹幕条目超过上限"))
                }
            }
            val body = try {
                AiJsonCodec.encodeCreateJob(request)
            } catch (error: AiContractException) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "创建任务请求非法"))
            }
            if (body.toByteArray(Charsets.UTF_8).size > caps.maxJsonBytes) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("请求体超过 max_json_bytes"))
            }
            val ticket = prepareOperation(scope, operationId, AiOperationKind.CreateJob, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            val status = examples.status
            applyStatus(scope, status, AiSourceIdentity.from(request.source), expectedJobId = null)
            operations.succeeded(scope, operation, status.jobId)
            AiCallResult.Success(status)
        }
    }

    override suspend fun retryJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { scope ->
            if (!capabilitiesState.value.gate.canAnalyze) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            }
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val ticket = prepareOperation(scope, jobId, AiOperationKind.RetryJob, "")
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            val current = currentStatus()
            val error = current.error
            if (highlightsRetried || current.status.isTerminal && error?.retryable != true) {
                operations.failed(
                    scope,
                    operation,
                    AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                )
                return@authorizedCall AiCallResult.Failure(
                    AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                )
            }
            if (error == null || !error.retryable) {
                operations.failed(
                    scope,
                    operation,
                    AiFailure.Api(409, fakeError(AiErrorCodes.NotRetryable, "任务不可重试", false)),
                )
                return@authorizedCall AiCallResult.Failure(
                    AiFailure.Api(409, fakeError(AiErrorCodes.NotRetryable, "任务不可重试", false)),
                )
            }
            highlightsRetried = true
            val status = examples.statusV2
            applyStatus(scope, status, expectedSource = null, expectedJobId = jobId)
            operations.succeeded(scope, operation, jobId)
            AiCallResult.Success(status)
        }
    }

    override suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { scope ->
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val ticket = prepareOperation(scope, jobId, AiOperationKind.CancelJob, "")
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            val current = currentStatus()
            if (current.status.isTerminal) {
                operations.failed(
                    scope,
                    operation,
                    AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                )
                return@authorizedCall AiCallResult.Failure(
                    AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                )
            }
            val cancelled = current.copy(
                status = AiJobState.Cancelled,
                revision = current.revision + 1,
                progress = null,
                error = null,
            )
            applyStatus(scope, cancelled, expectedSource = null, expectedJobId = jobId)
            operations.succeeded(scope, operation, jobId)
            AiCallResult.Success(cancelled)
        }
    }

    override suspend fun reanalyzeHighlights(
        jobId: String,
        operationId: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> {
        if (jobId.isBlank() || operationId.isBlank()) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("任务或操作标识为空"))
        }
        return authorizedCall { scope ->
            val gate = capabilitiesState.value.gate
            if (!gate.canReanalyzeHighlights) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("highlight_reanalysis"))
            }
            val caps = capabilitiesState.value.capabilities
                ?: return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("highlight_reanalysis"))
            val preferences = request.preferences
            if (
                !gate.canChooseReviewBudget &&
                (
                    preferences.reviewBudget != AiReviewBudget.Standard ||
                        preferences.prefer.isNotEmpty() ||
                        preferences.avoid.isNotEmpty()
                    )
            ) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("highlight_review_budget"))
            }
            if (request.danmaku is AiDanmaku.Inline) {
                if (!gate.canSubmitInlineDanmaku) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("inline_danmaku"))
                }
                if (request.danmaku.items.size > caps.maxInlineItems) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("弹幕条目超过上限"))
                }
            }
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val body = try {
                AiJsonCodec.encodeReanalysis(request)
            } catch (error: AiContractException) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "重分析请求非法"))
            }
            if (body.toByteArray(Charsets.UTF_8).size > caps.maxJsonBytes) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("请求体超过 max_json_bytes"))
            }
            val ticket = prepareOperation(scope, operationId, AiOperationKind.ReanalyzeHighlights, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            val currentVersion = currentResult().resultVersion
            if (request.baseResultVersion != currentVersion) {
                operations.failed(
                    scope,
                    operation,
                    AiFailure.Api(409, fakeError(AiErrorCodes.VersionConflict, "结果版本已变化", false)),
                )
                return@authorizedCall AiCallResult.Failure(
                    AiFailure.Api(409, fakeError(AiErrorCodes.VersionConflict, "结果版本已变化", false)),
                )
            }
            highlightsRetried = true
            val status = examples.statusV2
            applyStatus(scope, status, expectedSource = null, expectedJobId = jobId)
            operations.succeeded(scope, operation, jobId)
            AiCallResult.Success(status)
        }
    }

    override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
        if (jobId.isBlank()) return null
        val scope = sessionState.value.scopeOrNull ?: return null
        return snapshotStore.load(scope, jobId)
    }

    override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { scope ->
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val status = currentStatus()
            var statusOutcome: AiStatusApplyResult? = null
            snapshotMutex.withLock {
                val existing = snapshotStore.load(scope, jobId)
                val applied = AiJobSnapshotRules.applyStatus(
                    existing = existing,
                    status = status,
                    expectedSource = existing?.source,
                    nowMs = clock(),
                )
                if (applied is AiStatusApplyResult.Accepted) {
                    snapshotStore.save(scope, applied.snapshot)
                }
                statusOutcome = applied
            }
            var latest = when (val applied = statusOutcome) {
                is AiStatusApplyResult.Rejected ->
                    return@authorizedCall AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
                is AiStatusApplyResult.Stale -> return@authorizedCall AiCallResult.Success(applied.snapshot)
                is AiStatusApplyResult.Accepted -> applied.snapshot
                null -> return@authorizedCall AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
            }
            if (!AiJobSnapshotRules.needsResultFetch(latest)) {
                return@authorizedCall AiCallResult.Success(latest)
            }
            val result = currentResult()
            var resultOutcome: AiResultApplyResult? = null
            snapshotMutex.withLock {
                val stored = snapshotStore.load(scope, jobId) ?: latest
                val applied = AiJobSnapshotRules.applyResult(stored, result, clock())
                if (applied is AiResultApplyResult.Accepted) {
                    snapshotStore.save(scope, applied.snapshot)
                }
                resultOutcome = applied
            }
            when (val applied = resultOutcome) {
                is AiResultApplyResult.Rejected ->
                    return@authorizedCall AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
                is AiResultApplyResult.Stale -> latest = applied.snapshot
                is AiResultApplyResult.Accepted -> latest = applied.snapshot
                null -> return@authorizedCall AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
            }
            AiCallResult.Success(latest)
        }
    }

    /** 重置演示场景，便于重复执行离线验收。 */
    suspend fun reset() {
        stateMutex.withLock {
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            highlightsRetried = false
        }
        credentialStore.clear()
        snapshotStore.clear()
        journal.clear()
    }

    private fun currentStatus(): AiJobStatus = if (highlightsRetried) examples.statusV2 else examples.status

    private fun currentResult(): AiAnalysisResult =
        if (highlightsRetried) examples.resultV2 else examples.result

    private suspend fun applyStatus(
        scope: AiAccountScope,
        status: AiJobStatus,
        expectedSource: AiSourceIdentity?,
        expectedJobId: String?,
    ) {
        if (expectedJobId != null && status.jobId != expectedJobId) return
        snapshotMutex.withLock {
            val existing = snapshotStore.load(scope, status.jobId)
            val applied = AiJobSnapshotRules.applyStatus(
                existing = existing,
                status = status,
                expectedSource = expectedSource,
                nowMs = clock(),
            )
            if (applied is AiStatusApplyResult.Accepted) snapshotStore.save(scope, applied.snapshot)
        }
    }

    private suspend fun activeScope(): AiCallResult<AiAccountScope> = stateMutex.withLock {
        when (val state = sessionState.value) {
            AiSessionState.LoggedOut, is AiSessionState.Expired ->
                AiCallResult.Failure(AiFailure.NotAuthenticated)
            is AiSessionState.Active -> {
                val token = activeToken
                when {
                    token == null || state.expiresAtMs <= clock() -> {
                        activeToken = null
                        sessionState.value = AiSessionState.Expired(state.scope, state.expiresAtMs)
                        capabilitiesState.value = AiCapabilitiesState.Disabled
                        credentialStore.clear()
                        AiCallResult.Failure(AiFailure.NotAuthenticated)
                    }
                    else -> AiCallResult.Success(state.scope)
                }
            }
        }
    }

    private suspend fun <T> authorizedCall(
        block: suspend (AiAccountScope) -> AiCallResult<T>,
    ): AiCallResult<T> {
        val scope = when (val active = activeScope()) {
            is AiCallResult.Failure -> return active
            is AiCallResult.Success -> active.value
        }
        return block(scope)
    }

    private suspend fun prepareOperation(
        scope: AiAccountScope,
        operationId: String,
        kind: AiOperationKind,
        requestSnapshot: String,
    ): AiCallResult<AiOperationTicket> = operationMutex.withLock {
        AiCallResult.Success(operations.prepare(scope, operationId, kind, requestSnapshot))
    }

    private fun fakeError(code: String, message: String, retryable: Boolean): AiErrorInfo =
        AiErrorInfo(code = code, message = message, retryable = retryable, requestId = "fake_request")

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun fromJson(
            json: String,
            credentials: Map<String, String> = mapOf("demo" to "example"),
            initialCapabilities: AiCapabilities? = null,
        ): FakeAiRepository {
            val examples = Phase11Examples.parse(json)
            return FakeAiRepository(
                examples = examples,
                credentials = credentials,
                initialCapabilities = initialCapabilities ?: examples.capabilities,
            )
        }
    }
}
