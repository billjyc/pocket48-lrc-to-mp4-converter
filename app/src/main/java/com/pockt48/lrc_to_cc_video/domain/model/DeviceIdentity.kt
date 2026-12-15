package com.pockt48.lrc_to_cc_video.domain.model

/** 设备身份：稳定标识，用于验证记录归属。 */
internal data class DeviceIdentity(
    val manufacturer: String,
    val model: String,
    val androidApi: Int,
)
