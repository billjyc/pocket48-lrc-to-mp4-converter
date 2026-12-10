package com.pockt48.lrc_to_cc_video.domain.model

internal enum class CommentFont { SansSerif, Serif, Monospace }

internal data class TextFormat(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
) {
    companion object {
        val NicknameDefault = TextFormat(bold = true)
    }
}

internal data class DanmuTextStyle(
    val fontSizePx: Int = 26,
    val family: CommentFont = CommentFont.SansSerif,
    val nicknameColor: Int = VideoStyle.DEFAULT_NICKNAME,
    val messageColor: Int = VideoStyle.DEFAULT_BODY_COLOR,
    val nicknameFormat: TextFormat = TextFormat.NicknameDefault,
    val messageFormat: TextFormat = TextFormat(),
) {
    companion object {
        val FontSizeRange = 18..40
    }
}
