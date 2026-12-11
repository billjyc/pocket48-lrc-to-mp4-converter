package com.pockt48.lrc_to_cc_video.domain.model

import kotlin.math.ceil
import kotlin.math.floor

internal data class NormalizedRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f)
        require(right - left >= MIN_SIDE - ROUNDING_TOLERANCE && bottom - top >= MIN_SIDE - ROUNDING_TOLERANCE)
    }

    val width get() = right - left
    val height get() = bottom - top

    fun move(dx: Float, dy: Float): NormalizedRect {
        val x = (left + dx).coerceIn(0f, 1f - width)
        val y = (top + dy).coerceIn(0f, 1f - height)
        return NormalizedRect(x, y, x + width, y + height)
    }

    fun resize(handle: RegionHandle, x: Float, y: Float) = NormalizedRect(
        if (handle.x == 0) x.coerceIn(0f, (right - MIN_SIDE).coerceAtLeast(0f)) else left,
        if (handle.y == 0) y.coerceIn(0f, (bottom - MIN_SIDE).coerceAtLeast(0f)) else top,
        if (handle.x == 2) x.coerceIn((left + MIN_SIDE).coerceAtMost(1f), 1f) else right,
        if (handle.y == 2) y.coerceIn((top + MIN_SIDE).coerceAtMost(1f), 1f) else bottom,
    )

    companion object {
        const val MIN_SIDE = .02f
        private const val ROUNDING_TOLERANCE = .000001f
        val Default = NormalizedRect(.1f, .2f, .9f, .8f)
        val Full = NormalizedRect(0f, 0f, 1f, 1f)

        fun fromEdges(left: Float, top: Float, right: Float, bottom: Float): NormalizedRect? {
            if (left !in 0f..1f || top !in 0f..1f || right !in 0f..1f || bottom !in 0f..1f ||
                right - left < MIN_SIDE - ROUNDING_TOLERANCE || bottom - top < MIN_SIDE - ROUNDING_TOLERANCE
            ) return null
            return NormalizedRect(left, top, right, bottom)
        }
    }
}

internal enum class RegionHandle(val x: Int, val y: Int) {
    TopLeft(0, 0), Top(1, 0), TopRight(2, 0), Right(2, 1),
    BottomRight(2, 2), Bottom(1, 2), BottomLeft(0, 2), Left(0, 1),
}

internal data class PictureBounds(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
    fun x(fraction: Float) = left + fraction * width
    fun y(fraction: Float) = top + fraction * height
    fun fractionX(xPx: Float) = (xPx - left) / width
    fun fractionY(yPx: Float) = (yPx - top) / height
    fun contains(xPx: Float, yPx: Float) = xPx in left..right && yPx in top..bottom

    fun transform(zoom: Float, panX: Float, panY: Float) = PictureBounds(
        left + width * (1f - zoom) / 2 + panX,
        top + height * (1f - zoom) / 2 + panY,
        width * zoom,
        height * zoom,
    )

    fun project(region: NormalizedRect) = PixelBounds(
        ceil(x(region.left)).toInt(), ceil(y(region.top)).toInt(),
        floor(x(region.right)).toInt(), floor(y(region.bottom)).toInt(),
    )

    companion object {
        fun fit(imageWidth: Int, imageHeight: Int, width: Float, height: Float): PictureBounds {
            require(imageWidth > 0 && imageHeight > 0 && width > 0 && height > 0)
            val scale = minOf(width / imageWidth, height / imageHeight)
            val fittedWidth = (imageWidth * scale).coerceAtMost(width)
            val fittedHeight = (imageHeight * scale).coerceAtMost(height)
            return PictureBounds((width - fittedWidth) / 2, (height - fittedHeight) / 2, fittedWidth, fittedHeight)
        }
    }
}

internal data class PixelBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}
