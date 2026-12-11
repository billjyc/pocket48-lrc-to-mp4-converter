package com.pockt48.lrc_to_cc_video.domain.model

internal data class ExportPlan(
    val timeline: List<Comment>,
    val style: VideoStyle,
    val clip: ExportClip,
    val projectName: String? = null,
    val fullProject: Boolean = true,
    val outputFolder: String = OutputPreferences.DefaultFolder,
) {
    constructor(timeline: List<Comment>, style: VideoStyle, durationMs: Long, projectName: String? = null) :
        this(timeline, style, ExportClip(0, durationMs * 1_000, true), projectName)

    val durationMs get() = (clip.durationUs + 999) / 1_000
    val frameRateFps get() = clip.frameRateFps
    val frameCount get() = clip.frameCount
    val presentationEndUs get() = clip.presentationEndUs

    fun presentationTimeUs(frameIndex: Long): Long = clip.outputPtsUs(frameIndex)
}
