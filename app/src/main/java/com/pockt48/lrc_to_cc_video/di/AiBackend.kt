package com.pockt48.lrc_to_cc_video.di

/** AI 依赖装配后端：Release 固定 Production，只有 Debug 且显式开关为 true 才允许 Fake。 */
internal enum class AiBackend { Fake, Production }

internal fun aiBackendFor(useFake: Boolean): AiBackend =
    if (useFake) AiBackend.Fake else AiBackend.Production
