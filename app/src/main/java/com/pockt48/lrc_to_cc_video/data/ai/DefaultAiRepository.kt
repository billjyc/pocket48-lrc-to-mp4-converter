package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi
import com.pockt48.lrc_to_cc_video.domain.ai.AiJobSnapshotRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultApplyResult
import com.pockt48.lrc_to_cc_video.domain.ai.AiStatusApplyResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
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
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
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
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * AI Repository 生产实现：组合业务 API、安全凭据、按账号隔离的本地快照与幂等日志。
 * OSS 客户端不在本类内使用，保持业务 API 与 OSS 直传隔离。
 *
 * 会话隔离：每次登录/退出/恢复/失效都会推进 [sessionEpoch]；挂起操作返回前核对代次
 * 与当前会话，旧会话的成功或失败不得覆盖新会话、清除新凭据或交付给新账号界面。
 * 已发送的请求仍可在原账号范围内记录快照与幂等结果，支持重新登录后恢复。
 */
internal class DefaultAiRepository(
    private val api: AiMobileApi,
    private val credentials: AiCredentialStore,
    private val snapshots: AiSnapshotStore,
    private val journal: AiOperationJournal,
    private val clock: () -> Long = System::currentTimeMillis,
    private val keyGenerator: () -> String = { UUID.randomUUID().toString() },
) : AiRepository {
    private val sessionState = MutableStateFlow<AiSessionState>(AiSessionState.LoggedOut)
    override val session: StateFlow<AiSessionState> = sessionState

    private val capabilitiesState = MutableStateFlow(AiCapabilitiesState.Disabled)
    override val capabilities: StateFlow<AiCapabilitiesState> = capabilitiesState

    private val authMutex = Mutex()
    private val snapshotMutex = Mutex()
    private val operationMutex = Mutex()
    private val operations = AiOperationRecorder(journal, clock, keyGenerator)
    private var activeToken: String? = null

    /** 会话代次：任何凭据/会话状态变更都会递增，用于拒绝迟到的旧会话结果。 */
    private var sessionEpoch: Long = 0L

    /** 认证动作序号：登录、退出、恢复启动时递增，较晚动作开始后旧挂起响应失效。 */
    private var authActionSeq: Long = 0L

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
        data class LocalFailure(val failure: AiFailure) : LoginCommit
        data class Committed(val context: AuthContext) : LoginCommit
    }

    private data class MutationOutcome<T>(
        val result: AiCallResult<T>,
        val recorded: Boolean,
    )

    override suspend fun restoreSession() {
        authMutex.withLock {
            authActionSeq++
            val stored = try {
                credentials.load()
            } catch (error: IOException) {
                null
            }
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            sessionEpoch++
            if (stored == null) return@withLock
            if (stored.expiresAtMs <= clock()) {
                sessionState.value = AiSessionState.Expired(stored.scope, stored.expiresAtMs)
                try {
                    credentials.clear()
                } catch (_: IOException) {
                    // 过期令牌已不参与本地会话；清理失败会在下次启动继续尝试。
                }
                return@withLock
            }
            activeToken = stored.accessToken
            sessionState.value = AiSessionState.Active(stored.scope, stored.expiresAtMs)
        }
        if (sessionState.value is AiSessionState.Active) {
            refreshCapabilities()
        }
    }

    override suspend fun login(
        server: AiServiceAddress,
        username: String,
        password: String,
    ): AiCallResult<AiSessionState.Active> {
        val normalized = normalizeAiAccount(username)
        if (normalized.isEmpty()) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("用户名不能为空"))
        }
        val request = AiLoginRequest(username, password)
        val encoded = encodeOrFailure { AiJsonCodec.encodeLogin(request) }
        if (encoded is AiCallResult.Failure) return encoded
        if ((encoded as AiCallResult.Success).value.toByteArray(Charsets.UTF_8).size > LOGIN_MAX_BYTES) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("登录请求超过 4 KiB"))
        }
        val attempt = authMutex.withLock {
            authActionSeq++
            authActionSeq
        }
        val result = api.login(server, request)
        if (!isLoginAttemptCurrent(attempt)) {
            return AiCallResult.Failure(AiFailure.SessionChanged)
        }
        val token = when (result) {
            is AiCallResult.Failure -> return result
            is AiCallResult.Success -> result.value
        }
        val scope = AiAccountScope(server, normalized)
        val stored = StoredAiCredentials(scope, token.accessToken, token.expiresAtMs)
        val commit = authMutex.withLock {
            if (authActionSeq != attempt) {
                LoginCommit.Stale
            } else {
                try {
                    credentials.save(stored)
                } catch (error: IOException) {
                    return@withLock LoginCommit.LocalFailure(AiFailure.LocalStorage("凭据保存失败"))
                }
                activeToken = token.accessToken
                capabilitiesState.value = AiCapabilitiesState.Disabled
                sessionState.value = AiSessionState.Active(scope, token.expiresAtMs)
                sessionEpoch++
                LoginCommit.Committed(
                    AuthContext(
                        scope = scope,
                        token = token.accessToken,
                        epoch = sessionEpoch,
                        capabilities = capabilitiesState.value,
                    ),
                )
            }
        }
        val auth = when (commit) {
            LoginCommit.Stale -> return AiCallResult.Failure(AiFailure.SessionChanged)
            is LoginCommit.LocalFailure -> return AiCallResult.Failure(commit.failure)
            is LoginCommit.Committed -> commit.context
        }
        val refreshed = refreshCapabilitiesFor(auth)
        if (refreshed is AiCallResult.Failure) {
            val failure = refreshed.failure
            if (failure is AiFailure.Api && failure.status == 401) return refreshed
            if (failure == AiFailure.SessionChanged) return AiCallResult.Failure(AiFailure.SessionChanged)
        }
        return authMutex.withLock {
            val state = sessionState.value
            if (isSessionCurrentLocked(auth) && state is AiSessionState.Active) {
                AiCallResult.Success(state)
            } else {
                AiCallResult.Failure(AiFailure.SessionChanged)
            }
        }
    }

    override suspend fun logout(): AiCallResult<Unit> {
        var captured: AuthContext? = null
        var logoutEpoch = 0L
        var localFailure: AiFailure? = null
        authMutex.withLock {
            authActionSeq++
            val state = sessionState.value
            val token = activeToken
            if (state is AiSessionState.Active && token != null) {
                captured = AuthContext(state.scope, token, sessionEpoch, capabilitiesState.value)
            }
            activeToken = null
            sessionState.value = AiSessionState.LoggedOut
            capabilitiesState.value = AiCapabilitiesState.Disabled
            sessionEpoch++
            logoutEpoch = sessionEpoch
            try {
                credentials.clear()
            } catch (error: IOException) {
                localFailure = AiFailure.LocalStorage("凭据清除失败")
            }
        }
        val auth = captured
        var remoteFailure: AiFailure? = null
        if (auth != null) {
            when (val result = api.logout(auth.scope.server, auth.token)) {
                is AiCallResult.Success -> Unit
                is AiCallResult.Failure -> remoteFailure = result.failure
            }
        }
        val sameEpoch = authMutex.withLock { sessionEpoch == logoutEpoch }
        if (!sameEpoch) return AiCallResult.Failure(AiFailure.SessionChanged)
        localFailure?.let { return AiCallResult.Failure(it) }
        remoteFailure?.let { return AiCallResult.Failure(it) }
        return AiCallResult.Success(Unit)
    }

    override suspend fun refreshCapabilities(): AiCallResult<AiCapabilities> {
        val auth = when (val result = activeContext()) {
            is AiCallResult.Failure -> return result
            is AiCallResult.Success -> result.value
        }
        return refreshCapabilitiesFor(auth)
    }

    private suspend fun refreshCapabilitiesFor(auth: AuthContext): AiCallResult<AiCapabilities> {
        return when (val result = api.capabilities(auth.scope.server, auth.token)) {
            is AiCallResult.Failure -> {
                val failure = result.failure
                val stillCurrent = authMutex.withLock {
                    if (!isSessionCurrentLocked(auth)) {
                        false
                    } else {
                        if (failure is AiFailure.Api && failure.status == 401) {
                            val state = sessionState.value
                            if (state is AiSessionState.Active) expireLocked(state)
                        } else {
                            capabilitiesState.value = AiCapabilitiesState.Disabled
                        }
                        true
                    }
                }
                if (stillCurrent) result else AiCallResult.Failure(AiFailure.SessionChanged)
            }
            is AiCallResult.Success -> {
                val applied = authMutex.withLock {
                    if (!isSessionCurrentLocked(auth)) {
                        false
                    } else {
                        capabilitiesState.value = AiCapabilitiesState(result.value)
                        true
                    }
                }
                if (applied) AiCallResult.Success(result.value) else AiCallResult.Failure(AiFailure.SessionChanged)
            }
        }
    }

    override suspend fun declareAudioUpload(
        operationId: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> {
        if (operationId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("操作标识为空"))
        return authorizedCall { auth ->
            val gate = auth.capabilities.gate
            if (!gate.canUpload) return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("upload"))
            val caps = auth.capabilities.capabilities
                ?: return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("upload"))
            val body = encodeOrFailure { AiJsonCodec.encodeDeclare(declare) }
            if (body is AiCallResult.Failure) return@authorizedCall body
            val snapshot = (body as AiCallResult.Success).value
            if (snapshot.toByteArray(Charsets.UTF_8).size > caps.maxJsonBytes) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("请求体超过 max_json_bytes"))
            }
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.UploadGrant, snapshot)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = {
                    api.declareAudioUpload(
                        server = auth.scope.server,
                        accessToken = auth.token,
                        idempotencyKey = operation.idempotencyKey,
                        declare = declare,
                    )
                },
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
            api.completeAudioUpload(auth.scope.server, auth.token, uploadId)
        }

    override suspend fun discardAudioUpload(uploadId: String): AiCallResult<Unit> =
        authorizedCall { auth -> api.discardAudioUpload(auth.scope.server, auth.token, uploadId) }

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
            if (request.danmaku is AiDanmaku.Inline) {
                if (!gate.canSubmitInlineDanmaku) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("inline_danmaku"))
                }
                if (request.danmaku.items.size > caps.maxInlineItems) {
                    return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("弹幕条目超过上限"))
                }
            }
            val body = encodeOrFailure { AiJsonCodec.encodeCreateJob(request) }
            if (body is AiCallResult.Failure) return@authorizedCall body
            val snapshot = (body as AiCallResult.Success).value
            if (snapshot.toByteArray(Charsets.UTF_8).size > caps.maxJsonBytes) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("请求体超过 max_json_bytes"))
            }
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.CreateJob, snapshot)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeMutation(
                auth = auth,
                ticket = operation,
                call = {
                    api.createAnalysisJob(
                        server = auth.scope.server,
                        accessToken = auth.token,
                        idempotencyKey = operation.idempotencyKey,
                        request = request,
                    )
                },
                onSuccess = { status ->
                    val applied = applyStatusToSnapshot(
                        scope = auth.scope,
                        status = status,
                        expectedSource = AiSourceIdentity.from(request.source),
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

    override suspend fun retryJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            if (!auth.capabilities.gate.canAnalyze) {
                return@authorizedCall AiCallResult.Failure(AiFailure.CapabilityDisabled("analysis"))
            }
            val ticket = prepareOperation(auth.scope, jobId, AiOperationKind.RetryJob, EMPTY_REQUEST_SNAPSHOT)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeJobOperation(auth, operation, expectedJobId = jobId) {
                api.retryJob(auth.scope.server, auth.token, jobId, operation.idempotencyKey)
            }
        }
    }

    override suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            val ticket = prepareOperation(auth.scope, jobId, AiOperationKind.CancelJob, EMPTY_REQUEST_SNAPSHOT)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeJobOperation(auth, operation, expectedJobId = jobId) {
                api.cancelJob(auth.scope.server, auth.token, jobId, operation.idempotencyKey)
            }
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
            val body = encodeOrFailure { AiJsonCodec.encodeReanalysis(request) }
            if (body is AiCallResult.Failure) return@authorizedCall body
            val snapshot = (body as AiCallResult.Success).value
            if (snapshot.toByteArray(Charsets.UTF_8).size > caps.maxJsonBytes) {
                return@authorizedCall AiCallResult.Failure(AiFailure.InvalidRequest("请求体超过 max_json_bytes"))
            }
            val ticket = prepareOperation(auth.scope, operationId, AiOperationKind.ReanalyzeHighlights, snapshot)
            if (ticket is AiCallResult.Failure) return@authorizedCall ticket
            val operation = (ticket as AiCallResult.Success).value
            executeJobOperation(auth, operation, expectedJobId = jobId) {
                api.reanalyzeHighlights(
                    server = auth.scope.server,
                    accessToken = auth.token,
                    jobId = jobId,
                    idempotencyKey = operation.idempotencyKey,
                    request = request,
                )
            }
        }
    }

    override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? {
        if (jobId.isBlank()) return null
        val request = authMutex.withLock {
            val state = sessionState.value
            val scope = state.scopeOrNull ?: return@withLock null
            SnapshotScope(scope, sessionEpoch)
        } ?: return null
        val snapshot = try {
            snapshots.load(request.scope, jobId)
        } catch (error: IOException) {
            null
        }
        val stillCurrent = authMutex.withLock {
            sessionEpoch == request.epoch && sessionState.value.scopeOrNull == request.scope
        }
        return if (stillCurrent) snapshot else null
    }

    override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth -> syncJobForSession(auth, jobId) }
    }

    override suspend fun lookupByLive(liveId: String): AiCallResult<AiLiveLookup> {
        if (!AiLiveLookupRules.isValidLiveId(liveId)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("直播 ID 非法"))
        }
        return authorizedCall { auth ->
            when (val response = api.lookupAnalysisByLive(auth.scope.server, auth.token, liveId)) {
                is AiCallResult.Failure -> response
                is AiCallResult.Success -> {
                    val lookup = response.value
                    if (lookup.liveId != liveId) {
                        return@authorizedCall AiCallResult.Failure(
                            AiFailure.InvalidResponse("直播 ID 不一致"),
                        )
                    }
                    if (lookup.status == AiLiveLookupStatus.NotFound) {
                        return@authorizedCall AiCallResult.Success(lookup)
                    }
                    val merged = mergeLookupSnapshot(auth.scope, lookup)
                    when (merged) {
                        is AiCallResult.Failure -> merged
                        is AiCallResult.Success -> AiCallResult.Success(
                            lookup.copy(snapshot = merged.value),
                        )
                    }
                }
            }
        }
    }

    override suspend fun captions(scope: AiAccountScope, jobId: String): AiCallResult<SpeechTrack> =
        authorizedCall { auth ->
            if (auth.scope != scope) AiCallResult.Failure(AiFailure.SessionChanged)
            else api.captions(auth.scope.server, auth.token, jobId)
        }

    override suspend fun highlightReviews(jobId: String): AiCallResult<AiCloudReviewSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        return authorizedCall { auth ->
            when (val result = api.highlightReviews(auth.scope.server, auth.token, jobId)) {
                is AiCallResult.Failure -> result
                is AiCallResult.Success -> {
                    if (result.value.jobId != jobId) {
                        AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
                    } else {
                        result
                    }
                }
            }
        }
    }

    override suspend fun updateHighlightReview(
        jobId: String,
        highlightId: String,
        requestId: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> {
        if (jobId.isBlank() || highlightId.isBlank()) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("任务或高光 ID 为空"))
        }
        if (!AiJsonCodec.isValidIdempotencyKey(requestId)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val encoded = encodeOrFailure { AiJsonCodec.encodeHighlightReviewUpdate(request) }
        if (encoded is AiCallResult.Failure) return encoded
        return authorizedCall { auth ->
            when (
                val result = api.updateHighlightReview(
                    server = auth.scope.server,
                    accessToken = auth.token,
                    jobId = jobId,
                    highlightId = highlightId,
                    idempotencyKey = requestId,
                    request = request,
                )
            ) {
                is AiCallResult.Failure -> result
                is AiCallResult.Success -> {
                    if (result.value.highlightId != highlightId) {
                        AiCallResult.Failure(AiFailure.InvalidResponse("高光 ID 不一致"))
                    } else {
                        result
                    }
                }
            }
        }
    }

    override suspend fun updateHighlightReviews(
        jobId: String,
        requestId: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        if (!AiJsonCodec.isValidIdempotencyKey(requestId)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        if (request.reviews.isEmpty() || request.reviews.size > 100) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("批量审核条目数量非法"))
        }
        if (request.reviews.map { it.highlightId }.toSet().size != request.reviews.size) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("批量审核 highlight_id 重复"))
        }
        val encoded = encodeOrFailure { AiJsonCodec.encodeHighlightReviewBatchUpdate(request) }
        if (encoded is AiCallResult.Failure) return encoded
        return authorizedCall { auth ->
            when (
                val result = api.updateHighlightReviews(
                    server = auth.scope.server,
                    accessToken = auth.token,
                    jobId = jobId,
                    idempotencyKey = requestId,
                    request = request,
                )
            ) {
                is AiCallResult.Failure -> result
                is AiCallResult.Success -> {
                    if (result.value.jobId != jobId) {
                        AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
                    } else {
                        result
                    }
                }
            }
        }
    }

    private suspend fun mergeLookupSnapshot(
        scope: AiAccountScope,
        lookup: AiLiveLookup,
    ): AiCallResult<AiJobSnapshot> {
        val jobId = lookup.jobId
            ?: return AiCallResult.Failure(AiFailure.InvalidResponse("缺少任务 ID"))
        val jobState = lookup.jobStatus
            ?: return AiCallResult.Failure(AiFailure.InvalidResponse("缺少任务状态"))
        val revision = lookup.revision
            ?: return AiCallResult.Failure(AiFailure.InvalidResponse("缺少 revision"))
        val resultVersion = lookup.resultVersion
            ?: return AiCallResult.Failure(AiFailure.InvalidResponse("缺少 result_version"))
        val modules = lookup.modules
            ?: return AiCallResult.Failure(AiFailure.InvalidResponse("缺少模块状态"))
        val status = AiJobStatus(
            schemaVersion = 1,
            jobId = jobId,
            status = jobState,
            revision = revision,
            resultVersion = resultVersion,
            progress = null,
            modules = modules,
            warnings = lookup.warnings,
            error = lookup.error,
        )
        val outcome = try {
            snapshotMutex.withLock {
                val existing = snapshots.load(scope, jobId)
                val expectedSource = existing?.source ?: lookup.result?.let(AiSourceIdentity::from)
                val afterStatus = when (
                    val applied = AiJobSnapshotRules.applyStatus(
                        existing = existing,
                        status = status,
                        expectedSource = expectedSource,
                        nowMs = clock(),
                    )
                ) {
                    is AiStatusApplyResult.Rejected -> return@withLock LookupMerge.Rejected(applied.reason)
                    is AiStatusApplyResult.Stale -> applied.snapshot
                    is AiStatusApplyResult.Accepted -> applied.snapshot
                }
                var merged = afterStatus
                if (lookup.result != null) {
                    when (val applied = AiJobSnapshotRules.applyResult(merged, lookup.result, clock())) {
                        is AiResultApplyResult.Rejected -> return@withLock LookupMerge.Rejected(applied.reason)
                        is AiResultApplyResult.Stale -> merged = applied.snapshot
                        is AiResultApplyResult.Accepted -> merged = applied.snapshot
                    }
                }
                snapshots.save(scope, merged)
                LookupMerge.Accepted(merged)
            }
        } catch (error: IOException) {
            return AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
        }
        return when (outcome) {
            is LookupMerge.Accepted -> AiCallResult.Success(outcome.snapshot)
            is LookupMerge.Rejected -> AiCallResult.Failure(AiFailure.InvalidResponse(outcome.reason))
        }
    }

    private sealed interface LookupMerge {
        data class Accepted(val snapshot: AiJobSnapshot) : LookupMerge
        data class Rejected(val reason: String) : LookupMerge
    }

    private suspend fun syncJobForSession(
        auth: AuthContext,
        jobId: String,
    ): AiCallResult<AiJobSnapshot> {
        var round = 0
        while (round < MAX_SYNC_ROUNDS) {
            round++
            if (!isSessionCurrent(auth)) return AiCallResult.Failure(AiFailure.SessionChanged)
            val statusResult = api.jobStatus(auth.scope.server, auth.token, jobId)
            if (statusResult is AiCallResult.Failure) return statusResult
            val status = (statusResult as AiCallResult.Success).value
            if (status.jobId != jobId) {
                return AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
            }
            val statusOutcome = try {
                snapshotMutex.withLock {
                    val existing = snapshots.load(auth.scope, jobId)
                    val applied = AiJobSnapshotRules.applyStatus(
                        existing = existing,
                        status = status,
                        expectedSource = existing?.source,
                        nowMs = clock(),
                    )
                    if (applied is AiStatusApplyResult.Accepted) {
                        snapshots.save(auth.scope, applied.snapshot)
                    }
                    applied
                }
            } catch (error: IOException) {
                return AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
            }
            var latest = when (val applied = statusOutcome) {
                is AiStatusApplyResult.Rejected ->
                    return AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
                is AiStatusApplyResult.Stale -> return AiCallResult.Success(applied.snapshot)
                is AiStatusApplyResult.Accepted -> applied.snapshot
            }
            if (!AiJobSnapshotRules.needsResultFetch(latest)) {
                return AiCallResult.Success(latest)
            }
            if (!isSessionCurrent(auth)) return AiCallResult.Failure(AiFailure.SessionChanged)
            val resultResult = api.jobResult(auth.scope.server, auth.token, jobId)
            if (resultResult is AiCallResult.Failure) {
                val failure = resultResult.failure
                try {
                    snapshotMutex.withLock {
                        val stored = snapshots.load(auth.scope, jobId)
                        if (stored != null && AiJobSnapshotRules.needsResultFetch(stored)) {
                            snapshots.save(auth.scope, AiJobSnapshotRules.markResultPending(stored, clock()))
                        }
                    }
                } catch (error: IOException) {
                    return AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
                }
                return AiCallResult.Failure(failure)
            }
            val result = (resultResult as AiCallResult.Success).value
            val resultOutcome = try {
                snapshotMutex.withLock {
                    val stored = snapshots.load(auth.scope, jobId) ?: latest
                    val applied = AiJobSnapshotRules.applyResult(stored, result, clock())
                    if (applied is AiResultApplyResult.Accepted) {
                        snapshots.save(auth.scope, applied.snapshot)
                    }
                    applied
                }
            } catch (error: IOException) {
                return AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
            }
            when (val applied = resultOutcome) {
                is AiResultApplyResult.Rejected -> {
                    try {
                        snapshotMutex.withLock {
                            val stored = snapshots.load(auth.scope, jobId)
                            if (stored != null) {
                                snapshots.save(auth.scope, AiJobSnapshotRules.markResultPending(stored, clock()))
                            }
                        }
                    } catch (error: IOException) {
                        return AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
                    }
                    return AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
                }
                is AiResultApplyResult.Stale -> latest = applied.snapshot
                is AiResultApplyResult.Accepted -> latest = applied.snapshot
            }
            if (!AiJobSnapshotRules.isResultConsistentWithStatus(latest)) {
                if (round >= MAX_SYNC_ROUNDS) return AiCallResult.Success(latest)
                continue
            }
            return AiCallResult.Success(latest)
        }
        return AiCallResult.Failure(AiFailure.InvalidResponse("任务状态同步未收敛"))
    }

    private suspend fun activeContext(): AiCallResult<AuthContext> = authMutex.withLock {
        when (val state = sessionState.value) {
            AiSessionState.LoggedOut, is AiSessionState.Expired ->
                AiCallResult.Failure(AiFailure.NotAuthenticated)
            is AiSessionState.Active -> {
                val token = activeToken
                when {
                    token == null -> {
                        expireLocked(state)
                        AiCallResult.Failure(AiFailure.NotAuthenticated)
                    }
                    state.expiresAtMs <= clock() -> {
                        expireLocked(state)
                        AiCallResult.Failure(AiFailure.NotAuthenticated)
                    }
                    else -> AiCallResult.Success(
                        AuthContext(
                            scope = state.scope,
                            token = token,
                            epoch = sessionEpoch,
                            capabilities = capabilitiesState.value,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun expireLocked(state: AiSessionState.Active) {
        activeToken = null
        sessionState.value = AiSessionState.Expired(state.scope, state.expiresAtMs)
        capabilitiesState.value = AiCapabilitiesState.Disabled
        sessionEpoch++
        try {
            credentials.clear()
        } catch (_: IOException) {
            // 本地会话已失效，过期令牌不再可用；凭据文件清理留待下次启动处理。
        }
    }

    private suspend fun handleUnauthorized(auth: AuthContext): Boolean = authMutex.withLock {
        if (isSessionCurrentLocked(auth)) {
            val state = sessionState.value
            if (state is AiSessionState.Active) {
                expireLocked(state)
                return@withLock true
            }
        }
        false
    }

    private suspend fun isSessionCurrent(auth: AuthContext): Boolean =
        authMutex.withLock { isSessionCurrentLocked(auth) }

    private fun isSessionCurrentLocked(auth: AuthContext): Boolean {
        val state = sessionState.value
        return sessionEpoch == auth.epoch &&
            state is AiSessionState.Active &&
            state.scope == auth.scope &&
            activeToken == auth.token
    }

    private suspend fun isLoginAttemptCurrent(attempt: Long): Boolean =
        authMutex.withLock { authActionSeq == attempt }

    private suspend fun <T> authorizedCall(
        block: suspend (AuthContext) -> AiCallResult<T>,
    ): AiCallResult<T> {
        val auth = when (val context = activeContext()) {
            is AiCallResult.Failure -> return context
            is AiCallResult.Success -> context.value
        }
        val result = block(auth)
        val current = isSessionCurrent(auth)
        if (result is AiCallResult.Failure) {
            val failure = result.failure
            if (failure is AiFailure.Api && failure.status == 401) {
                if (!current) return AiCallResult.Failure(AiFailure.SessionChanged)
                return if (handleUnauthorized(auth)) result else AiCallResult.Failure(AiFailure.SessionChanged)
            }
            return if (current) result else AiCallResult.Failure(AiFailure.SessionChanged)
        }
        return if (current) result else AiCallResult.Failure(AiFailure.SessionChanged)
    }

    /**
     * 在幂等日志准备完成后、请求实际发送前复核会话代次；取消或异常路径释放预备记录。
     * 已发送的请求即使会话切换，也允许在原账号范围完成日志与快照记录，随后由外层返回 SessionChanged。
     */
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

    private suspend fun executeJobOperation(
        auth: AuthContext,
        ticket: AiOperationTicket,
        expectedJobId: String?,
        call: suspend () -> AiCallResult<AiJobStatus>,
    ): AiCallResult<AiJobStatus> = executeMutation(
        auth = auth,
        ticket = ticket,
        call = call,
        onSuccess = { status ->
            if (expectedJobId != null && status.jobId != expectedJobId) {
                MutationOutcome(AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致")), recorded = false)
            } else {
                val applied = applyStatusToSnapshot(
                    scope = auth.scope,
                    status = status,
                    expectedSource = null,
                    expectedJobId = expectedJobId,
                )
                if (applied is AiCallResult.Failure) {
                    MutationOutcome(applied, recorded = false)
                } else {
                    val merged = (applied as AiCallResult.Success).value
                    val recordFailure = markOperationSucceeded(auth.scope, ticket, merged.jobId)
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
            }
        },
    )

    /**
     * 幂等日志写入完成后重新读取快照状态：期间并发同步可能已把同一任务推进到更高 revision，
     * 返回前必须取最新可信状态，避免旧响应或中途合并结果导致调用方 revision 回退。
     */
    private suspend fun latestTrustedStatus(
        scope: AiAccountScope,
        jobId: String,
        fallback: AiJobStatus,
    ): AiJobStatus = try {
        snapshotMutex.withLock { snapshots.load(scope, jobId)?.status ?: fallback }
    } catch (error: IOException) {
        fallback
    }

    /** 合并状态并返回最新可信快照；Stale 旧响应不覆盖且不把旧状态当作当前状态返回。 */
    private suspend fun applyStatusToSnapshot(
        scope: AiAccountScope,
        status: AiJobStatus,
        expectedSource: AiSourceIdentity?,
        expectedJobId: String?,
    ): AiCallResult<AiJobSnapshot> {
        if (expectedJobId != null && status.jobId != expectedJobId) {
            return AiCallResult.Failure(AiFailure.InvalidResponse("任务 ID 不一致"))
        }
        return try {
            snapshotMutex.withLock {
                val existing = snapshots.load(scope, status.jobId)
                when (
                    val applied = AiJobSnapshotRules.applyStatus(
                        existing = existing,
                        status = status,
                        expectedSource = expectedSource,
                        nowMs = clock(),
                    )
                ) {
                    is AiStatusApplyResult.Accepted -> {
                        snapshots.save(scope, applied.snapshot)
                        AiCallResult.Success(applied.snapshot)
                    }
                    is AiStatusApplyResult.Stale -> AiCallResult.Success(applied.snapshot)
                    is AiStatusApplyResult.Rejected ->
                        AiCallResult.Failure(AiFailure.InvalidResponse(applied.reason))
                }
            }
        } catch (error: IOException) {
            AiCallResult.Failure(AiFailure.LocalStorage("任务快照写入失败"))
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

    private fun encodeOrFailure(encode: () -> String): AiCallResult<String> = try {
        AiCallResult.Success(encode())
    } catch (error: AiContractException) {
        AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "请求参数非法"))
    }

    private companion object {
        const val LOGIN_MAX_BYTES = 4096
        const val MAX_SYNC_ROUNDS = 3
        const val EMPTY_REQUEST_SNAPSHOT = ""
    }
}
