package com.pockt48.lrc_to_cc_video.domain.model

/** 声明查询 × 验证证据合成后的最终状态（五态）。 */
internal enum class CapabilityState { Available, Unverified, Unsupported, NotQueried, QueryFailed }
