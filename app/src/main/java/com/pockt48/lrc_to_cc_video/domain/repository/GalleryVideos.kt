package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo

internal interface GalleryVideos {
    suspend fun find(uri: String): GalleryVideo?
}
