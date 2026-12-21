package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.toContext

/**
 * 草稿帧率字段的数据类型解析状态（与业务合法性分离）。
 * - [Uninitialized]：字段缺失、JSON null 或尚未选择；
 * - [Parsed]：类型/范围解析成功，值保存在 [ProjectDraft.frameRateFps]（可能仍业务非法）；
 * - [InvalidType]：类型非法或超出 Int 范围，原值未进入应用层，仅保留诊断。
 */
internal enum class FrameRateFieldState { Uninitialized, Parsed, InvalidType }

internal data class ProjectDraft(
    val id: String,
    val imported: ImportedComments,
    val style: VideoStyle,
    val source: CommentSource? = null,
    val baseline: VideoStyle = VideoStyle(),
    val previewPositionUs: Long? = null,
    val exportRange: ExportRange = ExportRange(),
    /** 引用的本地视频素材 ID；null 表示纯弹幕模式。 */
    val videoSourceId: String? = null,
    /** 底片绑定来源；旧草稿缺失时默认自动关联，兼容历史项目。 */
    val videoSelection: VideoSelection = VideoSelection.Automatic,
    /** 来源为口袋48回放时缓存解析结果；重开项目不重复查询，旧草稿缺省 null。 */
    val replay: ReplayMediaSource? = null,
    /** 用户手动选择的导出模式；null 表示未选择过（含旧草稿），恢复或更换底片时按素材可用性取默认值。 */
    val exportMode: ExportMode? = null,
    /** 项目级帧率（PD-1）；null 表示旧草稿未记录或尚未选择，恢复时按既有默认规则回落。 */
    val frameRateFps: Int? = null,
    /** 帧率字段类型解析诊断；不改变 [frameRateFps] 原值。 */
    val frameRateFieldState: FrameRateFieldState =
        if (frameRateFps == null) FrameRateFieldState.Uninitialized else FrameRateFieldState.Parsed,
    /** 实质修改（样式、视频、区间、片段、名称等）递增的版本号；浏览位置写入不推进。 */
    val revision: Long = 0L,
    /** 项目片段列表；v1 草稿缺省为空，物理顺序即导出顺序。 */
    val clips: List<ProjectClip> = emptyList(),
    /** 当前选中的片段 ID；null 表示未选中。 */
    val activeClipId: String? = null,
)

internal interface ProjectDrafts {
    suspend fun restore(): ProjectDraft?
    /** Switch to a previously saved project, if present. */
    suspend fun open(id: String): ProjectDraft? = null
    suspend fun replace(draft: ProjectDraft)
    suspend fun rename(id: String, name: String)
    suspend fun delete(id: String)
    suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange? = null)
    suspend fun updateVideo(id: String, videoSourceId: String?)
    /**
     * 原子写入底片引用与绑定来源，避免素材 ID 与手动保护标记分开落盘产生竞态。
     * 默认实现仅转交 [updateVideo]，供未关心绑定来源的轻量 Fake 兼容。
     */
    suspend fun updateVideoBinding(id: String, videoSourceId: String?, selection: VideoSelection) {
        updateVideo(id, videoSourceId)
    }
    suspend fun updatePosition(id: String, positionUs: Long)
    suspend fun updateExportMode(id: String, mode: ExportMode)
    /** 项目级帧率独立写入；null 表示清除已保存帧率（不自动回填默认值）。 */
    suspend fun updateFrameRate(id: String, frameRateFps: Int?)

    /**
     * 修复未完成的迁移日志与最近项目索引（从活跃/归档清单重建并按 ID 去重）。
     * 幂等；默认实现为兼容轻量 Fake 不执行任何操作。
     */
    suspend fun repairIndex() {}
}

/**
 * 条件修改结果：所有写操作在仓库锁内基于最新清单执行；
 * 冲突时只有明确允许的片段编辑可重放一次，删除、重排必须重载。
 */
internal sealed interface ProjectEditResult {
    data class Applied(val snapshot: ProjectDraft) : ProjectEditResult
    data class Conflict(val latest: ProjectDraft) : ProjectEditResult
    data object Missing : ProjectEditResult
    data class StorageFailure(val cause: Throwable) : ProjectEditResult
}

internal fun interface ProjectDraftMutation {
    /** 基于最新草稿生成修改后的草稿；返回对象本身表示无变更。 */
    fun apply(latest: ProjectDraft): ProjectDraft

    /**
     * 版本冲突时是否允许基于最新草稿重放一次。
     * 仅当被修改的目标片段在最新草稿中未变化时返回 true；删除、重排返回 false。
     */
    fun canReplayOnConflict(latest: ProjectDraft): Boolean = false
}

/** 按项目 ID 读写与条件提交草稿；与 ProjectDrafts 共用同一把锁和清单写入口。 */
internal interface ProjectEditRepository {
    suspend fun read(id: String): ProjectDraft?

    suspend fun commit(
        id: String,
        expectedRevision: Long,
        mutation: ProjectDraftMutation,
    ): ProjectEditResult
}

internal fun ProjectDraft.context() = toContext()

/** 草稿清单来自更高版本：保持原文件只读，提示升级应用。 */
internal class UnsupportedProjectVersionException(val version: Int) :
    IllegalStateException("项目清单来自更高版本（v$version），请升级应用后打开；原文件已保留")

/** 草稿清单损坏：原文件已隔离保留，可恢复其他项目。 */
internal class CorruptProjectException(
    val sourceFile: java.io.File,
    val quarantineFile: java.io.File?,
    cause: Throwable,
) : IllegalStateException("项目清单损坏，已隔离保留原文件", cause)

internal class ProjectStorageException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)
