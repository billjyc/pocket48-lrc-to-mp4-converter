package com.pockt48.lrc_to_cc_video.debug

/**
 * B-05 独立取证工具的发布门禁：编码器、容器或完整解码任一验证失败时不得调用真实相册发布，
 * 只保留诊断 JSON 并标记明确的失败阶段（Issue #23）。不改变生产导出 Coordinator 的门禁。
 */
internal object B05PublishGate {
    fun failureStage(
        encoderFailures: List<String>,
        containerPassed: Boolean,
        decodePassed: Boolean,
    ): String? = when {
        encoderFailures.isNotEmpty() -> "encoder-verify-failed"
        !containerPassed -> "container-verify-failed"
        !decodePassed -> "decode-verify-failed"
        else -> null
    }

    fun mayPublish(
        encoderFailures: List<String>,
        containerPassed: Boolean,
        decodePassed: Boolean,
    ): Boolean = failureStage(encoderFailures, containerPassed, decodePassed) == null
}
