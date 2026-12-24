package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

internal interface CustomTemplates {
    /** 成功写入模板库后通知首页和管理页重新读取列表。 */
    val changes: Flow<Unit> get() = emptyFlow()

    suspend fun list(): List<CustomVideoTemplate>
    suspend fun importImage(uri: String): BackgroundImage
    /** 试用必须有完整资源。管理时允许缺图以便修复。使用时间由项目提交成功后单独记录。 */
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
