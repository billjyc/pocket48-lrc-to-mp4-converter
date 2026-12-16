package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** 输出规格类别：标准预设来自冻结分辨率与帧率集合，其余按自定义处理。 */
class SpecCategoryClassifierTest {

    @Test
    fun frozenResolutionsWithFrozenFrameRatesAreStandardPresets() {
        for (preset in OutputPresets.RESOLUTIONS) {
            for (fps in OutputPresets.FRAME_RATES) {
                assertEquals(
                    SpecCategory.StandardPreset,
                    SpecCategoryClassifier.categoryOf(OutputSpec(preset.width, preset.height, fps)),
                )
            }
        }
    }

    @Test
    fun otherResolutionsOrFrameRatesAreCustom() {
        assertEquals(SpecCategory.Custom, SpecCategoryClassifier.categoryOf(OutputSpec(1280, 480, 30)))
        assertEquals(SpecCategory.Custom, SpecCategoryClassifier.categoryOf(OutputSpec(1600, 900, 30)))
        assertEquals(SpecCategory.Custom, SpecCategoryClassifier.categoryOf(OutputSpec(1280, 720, 29)))
        assertEquals(SpecCategory.Custom, SpecCategoryClassifier.categoryOf(OutputSpec(854, 480, 29)))
    }
}
