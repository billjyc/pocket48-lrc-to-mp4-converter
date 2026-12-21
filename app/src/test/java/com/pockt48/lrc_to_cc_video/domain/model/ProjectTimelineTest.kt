package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTimelineTest {
    private fun video(
        durationUs: Long = 1_816_000_000L,
        fingerprint: String = "fp-long",
        available: Boolean = true,
    ) = VideoAsset(
        id = "video-long",
        fingerprint = fingerprint,
        access = if (available) VideoAssetAccess.File("/tmp/video-long.mp4") else VideoAssetAccess.Unavailable,
        metadata = VideoMetadata(
            displayName = "replay-30m16s.mp4",
            durationUs = durationUs,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1_024,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    @Test
    fun viewportMapsFiveMinuteWindowAndClampsInverseTransform() {
        val viewport = TimelineViewport(
            totalDurationUs = 1_816_000_000L,
            visibleStartUs = 300_000_000L,
            visibleDurationUs = 300_000_000L,
        )
        // 05:00–10:00 窗口，08:42 = 522s 位于 74%。
        assertEquals(0.74f, viewport.xForTime(522_000_000L, 100f) / 100f, 0.0001f)
        assertEquals(740f, viewport.xForTime(522_000_000L, 1_000f), 0.01f)
        val inverse = viewport.timeAtX(740f, 1_000f)
        assertTrue("逆变换误差过大：$inverse", kotlin.math.abs(inverse - 522_000_000L) <= 1_000L)
        assertEquals(300_000_000L, viewport.timeAtX(-200f, 1_000f))
        assertEquals(600_000_000L, viewport.timeAtX(1_500f, 1_000f))
        assertEquals(
            listOf(300_000_000L, 375_000_000L, 450_000_000L, 525_000_000L, 600_000_000L),
            viewport.tickTimes(4),
        )
    }

    @Test
    fun viewportZoomKeepsFocusAndClampsPanAndReveal() {
        val full = TimelineViewport.full(1_816_000_000L)
        val zoomed = full.zoomed(2f, focusTimeUs = 522_000_000L)
        assertEquals(908_000_000L, zoomed.visibleDurationUs)
        val beforeFraction = (522_000_000.0 - full.visibleStartUs) / full.visibleDurationUs
        val afterFraction = (522_000_000.0 - zoomed.visibleStartUs) / zoomed.visibleDurationUs
        assertEquals(beforeFraction.toFloat(), afterFraction.toFloat(), 0.0005f)
        val mappedBack = zoomed.timeAtX(zoomed.xForTime(522_000_000L, 800f), 800f)
        assertTrue("映射回焦点误差过大：$mappedBack", kotlin.math.abs(mappedBack - 522_000_000L) <= 2_000L)

        assertEquals(0L, zoomed.panByPixels(10_000f, 800f).visibleStartUs)
        val pannedRight = zoomed.panByPixels(-100f, 800f)
        assertTrue(pannedRight.visibleStartUs > zoomed.visibleStartUs)
        assertEquals(
            1_816_000_000L - zoomed.visibleDurationUs,
            pannedRight.panByPixels(-100_000f, 800f).visibleStartUs,
        )

        val revealed = zoomed.reveal(1_500_000_000L)
        assertTrue(revealed.visibleStartUs <= 1_500_000_000L && 1_500_000_000L <= revealed.visibleEndUs)
        assertEquals(zoomed, zoomed.reveal(zoomed.visibleStartUs + 10_000_000L))
    }

    @Test
    fun durationPolicyUsesSourceForAutoOutputAndAllowsTailBrowsing() {
        val timeline = listOf(
            Comment(12_528L, "甲", "开始"),
            Comment(1_787_565L, "乙", "结束"),
        )
        val asset = video()
        // 原片 30:16，留言末条 29:47.565：输出与可浏览时长都以原片为基准，允许访问尾部。
        assertEquals(1_816_000L, ProjectDurationPolicy.outputDurationMs(VideoStyle(), timeline, asset))
        assertEquals(1_816_000_000L, ProjectDurationPolicy.accessibleDurationUs(VideoStyle(), timeline, asset))

        // 纯弹幕沿用末条留言 + 3 秒尾段。
        assertEquals(1_790_565L, ProjectDurationPolicy.outputDurationMs(VideoStyle(), timeline, null))

        // 显式时长只约束输出，不限制浏览原片尾部。
        val shortStyle = VideoStyle(durationMs = 5_000)
        assertEquals(5_000L, ProjectDurationPolicy.outputDurationMs(shortStyle, timeline, asset))
        assertEquals(1_816_000_000L, ProjectDurationPolicy.accessibleDurationUs(shortStyle, timeline, asset))

        // 无视频且显式时长短于留言末条时，仍可浏览到留言有效时长。
        val longTimeline = listOf(Comment(3_000_000L, "甲", "很久以后"))
        assertEquals(1_800_000L, ProjectDurationPolicy.outputDurationMs(shortStyle.copy(durationMs = 1_800_000), longTimeline, null))
        assertEquals(
            3_003_000_000L,
            ProjectDurationPolicy.accessibleDurationUs(shortStyle.copy(durationMs = 1_800_000), longTimeline, null),
        )
    }

    @Test
    fun prepareExportUsesUnifiedDurationAndAppliesOffsetOnlyOnce() {
        val raw = listOf(
            Comment(12_528L, "甲", "开始"),
            Comment(1_787_565L, "乙", "结束"),
        )
        val style = VideoStyle(offsetMs = 500)
        val timeline = style.timeline(raw)
        assertEquals(listOf(13_028L, 1_788_065L), timeline.map { it.timeMs })
        // 已偏移时间线直接与项目时间比较，不再二次叠加偏移。
        val plan = PrepareExportUseCase()(timeline, style, video = video(), mode = ExportMode.Composition)
        assertEquals(1_816_000L, plan.durationMs)
        assertEquals(1_816_000_000L, plan.clip.endUs)
        assertEquals(1_788_065L, plan.timeline.last().timeMs)

        val negative = VideoStyle(offsetMs = -500)
        val shifted = negative.timeline(raw)
        val negativePlan = PrepareExportUseCase()(shifted, negative, video = video(), mode = ExportMode.Composition)
        assertEquals(1_816_000L, negativePlan.durationMs)
        assertEquals(1_787_065L, negativePlan.timeline.last().timeMs)
    }

    @Test
    fun locatorConvertsHalfOpenMillisecondRangesAndValidatesBoundaries() {
        val asset = video()
        val highlight = ProjectLocator.aiRange(
            projectId = "project-a",
            video = asset,
            startMs = 522_000L,
            endMs = 564_000L,
            sourceDurationMs = 1_816_000L,
            title = "灯塔旁的日落",
            kind = LocateKind.Highlight,
        )
        assertTrue(highlight is LocateResolution.Valid)
        val valid = highlight as LocateResolution.Valid
        assertEquals(522_000_000L, valid.target.startUs)
        assertEquals(564_000_000L, valid.target.endUs)
        assertEquals(1_260L, valid.clip.frameCount)
        assertEquals("project-a", valid.target.projectId)
        assertEquals("video-long", valid.target.assetId)
        assertEquals("fp-long", valid.target.assetFingerprint)

        // 允许定位到原片尾部 30:10。
        val tail = ProjectLocator.aiRange(
            projectId = "project-a", video = asset, startMs = 1_810_000L, endMs = 1_816_000L,
            sourceDurationMs = 1_816_000L, title = "尾部", kind = LocateKind.Chapter,
        )
        assertTrue(tail is LocateResolution.Valid)

        val invalidCases = listOf(
            "缺失项目" to ProjectLocator.aiRange(null, asset, 0L, 1_000L, 1_816_000L, "x", LocateKind.Clip),
            "原片不可用" to ProjectLocator.aiRange("p", video(available = false), 0L, 1_000L, 1_816_000L, "x", LocateKind.Clip),
            "来源不一致" to ProjectLocator.aiRange(
                "p", asset, 0L, 1_000L, 1_816_000L, "x", LocateKind.Highlight,
                expectedAssetId = "other", expectedFingerprint = "fp-long",
            ),
            "指纹不一致" to ProjectLocator.aiRange(
                "p", asset, 0L, 1_000L, 1_816_000L, "x", LocateKind.Highlight,
                expectedFingerprint = "fp-old",
            ),
            "负起点" to ProjectLocator.aiRange("p", asset, -1L, 1_000L, 1_816_000L, "x", LocateKind.Highlight),
            "终点不大于起点" to ProjectLocator.aiRange("p", asset, 1_000L, 1_000L, 1_816_000L, "x", LocateKind.Highlight),
            "溢出" to ProjectLocator.aiRange("p", asset, 0L, Long.MAX_VALUE, 1_816_000L, "x", LocateKind.Highlight),
            "超出原片" to ProjectLocator.aiRange("p", asset, 1_815_000L, 1_817_000L, 1_816_000L, "x", LocateKind.Highlight),
        )
        invalidCases.forEach { (label, result) ->
            assertTrue("$label 应被拒绝", result is LocateResolution.Invalid)
        }
    }

    @Test
    fun clipLocatorRejectsStaleAssetsAndOutOfRangeClips() {
        val asset = video()
        val validClip = ProjectClip(
            id = "clip-1",
            title = "尾段",
            range = ExportRange(1_810_000_000L, 1_816_000_000L),
            assetId = "video-long",
            fingerprint = "fp-long",
        )
        val valid = ProjectLocator.clipRange("project-a", asset, 1_816_000_000L, validClip)
        assertTrue(valid is LocateResolution.Valid)
        assertEquals(6_000_000L, (valid as LocateResolution.Valid).clip.durationUs)

        val mismatch = ProjectLocator.clipRange(
            "project-a",
            asset,
            1_816_000_000L,
            validClip.copy(assetId = "another-video"),
        )
        assertTrue(mismatch is LocateResolution.Invalid)

        val unavailable = ProjectLocator.clipRange(
            "project-a",
            video(available = false),
            1_816_000_000L,
            validClip,
        )
        assertTrue(unavailable is LocateResolution.Invalid)

        val outOfBounds = ProjectLocator.clipRange(
            "project-a",
            asset,
            1_800_000_000L,
            validClip,
        )
        assertTrue(outOfBounds is LocateResolution.Invalid)

        val noProject = ProjectLocator.clipRange(null, asset, 1_816_000_000L, validClip)
        assertFalse(noProject is LocateResolution.Valid)
    }
}
