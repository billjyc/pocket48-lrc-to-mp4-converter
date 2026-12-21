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

/**
 * 成片的实际音轨。成功页与作品记录据此说明后期处理方式，
 * 不依赖编辑器当前状态（项目可能在导出后被改动或重建）。
 */
internal enum class ExportAudioTrack {
    /** 保留素材原声，输出 H.264 / AAC。 */
    Original,

    /** 素材无音轨，或用户关闭了原声。 */
    NoTrack,

    /** 纯弹幕素材，不含视频与音轨。 */
    PureDanmu;

    companion object {
        /** 旧记录没有音轨字段；此前只导出纯弹幕，因此按纯弹幕恢复。 */
        fun restore(name: String?): ExportAudioTrack = entries.firstOrNull { it.name == name } ?: PureDanmu
    }
}

/**
 * 按任务 ID 对账的结果：明确区分已发布、确定未发布与无法确认。
 * 读取异常、记录缺失/损坏或终态写入失败必须归为 [Unknown]，不得视为可安全重试。
 */
internal sealed interface ExportTaskReconciliation {
    /** 已确认发布，可恢复原任务 URI。 */
    data class Published(val state: ExportState.Saved) : ExportTaskReconciliation

    /** 已确认未发布；携带底层失败/取消/中断语义。 */
    data class NotPublished(val state: ExportState) : ExportTaskReconciliation

    /** 无法确认是否已发布，不得开放重试或清理任务日志。 */
    data object Unknown : ExportTaskReconciliation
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
    data class Saved(
        val id: String,
        val uri: String,
        val filename: String,
        val background: ExportBackground? = null,
        val audio: ExportAudioTrack = ExportAudioTrack.PureDanmu,
    ) : ExportState
    data class Failed(
        val id: String,
        val message: String,
        val kind: ExportFailureKind = ExportFailureKind.Unknown,
    ) : ExportState
    data class Cancelled(val id: String) : ExportState
    data class Interrupted(val id: String) : ExportState
}
