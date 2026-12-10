package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

internal data class ProjectDraft(
    val id: String,
    val imported: ImportedComments,
    val style: VideoStyle,
    val source: CommentSource? = null,
    val baseline: VideoStyle = VideoStyle(),
    val previewPositionMs: Long? = null,
)

internal interface ProjectDrafts {
    suspend fun restore(): ProjectDraft?
    suspend fun replace(draft: ProjectDraft)
    suspend fun updateStyle(id: String, style: VideoStyle)
    suspend fun updatePosition(id: String, positionMs: Long)
}
