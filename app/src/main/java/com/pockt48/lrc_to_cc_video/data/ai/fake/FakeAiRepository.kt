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
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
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
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Fake 上传任务完成后把本次素材的真实来源身份登记给 [FakeAiRepository]，
 * 让样例结果绑定到实际输入素材（Issue #95），同时保持快照按账号隔离。
 */
internal class FakeAiSourceRegistry {
    private val sources = mutableMapOf<String, AiSourceIdentity>()

    fun record(scope: AiAccountScope, jobId: String, source: AiSourceIdentity) {
        sources[key(scope, jobId)] = source
    }

    fun find(scope: AiAccountScope, jobId: String): AiSourceIdentity? = sources[key(scope, jobId)]

    fun clear() {
        sources.clear()
    }

    private fun key(scope: AiAccountScope, jobId: String): String =
        "${scope.server.baseUrl}\n${scope.account}\n$jobId"
}

/**
 * 基于 phase11-examples.json 的可重复离线 Fake Repository。
 *
 * 登录后读取 Status/Result：总结可读、高光失败；retryJob 后返回 StatusV2/ResultV2，
 * 版本从 1 前进到 2。所有快照与幂等记录按账号隔离，logout 后不跨账号可见。
 * 会话代次、能力快照绑定、陈旧状态返回与幂等 CAS 语义与 DefaultAiRepository 保持一致。
 * 不发起任何真实网络请求，也不用于生产真实任务展示。
 */
internal class FakeAiRepository(
    private val examples: Phase11Examples,
    credentials: Map<String, String> = mapOf("demo" to "example"),
    initialCapabilities: AiCapabilities? = examples.capabilities,
    private val clock: () -> Long = System::currentTimeMillis,
    private val keyGenerator: () -> String = { UUID.randomUUID().toString() },
    internal val sourceRegistry: FakeAiSourceRegistry = FakeAiSourceRegistry(),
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
    private var sessionEpoch = 0L
    private var authActionSeq = 0L
    private var highlightsRetried = false
    /** Fake 模式下的账户内直播 ID → jobId 索引，语义与真实后端持久化一致。 */
    private val liveIndex = HashMap<String, String>()

    private fun liveKey(scope: AiAccountScope, liveId: String): String =
        "${scope.server.baseUrl}\n${scope.account}\n$liveId"

    private data class AuthContext(
        val scope: AiAccountScope,
        val token: String,
        val epoch: Long,
        val capabilities: AiCapabilitiesState,
    )

    private data class SnapshotScope(
        val scope: AiAccountScope,
        val epoch: Long,
    )

    private sealed interface LoginCommit {
        data object Stale : LoginCommit
        data class Committed(val context: AuthContext) : LoginCommit
    }

    private data class MutationOutcome<T>(
        val result: AiCallResult<T>,
        val recorded: Boolean,
    )

    override suspend fun restoreSession() {
        stateMutex.withLock {
            authActionSeq++
            val stored = credentialStore.load()
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            sessionEpoch++
            if (stored == null) return@withLock
            if (stored.expiresAtMs <= clock()) {
                sessionState.value = AiSessionState.Expired(stored.scope, stored.expiresAtMs)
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
        val attempt = stateMutex.withLock {
            authActionSeq++
            authActionSeq
        }
        val account = normalizeAiAccount(username)
        if (account.isEmpty() || users[account] != password) {
            if (!isLoginAttemptCurrent(attempt)) return AiCallResult.Failure(AiFailure.SessionChanged)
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
        val commit = stateMutex.withLock {
            if (authActionSeq != attempt) {
                LoginCommit.Stale
            } else {
                credentialStore.save(StoredAiCredentials(scope, token, expiresAtMs))
                activeToken = token
                capabilitiesState.value = AiCapabilitiesState(serverCapabilities)
                sessionState.value = AiSessionState.Active(scope, expiresAtMs)
                sessionEpoch++
                LoginCommit.Committed(
                    AuthContext(scope, token, sessionEpoch, capabilitiesState.value),
                )
            }
        }
        val auth = when (commit) {
            LoginCommit.Stale -> return AiCallResult.Failure(AiFailure.SessionChanged)
            is LoginCommit.Committed -> commit.context
        }
        return stateMutex.withLock {
            val state = sessionState.value
            if (isSessionCurrentLocked(auth) && state is AiSessionState.Active) {
                AiCallResult.Success(state)
            } else {
                AiCallResult.Failure(AiFailure.SessionChanged)
            }
        }
    }

    override suspend fun logout(): AiCallResult<Unit> {
        stateMutex.withLock {
            authActionSeq++
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            sessionEpoch++
            credentialStore.clear()
        }
        return AiCallResult.Success(Unit)
    }

    override suspend fun refreshCapabilities(): AiCallResult<AiCapabilities> {
        val auth = when (val active = activeContext()) {
            is AiCallResult.Failure -> return active
            is AiCallResult.Success -> active.value
        }
        val current = serverCapabilities
        if (current == null) {
            stateMutex.withLock {
                if (isSessionCurrentLocked(auth)) {
                    capabilitiesState.value = AiCapabilitiesState.Disabled
                }
            }
            return AiCallResult.Failure(
                AiFailure.Api(503, fakeError("capabilities_unavailable", "能力信息不可用", retryable = true)),
            )
        }
        val applied = stateMutex.withLock {
            if (!isSessionCurrentLocked(auth)) {
                false
            } else {
                capabilitiesState.value = AiCapabilitiesState(current)
                true
            }
        }
        return if (applied) AiCallResult.Success(current) else AiCallResult.Failure(AiFailure.SessionChanged)
    }

    override suspend fun declareAudioUpload(
        operationId: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> {
        if (operationId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("操作标识为空"))
        return authorizedCall { auth ->
            val gate = auth.capabilities.gate
            if (!gate.canUpload) return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("upload"))
            val body = try {
                AiJsonCodec.encodeDeclare(declare)
            } catch (error: AiContractException) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "上传声明非法"))
            }
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.UploadGrant, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = { AiCallResult.Success(examples.grant) },
                onSuccess = { grant ->
                    val recordFailure = markOperationSucceeded(auth.scope, operation, jobId = null)
                    MutationOutcome(
                        result = if (recordFailure != null) {
                            AiCallResult.Failure(recordFailure)
                        } else {
                            AiCallResult.Success(grant)
                        },
                        recorded = true,
                    )
                },
            )
        }
    }

    override suspend fun completeAudioUpload(uploadId: String): AiCallResult<AiVerifiedUpload> =
        authorizedCall { auth ->
            if (!auth.capabilities.gate.canUpload) {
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
        return authorizedCall { auth ->
            val gate = auth.capabilities.gate
            if (!gate.canAnalyze) return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            val caps = auth.capabilities.capabilities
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
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.CreateJob, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = { AiCallResult.Success(examples.status) },
                onSuccess = { status ->
                    val applied = applyStatus(
                        auth.scope,
                        status,
                        AiSourceIdentity.from(request.source),
                        expectedJobId = null,
                    )
                    if (applied is AiCallResult.Failure) {
                        MutationOutcome(applied, recorded = false)
                    } else {
                        val merged = (applied as AiCallResult.Success).value
                        val recordFailure = markOperationSucceeded(auth.scope, operation, merged.jobId)
                        if (recordFailure != null) {
                            MutationOutcome(AiCallResult.Failure(recordFailure), recorded = true)
                        } else {
                            request.source.liveId?.let { liveId ->
                                liveIndex[liveKey(auth.scope, liveId)] = merged.jobId
                            }
                            MutationOutcome(
                                result = AiCallResult.Success(
                                    latestTrustedStatus(auth.scope, merged.jobId, merged.status),
                                ),
                                recorded = true,
                            )
                        }
                    }
                },
            )
        }
    }

    private val reviewCloudUnsupported: AiCallResult.Failure
        get() = AiCallResult.Failure(AiFailure.InvalidResponse("当前演示模式不支持审核云端同步", 404))

    override suspend fun highlightReviews(jobId: String): AiCallResult<AiCloudReviewSnapshot> =
        reviewCloudUnsupported

    override suspend fun updateHighlightReview(
        jobId: String,
        highlightId: String,
        requestId: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> = reviewCloudUnsupported

    override suspend fun updateHighlightReviews(
        jobId: String,
        requestId: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> = reviewCloudUnsupported

    override suspend fun lookupByLive(liveId: String): AiCallResult<AiLiveLookup> {
        if (!AiLiveLookupRules.isValidLiveId(liveId)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("直播 ID 非法"))
        }
        return authorizedCall { auth ->
            val jobId = liveIndex[liveKey(auth.scope, liveId)]
                ?: return@authorizedCall AiCallResult.Success(
                    AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound),
                )
            val snapshot = snapshotStore.load(auth.scope, jobId)
                ?: return@authorizedCall AiCallResult.Success(
                    AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound),
                )
            val status = snapshot.status.status
            val lookupStatus = when (status) {
                AiJobState.Completed -> AiLiveLookupStatus.Completed
                AiJobState.PartialFailed -> AiLiveLookupStatus.PartialFailed
                AiJobState.Failed -> AiLiveLookupStatus.Failed
                AiJobState.Cancelled -> AiLiveLookupStatus.Cancelled
                else -> AiLiveLookupStatus.Pending
            }
            AiCallResult.Success(
                AiLiveLookup(
                    liveId = liveId,
                    status = lookupStatus,
                    jobId = jobId,
                    jobStatus = status,
                    revision = snapshot.status.revision,
                    resultVersion = snapshot.status.resultVersion,
                    modules = snapshot.status.modules,
                    warnings = snapshot.status.warnings,
                    error = snapshot.status.error,
                    result = snapshot.result,
                    snapshot = snapshot,
                ),
            )
        }
    }

    override suspend fun retryJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            if (!auth.capabilities.gate.canAnalyze) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            }
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val ticket = prepareOperation(auth.scope, jobId, AiOperationKind.RetryJob, "")
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = {
                    val current = currentStatus()
                    val error = current.error
                    when {
                        highlightsRetried || current.status.isTerminal && error?.retryable != true ->
                            AiCallResult.Failure(
                                AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                            )

                        error == null || !error.retryable ->
                            AiCallResult.Failure(
                                AiFailure.Api(409, fakeError(AiErrorCodes.NotRetryable, "任务不可重试", false)),
                            )

                        else -> {
                            highlightsRetried = true
                            AiCallResult.Success(examples.statusV2)
                        }
                    }
                },
                onSuccess = { status ->
                    val applied = applyStatus(auth.scope, status, expectedSource = null, expectedJobId = jobId)
                    if (applied is AiCallResult.Failure) {
                        MutationOutcome(applied, recorded = false)
                    } else {
                        val merged = (applied as AiCallResult.Success).value
                        val recordFailure = markOperationSucceeded(auth.scope, operation, merged.jobId)
                        if (recordFailure != null) {
                            MutationOutcome(AiCallResult.Failure(recordFailure), recorded = true)
                        } else {
                            MutationOutcome(
                                result = AiCallResult.Success(
                                    latestTrustedStatus(auth.scope, merged.jobId, merged.status),
                                ),
                                recorded = true,
                            )
                        }
                    }
                },
            )
        }
    }

    override suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val ticket = prepareOperation(auth.scope, jobId, AiOperationKind.CancelJob, "")
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = {
                    val current = currentStatus()
                    if (current.status.isTerminal) {
                        AiCallResult.Failure(
                            AiFailure.Api(409, fakeError(AiErrorCodes.TerminalState, "任务已结束", false)),
                        )
                    } else {
                        AiCallResult.Success(
                            current.copy(
                                status = AiJobState.Cancelled,
                                revision = current.revision + 1,
                                progress = null,
                                error = null,
                            ),
                        )
                    }
                },
                onSuccess = { cancelled ->
                    val applied = applyStatus(auth.scope, cancelled, expectedSource = null, expectedJobId = jobId)
                    if (applied is AiCallResult.Failure) {
                        MutationOutcome(applied, recorded = false)
                    } else {
                        val merged = (applied as AiCallResult.Success).value
                        val recordFailure = markOperationSucceeded(auth.scope, operation, merged.jobId)
                        if (recordFailure != null) {
                            MutationOutcome(AiCallResult.Failure(recordFailure), recorded = true)
                        } else {
                            MutationOutcome(
                                result = AiCallResult.Success(
                                    latestTrustedStatus(auth.scope, merged.jobId, merged.status),
                                ),
                                recorded = true,
                            )
                        }
                    }
                },
            )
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
        return authorizedCall { auth ->
            val gate = auth.capabilities.gate
            if (!gate.canReanalyzeHighlights) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("highlight_reanalysis"))
            }
            val caps = auth.capabilities.capabilities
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
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.ReanalyzeHighlights, body)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = {
                    val currentVersion = currentResult().resultVersion
                    if (request.baseResultVersion != currentVersion) {
                        AiCallResult.Failure(
                            AiFailure.Api(409, fakeError(AiErrorCodes.VersionConflict, "结果版本已变化", false)),
                        )
                    } else {
                        highlightsRetried = true
                        AiCallResult.Success(examples.statusV2)
                    }
                },
                onSuccess = { status ->
                    val applied = applyStatus(auth.scope, status, expectedSource = null, expectedJobId = jobId)
                    if (applied is AiCallResult.Failure) {
                        MutationOutcome(applied, recorded = false)
                    } else {
                        val merged = (applied as AiCallResult.Success).value
                        val recordFailure = markOperationSucceeded(auth.scope, operation, merged.jobId)
                        if (recordFailure != null) {
                            MutationOutcome(AiCallResult.Failure(recordFailure), recorded = true)
                        } else {
                            MutationOutcome(
                                result = AiCallResult.Success(
                                    latestTrustedStatus(auth.scope, merged.jobId, merged.status),
                                ),
                                recorded = true,
                            )
                        }
                    }
                },
            )
        }
    }

    override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
        if (jobId.isBlank()) return null
        val request = stateMutex.withLock {
            val state = sessionState.value
            val scope = state.scopeOrNull ?: return@withLock null
            SnapshotScope(scope, sessionEpoch)
        } ?: return null
        val snapshot = snapshotStore.load(request.scope, jobId)
        val stillCurrent = stateMutex.withLock {
            sessionEpoch == request.epoch && sessionState.value.scopeOrNull == request.scope
        }
        return if (stillCurrent) snapshot else null
    }

    override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            if (jobId != examples.status.jobId) {
                return@authorizedCall AiCallResult.Failure(AiFailure.Api(404, fakeError("not_found", "任务不存在", false)))
            }
            val status = currentStatus()
            var statusOutcome: AiStatusApplyResult? = null
            snapshotMutex.withLock {
                val existing = snapshotStore.load(auth.scope, jobId)
                val applied = AiJobSnapshotRules.applyStatus(
                    existing = existing,
                    status = status,
                    expectedSource = existing?.source,
                    nowMs = clock(),
                )
                if (applied is AiStatusApplyResult.Accepted) {
                    snapshotStore.save(auth.scope, applied.snapshot)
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
            if (!isSessionCurrent(auth)) return@authorizedCall AiCallResult.Failure(AiFailure.SessionChanged)
            val result = currentResult(auth.scope, jobId, latest.source)
            var resultOutcome: AiResultApplyResult? = null
            snapshotMutex.withLock {
                val stored = snapshotStore.load(auth.scope, jobId) ?: latest
                val applied = AiJobSnapshotRules.applyResult(stored, result, clock())
                if (applied is AiResultApplyResult.Accepted) {
                    snapshotStore.save(auth.scope, applied.snapshot)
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
            authActionSeq++
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            sessionEpoch++
            highlightsRetried = false
            credentialStore.clear()
        }
        snapshotStore.clear()
        sourceRegistry.clear()
        journal.clear()
    }

    private fun currentStatus(): AiJobStatus = if (highlightsRetried) examples.statusV2 else examples.status

    private fun currentResult(
        scope: AiAccountScope? = null,
        jobId: String? = null,
        snapshotSource: AiSourceIdentity? = null,
    ): AiAnalysisResult {
        val template = if (highlightsRetried) examples.resultV2 else examples.result
        val source = snapshotSource ?: if (scope != null && jobId != null) {
            sourceRegistry.find(scope, jobId)
        } else {
            null
        }
        return bindSource(template, source)
    }

    /**
     * Debug Fake 的样例结果必须绑定到本次真实提交的来源身份与时长：
     * 否则审核导出的原片指纹校验会把 Fake 样例误判为旧高光来源，且样例区间可能超出原片时长。
     * 仅当没有 create 来源（直接同步样例）时保留样例原值。
     */
    private fun bindSource(template: AiAnalysisResult, source: AiSourceIdentity?): AiAnalysisResult {
        if (source == null) return template
        val durationMs = source.durationMs.coerceAtLeast(1L)
        val templateDurationMs = template.durationMs.coerceAtLeast(1L)
        return template.copy(
            sourceId = source.sourceId,
            sourceFingerprint = source.sourceFingerprint,
            durationMs = durationMs,
            summary = template.summary.copy(
                chapters = template.summary.chapters.map { chapter ->
                    val (start, end) = adaptRange(
                        chapter.startMs,
                        chapter.endMs,
                        durationMs,
                        templateDurationMs,
                    )
                    chapter.copy(startMs = start, endMs = end)
                },
            ),
            highlights = template.highlights.map { highlight ->
                val (start, end) = adaptRange(
                    highlight.startMs,
                    highlight.endMs,
                    durationMs,
                    templateDurationMs,
                )
                highlight.copy(startMs = start, endMs = end)
            },
        )
    }

    private fun adaptRange(
        startMs: Long,
        endMs: Long,
        durationMs: Long,
        templateDurationMs: Long,
    ): Pair<Long, Long> {
        if (startMs in 0 until durationMs && endMs > startMs && endMs <= durationMs) {
            return startMs to endMs
        }
        val scale = durationMs.toDouble() / templateDurationMs
        val start = (startMs.coerceAtLeast(0L) * scale).toLong().coerceIn(0L, durationMs - 1)
        val end = kotlin.math.ceil(endMs.coerceAtLeast(1L) * scale).toLong()
            .coerceIn(start + 1, durationMs)
        return start to end
    }

    private suspend fun applyStatus(
        scope: AiAccountScope,
        status: AiJobStatus,
        expectedSource: AiSourceIdentity?,
        expectedJobId: String?,
    ): AiCallResult<AiJobSnapshot> {
        if (expectedJobId != null && status.jobId != expectedJobId) {
            return AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
        }
        return snapshotMutex.withLock {
            val existing = snapshotStore.load(scope, status.jobId)
            when (
                val applied = AiJobSnapshotRules.applyStatus(
                    existing = existing,
                    status = status,
                    expectedSource = expectedSource,
                    nowMs = clock(),
                )
            ) {
                is AiStatusApplyResult.Accepted -> {
                    snapshotStore.save(scope, applied.snapshot)
                    AiCallResult.Success(applied.snapshot)
                }
                is AiStatusApplyResult.Stale -> AiCallResult.Success(applied.snapshot)
                is AiStatusApplyResult.Rejected ->
                    AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
            }
        }
    }

    private suspend fun activeContext(): AiCallResult<AuthContext> = stateMutex.withLock {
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
                        sessionEpoch++
                        credentialStore.clear()
                        AiCallResult.Failure(AiFailure.NotAuthenticated)
                    }
                    else -> AiCallResult.Success(
                        AuthContext(state.scope, token, sessionEpoch, capabilitiesState.value),
                    )
                }
            }
        }
    }

    private suspend fun isSessionCurrent(auth: AuthContext): Boolean = stateMutex.withLock {
        isSessionCurrentLocked(auth)
    }

    private fun isSessionCurrentLocked(auth: AuthContext): Boolean {
        val state = sessionState.value
        return sessionEpoch == auth.epoch &&
            state is AiSessionState.Active &&
            state.scope == auth.scope &&
            activeToken == auth.token
    }

    private suspend fun isLoginAttemptCurrent(attempt: Long): Boolean =
        stateMutex.withLock { authActionSeq == attempt }

    private suspend fun <T> authorizedCall(
        block: suspend (AuthContext) -> AiCallResult<T>,
    ): AiCallResult<T> {
        val auth = when (val active = activeContext()) {
            is AiCallResult.Failure -> return active
            is AiCallResult.Success -> active.value
        }
        val result = block(auth)
        val current = isSessionCurrent(auth)
        if (result is AiCallResult.Failure) {
            val failure = result.failure
            if (failure is AiFailure.Api && failure.status == 401) {
                if (!current) return AiCallResult.Failure(AiFailure.SessionChanged)
                expireCurrent(auth)
                return result
            }
            return if (current) result else AiCallResult.Failure(AiFailure.SessionChanged)
        }
        return if (current) result else AiCallResult.Failure(AiFailure.SessionChanged)
    }

    private suspend fun expireCurrent(auth: AuthContext) {
        stateMutex.withLock {
            if (isSessionCurrentLocked(auth)) {
                val state = sessionState.value
                if (state is AiSessionState.Active) {
                    activeToken = null
                    sessionState.value = AiSessionState.Expired(state.scope, state.expiresAtMs)
                    capabilitiesState.value = AiCapabilitiesState.Disabled
                    sessionEpoch++
                    credentialStore.clear()
                }
            }
        }
    }

    private suspend fun prepareOperation(
        scope: AiAccountScope,
        operationId: String,
        kind: AiOperationKind,
        requestSnapshot: String,
    ): AiCallResult<AiOperationTicket> = operationMutex.withLock {
        try {
            AiCallResult.Success(operations.prepare(scope, operationId, kind, requestSnapshot))
        } catch (error: IOException) {
            AiCallResult.Failure(AiFailure.LocalStorage("幂等记录写入失败"))
        }
    }

    private suspend fun <T, R> executeMutation(
        auth: AuthContext,
        ticket: AiOperationTicket,
        call: suspend () -> AiCallResult<T>,
        onSuccess: suspend (T) -> MutationOutcome<R>,
    ): AiCallResult<R> {
        var sent = false
        var recorded = false
        try {
            if (!isSessionCurrent(auth)) return AiCallResult.Failure(AiFailure.SessionChanged)
            val dispatchFailure = markDispatched(auth.scope, ticket)
            if (dispatchFailure != null) return AiCallResult.Failure(dispatchFailure)
            if (!isSessionCurrent(auth)) {
                operations.abandon(auth.scope, ticket, uncertain = false)
                return AiCallResult.Failure(AiFailure.SessionChanged)
            }
            sent = true
            val result = call()
            if (result is AiCallResult.Failure) {
                val recordedFailure = recordOperationFailure(auth.scope, ticket, result.failure)
                recorded = true
                return AiCallResult.Failure(recordedFailure ?: result.failure)
            }
            val outcome = onSuccess((result as AiCallResult.Success).value)
            recorded = outcome.recorded
            return outcome.result
        } finally {
            if (!recorded) operations.abandon(auth.scope, ticket, uncertain = sent)
        }
    }

    private suspend fun markDispatched(
        scope: AiAccountScope,
        ticket: AiOperationTicket,
    ): AiFailure? = operationMutex.withLock {
        try {
            operations.dispatched(scope, ticket)
            null
        } catch (error: IOException) {
            AiFailure.LocalStorage("幂等记录写入失败")
        }
    }

    private suspend fun recordOperationFailure(
        scope: AiAccountScope,
        ticket: AiOperationTicket,
        failure: AiFailure,
    ): AiFailure? = operationMutex.withLock {
        try {
            operations.failed(scope, ticket, failure)
            null
        } catch (error: IOException) {
            AiFailure.LocalStorage("幂等记录更新失败")
        }
    }

    private suspend fun markOperationSucceeded(
        scope: AiAccountScope,
        ticket: AiOperationTicket,
        jobId: String?,
    ): AiFailure? = operationMutex.withLock {
        try {
            operations.succeeded(scope, ticket, jobId)
            null
        } catch (error: IOException) {
            AiFailure.LocalStorage("幂等记录写入失败")
        }
    }

    private suspend fun latestTrustedStatus(
        scope: AiAccountScope,
        jobId: String,
        fallback: AiJobStatus,
    ): AiJobStatus = snapshotMutex.withLock {
        snapshotStore.load(scope, jobId)?.status ?: fallback
    }

    private fun fakeError(code: String, message: String, retryable: Boolean): AiErrorInfo =
        AiErrorInfo(code = code, message = message, retryable = retryable, requestId = "fake_request")

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun fromJson(
            json: String,
            credentials: Map<String, String> = mapOf("demo" to "example"),
            initialCapabilities: AiCapabilities? = null,
            sourceRegistry: FakeAiSourceRegistry = FakeAiSourceRegistry(),
        ): FakeAiRepository {
            val examples = Phase11Examples.parse(json)
            return FakeAiRepository(
                examples = examples,
                credentials = credentials,
                initialCapabilities = initialCapabilities ?: examples.capabilities,
                sourceRegistry = sourceRegistry,
            )
        }
    }
}
