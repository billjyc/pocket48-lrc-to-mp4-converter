package com.pockt48.lrc_to_cc_video.domain.model

/** 导出策略决议。区分已决策略与待人工/产品裁决的组合。 */
internal sealed interface ExportPolicyResolution {
    data class Resolved(val policy: ExportPolicy) : ExportPolicyResolution
    data class PendingDecision(val decisionId: String, val reason: String) : ExportPolicyResolution
}
