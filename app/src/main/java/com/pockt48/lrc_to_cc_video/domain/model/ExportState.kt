package com.pockt48.lrc_to_cc_video.domain.model

internal enum class ExportBackground {
    Green, Blue, Solid, Picture;

    companion object {
        fun from(style: VideoStyle) = when {
            style.customBackground != null -> Picture
            style.background == VideoStyle.GREEN -> Green
            style.background == VideoStyle.BLUE -> Blue
            else -> Solid
        }
    }
}

/**
 * 导出阶段。比进度百分比更稳定，用于给出「在做什么」而不是「已完成多少」。
 *
 * 设计稿的第 7 阶段「完成」由 [ExportState.Saved] 表达，不在这里重复一个终态值。
 */
internal enum class ExportStage {
    /** 已提交，等后台服务接手。 */
    Waiting,

    /** 校验参数、复制背景图、准备临时文件。 */
    Preparing,

    /** 初始化解码器、编码器与合成器。 */
    Initializing,

    /** 逐帧编码并封装。 */
    Encoding,

    /** 编码结束，核对轨道与时长。 */
    Finalizing,

    /** 写入相册并登记作品。 */
    Saving,
}

internal sealed interface ExportState {
    data object Idle : ExportState
    data class Working(
        val id: String,
        val progress: Int = 0,
        val stage: ExportStage = ExportStage.Waiting,
        val cancelling: Boolean = false,
        val size: VideoFrameSize? = null,
        val durationMs: Long = 0,
        val frameRateFps: Int = VideoStyle.FPS,
        val startedAtMs: Long? = null,
        val templateName: String? = null,
        val projectName: String? = null,
        val clip: ExportClip? = null,
    ) : ExportState
    data class Saved(val id: String, val uri: String, val filename: String, val background: ExportBackground? = null) : ExportState
    data class Failed(
        val id: String,
        val message: String,
        val kind: ExportFailureKind = ExportFailureKind.Unknown,
    ) : ExportState
    data class Cancelled(val id: String) : ExportState
    data class Interrupted(val id: String) : ExportState
}
