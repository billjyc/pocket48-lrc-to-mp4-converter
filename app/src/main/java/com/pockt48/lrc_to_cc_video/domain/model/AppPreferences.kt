package com.pockt48.lrc_to_cc_video.domain.model

internal enum class Appearance { System, Light, Dark }

internal data class ProjectDefaults(
    val size: VideoFrameSize = VideoSize.MEDIUM,
    val background: Int = VideoStyle.GREEN,
    val nickname: Int = VideoStyle.DEFAULT_NICKNAME,
    val font: Int = 26,
    val bodyColor: Int = VideoStyle.DEFAULT_BODY_COLOR,
    val typeface: CommentFont = CommentFont.SansSerif,
    val row: Int = 68,
    val visible: Int = 6,
    val animationMs: Int = 250,
) {
    fun newStyle() = VideoStyle(size = size, background = background, nickname = nickname, font = font,
        bodyColor = bodyColor, typeface = typeface, row = row, visible = visible, animationMs = animationMs)

    fun withTextStyle(style: VideoStyle) = copy(
        nickname = style.nickname, bodyColor = style.bodyColor, font = style.font,
        typeface = style.typeface, row = style.row, visible = style.visible, animationMs = style.animationMs,
    )
}

internal data class AppPreferences(
    val appearance: Appearance = Appearance.Dark,
    val projectDefaults: ProjectDefaults? = null,
)
