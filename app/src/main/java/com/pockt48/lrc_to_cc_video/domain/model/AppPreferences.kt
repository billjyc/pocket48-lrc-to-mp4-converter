package com.pockt48.lrc_to_cc_video.domain.model

internal enum class Appearance { System, Light, Dark }

internal data class ProjectDefaults(
    val size: VideoFrameSize = VideoSize.MEDIUM,
    val background: Int = VideoStyle.GREEN,
    val nickname: Int = VideoStyle.DEFAULT_NICKNAME,
    val font: Int = 26,
) {
    fun newStyle() = VideoStyle(size = size, background = background, nickname = nickname, font = font)
}

internal data class AppPreferences(
    val appearance: Appearance = Appearance.Dark,
    val projectDefaults: ProjectDefaults? = null,
)
