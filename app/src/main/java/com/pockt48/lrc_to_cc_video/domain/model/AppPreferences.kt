package com.pockt48.lrc_to_cc_video.domain.model

internal enum class Appearance { System, Light, Dark }

internal data class ProjectDefaults(
    val size: VideoFrameSize = VideoSize.LANDSCAPE_LARGE,
    val background: Int = VideoStyle.BLACK,
    val text: DanmuTextStyle = DanmuTextStyle(),
    val row: Int = 34,
    val visible: Int = 4,
    val animationMs: Int = 250,
) {
    val nickname get() = text.nicknameColor
    val bodyColor get() = text.messageColor
    val font get() = text.fontSizePx
    val typeface get() = text.family

    fun newStyle() = VideoStyle(
        size = size, background = background, text = text,
        row = row, visible = visible, animationMs = animationMs,
    )

    companion object {
        fun fromLegacy(style: VideoStyle) = ProjectDefaults(
            size = style.size, background = style.background, text = style.text,
            row = style.row, visible = style.visible, animationMs = style.animationMs,
        )
    }
}

internal data class AppPreferences(
    val appearance: Appearance = Appearance.Dark,
    val projectDefaults: ProjectDefaults? = null,
    val output: OutputPreferences = OutputPreferences(),
)

internal data class OutputPreferences(
    val frameRateFps: Int = VideoStyle.FPS,
    val folder: String = DefaultFolder,
) {
    init {
        require(frameRateFps in FrameRates)
        require(isValidFolder(folder))
    }

    companion object {
        val FrameRates = listOf(24, 25, VideoStyle.FPS)
        const val DefaultFolder = "直播弹幕"

        fun isValidFolder(name: String): Boolean =
            name.length in 1..40 && name == name.trim() && !name.startsWith('.') && !name.endsWith('.') &&
                name.none { it.isISOControl() || it in "/\\:*?\"<>|" }
    }
}
