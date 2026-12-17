package com.pockt48.lrc_to_cc_video.domain.ai.model

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * AI 服务地址。只接受 HTTPS，规范化后去掉末尾斜杠，并剥离已包含的 `/api/mobile/v1`，
 * 避免客户端重复拼接移动 API 前缀。
 */
internal class AiServiceAddress private constructor(val baseUrl: String) {
    val mobileApiBaseUrl: String
        get() = "$baseUrl$MOBILE_API_SUFFIX"

    override fun equals(other: Any?): Boolean = other is AiServiceAddress && other.baseUrl == baseUrl

    override fun hashCode(): Int = baseUrl.hashCode()

    override fun toString(): String = "AiServiceAddress($baseUrl)"

    companion object {
        private const val MOBILE_API_SUFFIX = "/api/mobile/v1"

        fun parse(raw: String): AiServiceAddress? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val uri = try {
                URI(trimmed)
            } catch (error: URISyntaxException) {
                return null
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            if (uri.host.isNullOrBlank()) return null
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
            var path = uri.rawPath.orEmpty().trimEnd('/')
            if (path.isNotEmpty() && !path.startsWith("/")) return null
            if (path.endsWith(MOBILE_API_SUFFIX)) {
                path = path.removeSuffix(MOBILE_API_SUFFIX).trimEnd('/')
            }
            val port = if (uri.port == -1) "" else ":${uri.port}"
            val host = uri.host.lowercase(Locale.ROOT)
            return AiServiceAddress("https://$host$port$path")
        }
    }
}

/** 账号归一化键：服务端登录限流同样使用 `strip().casefold()` 语义。 */
internal fun normalizeAiAccount(username: String): String =
    username.trim().lowercase(Locale.ROOT)

/** 缓存与幂等日志的隔离范围：同一服务地址、同一账号。 */
internal data class AiAccountScope(
    val server: AiServiceAddress,
    val account: String,
) {
    init {
        require(account.isNotEmpty() && account == normalizeAiAccount(account))
    }

    companion object {
        fun of(server: AiServiceAddress, username: String): AiAccountScope =
            AiAccountScope(server, normalizeAiAccount(username))
    }
}
