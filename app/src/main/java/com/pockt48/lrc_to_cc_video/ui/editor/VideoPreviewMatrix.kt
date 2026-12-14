package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds

/**
 * 预览视频 TextureView 变换矩阵的参数（纯数值，可 JVM 单测）。
 *
 * 等价于 `Matrix.setRectToRect(source, target, Matrix.ScaleToFit.FILL)`，其中：
 * - source = (0, 0, visibleWidth·p, visibleHeight·p)，即视图物理尺寸；
 * - target = 内容矩形 D 相对可见矩形 V 的视图坐标，p 为输出像素→物理像素换算。
 *
 * 前提：identity 变换下解码帧已按视图尺寸填满 TextureView（MediaCodec 把 SurfaceTexture
 * buffer 定为视图尺寸），因此源坐标是「视图物理尺寸」而非视频原始像素尺寸。FILL 的非等比缩放
 * 恰好还原视频在「视图比例拉伸」中被压扁/拉长的宽高比。
 */
internal data class VideoPreviewMatrix(
    val scaleX: Float,
    val scaleY: Float,
    val translateX: Float,
    val translateY: Float,
)

/**
 * 以视图物理尺寸为源、内容矩形 D 为目标，计算预览视频矩阵。
 *
 * @param content 内容矩形（[com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds] 结果，输出像素）。
 * @param visibleLeft/visibleTop/visibleWidth/visibleHeight 可见矩形 V（显示矩形 ∩ 画布，输出像素）。
 * @param physicalPerOutputPx 输出像素到物理像素的换算比例。
 */
internal fun videoPreviewMatrix(
    content: PictureBounds,
    visibleLeft: Float,
    visibleTop: Float,
    visibleWidth: Float,
    visibleHeight: Float,
    physicalPerOutputPx: Float,
): VideoPreviewMatrix {
    val sourceWidth = visibleWidth * physicalPerOutputPx
    val sourceHeight = visibleHeight * physicalPerOutputPx
    val targetWidth = content.width * physicalPerOutputPx
    val targetHeight = content.height * physicalPerOutputPx
    return VideoPreviewMatrix(
        scaleX = targetWidth / sourceWidth,
        scaleY = targetHeight / sourceHeight,
        translateX = (content.left - visibleLeft) * physicalPerOutputPx,
        translateY = (content.top - visibleTop) * physicalPerOutputPx,
    )
}
