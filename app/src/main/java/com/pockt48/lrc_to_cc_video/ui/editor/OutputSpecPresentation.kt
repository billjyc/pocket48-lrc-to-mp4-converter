package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.visualSize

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

/** 比例一级面板的固定选项：16:9、9:16、1:1、4:3、3:4；不含历史 8:3 与自定义宽高。 */
internal val RATIO_PANEL_ASPECTS: List<VideoAspect> = listOf(
    VideoAspect.Landscape,
    VideoAspect.Portrait,
    VideoAspect.Square,
    VideoAspect.LandscapeClassic,
    VideoAspect.PortraitClassic,
)

/** 无法保档时交给用户明确选档。设备能力查询独立于尺寸映射。 */
internal fun ratioTargetSize(current: VideoFrameSize, aspect: VideoAspect): VideoFrameSize? =
    ratioTargetSize(current, aspect.label)

internal fun ratioTargetSize(current: VideoFrameSize, aspect: String): VideoFrameSize? {
    if (current.visualAspect == aspect) return current
    val edge = minOf(current.width, current.height)
    if (edge in listOf(480, 720, 1080)) return visualSize(aspect, edge)
    val target = VideoAspect.entries.firstOrNull { it.label == aspect } ?: return null
    return (current as? VideoSize)?.withAspect(target)
}

internal fun aspectRatioCompatible(current: VideoFrameSize, target: VideoFrameSize): Boolean =
    current.visualAspect == target.visualAspect

/** D-025：更改画布比例前必须警示并二次确认；同比例换尺寸不需要确认。 */
internal fun requiresAspectRatioConfirmation(current: VideoFrameSize, target: VideoFrameSize): Boolean =
    current != target && !aspectRatioCompatible(current, target)

internal fun outputSpecSummary(size: VideoFrameSize, frameRateFps: Int): String =
    "${size.width}×${size.height} · $frameRateFps fps"

internal fun outputFrameRateOptionEnabled(frameRateFps: Int): Boolean =
    frameRateFps in OutputPresets.FRAME_RATES

/**
 * 导出模式说明文案。仅有单一模式时区分原因：无可用视频时提示先去导入视频；
 * 有视频但项目没有弹幕时只能完整合成，避免显示「导入可用视频后才能切换」的误导文案。
 */
@StringRes
internal fun exportModeHelpOf(modes: List<ExportMode>, mode: ExportMode): Int = when {
    modes.size <= 1 && mode == ExportMode.Composition -> R.string.workbench_mode_composition_only_help
    modes.size <= 1 -> R.string.workbench_mode_locked_help
    mode == ExportMode.Composition -> R.string.workbench_mode_composition_help
    else -> R.string.workbench_mode_pure_danmu_help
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
