package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.visualSize
import org.junit.Assert.assertEquals
import org.junit.Test

class OutputSpecLabelTest {
    @Test
    fun showsShortLabelForStandardLandscapeSizes() {
        assertEquals("480p", outputSpecLabel(VideoFrameSize.Custom(854, 480)))
        assertEquals("720p", outputSpecLabel(VideoSize.LANDSCAPE_MEDIUM))
        assertEquals("1080p", outputSpecLabel(VideoSize.LANDSCAPE_LARGE))
    }

    @Test
    fun keepsTierAcrossRatiosAndShowsDimensionsForNonstandardSizes() {
        assertEquals("1280×480", outputSpecLabel(VideoSize.MEDIUM))
        assertEquals("960×360", outputSpecLabel(VideoSize.SMALL))
        assertEquals("1920×720", outputSpecLabel(VideoSize.LARGE))
        assertEquals("960×540", outputSpecLabel(VideoSize.LANDSCAPE_SMALL))
        assertEquals("1080p", outputSpecLabel(VideoSize.PORTRAIT_LARGE))
        assertEquals("1080p", outputSpecLabel(VideoSize.SQUARE_MEDIUM))
        for (tier in listOf(480, 720, 1080)) {
            for (aspect in RATIO_PANEL_ASPECTS) {
                val target = requireNotNull(visualSize(aspect.label, tier))
                assertEquals("${tier}p", outputSpecLabel(target))
            }
        }
        assertEquals("1920×1440", outputSpecLabel(VideoSize.LANDSCAPE_CLASSIC_LARGE))
    }

    @Test
    fun neverMislabelsCustomSizesAsStandardPreset() {
        assertEquals("1600×900", outputSpecLabel(VideoFrameSize.Custom(1600, 900)))
        assertEquals("1920×1080", outputSpecLabel(VideoFrameSize.Custom(1920, 1080)))
        assertEquals("1280×720", outputSpecLabel(VideoFrameSize.Custom(1280, 720)))
    }
}
