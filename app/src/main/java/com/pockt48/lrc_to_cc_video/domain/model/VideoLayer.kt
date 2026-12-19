package com.pockt48.lrc_to_cc_video.domain.model

import kotlin.math.ceil
import kotlin.math.floor

/** 视频在区域内的适配方式：完整显示或保持比例填满。 */
internal enum class VideoFitMode { Fit, Crop }

/**
 * 视频内容在输出像素坐标中的矩形。
 *
 * [VideoFitMode.Fit] 取 `min` 比例并居中，区域内留边露出背景；
 * [VideoFitMode.Crop] 取 `max` 比例并居中，超出 [region] 的部分由绘制层剪裁。
 * 预览与导出共用本函数，不得各写一套。
 */
internal fun videoContentBounds(
    region: PixelBounds,
    videoWidthPx: Int,
    videoHeightPx: Int,
    mode: VideoFitMode,
): PictureBounds {
    require(videoWidthPx > 0 && videoHeightPx > 0) { "视频尺寸必须为正：" }
    require(region.width > 0 && region.height > 0) { "视频区域必须为正" }
    val regionWidth = region.width.toFloat()
    val regionHeight = region.height.toFloat()
    val scale = when (mode) {
        VideoFitMode.Fit -> minOf(regionWidth / videoWidthPx, regionHeight / videoHeightPx)
        VideoFitMode.Crop -> maxOf(regionWidth / videoWidthPx, regionHeight / videoHeightPx)
    }
    val width = videoWidthPx * scale
    val height = videoHeightPx * scale
    return PictureBounds(
        left = region.left + (regionWidth - width) / 2f,
        top = region.top + (regionHeight - height) / 2f,
        width = width,
        height = height,
    )
}

/**
 * 归一化视频区域投影到画布像素，向外取整。
 *
 * 与 [PictureBounds.project] 的向内取整不同：视频区域需要保证覆盖完整，向内取整会留下 1px 缝隙。
 */
internal fun videoRegionBounds(region: NormalizedRect, canvasWidthPx: Int, canvasHeightPx: Int): PixelBounds {
    require(canvasWidthPx > 0 && canvasHeightPx > 0) { "画布尺寸必须为正" }
    return PixelBounds(
        floor(region.left * canvasWidthPx).toInt(),
        floor(region.top * canvasHeightPx).toInt(),
        ceil(region.right * canvasWidthPx).toInt(),
        ceil(region.bottom * canvasHeightPx).toInt(),
    )
}

/**
 * CONTRACT.md:10 —— `danmuSourceUs = projectTimeUs - danmuOffsetUs`。
 *
 * 偏移只在 [VideoStyle.timeline] 平移留言时应用一次，播放器位置映射中不得再次相减。
 */
internal fun danmuSourceUs(projectTimeUs: Long, danmuOffsetUs: Long): Long = projectTimeUs - danmuOffsetUs


/** Fit 的操控框只覆盖素材；原区域还包含切换到 Crop 时需要的留白。 */
internal fun videoSelectionBounds(
    region: NormalizedRect,
    output: VideoFrameSize,
    metadata: VideoMetadata?,
    mode: VideoFitMode,
): NormalizedRect {
    if (mode == VideoFitMode.Crop || metadata == null ||
        metadata.displayWidth <= 0 || metadata.displayHeight <= 0
    ) return region
    val content = videoContentBounds(
        videoRegionBounds(region, output.width, output.height),
        metadata.displayWidth, metadata.displayHeight, mode,
    )
    // 极窄或已移出画布的旧项目仍需可操作，以便用户移回或重置。
    return NormalizedRect.fromEdges(
        content.left / output.width,
        content.top / output.height,
        (content.left + content.width) / output.width,
        (content.top + content.height) / output.height,
        allowOverflow = true,
    ) ?: region
}

/** 将选框的平移、等比缩放同步给原布局区域，始终以手势开始时的快照为基准。 */
internal fun NormalizedRect.applySelectionChange(
    initial: NormalizedRect,
    updated: NormalizedRect,
): NormalizedRect {
    if (this == initial) return updated
    val scale = updated.width / initial.width
    val scaled = scaleUniform(scale, left, top)
    return scaled.pan(
        updated.left + (left - initial.left) * scale - scaled.left,
        updated.top + (top - initial.top) * scale - scaled.top,
    )
}
