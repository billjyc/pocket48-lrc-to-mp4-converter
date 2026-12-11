package com.pockt48.lrc_to_cc_video.domain.model

/** 导出渲染引擎。任务提交时固定，运行中不切换。 */
internal enum class ExportEngineKind {
    /** 自研 MediaCodec + EGL 管线（Phase 9 及更早）。 */
    Legacy,

    /** Media3 Transformer + CanvasOverlay（Phase 9.2 候选）。 */
    Media3;

    companion object {
        fun restore(name: String?): ExportEngineKind =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Legacy
    }
}
