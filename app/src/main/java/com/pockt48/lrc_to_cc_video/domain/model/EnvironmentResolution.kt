package com.pockt48.lrc_to_cc_video.domain.model

/** 设备环境采集结果。 */
internal sealed interface EnvironmentResolution {
    data object Pending : EnvironmentResolution
    data object Incomplete : EnvironmentResolution
    data class Ready(val fingerprint: DeviceEnvironmentFingerprint) : EnvironmentResolution
}
