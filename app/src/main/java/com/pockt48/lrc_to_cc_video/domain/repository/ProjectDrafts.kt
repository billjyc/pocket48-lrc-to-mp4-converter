package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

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
    /** 来源为口袋48回放时缓存解析结果；重开项目不重复查询，旧草稿缺省 null。 */
    val replay: ReplayMediaSource? = null,
    /** 用户手动选择的导出模式；null 表示未选择过（含旧草稿），恢复或更换底片时按素材可用性取默认值。 */
    val exportMode: ExportMode? = null,
    /** 项目级帧率（PD-1）；null 表示旧草稿未记录或尚未选择，恢复时按既有默认规则回落。 */
    val frameRateFps: Int? = null,
    /** 帧率字段类型解析诊断；不改变 [frameRateFps] 原值。 */
    val frameRateFieldState: FrameRateFieldState =
        if (frameRateFps == null) FrameRateFieldState.Uninitialized else FrameRateFieldState.Parsed,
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
    suspend fun updatePosition(id: String, positionUs: Long)
    suspend fun updateExportMode(id: String, mode: ExportMode)
    /** 项目级帧率独立写入；null 表示清除已保存帧率（不自动回填默认值）。 */
    suspend fun updateFrameRate(id: String, frameRateFps: Int?)
}
