package com.pockt48.lrc_to_cc_video.data.ai.export

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorization
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorizationEvaluator
import com.pockt48.lrc_to_cc_video.domain.policy.ExportExecutionBinding
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector

/**
 * AI-03 片段导出授权：与 EditorViewModel / ExportCoordinator 共用同一授权评估器与警告令牌持有者；
 * 不提供绕过策略或警告确认的旁路，AllowWithWarning 必须由用户确认后签发单次令牌。
 */
internal class ExportAuthorizationClipAuthorizer(
    coordinator: CapabilityQueryCoordinator,
    environmentCollector: DeviceEnvironmentCollector,
    declarationQuery: DeclarationCapabilityQuery,
    private val warningAuthority: ExportWarningAuthority,
    scope: Any = Any(),
) : AiClipExportAuthorizer {
    private val evaluator = ExportAuthorizationEvaluator(
        coordinator = coordinator,
        environmentCollector = environmentCollector,
        declarationQuery = declarationQuery,
        scope = scope,
    )

    override suspend fun authorize(plan: ExportPlan, warningAccepted: Boolean): AiClipAuthorizeResult {
        val spec = OutputSpec(plan.style.size.width, plan.style.size.height, plan.frameRateFps)
        return when (val auth = evaluator.authorize(spec, plan.mode)) {
            is ExportAuthorization.Denied -> AiClipAuthorizeResult.Denied(auth.message)
            is ExportAuthorization.Authorized -> {
                if (!auth.warningRequired) return AiClipAuthorizeResult.Allowed(null)
                if (!warningAccepted) return AiClipAuthorizeResult.RequiresWarning(WARNING_MESSAGE)
                val token = warningAuthority.issue(ExportExecutionBinding.of(plan, auth.authorizationContext))
                AiClipAuthorizeResult.Allowed(token)
            }
        }
    }

    companion object {
        const val WARNING_MESSAGE = "当前输出规格尚未通过设备验证，或设备能力查询失败，继续导出可能无法完成。请确认后继续。"
    }
}
