package com.pockt48.lrc_to_cc_video.domain.model

internal class ExportPlan(
    val timeline: List<Comment>,
    val style: VideoStyle,
    val durationMs: Long,
    val projectName: String? = null,
) {
    val frameRateFps = VideoStyle.FPS
    val frameCount = (durationMs * frameRateFps + 999) / 1000
    val presentationEndUs get() = presentationTimeUs(frameCount)

    fun presentationTimeUs(frameIndex: Long): Long = frameIndex * 1_000_000L / frameRateFps
}
