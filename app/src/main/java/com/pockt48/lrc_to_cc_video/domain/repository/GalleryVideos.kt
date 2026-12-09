package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import kotlinx.coroutines.flow.Flow

internal interface GalleryVideos {
    val changes: Flow<Unit>
    suspend fun list(): List<GalleryVideo>
    suspend fun delete(uri: String): Boolean
    suspend fun hide(uri: String)
    suspend fun thumbnail(video: GalleryVideo): ByteArray?
    suspend fun rename(video: GalleryVideo, displayName: String)
    suspend fun clearThumbnails()
    suspend fun find(uri: String): GalleryVideo?
}
