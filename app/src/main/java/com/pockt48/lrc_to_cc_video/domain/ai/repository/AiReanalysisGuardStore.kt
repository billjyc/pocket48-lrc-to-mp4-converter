package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard

/** 按「服务地址 + 账号 + jobId」隔离的重新推荐未确认结果保护记录。 */
internal interface AiReanalysisGuardStore {
    suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard?

    suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard)

    suspend fun clear(scope: AiAccountScope, jobId: String)
}
