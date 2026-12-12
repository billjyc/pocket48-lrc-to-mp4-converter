package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import javax.inject.Inject

internal class PrepareExportUseCase @Inject constructor() {
    operator fun invoke(
        timeline: List<Comment>,
        style: VideoStyle,
        range: ExportRange = ExportRange(),
        output: OutputPreferences = OutputPreferences(),
        video: VideoAsset? = null,
        mode: ExportMode = ExportMode.defaultFor(video),
    ): ExportPlan {
        val durationMs = style.duration(timeline)
        require(timeline.isNotEmpty()) { "请先导入可用的留言" }
        require(!range.isFull || timeline.first().timeMs < durationMs) { "所选时长内没有留言" }
        val maxDurationMs = if (style.durationMs == 0) MAX_DURATION_MS + VideoStyle.DEFAULT_TAIL_MS else MAX_DURATION_MS
        require(!range.isFull || durationMs <= maxDurationMs) { "单段视频最多 4 小时，请缩短总时长" }
        require(style.font in 18..40 && style.row in 34..100 && style.visible in 3..8) {
            "字号、行高或显示条数超出允许范围"
        }
        require(style.animationMs in listOf(150, 250, 500) && style.durationMs >= 0) {
            "滚动时长或总时长无效"
        }
        val clip = requireNotNull(range.resolve(durationMs * 1_000, output.frameRateFps)) { "导出区间无效，请调整起止时间" }
        require(clip.durationUs <= maxDurationMs * 1_000) { "单段视频最多 4 小时，请缩短导出区间" }
        return ExportPlan(
            timeline = clip.comments(timeline).toList(),
            style = style,
            clip = clip,
            fullProject = range.isFull,
            outputFolder = output.folder,
            video = video,
            mode = mode,
        )
    }

    companion object {
        const val MAX_DURATION_MS = 4 * 60 * 60 * 1000L
    }
}
