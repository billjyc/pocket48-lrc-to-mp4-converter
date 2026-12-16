package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory

/**
 * 输出规格类别判定（冻结契约 §9.3）。
 * 标准预设 = 冻结分辨率预设 × 冻结帧率集合；其余规格按 Custom 处理（历史/自定义策略相同）。
 */
internal object SpecCategoryClassifier {

    fun categoryOf(spec: OutputSpec): SpecCategory =
        if (OutputPresets.RESOLUTIONS.any { it.width == spec.width && it.height == spec.height } &&
            spec.fps in OutputPresets.FRAME_RATES
        ) {
            SpecCategory.StandardPreset
        } else {
            SpecCategory.Custom
        }
}
