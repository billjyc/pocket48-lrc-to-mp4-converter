package com.pockt48.lrc_to_cc_video.domain.model

internal class ExportPlan(
    val timeline: List<Comment>,
    val style: VideoStyle,
    val durationMs: Long,
) {
    val frameRateFps = VideoStyle.FPS
    val frameCount = (durationMs * frameRateFps + 999) / 1000
}
