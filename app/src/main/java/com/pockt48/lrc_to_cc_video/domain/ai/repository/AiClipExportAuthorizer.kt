package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan

/** 片段导出授权边界：生产实现复用 ExportAuthorizationEvaluator 与 ExportWarningAuthority。 */
internal interface AiClipExportAuthorizer {
    suspend fun authorize(plan: ExportPlan, warningAccepted: Boolean): AiClipAuthorizeResult
}
