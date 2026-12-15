package com.pockt48.lrc_to_cc_video.domain.model

/** 验证环境指纹：判断一条 VERIFIED 记录是否仍在当前设备环境有效。 */
internal data class DeviceEnvironmentFingerprint(
    val buildFingerprint: String?,
    val avcEncoders: List<EncoderIdentity>,
    val media3Version: String?,
    val pipelineVersion: Int,
)
