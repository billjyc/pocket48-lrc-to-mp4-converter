package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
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
    }

    val durationMs get() = (durationUs + 999) / 1_000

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
            val cropX = (region.width / bounds.width).coerceAtMost(1f)
            val cropY = (region.height / bounds.height).coerceAtMost(1f)
            val cropWidth = max(1, (metadata.displayWidth * cropX).roundToInt())
            val cropHeight = max(1, (metadata.displayHeight * cropY).roundToInt())
            return CompositionPlan(
                canvasWidthPx = canvasWidth,
                canvasHeightPx = canvasHeight,
                frameRateFps = clip.frameRateFps,
                durationUs = clip.durationUs,
                videoStartUs = videoStartUs,
                videoEndUs = clip.endUs,
                audioStartUs = clip.startUs,
                preRollUs = clip.startUs - videoStartUs,
                cropLeft = -cropX,
                cropRight = cropX,
                cropBottom = -cropY,
                cropTop = cropY,
                // `StaticOverlaySettings.setBackgroundFrameAnchor` 按 NDC 解释：x 向右为正、y 向上为正，
                // 而区域边界是自上而下的像素坐标，所以 Y 必须取反。实测 720p 画布上 anchorY=+0.5
                // 把画面向上移了 180px（应为下移），X 方向方向一致、无需取反。
                overlayAnchorX = (region.left + region.right).toFloat() / canvasWidth - 1f,
                overlayAnchorY = 1f - (region.top + region.bottom).toFloat() / canvasHeight,
                scaleX = bounds.width * cropX / cropWidth,
                scaleY = bounds.height * cropY / cropHeight,
                keepAudio = metadata.hasAudio && style.videoKeepAudio,
            )
        }
    }
}
