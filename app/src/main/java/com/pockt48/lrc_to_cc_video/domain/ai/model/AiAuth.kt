package com.pockt48.lrc_to_cc_video.domain.ai.model

internal data class AiLoginRequest(
    val username: String,
    val password: String,
)

/** `POST /auth/login` 的 200 响应；access_token 不进入日志或界面状态。 */
internal data class AiAccessToken(
    val accessToken: String,
    val tokenType: String,
    val expiresAtMs: Long,
)

internal data class StoredAiCredentials(
    val scope: AiAccountScope,
    val accessToken: String,
    val expiresAtMs: Long,
)

internal sealed interface AiSessionState {
    data object LoggedOut : AiSessionState

    data class Active(
        val scope: AiAccountScope,
        val expiresAtMs: Long,
    ) : AiSessionState

    /** 本地到期或服务端返回 401；保留账号范围，便于同账号重新登录后恢复待处理操作。 */
    data class Expired(
        val scope: AiAccountScope,
        val expiresAtMs: Long,
    ) : AiSessionState

    val scopeOrNull: AiAccountScope?
        get() = when (this) {
            LoggedOut -> null
            is Active -> scope
            is Expired -> scope
        }
}
