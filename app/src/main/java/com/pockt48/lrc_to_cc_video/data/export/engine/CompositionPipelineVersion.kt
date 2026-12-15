package com.pockt48.lrc_to_cc_video.data.export.engine

/**
 * 合成管线版本（环境指纹 `pipelineVersion` 的明确维护来源）。
 * 合成/编码语义变更导致旧 VERIFIED 记录不再适用时，必须递增 [CURRENT] 并使旧缓存失效。
 */
internal object CompositionPipelineVersion {
    const val CURRENT = 1
}
