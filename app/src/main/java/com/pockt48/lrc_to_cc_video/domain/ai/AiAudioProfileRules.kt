package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities

/** 按服务端 capabilities 校验提取后的音频规格，不硬编码采样率、声道或大小上限。 */
internal object AiAudioProfileRules {
    fun supports(
        capabilities: AiCapabilities?,
        declare: AiAudioDeclare,
    ): Boolean {
        val caps = capabilities ?: return false
        return caps.profiles.any { profile ->
            profile.format == declare.format &&
                profile.mime == declare.mime &&
                profile.codec == declare.codec &&
                declare.sampleRateHz in profile.sampleRatesHz &&
                declare.channels in profile.channels &&
                declare.sizeBytes <= profile.maxBytes &&
                declare.durationMs <= profile.maxDurationMs
        }
    }

    fun rejectionMessage(
        capabilities: AiCapabilities?,
        declare: AiAudioDeclare,
    ): String? {
        if (capabilities == null || capabilities.profiles.isEmpty()) {
            return "当前服务未提供可用的音频规格"
        }
        return if (supports(capabilities, declare)) {
            null
        } else {
            "当前服务不支持该音频格式（${declare.sampleRateHz} Hz / ${declare.channels} 声道 / ${declare.sizeBytes} 字节 / ${declare.durationMs} ms）"
        }
    }
}
