package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft

/** 工作台项目上下文：宿主向 AI 等外部流程传递的不可变项目快照身份。 */
internal data class ProjectContext(
    val projectId: String,
    val revision: Long,
    val assetId: String? = null,
    val assetVersion: Int? = null,
    val fingerprint: String? = null,
)

/** 片段来源：手动创建或从 AI 高光显式加入；两者共用同一项目片段集合。 */
internal enum class ClipOrigin(val wire: String) {
    Manual("manual"),
    AiHighlight("ai"),
    ;

    companion object {
        fun fromWire(value: String?): ClipOrigin? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * 项目片段：只引用素材与推荐记录，不保存位图、视频内容或整份留言。
 * 列表物理顺序即导出顺序；[range] 为半开区间 [startUs, endUs)。
 */
internal data class ProjectClip(
    val id: String,
    val title: String,
    val range: ExportRange,
    val selected: Boolean = true,
    val assetId: String? = null,
    val fingerprint: String? = null,
    /** 账号私有推荐记录的不透明引用；手动片段为 null。 */
    val recommendationRef: String? = null,
    /** 来源标识；旧草稿缺失时按 recommendationRef 推导。 */
    val origin: ClipOrigin = if (recommendationRef != null) ClipOrigin.AiHighlight else ClipOrigin.Manual,
    /** AI 原始推荐区间（只读审计与恢复推荐用）；用户编辑 range 不会改写此字段。 */
    val originalRange: ExportRange? = null,
    /** 加入片段时对应的 AI 结果版本。 */
    val sourceResultVersion: Long? = null,
) {
    val isAiHighlight: Boolean get() = origin == ClipOrigin.AiHighlight
    val endUs: Long? get() = range.endUs
}

internal data class EditList(
    val revision: Long,
    val clips: List<ProjectClip>,
)

/** 工作台功能面板：路由目标的一部分。 */
internal enum class Panel {
    Video, Ai, Template, Style, Canvas, Clips;

    companion object {
        fun restore(name: String?): Panel = when (name) {
            "Ratio" -> Canvas
            else -> entries.firstOrNull { it.name == name } ?: Style
        }
    }
}

/**
 * 项目底片绑定来源：区分自动关联（回放下载/复用）、手动选择、手动替换与主动移除。
 * 手动选择、手动替换与主动移除均受保护，迟到的回放下载或异步校验结果不得覆盖。
 */
internal enum class VideoSelection(val wire: String) {
    Automatic("automatic"),
    ManualPick("manual_pick"),
    ManualReplace("manual_replace"),
    Removed("removed"),
    ;

    companion object {
        fun fromWire(value: String?): VideoSelection? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * 打开项目目标：由首页最近项目或 AI 历史任务发出，宿主在编辑器 ready 后消费一次。
 * [requestId] 持久化在 SavedStateHandle 中，旋转重建不重复消费。
 */
internal data class OpenTarget(
    val projectId: String,
    val panel: Panel? = null,
    val jobId: String? = null,
    val requestId: String,
)

internal fun ProjectDraft.toContext(assetVersion: Int? = null, fingerprint: String? = null): ProjectContext =
    ProjectContext(
        projectId = id,
        revision = revision,
        assetId = videoSourceId,
        assetVersion = assetVersion,
        fingerprint = fingerprint,
    )

internal fun ProjectDraft.editList(): EditList = EditList(revision = revision, clips = clips)
