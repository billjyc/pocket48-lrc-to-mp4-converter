package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.policy.ExportPolicyGate
import kotlin.math.abs

/**
 * 输出规格浮层使用的分辨率档位（冻结契约 OutputPresets.RESOLUTIONS）。
 * 480p 按 D-003 使用 Custom(854,480)，不扩展 VideoSize 枚举；
 * 其余档位与既有 16:9 预设一一对应，避免把历史自定义尺寸误标为标准档位。
 */
internal val STANDARD_RESOLUTION_SIZES: List<VideoFrameSize> = listOf(
    VideoFrameSize.Custom(854, 480),
    VideoSize.LANDSCAPE_MEDIUM,
    VideoSize.LANDSCAPE_LARGE,
)

internal fun standardResolutionIndex(size: VideoFrameSize): Int? =
    STANDARD_RESOLUTION_SIZES.indexOfFirst { it == size }.takeIf { it >= 0 }

internal fun standardResolutionSize(index: Int): VideoFrameSize =
    STANDARD_RESOLUTION_SIZES[index]

private const val ASPECT_RATIO_TOLERANCE = 0.01

/** 宽松识别 16:9 档位（854×480 与 1280×720 的浮点比例并不完全相等）。 */
internal fun aspectRatioCompatible(current: VideoFrameSize, target: VideoFrameSize): Boolean =
    abs(current.ratio - target.ratio) <= ASPECT_RATIO_TOLERANCE

/** D-025：更改画布比例前必须警示并二次确认；同比例换尺寸不需要确认。 */
internal fun requiresAspectRatioConfirmation(current: VideoFrameSize, target: VideoFrameSize): Boolean =
    current != target && !aspectRatioCompatible(current, target)

internal fun outputSpecSummary(size: VideoFrameSize, frameRateFps: Int): String =
    "${size.width}×${size.height} · $frameRateFps fps"

/**
 * 24/25 FPS 为独立硬门禁（PD-4/D-036）：仅当当前规格已取得匹配 VERIFIED 且策略允许执行时才可选用。
 * 不把“未知其他帧率”的验证状态推测为可用；30/50/60 可自由选择并由实际策略展示禁用/警告原因。
 */
internal fun outputFrameRateOptionEnabled(state: EditorUiState, frameRateFps: Int): Boolean {
    if (frameRateFps !in OutputPresets.FRAME_RATES) return false
    if (frameRateFps != 24 && frameRateFps != 25) return true
    if (!state.ready || !state.capabilityAppliesToCurrentState) return false
    val capability = state.capability
    if (capability.loading || capability.error != null) return false
    if (capability.spec?.fps != frameRateFps) return false
    if (capability.verifiedMatch !is VerifiedMatchResult.Matched) return false
    return ExportPolicyGate.permitsExecution(capability.policy)
}

/** 能力状态徽标：五态 CapabilityState 与查询生命周期/待决状态分开呈现。 */
@StringRes
internal fun outputCapabilityStateLabelOf(state: EditorUiState): Int {
    if (!state.capabilityAppliesToCurrentState) return R.string.output_capability_state_loading
    val capability = state.capability
    if (capability.error != null) return R.string.output_capability_state_error
    if (capability.loading) return R.string.output_capability_state_loading
    return when (capability.capabilityState) {
        CapabilityState.Available -> R.string.output_capability_state_available
        CapabilityState.Unverified -> R.string.output_capability_state_unverified
        CapabilityState.Unsupported -> R.string.output_capability_state_unsupported
        CapabilityState.NotQueried -> R.string.output_capability_state_not_queried
        CapabilityState.QueryFailed -> R.string.output_capability_state_query_failed
        null -> when (capability.policy) {
            is ExportPolicyResolution.PendingDecision -> R.string.output_capability_state_pending_decision
            is ExportPolicyResolution.Resolved ->
                if (capability.policy.policy == ExportPolicy.ResolveThenDecide) {
                    R.string.output_capability_state_loading
                } else {
                    R.string.output_capability_state_not_queried
                }
            null -> R.string.output_capability_state_loading
        }
    }
}

/** 只有对应当前项目/规格/模式的结果才可展示；旧请求结果一律按加载中处理。 */
internal fun outputCapabilityNoticeOf(state: EditorUiState): CapabilityNotice {
    if (!state.capabilityAppliesToCurrentState) {
        return CapabilityNotice(R.string.capability_status_checking, error = false)
    }
    val capability = state.capability
    if (capability.error != null) {
        return CapabilityNotice(R.string.capability_status_environment_error, error = true)
    }
    if (capability.loading) {
        return CapabilityNotice(R.string.capability_status_checking, error = false)
    }
    return capabilityNoticeOf(capability)
        ?: CapabilityNotice(R.string.capability_status_checking, error = false)
}

internal fun outputCapabilityResolving(state: EditorUiState): Boolean {
    if (!state.capabilityAppliesToCurrentState || state.capability.loading) return false
    val policy = state.capability.policy
    return policy is ExportPolicyResolution.Resolved && policy.policy == ExportPolicy.ResolveThenDecide
}
