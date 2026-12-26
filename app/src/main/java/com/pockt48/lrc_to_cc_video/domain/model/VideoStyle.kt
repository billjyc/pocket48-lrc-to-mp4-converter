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

internal sealed interface VideoFrameSize {
    val width: Int
    val height: Int
    val ratio get() = width.toFloat() / height
    val aspectLabel: String
    val storageKey: String

    data class Custom(override val width: Int, override val height: Int) : VideoFrameSize {
        init {
            require(isValid(width, height))
        }

        override val storageKey get() = "${width}x${height}"
        override val aspectLabel: String
            get() {
                var a = width
                var b = height
                while (b != 0) {
                    val remainder = a % b
                    a = b
                    b = remainder
                }
                return "${width / a}:${height / a}"
            }

        override fun toString() = "$width×$height"
    }

    companion object {
        const val MIN_SIDE = 16
        const val MAX_SIDE = 4096
        const val MAX_PIXELS = 4096 * 2160

        fun isValid(width: Int, height: Int): Boolean =
            width in MIN_SIDE..MAX_SIDE && height in MIN_SIDE..MAX_SIDE &&
                width % 2 == 0 && height % 2 == 0 && width * height <= MAX_PIXELS

        fun parseCustom(width: String, height: String): Custom? {
            val widthPx = width.trim().toIntOrNull() ?: return null
            val heightPx = height.trim().toIntOrNull() ?: return null
            return if (isValid(widthPx, heightPx)) Custom(widthPx, heightPx) else null
        }

        fun restore(key: String?, legacyWidth: Int?): VideoFrameSize? {
            val sides = key?.split('x', limit = 2)
            if (sides?.size == 2) parseCustom(sides[0], sides[1])?.let { return it }
            return VideoSize.restore(key, legacyWidth)
        }
    }
}

internal enum class VideoSize(
    override val width: Int,
    override val height: Int,
    val aspect: VideoAspect = VideoAspect.WideComments,
) : VideoFrameSize {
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

    override val aspectLabel get() = aspect.label
    override val storageKey get() = name

    fun withAspect(target: VideoAspect): VideoSize = target.sizes[aspect.sizes.indexOf(this)]

    override fun toString() = "$width×$height"

    companion object {
        fun restore(name: String?, legacyWidth: Int?): VideoSize? =
            entries.firstOrNull { it.name == name }
                ?: VideoAspect.WideComments.sizes.firstOrNull { it.width == legacyWidth }
    }
}

internal data class VideoStyle(
    val size: VideoFrameSize = VideoSize.MEDIUM,
    val background: Int = 0xff00ff00.toInt(),
    val text: DanmuTextStyle = DanmuTextStyle(),
    val row: Int = 34,
    val visible: Int = 4,
    val animationMs: Int = 250,
    val offsetMs: Int = 0,
    val durationMs: Int = 0,
    val customBackground: CustomBackground? = null,
    val solidRegion: NormalizedRect = NormalizedRect.Full,
    val videoRegion: NormalizedRect = NormalizedRect.Full,
    val videoFitMode: VideoFitMode = VideoFitMode.Fit,
    val videoKeepAudio: Boolean = true,
    /** null 保留旧草稿规则，换图后固定在换图前的缩放基准。 */
    val textScaleByLongEdge: Boolean? = null,
    /** Only attached to monitor and export snapshots, never a template/default. */
    val speech: SpeechTrack? = null,
) {
    val nickname get() = text.nicknameColor
    val bodyColor get() = text.messageColor
    val font get() = text.fontSizePx
    val typeface get() = text.family

    val scale get() = if (textScaleByLongEdge ?: (customBackground != null)) maxOf(size.width, size.height) / 1280f else size.width / 1280f
    val commentBounds get() = customBackground?.let { it.image.fit(size).project(it.region) }
        ?: PictureBounds(0f, 0f, size.width.toFloat(), size.height.toFloat()).project(solidRegion)

    /** Keep the default bottom-up comment stack clear of the speech band.
     * Explicit editor regions are user-positioned and retain their geometry. */
    val renderCommentBounds: PixelBounds
        get() {
            val region = commentBounds
            if (speech == null || limitsRowsToRegion || videoRegion != NormalizedRect.Full) return region
            return region.copy(bottom = (size.height * 0.76f).toInt())
        }

    /** 弹幕区域的归一化边界，用于区域编辑页画参考框。 */
    val commentRegion get() = customBackground?.region ?: solidRegion
    val limitsRowsToRegion get() = customBackground != null || solidRegion != NormalizedRect.Full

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
        const val DEFAULT_BODY_COLOR = 0xffe4e9e1.toInt()
        const val DEFAULT_NICKNAME = 0xffc8df78.toInt()
        const val GREEN = 0xff00ff00.toInt()
        const val BLUE = 0xff0000ff.toInt()
        const val BLACK = 0xff000000.toInt()
    }
}
