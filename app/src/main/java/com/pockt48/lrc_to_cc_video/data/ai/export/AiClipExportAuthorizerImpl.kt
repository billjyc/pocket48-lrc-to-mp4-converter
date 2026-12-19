package com.pockt48.lrc_to_cc_video.data.ai.export

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets

internal class ExportAuthorizationClipAuthorizer : AiClipExportAuthorizer {
    override suspend fun authorize(plan: ExportPlan, warningAccepted: Boolean): AiClipAuthorizeResult {
        if (!plan.frameRateAuthorized || plan.frameRateFps !in OutputPresets.FRAME_RATES) {
            return AiClipAuthorizeResult.Denied("输出帧率无效，请重新选择帧率后再导出")
        }
        return AiClipAuthorizeResult.Allowed(null)
    }
}
