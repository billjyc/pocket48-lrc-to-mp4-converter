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

    /**
     * 默认按账号+素材指纹+请求快照去重并阻止绕过未确认任务；
     * 仅在用户明确确认新分析时传入 [forceNew] = true（仍不得绕过待核验的创建结果）。
     */
    suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean = false): AiUploadTaskStart

    suspend fun restore(): List<AiUploadTaskState>

    /** 恢复任务来源展示信息：返回持久任务记录关联的本地素材 ID；无记录时返回 null。 */
    suspend fun assetIdFor(taskId: String): String? = null

    suspend fun resume(taskId: String): Boolean

    suspend fun cancel(taskId: String)
}
