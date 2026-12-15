package com.pockt48.lrc_to_cc_video.domain.model

/** 一次设备环境采集结果：设备身份与对应环境解析状态。 */
internal data class DeviceEnvironmentCollection(
    val device: DeviceIdentity,
    val resolution: EnvironmentResolution,
)
