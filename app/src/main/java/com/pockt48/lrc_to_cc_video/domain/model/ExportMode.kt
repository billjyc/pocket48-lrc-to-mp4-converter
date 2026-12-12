package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 导出模式。Phase 10.4 起由显式状态表达，不再按「是否存在视频」隐式决定，
 * 使用户可以带着素材只导出纯弹幕视频。
 */
internal enum class ExportMode {
    /** 背景 + 视频 + 弹幕，原声是否保留由 [VideoStyle.videoKeepAudio] 决定。 */
    Composition,

    /** 背景 + 弹幕，不含视频图层与音轨。 */
    PureDanmu,
    ;

    /** 该模式在给定素材下是否可提交；素材失效时只能走纯弹幕。 */
    fun allowedFor(video: VideoAsset?): Boolean = this == PureDanmu || video?.available == true

    companion object {
        /** 有可用视频默认完整合成，否则只能纯弹幕。 */
        fun defaultFor(video: VideoAsset?): ExportMode =
            if (video?.available == true) Composition else PureDanmu

        /**
         * 旧记录缺少 `mode` 时回落纯弹幕：Phase 10.4 之前的导出记录只可能来自纯弹幕路径，
         * 这样历史任务不会被误标为合成。
         */
        fun restore(name: String?): ExportMode = entries.firstOrNull { it.name == name } ?: PureDanmu
    }
}
