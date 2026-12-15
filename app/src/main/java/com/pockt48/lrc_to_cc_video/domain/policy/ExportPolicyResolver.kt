package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult

/**
 * 导出策略解析器（Rev.2.2 Final Patch 3 §3.5 / §9.1 / §9.2）。
 * 决策顺序：Unsupported 前置硬禁止 → 环境状态 → 防御性检查 → 24/25 FPS 硬门禁 → 通用策略矩阵。
 */
internal object ExportPolicyResolver {

    const val DECISION_AMBIGUOUS_ENCODER_MATCH = "ambiguous-encoder-match"
    const val DECISION_QUERY_FAILED_MATCHED = "query-failed-matched"
    const val DECISION_NOT_QUERIED_MATCHED = "not-queried-matched"

    private val FPS_GATE = setOf(24, 25)

    fun resolve(
        fps: Int,
        specCategory: SpecCategory,
        environmentResolution: EnvironmentResolution,
        capabilityQueryResult: CapabilityQueryResult,
        verifiedMatchResult: VerifiedMatchResult,
    ): ExportPolicyResolution {
        // 前置硬禁止（最高优先级）：Unsupported 无条件 Block，先于环境状态。
        if (capabilityQueryResult == CapabilityQueryResult.Unsupported) {
            return resolved(ExportPolicy.Block)
        }
        // 第一层：环境状态。
        when (environmentResolution) {
            EnvironmentResolution.Pending -> return resolved(ExportPolicy.ResolveThenDecide)
            EnvironmentResolution.Incomplete -> return resolved(ExportPolicy.Block)
            is EnvironmentResolution.Ready -> Unit
        }
        return resolveAfterEnvironment(fps, specCategory, capabilityQueryResult, verifiedMatchResult)
    }

    private fun resolveAfterEnvironment(
        fps: Int,
        specCategory: SpecCategory,
        capabilityQueryResult: CapabilityQueryResult,
        verifiedMatchResult: VerifiedMatchResult,
    ): ExportPolicyResolution {
        // 第二层：VerifiedMatchResult 防御性处理（覆盖所有帧率，先于 FPS 门禁）。
        when (verifiedMatchResult) {
            VerifiedMatchResult.EnvironmentPending -> return resolved(ExportPolicy.ResolveThenDecide)
            VerifiedMatchResult.EnvironmentIncomplete -> return resolved(ExportPolicy.Block)
            VerifiedMatchResult.NotMatched,
            is VerifiedMatchResult.Matched,
            is VerifiedMatchResult.Ambiguous,
            -> Unit
        }
        // 第三层：24/25 FPS 硬门禁（仅 24/25 FPS 进入，Custom 不能绕过）。
        if (fps in FPS_GATE) {
            when (verifiedMatchResult) {
                VerifiedMatchResult.EnvironmentPending -> return resolved(ExportPolicy.ResolveThenDecide)
                VerifiedMatchResult.EnvironmentIncomplete -> return resolved(ExportPolicy.Block)
                VerifiedMatchResult.NotMatched -> return resolved(ExportPolicy.Block)
                is VerifiedMatchResult.Ambiguous -> return ambiguousPendingDecision()
                is VerifiedMatchResult.Matched -> Unit
            }
        }
        // 第四层：通用策略矩阵（§9.2）。
        return resolveGeneralMatrix(specCategory, capabilityQueryResult, verifiedMatchResult)
    }

    private fun resolveGeneralMatrix(
        specCategory: SpecCategory,
        capabilityQueryResult: CapabilityQueryResult,
        verifiedMatchResult: VerifiedMatchResult,
    ): ExportPolicyResolution = when (capabilityQueryResult) {
        CapabilityQueryResult.Unsupported -> resolved(ExportPolicy.Block)
        CapabilityQueryResult.NotQueried -> when (verifiedMatchResult) {
            VerifiedMatchResult.EnvironmentPending -> resolved(ExportPolicy.ResolveThenDecide)
            VerifiedMatchResult.EnvironmentIncomplete -> resolved(ExportPolicy.Block)
            VerifiedMatchResult.NotMatched -> resolved(ExportPolicy.ResolveThenDecide)
            is VerifiedMatchResult.Matched -> pending(
                DECISION_NOT_QUERIED_MATCHED,
                "能力查询未执行但存在匹配 VERIFIED 记录，待产品裁决",
            )
            is VerifiedMatchResult.Ambiguous -> ambiguousPendingDecision()
        }
        CapabilityQueryResult.QueryFailed -> when (verifiedMatchResult) {
            VerifiedMatchResult.EnvironmentPending -> resolved(ExportPolicy.ResolveThenDecide)
            VerifiedMatchResult.EnvironmentIncomplete -> resolved(ExportPolicy.Block)
            VerifiedMatchResult.NotMatched -> resolved(ExportPolicy.AllowWithWarning)
            is VerifiedMatchResult.Matched -> pending(
                DECISION_QUERY_FAILED_MATCHED,
                "能力查询失败但存在匹配 VERIFIED 记录，待产品裁决",
            )
            is VerifiedMatchResult.Ambiguous -> ambiguousPendingDecision()
        }
        is CapabilityQueryResult.Supported -> when (verifiedMatchResult) {
            VerifiedMatchResult.EnvironmentPending -> resolved(ExportPolicy.ResolveThenDecide)
            VerifiedMatchResult.EnvironmentIncomplete -> resolved(ExportPolicy.Block)
            VerifiedMatchResult.NotMatched -> when (specCategory) {
                SpecCategory.StandardPreset -> resolved(ExportPolicy.Block)
                SpecCategory.Historical, SpecCategory.Custom -> resolved(ExportPolicy.AllowWithWarning)
            }
            is VerifiedMatchResult.Matched -> resolved(ExportPolicy.Allow)
            is VerifiedMatchResult.Ambiguous -> ambiguousPendingDecision()
        }
    }

    private fun ambiguousPendingDecision(): ExportPolicyResolution =
        pending(DECISION_AMBIGUOUS_ENCODER_MATCH, "命中多条编码器 VERIFIED 记录，待人工裁决")

    private fun resolved(policy: ExportPolicy): ExportPolicyResolution =
        ExportPolicyResolution.Resolved(policy)

    private fun pending(decisionId: String, reason: String): ExportPolicyResolution =
        ExportPolicyResolution.PendingDecision(decisionId, reason)
}
