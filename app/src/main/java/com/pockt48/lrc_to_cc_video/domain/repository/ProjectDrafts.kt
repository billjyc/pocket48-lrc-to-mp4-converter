package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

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
    /** 项目上次使用的导出模式（用户手动选择优先，更换底片后的默认模式也会记录）；null 表示未记录，恢复时按素材可用性取默认值。旧草稿缺省 null。 */
    val exportMode: ExportMode? = null,
)

internal interface ProjectDrafts {
    suspend fun restore(): ProjectDraft?
    suspend fun replace(draft: ProjectDraft)
    suspend fun rename(id: String, name: String)
    suspend fun delete(id: String)
    suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange? = null)
    suspend fun updateVideo(id: String, videoSourceId: String?)
    suspend fun updatePosition(id: String, positionUs: Long)
    suspend fun updateExportMode(id: String, mode: ExportMode)
}
