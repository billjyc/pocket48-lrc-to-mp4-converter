package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

internal interface CustomTemplates {
    suspend fun list(): List<CustomVideoTemplate>
    suspend fun importImage(uri: String): BackgroundImage
    suspend fun open(id: String, use: Boolean): VideoStyle
    suspend fun save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate
    suspend fun markUsed(id: String)
    suspend fun rename(id: String, name: String)
    suspend fun duplicate(id: String, name: String)
    suspend fun delete(id: String)
    suspend fun discardDraft(image: BackgroundImage)
    suspend fun supportsOutput(size: VideoFrameSize): Boolean
    suspend fun supportedOutputs(sizes: List<VideoFrameSize>): Set<VideoFrameSize>
    suspend fun outputSizes(image: BackgroundImage): List<VideoFrameSize>
}
