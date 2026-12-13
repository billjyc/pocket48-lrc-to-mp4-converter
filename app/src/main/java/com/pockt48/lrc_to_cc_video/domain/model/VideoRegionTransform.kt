package com.pockt48.lrc_to_cc_video.domain.model

import kotlin.math.abs

/** 一次吸附的结果：吸附后的区域 + 需要绘制的辅助线（x 为竖向、y 为横向，均归一化）。 */
internal data class RegionSnap(
    val region: NormalizedRect,
    val verticalGuides: List<Float>,
    val horizontalGuides: List<Float>,
)

/**
 * 视频区域的对齐吸附：区域中心吸附画布中心，区域四边吸附画布四边。
 * 辅助线只用于编辑反馈，绝不进入导出结果。
 */
internal object RegionSnapper {
    const val SNAP_THRESHOLD = 0.02f

    fun snap(region: NormalizedRect): RegionSnap {
        var left = region.left
        var top = region.top
        var right = region.right
        var bottom = region.bottom
        val width = right - left
        val height = bottom - top
        val vertical = mutableListOf<Float>()
        val horizontal = mutableListOf<Float>()

        if (abs((left + right) / 2f - 0.5f) < SNAP_THRESHOLD) {
            val shift = 0.5f - (left + right) / 2f
            left += shift; right += shift
            vertical += 0.5f
        }
        if (abs((top + bottom) / 2f - 0.5f) < SNAP_THRESHOLD) {
            val shift = 0.5f - (top + bottom) / 2f
            top += shift; bottom += shift
            horizontal += 0.5f
        }
        if (abs(left) < SNAP_THRESHOLD) { left = 0f; right = width; vertical += 0f }
        if (abs(right - 1f) < SNAP_THRESHOLD) { right = 1f; left = 1f - width; vertical += 1f }
        if (abs(top) < SNAP_THRESHOLD) { top = 0f; bottom = height; horizontal += 0f }
        if (abs(bottom - 1f) < SNAP_THRESHOLD) { bottom = 1f; top = 1f - height; horizontal += 1f }

        val snapped = NormalizedRect.fromEdges(left, top, right, bottom, allowOverflow = true) ?: region
        return RegionSnap(snapped, vertical.distinct(), horizontal.distinct())
    }
}
