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
        require(isValidDestination(folder))
    }

    val galleryPath get() = galleryPath(folder)

    companion object {
        val FrameRates = listOf(24, 25, VideoStyle.FPS)
        const val DefaultFolder = "直播弹幕"

        // 旧版本持久化单个 Movies 子目录名。选择根目录时用末尾斜线与同名旧子目录区分。
        fun galleryPath(folder: String): String {
            require(isValidDestination(folder))
            return if ('/' in folder) folder.removeSuffix("/") else "Movies/$folder"
        }

        fun selectedFolder(documentId: String): String? {
            if (!documentId.startsWith("primary:")) return null
            val path = documentId.removePrefix("primary:").removeSuffix("/")
            if (path.endsWith('/')) return null
            val value = if ('/' in path) path else "$path/"
            return value.takeIf(::isValidDestination)
        }

        fun isValidDestination(value: String): Boolean {
            if ('/' !in value) return isValidFolder(value)
            if (!value.startsWith("Movies/") && !value.startsWith("DCIM/")) return false
            val path = value.substringAfter('/')
            return path.isEmpty() || path.split('/').all { it.toByteArray().size <= 255 && validSegment(it) }
        }

        fun isValidFolder(name: String) = name.length <= 40 && validSegment(name)

        private fun validSegment(name: String): Boolean =
            name.isNotEmpty() && name == name.trim() && !name.startsWith('.') && !name.endsWith('.') &&
                name.none { it.isISOControl() || it in "/\\:*?\"<>|" }
    }
}
