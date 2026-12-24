package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLayerTest {
    @Test
    fun switchingFromCropToFitRecentersOnlyAnInvisibleAxis() {
        val video = VideoMetadata(
            displayName = "portrait", durationUs = 1_000_000, rotationDegrees = 90,
            displayWidth = 540, displayHeight = 960, frameRate = 30f,
            containerMime = null, videoMime = null, audioMime = null, hasAudio = false,
            sizeBytes = 1000, hdr = false, seekable = true, modifiedMs = 0L,
        )
        val crop = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoRegion = NormalizedRect(.75f, .25f, 1.75f, 1.25f),
            videoFitMode = VideoFitMode.Crop,
        )
        assertEquals(crop, crop.keepVideoVisible(video))
        val fit = crop.copy(videoFitMode = VideoFitMode.Fit)
        val visible = fit.keepVideoVisible(video)
        assertEquals(NormalizedRect(0f, .25f, 1f, 1.25f), visible.videoRegion)
        assertEquals(visible, visible.keepVideoVisible(video))
        assertEquals(fit, fit.keepVideoVisible(null))
    }

    @Test
    fun portraitSelectionTracksFitGesturesWithoutChangingTheCropWindowAspect() {
        val video = VideoMetadata(
            displayName = "portrait", durationUs = 1_000_000, rotationDegrees = 90,
            displayWidth = 540, displayHeight = 960, frameRate = 30f,
            containerMime = null, videoMime = null, audioMime = null, hasAudio = false,
            sizeBytes = 1000, hdr = false, seekable = true, modifiedMs = 0L,
        )
        val output = VideoSize.LANDSCAPE_LARGE
        val layout = NormalizedRect.Full
        val selection = videoSelectionBounds(layout, output, video, VideoFitMode.Fit)
        assertEquals(607.5f, selection.width * output.width, .01f)
        assertEquals(layout, videoSelectionBounds(layout, output, video, VideoFitMode.Crop))

        val target = selection.scaleUniform(.5f, selection.left, selection.top).pan(-.2f, .1f)
        val saved = layout.applySelectionChange(selection, target)
        assertEquals(.5f, saved.width, .001f)
        assertEquals(.5f, saved.height, .001f)
        val restored = videoSelectionBounds(saved, output, video, VideoFitMode.Fit)
        assertEquals(target.left, restored.left, 1f / output.width)
        assertEquals(target.bottom, restored.bottom, 1f / output.height)
    }

    @Test
    fun `fit centers a portrait video inside a landscape canvas`() {
        val bounds = videoContentBounds(
            region = PixelBounds(0, 0, 1920, 1080),
            videoWidthPx = 540,
            videoHeightPx = 960,
            mode = VideoFitMode.Fit,
        )

        // 9:16 素材放进 1920×1080：高度撑满，宽约 607.5px 并水平居中。
        assertEquals(607.5f, bounds.width, 0.01f)
        assertEquals(1080f, bounds.height, 0.01f)
        assertEquals(656.25f, bounds.left, 0.01f)
        assertEquals(0f, bounds.top, 0.01f)
    }

    @Test
    fun `crop fills the region and overflows vertically`() {
        val bounds = videoContentBounds(
            region = PixelBounds(0, 0, 1920, 1080),
            videoWidthPx = 540,
            videoHeightPx = 960,
            mode = VideoFitMode.Crop,
        )

        assertEquals(1920f, bounds.width, 0.01f)
        assertEquals(3413.33f, bounds.height, 0.01f)
        assertEquals(0f, bounds.left, 0.01f)
        assertEquals(-1166.67f, bounds.top, 0.01f)
    }

    @Test
    fun `fit keeps the source aspect ratio and stays inside an offset region`() {
        val region = PixelBounds(100, 200, 500, 600)

        val bounds = videoContentBounds(region, 1080, 1920, VideoFitMode.Fit)

        assertEquals(400f, bounds.height, 0.01f)
        assertEquals(225f, bounds.width, 0.01f)
        assertEquals(187.5f, bounds.left, 0.01f)
        assertEquals(200f, bounds.top, 0.01f)
        assertEquals(1080f / 1920f, bounds.width / bounds.height, 0.0001f)
    }

    @Test
    fun `crop keeps the source aspect ratio when the region is wider`() {
        val region = PixelBounds(0, 0, 800, 200)

        val bounds = videoContentBounds(region, 1080, 1920, VideoFitMode.Crop)

        assertEquals(800f, bounds.width, 0.01f)
        assertEquals(1422.22f, bounds.height, 0.01f)
        assertEquals(0f, bounds.left, 0.01f)
        assertEquals(-611.11f, bounds.top, 0.01f)
        assertEquals(1080f / 1920f, bounds.width / bounds.height, 0.0001f)
    }

    @Test
    fun `region bounds round outwards so the video never leaves a seam`() {
        val region = NormalizedRect(.1001f, .2003f, .8999f, .7997f)

        val bounds = videoRegionBounds(region, 1280, 480)

        assertEquals(128, bounds.left)
        assertEquals(96, bounds.top)
        assertEquals(1152, bounds.right)
        assertEquals(384, bounds.bottom)
    }

    @Test
    fun `danmu source time subtracts the offset exactly once`() {
        assertEquals(130_000_000L, danmuSourceUs(projectTimeUs = 130_000_000L, danmuOffsetUs = 0L))
        assertEquals(140_000_000L, danmuSourceUs(projectTimeUs = 130_000_000L, danmuOffsetUs = -10_000_000L))
        assertEquals(129_900_000L, danmuSourceUs(projectTimeUs = 130_000_000L, danmuOffsetUs = 100_000L))
    }

    @Test
    fun `danmu source time can be negative before the first comment`() {
        assertEquals(-500_000L, danmuSourceUs(projectTimeUs = 0L, danmuOffsetUs = 500_000L))
    }

    @Test
    fun `offset shifts the timeline once and the two mappings stay equivalent`() {
        val comments = listOf(Comment(1_000L, "a", "a"), Comment(2_000L, "b", "b"))
        val shifted = VideoStyle(offsetMs = 500).timeline(comments)

        assertEquals(listOf(1_500L, 2_500L), shifted.map { it.timeMs })
        // 平移后的时间线按 projectTimeUs 直接查表（offsetUs=0）。
        assertEquals(1_500_000L, danmuSourceUs(projectTimeUs = 1_500_000L, danmuOffsetUs = 0L))
        // 未平移的时间线按公式换算，落回同一条原始留言；两者只取其一，不得叠加。
        assertEquals(comments[0].timeMs * 1_000, danmuSourceUs(projectTimeUs = 1_500_000L, danmuOffsetUs = 500_000L))
    }

    @Test
    fun `timeline clamps negative results to zero`() {
        val comments = listOf(Comment(300L, "a", "a"))

        assertEquals(listOf(0L), VideoStyle(offsetMs = -1_000).timeline(comments).map { it.timeMs })
    }
}
