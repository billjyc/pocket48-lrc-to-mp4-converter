package com.pockt48.lrc_to_cc_video.domain.model

internal enum class VideoSize(val width: Int, val height: Int) {
    SMALL(960, 360),
    MEDIUM(1280, 480),
    LARGE(1920, 720);

    override fun toString() = "$width×$height"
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
