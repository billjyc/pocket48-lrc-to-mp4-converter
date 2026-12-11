package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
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
)

internal interface ProjectDrafts {
    suspend fun restore(): ProjectDraft?
    suspend fun replace(draft: ProjectDraft)
    suspend fun rename(id: String, name: String)
    suspend fun delete(id: String)
    suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange? = null)
    suspend fun updateVideo(id: String, videoSourceId: String?)
    suspend fun updatePosition(id: String, positionUs: Long)
}
