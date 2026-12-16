package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 视频副流在合成中的纯数据映射，不持有 Media3 类型，便于 JVM 单测。
 *
 * 几何口径与 Phase 10.4 冻结的构造一致：`Crop` 只做居中裁剪，
 * 区域内剩余位移由合成锚点补齐；[overlayAnchorX] 取 `(区域左 + 区域右) / 画布 - 1`，
 * [overlayAnchorY] 取 `1 - (区域上 + 区域下) / 画布`（Y 轴取反，见 [of] 内注释）。
 *
 * 区域越过画布时先裁到画布内再构图：画布外的像素本就不进输出，裁掉不改变可见结果，
 * 却能让锚点留在 Media3 `setBackgroundFrameAnchor` 允许的 `[-1,1]` 内（越界会直接抛异常），
 * 越界条带改由 `Crop` 的非对称边缘表达。
 */
internal data class CompositionPlan(
    val canvasWidthPx: Int,
    val canvasHeightPx: Int,
    val frameRateFps: Int,
    /** 主时钟与弹幕的时长，等于 [ExportClip.durationUs]。 */
    val durationUs: Long,
    /** 视频 item 的裁剪起点，已含预滚。 */
    val videoStartUs: Long,
    /** 视频 item 的裁剪终点，等于项目时间轴上的 clip 结束点。 */
    val videoEndUs: Long,
    /** 音轨 item 的裁剪起点，等于 [ExportClip.startUs]，不含预滚。 */
    val audioStartUs: Long,
    /** clip 起点与视频 item 起点之差，由 [PreviousFrameEffect] 在 item 内扣除一次。 */
    val preRollUs: Long,
    val cropLeft: Float,
    val cropRight: Float,
    val cropBottom: Float,
    val cropTop: Float,
    val overlayAnchorX: Float,
    val overlayAnchorY: Float,
    val scaleX: Float,
    val scaleY: Float,
    /** 源为 AAC 时直通，保证空洞与原 PTS 不被转码抹平。 */
    val keepAudio: Boolean,
) {
    init {
        require(canvasWidthPx > 0 && canvasHeightPx > 0)
        require(frameRateFps > 0)
        require(durationUs > 0)
        require(videoStartUs in 0..audioStartUs)
        require(videoEndUs > audioStartUs)
        require(preRollUs == audioStartUs - videoStartUs)
        require(scaleX > 0f && scaleY > 0f)
        // Media3 的合成锚点只接受 [-1,1]，越界会抛 IllegalArgumentException。
        require(overlayAnchorX in -1f..1f && overlayAnchorY in -1f..1f) {
            "合成锚点超出 [-1,1]：$overlayAnchorX, $overlayAnchorY"
        }
    }

    val durationMs get() = (durationUs + 999) / 1_000

    /** 与 [ExportClip.frameCount] 相同的输出帧数口径。 */
    val frameCount get() = (durationUs * frameRateFps + 999_999) / 1_000_000

    /** 最后一帧之后的输出结束时间，Media3 时钟时长必须覆盖它，否则会少一帧。 */
    val presentationEndUs get() = frameCount * 1_000_000 / frameRateFps

    /** Media3 图片输入以毫秒声明时长；向上取整到能覆盖 [presentationEndUs] 的毫秒数。 */
    val outputDurationMs get() = (presentationEndUs + 999) / 1_000

    companion object {
        /**
         * @param videoStartUs 已按 G3 规则确定的视频解码起点（非零起点时前移 ≥500ms 取前一同步帧）。
         */
        fun of(
            clip: ExportClip,
            style: VideoStyle,
            metadata: VideoMetadata,
            videoStartUs: Long,
        ): CompositionPlan {
            require(metadata.supportedForComposition) {
                "素材不支持合成：${metadata.displayName}"
            }
            require(metadata.displayWidth > 0 && metadata.displayHeight > 0) {
                "素材尺寸无效：${metadata.displayName}"
            }
            val canvasWidth = style.size.width
            val canvasHeight = style.size.height
            val region = videoRegionBounds(style.videoRegion, canvasWidth, canvasHeight)
            val bounds = videoContentBounds(
                region,
                metadata.displayWidth,
                metadata.displayHeight,
                style.videoFitMode,
            )
            // 实际显示矩形：Crop 由区域裁掉超出部分，Fit 只显示等比内容。
            val displayLeft: Float
            val displayTop: Float
            val displayRight: Float
            val displayBottom: Float
            if (style.videoFitMode == VideoFitMode.Crop) {
                displayLeft = region.left.toFloat()
                displayTop = region.top.toFloat()
                displayRight = region.right.toFloat()
                displayBottom = region.bottom.toFloat()
            } else {
                displayLeft = bounds.left
                displayTop = bounds.top
                displayRight = bounds.left + bounds.width
                displayBottom = bounds.top + bounds.height
            }
            // 再与画布、内容矩形求交：交集之外的像素不会出现在输出里。
            val shownLeft = displayLeft.coerceAtLeast(0f).coerceAtLeast(bounds.left)
            val shownTop = displayTop.coerceAtLeast(0f).coerceAtLeast(bounds.top)
            val shownRight = displayRight.coerceAtMost(canvasWidth.toFloat())
                .coerceAtMost(bounds.left + bounds.width)
            val shownBottom = displayBottom.coerceAtMost(canvasHeight.toFloat())
                .coerceAtMost(bounds.top + bounds.height)
            val shownWidth = shownRight - shownLeft
            val shownHeight = shownBottom - shownTop
            // 校验的是「实际视频内容矩形与输出画布的交集」而非 videoRegion 本身：Fit 模式下内容
            // 等比居中，区域保留 8% 可触达边缘时内容仍可能整体落到画布外；Crop 模式下内容即区域。
            require(shownWidth > 0f && shownHeight > 0f) {
                "视频内容矩形与画布无交集，无法导出：videoRegion=${style.videoRegion}，fit=${style.videoFitMode}"
            }
            val cropWidth = max(1, (metadata.displayWidth * shownWidth / bounds.width).roundToInt())
            val cropHeight = max(1, (metadata.displayHeight * shownHeight / bounds.height).roundToInt())
            return CompositionPlan(
                canvasWidthPx = canvasWidth,
                canvasHeightPx = canvasHeight,
                frameRateFps = clip.frameRateFps,
                durationUs = clip.durationUs,
                videoStartUs = videoStartUs,
                videoEndUs = clip.endUs,
                audioStartUs = clip.startUs,
                preRollUs = clip.startUs - videoStartUs,
                // Crop 的边界是绝对 NDC：-1/+1 为整帧。可见条带不对称时（区域越界）左/上边界
                // 不再互为相反数，因此按可见矩形在内容矩形中的位置逐个求值。
                cropLeft = -1f + 2f * (shownLeft - bounds.left) / bounds.width,
                cropRight = -1f + 2f * (shownRight - bounds.left) / bounds.width,
                cropBottom = 1f - 2f * (shownBottom - bounds.top) / bounds.height,
                cropTop = 1f - 2f * (shownTop - bounds.top) / bounds.height,
                // `StaticOverlaySettings.setBackgroundFrameAnchor` 按 NDC 解释：x 向右为正、y 向上为正，
                // 而区域边界是自上而下的像素坐标，所以 Y 必须取反。实测 720p 画布上 anchorY=+0.5
                // 把画面向上移了 180px（应为下移），X 方向方向一致、无需取反。
                overlayAnchorX = (shownLeft + shownRight) / canvasWidth - 1f,
                overlayAnchorY = 1f - (shownTop + shownBottom) / canvasHeight,
                // 缩放后可见条带的输出像素宽度必须等于 shownWidth：裁剪像素 × 缩放 = 输出像素。
                scaleX = shownWidth / cropWidth,
                scaleY = shownHeight / cropHeight,
                keepAudio = metadata.hasAudio && style.videoKeepAudio,
            )
        }
    }
}
