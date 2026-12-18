package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import java.io.IOException

/** 保护记录存在但无法读取或解析。调用方必须按 fail-closed 处理，不得视为「无记录」。 */
internal class AiReanalysisGuardUnreadableException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

/** 按「服务地址 + 账号 + jobId」隔离的重新推荐未确认结果保护记录。 */
internal interface AiReanalysisGuardStore {
    /** 返回 null 仅表示确实没有记录；记录损坏或读取失败抛出 [AiReanalysisGuardUnreadableException]。 */
    suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard?

    suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard)

    /** 仅当当前记录的操作 ID 与 [operationId] 一致时清除，避免异步清除误删后续操作的保护记录。返回是否已清除。 */
    suspend fun clearIfOperation(scope: AiAccountScope, jobId: String, operationId: String): Boolean
}
