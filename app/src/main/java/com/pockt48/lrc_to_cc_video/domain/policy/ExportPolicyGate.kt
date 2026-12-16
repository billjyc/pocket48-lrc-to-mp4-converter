package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec

/**
 * 导出执行门禁对领域策略决议的唯一解释：
 * - 只有 Resolved(Allow) / Resolved(AllowWithWarning) 允许进入实际执行；
 * - Block / ResolveThenDecide / PendingDecision / 未解析策略均不可执行；
 * - AllowWithWarning 允许执行但必须先取得用户对警告的确认；
 * - 策略矩阵本身仍由 [ExportPolicyResolver] 负责，本对象不重复判定矩阵。
 */
internal object ExportPolicyGate {

    private val FPS_GATE = setOf(24, 25)

    fun permitsExecution(policy: ExportPolicyResolution?): Boolean =
        policy is ExportPolicyResolution.Resolved &&
            (policy.policy == ExportPolicy.Allow || policy.policy == ExportPolicy.AllowWithWarning)

    fun requiresWarning(policy: ExportPolicyResolution?): Boolean =
        policy is ExportPolicyResolution.Resolved && policy.policy == ExportPolicy.AllowWithWarning

    fun denialMessage(
        spec: OutputSpec,
        environment: EnvironmentResolution,
        policy: ExportPolicyResolution?,
        declaration: CapabilityQueryResult,
    ): String = when (policy) {
        is ExportPolicyResolution.PendingDecision -> "当前规格等待人工确认，暂不可导出"
        is ExportPolicyResolution.Resolved -> when (policy.policy) {
            ExportPolicy.Allow, ExportPolicy.AllowWithWarning -> ""
            ExportPolicy.ResolveThenDecide -> "正在确认当前规格的设备能力，请稍后重试"
            ExportPolicy.Block -> when {
                declaration == CapabilityQueryResult.Unsupported -> "设备明确不支持当前规格"
                environment == EnvironmentResolution.Incomplete -> "设备环境信息不完整，暂不可导出"
                spec.fps in FPS_GATE -> "当前帧率需通过设备验证后才能导出"
                else -> "当前规格暂不可导出"
            }
        }
        null -> "设备能力策略尚未就绪，请稍后重试"
    }
}
