package com.pockt48.lrc_to_cc_video.di

/**
 * AI 依赖装配后端：
 * - [Fake]：仅 Debug 调试构建启用离线 Fake，不发起真实网络/付费请求；
 * - [Production]：仅在独立门禁 `AI_PRODUCTION_ENABLED=true`（默认关闭）时允许真实 Repository 与上传协调器；
 * - [Disabled]：Release 默认状态，使用无网络的 Disabled 实现，普通创作不受影响。
 */
internal enum class AiBackend { Fake, Production, Disabled }

internal fun aiBackendFor(useFake: Boolean, productionEnabled: Boolean): AiBackend = when {
    useFake -> AiBackend.Fake
    productionEnabled -> AiBackend.Production
    else -> AiBackend.Disabled
}
