package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution

/** 能力状态的展示文案；仅翻译领域结果，不参与允许/禁止决策。 */
internal data class CapabilityNotice(
    @param:StringRes val text: Int,
    val error: Boolean,
)

/**
 * 将领域能力/策略状态映射为现有提示区域的单条文案：
 * - 只有真正匹配 VERIFIED 记录（Available + Allow）才展示已验证；
 * - 声明 Supported 本身不展示为 VERIFIED；
 * - QueryFailed 不展示为明确不支持；
 * - 空 Registry 导致的未验证不展示为设备不支持。
 */
internal fun capabilityNoticeOf(capability: EditorCapabilityState): CapabilityNotice? {
    if (capability.error != null) {
        return CapabilityNotice(R.string.capability_status_environment_error, error = true)
    }
    if (capability.loading) {
        return CapabilityNotice(R.string.capability_status_checking, error = false)
    }
    val policy = capability.policy ?: return null
    return when (policy) {
        is ExportPolicyResolution.PendingDecision ->
            CapabilityNotice(R.string.capability_status_pending_decision, error = true)
        is ExportPolicyResolution.Resolved -> when (policy.policy) {
            ExportPolicy.Allow -> if (capability.capabilityState == CapabilityState.Available) {
                CapabilityNotice(R.string.capability_status_verified_available, error = false)
            } else {
                CapabilityNotice(R.string.capability_status_allowed, error = false)
            }
            ExportPolicy.AllowWithWarning -> if (capability.declaration == CapabilityQueryResult.QueryFailed) {
                CapabilityNotice(R.string.capability_status_query_failed_warning, error = false)
            } else {
                CapabilityNotice(R.string.capability_status_unverified_warning, error = false)
            }
            ExportPolicy.ResolveThenDecide ->
                CapabilityNotice(R.string.capability_status_resolve_then_decide, error = false)
            ExportPolicy.Block -> when {
                capability.declaration == CapabilityQueryResult.Unsupported ->
                    CapabilityNotice(R.string.capability_status_unsupported, error = true)
                capability.environment == EnvironmentResolution.Incomplete ->
                    CapabilityNotice(R.string.capability_status_environment_incomplete, error = true)
                capability.spec?.fps in setOf(24, 25) ->
                    CapabilityNotice(R.string.capability_status_fps_gate, error = true)
                else -> CapabilityNotice(R.string.capability_status_unverified_block, error = true)
            }
        }
    }
}

/** 顶栏导出按钮的 UI 启用条件（仅展示/交互层；业务层执行前仍会再次校验）。 */
internal fun editorCapabilityPermitsExport(capability: EditorCapabilityState): Boolean {
    if (capability.loading || capability.error != null) return false
    // 尚未解析出有效策略决议时不得误呈现为允许；Superseded 等待重试期间保持未解析。
    val policy = capability.policy ?: return false
    return when (policy) {
        is ExportPolicyResolution.PendingDecision -> false
        is ExportPolicyResolution.Resolved ->
            policy.policy == ExportPolicy.Allow || policy.policy == ExportPolicy.AllowWithWarning
    }
}
