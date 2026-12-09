package com.pockt48.lrc_to_cc_video.domain.model

internal sealed interface ExportState {
    data object Idle : ExportState
    data class Working(
        val id: String,
        val progress: Int = 0,
        val saving: Boolean = false,
        val cancelling: Boolean = false,
        val size: VideoFrameSize? = null,
        val durationMs: Long = 0,
        val frameRateFps: Int = VideoStyle.FPS,
        val startedAtMs: Long? = null,
        val hasWrittenFrames: Boolean = false,
        val templateName: String? = null,
    ) : ExportState
    data class Saved(val id: String, val uri: String, val filename: String) : ExportState
    data class Failed(val id: String, val message: String) : ExportState
    data class Cancelled(val id: String) : ExportState
    data class Interrupted(val id: String) : ExportState
}
