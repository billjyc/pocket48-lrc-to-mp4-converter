package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity

internal sealed interface AiHighlightReviewLoad {
    data class Found(
        val source: AiSourceIdentity,
        val reviews: List<AiHighlightReview>,
        /** 随审核记录一起保存的提交弹幕快照，供冷启动后仍能保持弹幕同步与偏移。 */
        val danmaku: AiDanmaku.Inline? = null,
    ) : AiHighlightReviewLoad

    data object Missing : AiHighlightReviewLoad

    data object Unreadable : AiHighlightReviewLoad
}

/** 本地审核记录存储：按「服务地址 + 账号 + 任务」隔离；损坏 fail-closed 为 Unreadable。 */
internal interface AiHighlightReviewStore {
    suspend fun load(scope: AiAccountScope, jobId: String): AiHighlightReviewLoad

    suspend fun save(
        scope: AiAccountScope,
        jobId: String,
        source: AiSourceIdentity,
        reviews: List<AiHighlightReview>,
        danmaku: AiDanmaku.Inline? = null,
    )
}
