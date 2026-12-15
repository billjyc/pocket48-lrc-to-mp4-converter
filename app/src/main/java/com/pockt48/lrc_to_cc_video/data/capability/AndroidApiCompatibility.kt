package com.pockt48.lrc_to_cc_video.data.capability

/**
 * Android API 兼容判定（纯 Kotlin，可 JVM 测试）。
 * `MediaCodecInfo.isHardwareAccelerated` 自 API 29（Android 10）起可用；
 * minSdk=28 设备无法可靠判定硬件属性时按环境不完整处理，不猜测，不复用 VERIFIED。
 */
internal object AndroidApiCompatibility {
    const val FIRST_API_WITH_HARDWARE_ACCELERATION_FLAG = 29

    fun canDetermineHardwareAcceleration(androidApi: Int): Boolean =
        androidApi >= FIRST_API_WITH_HARDWARE_ACCELERATION_FLAG
}
