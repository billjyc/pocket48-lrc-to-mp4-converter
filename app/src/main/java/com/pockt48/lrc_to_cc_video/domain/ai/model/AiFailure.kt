package com.pockt48.lrc_to_cc_video.domain.ai.model

internal sealed interface AiCallResult<out T> {
    data class Success<T>(val value: T) : AiCallResult<T>
    data class Failure(val failure: AiFailure) : AiCallResult<Nothing>
}

/**
 * AI 调用失败模型。保留服务端错误码、HTTP 状态和 request_id，便于按 code 分支与排查。
 */
internal sealed interface AiFailure {
    /** 服务端返回了可解析的 Failure 错误体。 */
    data class Api(
        val status: Int,
        val error: AiErrorInfo,
    ) : AiFailure

    /** 网络、超时或取消之外的 I/O 失败；消息不含令牌、签名 URL 或请求内容。 */
    data class Network(
        val message: String,
        val cause: Throwable? = null,
    ) : AiFailure

    /** 响应不是合法契约数据，或服务端 2xx 状态与接口定义不一致。 */
    data class InvalidResponse(
        val message: String,
        val httpStatus: Int? = null,
    ) : AiFailure

    /** 本地请求参数不满足 OpenAPI 约束，未发起网络请求。 */
    data class InvalidRequest(val message: String) : AiFailure

    /** 未登录、已过期或本地无法提供有效凭据。 */
    data object NotAuthenticated : AiFailure

    /** 当前 capabilities 不允许该操作。 */
    data class CapabilityDisabled(val capability: String) : AiFailure

    /** 挂起操作完成前会话已切换/失效，旧会话结果不得交付给当前界面。 */
    data object SessionChanged : AiFailure

    /** 本地快照或幂等日志读写失败。 */
    data class LocalStorage(val message: String) : AiFailure
}

internal inline fun <T, R> AiCallResult<T>.map(transform: (T) -> R): AiCallResult<R> = when (this) {
    is AiCallResult.Success -> AiCallResult.Success(transform(value))
    is AiCallResult.Failure -> this
}

internal fun <T> AiCallResult<T>.valueOrNull(): T? = (this as? AiCallResult.Success)?.value

internal fun <T> AiCallResult<T>.failureOrNull(): AiFailure? = (this as? AiCallResult.Failure)?.failure

/** 服务端错误码常量，与 Phase 11 Android 接入指南的错误分支对应。 */
internal object AiErrorCodes {
    const val AuthenticationRequired = "authentication_required"
    const val InvalidCredentials = "invalid_credentials"
    const val IdempotencyConflict = "idempotency_conflict"
    const val ResultNotReady = "result_not_ready"
    const val VersionConflict = "version_conflict"
    const val NotRetryable = "not_retryable"
    const val TerminalState = "terminal_state"
    const val UploadExpired = "upload_expired"
    const val ReuploadRequired = "reupload_required"
    const val EvidenceExpired = "evidence_expired"
    const val HighlightOutcomeUnknown = "highlight_outcome_unknown"
    const val RemoteMayBill = "remote_may_bill"
    const val RateLimited = "rate_limited"
    const val LoginLocked = "login_locked"
    const val OneJobLimitReached = "one_job_limit_reached"
    const val AuthorizationExpired = "authorization_expired"
    const val AuthorizationRevoked = "authorization_revoked"
    const val AuthorizationScopeMismatch = "authorization_scope_mismatch"
    const val AuthorizationGateUnavailable = "authorization_gate_unavailable"
    const val RestoreSafetyGate = "restore_safety_gate"
    const val UnsupportedFeature = "unsupported_feature"
    const val ReviewConflict = "review_conflict"
    const val ResultVersionConflict = "result_version_conflict"
    const val HighlightNotFound = "highlight_not_found"
    const val InvalidRange = "invalid_range"
}
