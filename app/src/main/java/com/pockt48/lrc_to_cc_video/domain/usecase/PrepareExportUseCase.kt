package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDurationPolicy
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import javax.inject.Inject

internal class PrepareExportUseCase @Inject constructor() {
    operator fun invoke(
        timeline: List<Comment>,
        style: VideoStyle,
        range: ExportRange = ExportRange(),
        output: OutputPreferences = OutputPreferences(),
        video: VideoAsset? = null,
        mode: ExportMode = ExportMode.defaultFor(video),
        /** 项目级帧率；未指定时沿用 output 中的既有设置。 */
        frameRateFps: Int = output.frameRateFps,
        /** 项目保存的帧率是否有效/被授权；非法历史值回落不得自动获得导出许可。 */
        frameRateAuthorized: Boolean = true,
        /** 用户警告确认令牌；AllowWithWarning 执行前由执行层校验。 */
        warningConfirmationToken: String? = null,
        /** 允许无弹幕片段（仅 AI 高光视频片段导出使用）；普通项目保持必须存在留言的约束。 */
        allowEmptyTimeline: Boolean = false,
        /** 合并导出显式总时长（µs）；非 null 时以其为时间轴长度校验区间，不改变既有单段调用语义。 */
        explicitDurationUs: Long? = null,
    ): ExportPlan {
        // 编辑器、预检与实际导出计划共用同一 ProjectDurationPolicy，避免预览与导出时长不一致。
        val durationMs = ProjectDurationPolicy.outputDurationMs(style, timeline, video)
        require(allowEmptyTimeline || timeline.isNotEmpty()) { "请先导入可用的留言" }
        require(explicitDurationUs != null || !range.isFull || timeline.isEmpty() || timeline.first().timeMs < durationMs) {
            "所选时长内没有留言"
        }
        val maxDurationMs = if (style.durationMs == 0) MAX_DURATION_MS + VideoStyle.DEFAULT_TAIL_MS else MAX_DURATION_MS
        require(explicitDurationUs != null || !range.isFull || durationMs <= maxDurationMs) { "单段视频最多 4 小时，请缩短总时长" }
        require(style.font in 18..40 && style.row in 34..100 && style.visible in 3..8) {
            "字号、行高或显示条数超出允许范围"
        }
        require(style.animationMs in listOf(150, 250, 500) && style.durationMs >= 0) {
            "滚动时长或总时长无效"
        }
        require(frameRateFps in OutputPresets.FRAME_RATES) { "输出帧率无效" }
        require(frameRateAuthorized) { "项目保存的输出帧率无效，请重新选择帧率后再导出" }
        val durationUs = explicitDurationUs ?: (durationMs * 1_000L)
        val clip = requireNotNull(range.resolve(durationUs, frameRateFps)) { "导出区间无效，请调整起止时间" }
        require(clip.durationUs <= maxDurationMs * 1_000) { "单段视频最多 4 小时，请缩短导出区间" }
        // 完整合成在编码阶段才会发现「内容完全出画布」，这里提前给出可恢复提示。
        requireVideoVisible(style, video, mode)
        return ExportPlan(
            timeline = clip.comments(timeline).toList(),
            style = style,
            clip = clip,
            fullProject = range.isFull,
            outputFolder = output.folder,
            video = video,
            mode = mode,
            frameRateAuthorized = frameRateAuthorized,
            warningConfirmationToken = warningConfirmationToken,
        )
    }

    private fun requireVideoVisible(style: VideoStyle, video: VideoAsset?, mode: ExportMode) {
        if (mode != ExportMode.Composition || video == null) return
        val metadata = video.metadata
        if (metadata.displayWidth <= 0 || metadata.displayHeight <= 0) return
        val regionPx = videoRegionBounds(style.videoRegion, style.size.width, style.size.height)
        val content = videoContentBounds(regionPx, metadata.displayWidth, metadata.displayHeight, style.videoFitMode)
        // 实际显示矩形：Crop 由区域裁掉超出部分，Fit 只显示等比内容。
        val displayed = when (style.videoFitMode) {
            VideoFitMode.Crop -> PictureBounds(
                regionPx.left.toFloat(), regionPx.top.toFloat(), regionPx.width.toFloat(), regionPx.height.toFloat(),
            )
            VideoFitMode.Fit -> content
        }
        val visibleWidth = (displayed.left + displayed.width).coerceAtMost(style.size.width.toFloat()) -
            displayed.left.coerceAtLeast(0f)
        val visibleHeight = (displayed.top + displayed.height).coerceAtMost(style.size.height.toFloat()) -
            displayed.top.coerceAtLeast(0f)
        require(visibleWidth > 0f && visibleHeight > 0f) {
            "视频内容已完全移出画布，请点击「恢复全画面」后再导出"
        }
    }

    companion object {
        const val MAX_DURATION_MS = 4 * 60 * 60 * 1000L
    }
}
