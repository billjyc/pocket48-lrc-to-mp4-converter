package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import kotlinx.coroutines.flow.StateFlow

/**
 * 本地音频提取、OSS 直传、核验与幂等创建任务的共享契约。
 * 任务由应用级任务执行器持有，页面退出不取消任务；进程重启后通过 [restore] 恢复持久记录。
 */
internal interface AiAudioUploads {
    val states: StateFlow<Map<String, AiUploadTaskState>>

    fun observe(taskId: String): StateFlow<AiUploadTaskState?>

    suspend fun submit(request: AiAudioUploadRequest): AiUploadTaskStart

    suspend fun restore(): List<AiUploadTaskState>

    suspend fun resume(taskId: String): Boolean

    suspend fun cancel(taskId: String)
}
