package com.pockt48.lrc_to_cc_video.domain.model

/** 模板的唯一应用白名单。时长、偏移与是否保留原声永远来自当前项目。 */
internal fun VideoStyle.withVisuals(source: VideoStyle, output: VideoFrameSize) = copy(
    size = output,
    background = source.background,
    text = source.text,
    row = source.row,
    visible = source.visible,
    animationMs = source.animationMs,
    customBackground = source.customBackground,
    solidRegion = source.solidRegion,
    videoRegion = source.videoRegion,
    videoFitMode = source.videoFitMode,
    textScaleByLongEdge = source.textScaleByLongEdge,
)

internal fun VideoStyle.withCommentRegion(value: NormalizedRect): VideoStyle =
    customBackground?.let { copy(customBackground = it.copy(region = value)) } ?: copy(solidRegion = value)

/** 换背景时先投到输出坐标再反投影。不要使用渲染时已取整的 commentBounds。 */
internal fun VideoStyle.withBackgroundImage(image: BackgroundImage?): VideoStyle {
    val frame = PictureBounds(0f, 0f, size.width.toFloat(), size.height.toFloat())
    val old = customBackground?.image?.fit(size) ?: frame
    val next = image?.fit(size) ?: frame
    val region = commentRegion
    fun fit(start: Float, end: Float): Pair<Float, Float> {
        val length = (end - start).coerceIn(NormalizedRect.MIN_SIDE, 1f)
        val first = start.coerceIn(0f, 1f - length)
        return first to (first + length).coerceAtMost(1f)
    }
    val (left, right) = fit(next.fractionX(old.x(region.left)), next.fractionX(old.x(region.right)))
    val (top, bottom) = fit(next.fractionY(old.y(region.top)), next.fractionY(old.y(region.bottom)))
    val projected = if (old == next) region else NormalizedRect(left, top, right, bottom)
    return copy(
        textScaleByLongEdge = textScaleByLongEdge ?: (customBackground != null),
        customBackground = image?.let { CustomBackground(it, projected) },
        solidRegion = if (image == null) projected else solidRegion,
    )
}

/** 480p 的对齐尺寸才特判，其余自定义比例按照整数约分值比较。 */
internal val VideoFrameSize.visualAspect: String
    get() = when {
        width == 854 && height == 480 -> "16:9"
        width == 480 && height == 854 -> "9:16"
        else -> aspectLabel
    }

internal fun visualSize(aspect: String, shortEdge: Int): VideoFrameSize? {
    val parts = aspect.split(':')
    if (parts.size != 2 || shortEdge !in VideoFrameSize.MIN_SIDE..VideoFrameSize.MAX_SIDE) return null
    val w = parts[0].toIntOrNull()?.takeIf { it in 1..VideoFrameSize.MAX_SIDE } ?: return null
    val h = parts[1].toIntOrNull()?.takeIf { it in 1..VideoFrameSize.MAX_SIDE } ?: return null
    val unit = minOf(w, h)
    val aligned = shortEdge == 480 && (aspect == "16:9" || aspect == "9:16")
    if (!aligned && shortEdge % unit != 0) return null
    val width = if (aligned && w > h) 854 else w * shortEdge / unit
    val height = if (aligned && h > w) 854 else h * shortEdge / unit
    if (!VideoFrameSize.isValid(width, height)) return null
    val size = VideoSize.entries.firstOrNull { it.width == width && it.height == height }
        ?: VideoFrameSize.Custom(width, height)
    // 854×480 及其转置已保留给标准 480p，不能把 427:240 自定义模板静默转为 16:9。
    return size.takeIf { it.visualAspect == aspect }
}
