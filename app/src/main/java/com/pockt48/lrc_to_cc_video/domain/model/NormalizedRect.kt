package com.pockt48.lrc_to_cc_video.domain.model

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * 归一化矩形，坐标以画布为单位（0 = 左/上边缘，1 = 右/下边缘）。
 *
 * 越界策略分两种，由调用方按区域语义选择：
 * - 弹幕/文字/背景图区域必须完整落在画布内，使用 [move]、[resize] 与严格的 [fromEdges]；
 * - 视频区域允许局部越界（缩放后裁剪、平移出画布），使用 [pan] 或 `fromEdges(allowOverflow = true)`，
 *   但画布内必须始终保留 [MIN_VISIBLE] 的可触达边缘，配合重置入口保证能重新抓回。
 */
internal data class NormalizedRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "归一化矩形必须是有限值：$left,$top,$right,$bottom"
        }
        require(right - left >= MIN_SIDE - ROUNDING_TOLERANCE && bottom - top >= MIN_SIDE - ROUNDING_TOLERANCE) {
            "归一化矩形不得小于最小边长：$left,$top,$right,$bottom"
        }
        require(visibleWidth >= minOf(width, MIN_VISIBLE) - ROUNDING_TOLERANCE &&
            visibleHeight >= minOf(height, MIN_VISIBLE) - ROUNDING_TOLERANCE) {
            "归一化矩形越界后必须保留可触达边缘：$left,$top,$right,$bottom"
        }
    }

    val width get() = right - left
    val height get() = bottom - top

    /** 与画布相交的宽度：越界部分不计入，用于判断越界后是否仍可触达。 */
    val visibleWidth get() = (minOf(right, 1f) - maxOf(left, 0f)).coerceAtLeast(0f)

    /** 与画布相交的高度，含义同 [visibleWidth]。 */
    val visibleHeight get() = (minOf(bottom, 1f) - maxOf(top, 0f)).coerceAtLeast(0f)

    /**
     * 视频区域的可见部分是否过小（宽度或高度不足画布 [WARN_MIN_SIDE]）。
     *
     * 历史手势调试留下过 8% 高的极窄区域，此时画面只露出一条边、颜色单一，
     * 很容易被误判为渲染或旋转缺陷。此属性只用于提示用户，不修改任何配置：
     * 合法的自定义小区域仍可继续使用，由用户决定是否恢复全画面。
     */
    val videoRegionLooksDegenerate: Boolean
        get() = visibleWidth < WARN_MIN_SIDE || visibleHeight < WARN_MIN_SIDE

    /** 严格钳制在画布内的平移，用于弹幕、文字与背景图区域。 */
    fun move(dx: Float, dy: Float): NormalizedRect {
        val x = (left + dx).coerceIn(0f, 1f - width)
        val y = (top + dy).coerceIn(0f, 1f - height)
        return NormalizedRect(x, y, x + width, y + height)
    }

    /**
     * 允许局部越界的平移，用于视频区域。
     *
     * 尺寸不变，只约束画布内保留的可触达部分：区域大于 [MIN_VISIBLE] 时允许最多越出到只剩该比例的边缘，
     * 小于该比例的区域与 [move] 行为一致，始终完整可见。
     */
    fun pan(dx: Float, dy: Float) = shiftedIntoReach(left + dx, top + dy, right + dx, bottom + dy)

    /**
     * 拖动手柄调整边缘，弹幕、文字与背景图区域始终限制在画布内。
     *
     * 视频区域已越界时缩到只剩边缘，会整体回移到可触达位置，避免手柄拖到对侧后区域脱离画布。
     */
    /**
     * 等比缩放：以 [focusX]/[focusY]（归一化坐标）为锚点，保持该点不动。
     * 缩放后仍保留最小边长与可触达边缘；用于视频区域的双指缩放与边角等比调整。
     */
    fun scaleUniform(scale: Float, focusX: Float, focusY: Float): NormalizedRect {
        val factor = scale.coerceAtLeast(MIN_SIDE / minOf(width, height))
        val newWidth = width * factor
        val newHeight = height * factor
        return shiftedIntoReach(
            focusX - (focusX - left) * factor,
            focusY - (focusY - top) * factor,
            focusX - (focusX - left) * factor + newWidth,
            focusY - (focusY - top) * factor + newHeight,
        )
    }

    /** 以 [handle] 的对角为锚点等比缩放，比例取指针到锚点距离与原始对角距离之比。 */
    fun scaleFromCorner(handle: RegionHandle, pointerX: Float, pointerY: Float): NormalizedRect {
        val focusX = if (handle.x == 0) right else left
        val focusY = if (handle.y == 0) bottom else top
        val cornerX = if (handle.x == 0) left else right
        val cornerY = if (handle.y == 0) top else bottom
        val original = hypot(cornerX - focusX, cornerY - focusY)
        val current = hypot(pointerX - focusX, pointerY - focusY)
        if (original <= 0f) return this
        return scaleUniform(current / original, focusX, focusY)
    }

    fun resize(handle: RegionHandle, x: Float, y: Float) = shiftedIntoReach(
        if (handle.x == 0) x.coerceIn(0f, (right - MIN_SIDE).coerceAtLeast(0f)) else left,
        if (handle.y == 0) y.coerceIn(0f, (bottom - MIN_SIDE).coerceAtLeast(0f)) else top,
        if (handle.x == 2) x.coerceIn((left + MIN_SIDE).coerceAtMost(1f), 1f) else right,
        if (handle.y == 2) y.coerceIn((top + MIN_SIDE).coerceAtMost(1f), 1f) else bottom,
    )

    /** 保持尺寸，把区域整体回移到画布内留下可触达边缘的位置；未越界时不产生变化。 */
    private fun shiftedIntoReach(left: Float, top: Float, right: Float, bottom: Float): NormalizedRect {
        val width = right - left
        val height = bottom - top
        val marginX = minOf(width, MIN_VISIBLE)
        val marginY = minOf(height, MIN_VISIBLE)
        val x = left.coerceIn(marginX - width, 1f - marginX)
        val y = top.coerceIn(marginY - height, 1f - marginY)
        return NormalizedRect(x, y, x + width, y + height)
    }

    companion object {
        const val MIN_SIDE = .02f

        /** 视频区域越界后，画布内至少保留的可触达比例（按每个轴单独计算）。 */
        const val MIN_VISIBLE = .08f

        /** 视频区域可见宽或高低于该比例时提示用户「区域可能异常」，仅用于提示。 */
        const val WARN_MIN_SIDE = .2f
        private const val ROUNDING_TOLERANCE = .000001f
        val Default = NormalizedRect(.1f, .2f, .9f, .8f)
        val Full = NormalizedRect(0f, 0f, 1f, 1f)

        /**
         * 从四个边缘构造，越界数据返回 null 由调用方回退默认值。
         *
         * @param allowOverflow 视频区域传 true，允许局部越界但仍需保留可触达边缘；其余区域保持严格画布内。
         */
        fun fromEdges(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            allowOverflow: Boolean = false,
        ): NormalizedRect? {
            if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
            if (!allowOverflow && (left !in 0f..1f || top !in 0f..1f || right !in 0f..1f || bottom !in 0f..1f)) {
                return null
            }
            val width = right - left
            val height = bottom - top
            if (width < MIN_SIDE - ROUNDING_TOLERANCE || height < MIN_SIDE - ROUNDING_TOLERANCE) return null
            if (allowOverflow) {
                val visibleWidth = minOf(right, 1f) - maxOf(left, 0f)
                val visibleHeight = minOf(bottom, 1f) - maxOf(top, 0f)
                if (visibleWidth < minOf(width, MIN_VISIBLE) - ROUNDING_TOLERANCE ||
                    visibleHeight < minOf(height, MIN_VISIBLE) - ROUNDING_TOLERANCE
                ) return null
            }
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
