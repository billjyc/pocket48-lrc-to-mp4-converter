package com.pockt48.lrc_to_cc_video.domain.model

internal enum class VideoAspect(val label: String) {
    WideComments("8:3"),
    Landscape("16:9"),
    Portrait("9:16"),
    PortraitClassic("3:4"),
    LandscapeClassic("4:3"),
    Square("1:1");

    val sizes get() = VideoSize.entries.filter { it.aspect == this }
}

internal enum class VideoSize(val width: Int, val height: Int, val aspect: VideoAspect = VideoAspect.WideComments) {
    SMALL(960, 360),
    MEDIUM(1280, 480),
    LARGE(1920, 720),
    LANDSCAPE_SMALL(960, 540, VideoAspect.Landscape),
    LANDSCAPE_MEDIUM(1280, 720, VideoAspect.Landscape),
    LANDSCAPE_LARGE(1920, 1080, VideoAspect.Landscape),
    PORTRAIT_SMALL(540, 960, VideoAspect.Portrait),
    PORTRAIT_MEDIUM(720, 1280, VideoAspect.Portrait),
    PORTRAIT_LARGE(1080, 1920, VideoAspect.Portrait),
    PORTRAIT_CLASSIC_SMALL(720, 960, VideoAspect.PortraitClassic),
    PORTRAIT_CLASSIC_MEDIUM(960, 1280, VideoAspect.PortraitClassic),
    PORTRAIT_CLASSIC_LARGE(1440, 1920, VideoAspect.PortraitClassic),
    LANDSCAPE_CLASSIC_SMALL(960, 720, VideoAspect.LandscapeClassic),
    LANDSCAPE_CLASSIC_MEDIUM(1280, 960, VideoAspect.LandscapeClassic),
    LANDSCAPE_CLASSIC_LARGE(1920, 1440, VideoAspect.LandscapeClassic),
    SQUARE_SMALL(720, 720, VideoAspect.Square),
    SQUARE_MEDIUM(1080, 1080, VideoAspect.Square),
    SQUARE_LARGE(1440, 1440, VideoAspect.Square);

    val ratio get() = width.toFloat() / height

    fun withAspect(target: VideoAspect): VideoSize = target.sizes[aspect.sizes.indexOf(this)]

    override fun toString() = "$width×$height"

    companion object {
        fun restore(name: String?, legacyWidth: Int?): VideoSize? =
            entries.firstOrNull { it.name == name }
                ?: VideoAspect.WideComments.sizes.firstOrNull { it.width == legacyWidth }
    }
}

internal data class VideoStyle(
    val size: VideoSize = VideoSize.MEDIUM,
    val background: Int = 0xff00ff00.toInt(),
    val nickname: Int = DEFAULT_NICKNAME,
    val font: Int = 26,
    val row: Int = 68,
    val visible: Int = 6,
    val animationMs: Int = 250,
    val offsetMs: Int = 0,
    val durationMs: Int = 0,
) {
    val scale get() = size.width / 1280f

    fun timeline(comments: List<Comment>, checkActive: () -> Unit = {}): List<Comment> {
        if (offsetMs == 0) return comments
        return comments.mapIndexed { index, comment ->
            if (index % 256 == 0) checkActive()
            comment.copy(timeMs = (comment.timeMs + offsetMs).coerceAtLeast(0))
        }
    }

    fun duration(timeline: List<Comment>): Long =
        if (durationMs > 0) durationMs.toLong() else (timeline.lastOrNull()?.timeMs ?: 0L) + DEFAULT_TAIL_MS

    companion object {
        const val FPS = 30
        const val DEFAULT_TAIL_MS = 3_000L
        const val DEFAULT_NICKNAME = 0xffc8df78.toInt()
        const val GREEN = 0xff00ff00.toInt()
        const val BLUE = 0xff0000ff.toInt()
    }
}
