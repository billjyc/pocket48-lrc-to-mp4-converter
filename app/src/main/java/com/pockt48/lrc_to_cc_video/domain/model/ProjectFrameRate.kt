package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 项目级帧率统一规则（UX-03-04-D01/D02）。
 * 数据层合法值域为 [OutputPresets.FRAME_RATES]；与当前设备是否允许导出该 FPS 无关。
 */
internal object ProjectFrameRate {
    const val DEFAULT_FPS = 30

    fun isValid(fps: Int?): Boolean = fps != null && fps in OutputPresets.FRAME_RATES

    /**
     * 历史草稿 FPS 恢复优先级：
     * 1. 合法项目级 FPS；
     * 2. 可可靠恢复且合法的历史全局 FPS；
     * 3. 默认 30 FPS。
     */
    fun migrate(projectFps: Int?, legacyGlobalFps: Int?): Int = when {
        isValid(projectFps) -> projectFps!!
        isValid(legacyGlobalFps) -> legacyGlobalFps!!
        else -> DEFAULT_FPS
    }
}
