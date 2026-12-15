package com.pockt48.lrc_to_cc_video.domain.model

/** 标准输出预设（冻结契约）。 */
internal object OutputPresets {
    val RESOLUTIONS = listOf(
        ResolutionPreset(854, 480, "480p"),
        ResolutionPreset(1280, 720, "720p"),
        ResolutionPreset(1920, 1080, "1080p"),
    )
    val FRAME_RATES = listOf(24, 25, 30, 50, 60)
}
