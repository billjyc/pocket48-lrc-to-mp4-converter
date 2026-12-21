package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectClipRulesTest {
    private val video = VideoAsset(
        id = "asset-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/test/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "long.mp4",
            durationUs = 1_816_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    @Test
    fun validateRangeEnforcesHalfOpenBoundsAndOneFrameMinimum() {
        val duration = 1_816_000_000L
        assertTrue(ProjectClipRules.validateRange(0L, 10_000_000L, duration, 30).valid)
        assertEquals(ClipRangeError.NegativeStart, ProjectClipRules.validateRange(-1L, 10L, duration, 30).error)
        assertEquals(ClipRangeError.MissingEnd, ProjectClipRules.validateRange(0L, null, duration, 30).error)
        assertEquals(ClipRangeError.ZeroDurationSource, ProjectClipRules.validateRange(0L, 10L, 0L, 30).error)
        assertEquals(ClipRangeError.NonPositiveDuration, ProjectClipRules.validateRange(10L, 10L, duration, 30).error)
        assertEquals(ClipRangeError.NonPositiveDuration, ProjectClipRules.validateRange(10L, 5L, duration, 30).error)
        assertEquals(ClipRangeError.OutOfBounds, ProjectClipRules.validateRange(duration - 1_000L, duration + 1L, duration, 30).error)
        assertEquals(ClipRangeError.TooShort, ProjectClipRules.validateRange(1_000L, 1_000L + 33_333L, duration, 30).error)
        assertTrue("30fps 恰好一帧（向上取整）合法", ProjectClipRules.validateRange(1_000L, 1_000L + 33_334L, duration, 30).valid)
        assertEquals(16_667L, ProjectClipRules.frameStepUs(60))
        assertEquals(41_667L, ProjectClipRules.frameStepUs(24))
        assertEquals(40_000L, ProjectClipRules.frameStepUs(25))
        // 长视频高精度边界不溢出、不截断。
        val tailStart = duration - 41_667L
        assertTrue(ProjectClipRules.validateRange(tailStart, duration, duration, 24).valid)
    }

    @Test
    fun defaultNewRangeStartsAtPlayheadDefaultsTenSecondsAndClampsTail() {
        val duration = 1_816_000_000L
        val start = ProjectClipRules.defaultNewRange(playheadUs = 0L, durationUs = duration, frameRateFps = 30)
        assertEquals(0L, start.startUs)
        assertEquals(10_000_000L, start.endUs)
        assertTrue(start.valid)

        val atTwoMinutes = ProjectClipRules.defaultNewRange(120_000_000L, duration, 30)
        assertEquals(120_000_000L, atTwoMinutes.startUs)
        assertEquals(130_000_000L, atTwoMinutes.endUs)

        val tail = ProjectClipRules.defaultNewRange(playheadUs = duration, durationUs = duration, frameRateFps = 30)
        assertEquals(duration - 33_334L, tail.startUs)
        assertEquals(duration, tail.endUs)
        assertTrue(tail.valid)

        val nearTail = ProjectClipRules.defaultNewRange(playheadUs = duration - 5_000_000L, durationUs = duration, frameRateFps = 30)
        assertEquals(duration - 5_000_000L, nearTail.startUs)
        assertEquals(duration, nearTail.endUs)
        assertTrue(nearTail.valid)

        assertEquals(
            ClipRangeError.ZeroDurationSource,
            ProjectClipRules.defaultNewRange(0L, 0L, 30).error,
        )
        assertEquals(
            ClipRangeError.TooShort,
            ProjectClipRules.defaultNewRange(0L, 33_333L, 30).error,
        )
    }

    @Test
    fun nudgeEdgeStepsByFrameAndKeepsOneFrameAndBounds() {
        val duration = 100_000_000L
        val start = ClipRangeCheck(5_000_000L, 8_000_000L, valid = true)
        val endForward = ProjectClipRules.nudgeEdge(start, ClipEdge.End, 1, duration, 30)
        assertEquals(5_000_000L, endForward.startUs)
        assertEquals(8_033_334L, endForward.endUs)
        assertTrue(endForward.valid)
        val endBack = ProjectClipRules.nudgeEdge(start, ClipEdge.End, -1, duration, 30)
        assertEquals(7_966_666L, endBack.endUs)
        val startBack = ProjectClipRules.nudgeEdge(start, ClipEdge.Start, -1, duration, 30)
        assertEquals(4_966_666L, startBack.startUs)
        assertEquals(8_000_000L, startBack.endUs)
        val startForward = ProjectClipRules.nudgeEdge(start, ClipEdge.Start, 1, duration, 30)
        assertEquals(5_033_334L, startForward.startUs)

        // 不允许把范围压到小于一帧或超出素材范围。
        val tiny = ClipRangeCheck(5_000_000L, 5_033_334L, valid = true)
        val compressed = ProjectClipRules.nudgeEdge(tiny, ClipEdge.End, -1, duration, 30)
        assertEquals(5_000_000L, compressed.startUs)
        assertEquals(5_033_334L, compressed.endUs)
        val startPush = ProjectClipRules.nudgeEdge(tiny, ClipEdge.Start, 1, duration, 30)
        assertTrue("最小一帧片段前移起点应被限制住而不是变成非法区间", startPush.valid)
        assertEquals(5_000_000L, startPush.startUs)
        assertEquals(5_033_334L, startPush.endUs)

        val atStart = ClipRangeCheck(0L, 1_000_000L, valid = true)
        assertEquals(0L, ProjectClipRules.nudgeEdge(atStart, ClipEdge.Start, -1, duration, 30).startUs)
        val atEnd = ClipRangeCheck(duration - 1_000_000L, duration, valid = true)
        assertEquals(duration, ProjectClipRules.nudgeEdge(atEnd, ClipEdge.End, 1, duration, 30).endUs)
    }

    @Test
    fun defaultTitlesStayLocalAndAvoidDuplicatesWithoutCloudText() {
        assertEquals("片段 1", ProjectClipRules.nextDefaultTitle(emptyList()))
        val existing = listOf(
            ProjectClip("a", "片段 1", ExportRange(0L, 1_000_000L)),
            ProjectClip("b", "手动片段", ExportRange(0L, 1_000_000L)),
        )
        assertEquals("片段 2", ProjectClipRules.nextDefaultTitle(existing))
        assertEquals("片段 2", ProjectClipRules.normalizeTitle("   ", 2))
        assertEquals("我的片段", ProjectClipRules.normalizeTitle("  我的片段 ", 2))
        val gap = listOf(ProjectClip("c", "片段 2", ExportRange(0L, 1_000_000L)))
        assertEquals("片段 1", ProjectClipRules.nextDefaultTitle(gap))
    }

    @Test
    fun manualAndAiClipsKeepOriginAndOriginalRangeIsolatedFromEdits() {
        val import = AiClipImport(
            recommendationRef = ProjectClipRules.recommendationRef("s|u", "job-1", 2L, "h1"),
            effectiveRange = ExportRange(12_500_000L, 30_000_000L, keepContext = true),
            originalRange = ExportRange(11_000_000L, 41_000_000L, keepContext = true),
            sourceResultVersion = 2L,
            assetId = "asset-1",
            fingerprint = "fp-1",
        )
        val ai = ProjectClipRules.aiClip("clip-ai", "片段 1", import)
        assertEquals(ClipOrigin.AiHighlight, ai.origin)
        assertTrue(ai.isAiHighlight)
        assertEquals(12_500_000L, ai.range.startUs)
        assertEquals(ExportRange(11_000_000L, 41_000_000L, keepContext = true), ai.originalRange)
        assertEquals(2L, ai.sourceResultVersion)
        assertEquals(import.recommendationRef, ai.recommendationRef)

        val edited = ProjectClipRules.editedClip(
            ai,
            "本地改名",
            ExportRange(13_000_000L, 29_000_000L, keepContext = false),
        )
        assertEquals("本地改名", edited.title)
        assertEquals(13_000_000L, edited.range.startUs)
        assertEquals(29_000_000L, edited.range.endUs)
        assertEquals(true, edited.range.keepContext)
        assertEquals("编辑片段不得改写 AI 原始推荐区间", ai.originalRange, edited.originalRange)
        assertEquals(ai.recommendationRef, edited.recommendationRef)
        assertEquals(ClipOrigin.AiHighlight, edited.origin)

        val restored = ProjectClipRules.restoredRecommendation(edited, 100_000_000L, 30)
        assertNotNull(restored)
        assertEquals(11_000_000L, restored!!.range.startUs)
        assertEquals(41_000_000L, restored.range.endUs)
        assertEquals("本地改名", restored.title)
        assertEquals(edited.selected, restored.selected)
        assertEquals(edited.originalRange, restored.originalRange)

        val manual = ProjectClipRules.manualClip(
            "m1", "手动", ExportRange(1_000_000L, 2_000_000L), "asset-1", "fp-1",
        )
        assertEquals(ClipOrigin.Manual, manual.origin)
        assertFalse(manual.isAiHighlight)
        assertNull(manual.originalRange)
        assertNull(ProjectClipRules.restoredRecommendation(manual, 100_000_000L, 30))
        assertNull(
            "原始推荐区间超出当前素材时不可恢复",
            ProjectClipRules.restoredRecommendation(
                edited.copy(originalRange = ExportRange(90_000_000L, 120_000_000L)),
                100_000_000L,
                30,
            ),
        )
    }

    @Test
    fun moveClipUsesStableIdsAndPreservesOrderSemantics() {
        val clips = listOf(
            ProjectClip("a", "A", ExportRange(0L, 1_000_000L)),
            ProjectClip("b", "B", ExportRange(1_000_000L, 2_000_000L)),
            ProjectClip("c", "C", ExportRange(2_000_000L, 3_000_000L)),
            ProjectClip("d", "D", ExportRange(3_000_000L, 4_000_000L)),
        )
        assertEquals(listOf("b", "a", "c", "d"), ProjectClipRules.moveClip(clips, "a", "b", placeAfter = true).map { it.id })
        assertEquals(listOf("b", "c", "a", "d"), ProjectClipRules.moveClip(clips, "a", "c", placeAfter = true).map { it.id })
        assertEquals(listOf("a", "c", "d", "b"), ProjectClipRules.moveClip(clips, "b", "d", placeAfter = true).map { it.id })
        assertEquals(listOf("a", "b", "c", "d"), ProjectClipRules.moveClip(clips, "b", "a", placeAfter = true).map { it.id })
        assertEquals("b", ProjectClipRules.moveClip(clips, "b", null, placeAfter = false).first().id)
        assertEquals("b", ProjectClipRules.moveClip(clips, "b", null, placeAfter = true).last().id)
        assertEquals(clips, ProjectClipRules.moveClip(clips, "a", "a", placeAfter = true))
        assertEquals(clips, ProjectClipRules.moveClip(clips, "a", "missing", placeAfter = true))
        assertEquals(clips, ProjectClipRules.moveClip(clips, "missing", "a", placeAfter = true))
        assertEquals("移动只改变顺序不改变片段身份", clips.map { it.id }.toSet(), ProjectClipRules.moveClip(clips, "a", "d", placeAfter = true).map { it.id }.toSet())
    }

    @Test
    fun selectionOperationsPreserveOrderAndFields() {
        val clips = listOf(
            ProjectClip("a", "A", ExportRange(0L, 1_000_000L), selected = true),
            ProjectClip("b", "B", ExportRange(1_000_000L, 2_000_000L), selected = false),
            ProjectClip("c", "C", ExportRange(2_000_000L, 3_000_000L), selected = true),
        )
        val toggled = ProjectClipRules.withSelection(clips, "b", true)
        assertEquals(listOf("a", "b", "c"), toggled.map { it.id })
        assertTrue(toggled.all { it.selected })
        val cleared = ProjectClipRules.clearSelection(toggled)
        assertTrue(cleared.none { it.selected })
        val all = ProjectClipRules.selectAll(cleared)
        assertTrue(all.all { it.selected })
        assertEquals(listOf("A", "B", "C"), all.map { it.title })
        assertEquals(clips, ProjectClipRules.withSelection(clips, "missing", false))
    }

    @Test
    fun exportContractReportsSelectedOrderRangesDurationAndInvalidReasons() {
        val videoDurationUs = 1_816_000_000L
        val clips = listOf(
            ProjectClip("ai", "片段 1", ExportRange(522_000_000L, 564_000_000L), selected = true, assetId = "asset-1", fingerprint = "fp-1", origin = ClipOrigin.AiHighlight, recommendationRef = "ai:x", originalRange = ExportRange(522_000_000L, 564_000_000L)),
            ProjectClip("manual", "片段 2", ExportRange(2_000_000L, 5_000_000L), selected = true, assetId = "asset-1", fingerprint = "fp-1"),
            ProjectClip("unselected", "片段 3", ExportRange(6_000_000L, 7_000_000L), selected = false),
            ProjectClip("missing-asset", "片段 4", ExportRange(6_000_000L, 7_000_000L), selected = true, assetId = "asset-x", fingerprint = "fp-x"),
            ProjectClip("out-of-bounds", "片段 5", ExportRange(videoDurationUs - 1_000L, videoDurationUs + 1_000L), selected = true, assetId = "asset-1", fingerprint = "fp-1"),
            ProjectClip("fingerprint", "片段 6", ExportRange(6_000_000L, 7_000_000L), selected = false, assetId = "asset-1", fingerprint = "fp-old"),
        )
        val contract = ProjectClipRules.buildContract("project-1", video, clips, videoDurationUs, 30)
        assertEquals("project-1", contract.projectId)
        assertEquals(listOf("ai", "manual", "unselected", "missing-asset", "out-of-bounds", "fingerprint"), contract.orderedClips.map { it.id })
        assertEquals(listOf("ai", "manual", "unselected"), contract.validClips.map { it.clip.id })
        assertEquals(listOf("ai", "manual", "missing-asset", "out-of-bounds"), contract.selectedClips.map { it.id })
        assertEquals("按用户顺序返回选中有效片段", listOf("ai", "manual"), contract.orderedSelected.map { it.clip.id })
        assertEquals(42_000_000L, contract.orderedSelected[0].durationUs)
        assertEquals(3_000_000L, contract.orderedSelected[1].durationUs)
        assertEquals(45_000_000L, contract.totalSelectedDurationUs)
        assertEquals(4, contract.selectedCount)
        assertEquals(
            listOf("missing-asset" to ClipIssueReason.AssetChanged, "out-of-bounds" to ClipIssueReason.OutOfBounds),
            contract.invalidSelected.map { it.clipId to it.reason },
        )
        assertEquals(3, contract.invalidClips.size)
        assertTrue(contract.hasInvalidSelected)

        val unavailable = ProjectClipRules.buildContract(
            "project-1",
            video.copy(access = VideoAssetAccess.Unavailable),
            listOf(ProjectClip("a", "A", ExportRange(0L, 1_000_000L), assetId = "asset-1", fingerprint = "fp-1")),
            videoDurationUs,
            30,
        )
        assertEquals(ClipIssueReason.AssetUnavailable, unavailable.invalidClips.single().reason)

        val noVideo = ProjectClipRules.buildContract(
            "project-1",
            null,
            listOf(ProjectClip("a", "A", ExportRange(0L, 1_000_000L), assetId = "asset-1")),
            videoDurationUs,
            30,
        )
        assertEquals(ClipIssueReason.AssetMissing, noVideo.invalidClips.single().reason)

        val emptySelected = ProjectClipRules.buildContract(
            "project-1",
            video,
            listOf(ProjectClip("a", "A", ExportRange(0L, 1_000_000L), selected = false)),
            videoDurationUs,
            30,
        )
        assertTrue("空选择合法", emptySelected.hasSelected.not())
        assertEquals(0L, emptySelected.totalSelectedDurationUs)
        assertTrue(emptySelected.invalidSelected.isEmpty())
        assertEquals(1, emptySelected.validClips.size)
    }

    @Test
    fun rangeLimitUsesActualVideoDurationWhenOutputOrCommentsAreLonger() {
        val shortVideo = video.copy(metadata = video.metadata.copy(durationUs = 10_000_000L))
        assertEquals(10_000_000L, ProjectClipRules.rangeDurationUs(shortVideo, fallbackDurationUs = 120_000_000L))
        assertEquals(120_000_000L, ProjectClipRules.rangeDurationUs(null, fallbackDurationUs = 120_000_000L))
        val tooLong = ProjectClip(
            id = "beyond-video",
            title = "越界片段",
            range = ExportRange(11_000_000L, 15_000_000L),
            assetId = "asset-1",
            fingerprint = "fp-1",
        )
        val contract = ProjectClipRules.buildContract(
            projectId = "p",
            video = shortVideo,
            clips = listOf(tooLong),
            durationUs = 120_000_000L,
            frameRateFps = 30,
        )
        assertEquals(listOf("beyond-video"), contract.invalidClips.map { it.clipId })
        assertEquals(ClipIssueReason.OutOfBounds, contract.invalidClips.single().reason)
        assertTrue(contract.invalidSelected.isNotEmpty())
        val tail = ProjectClipRules.defaultNewRange(
            playheadUs = 0L,
            durationUs = ProjectClipRules.rangeDurationUs(shortVideo, 120_000_000L),
            frameRateFps = 30,
        )
        assertEquals(10_000_000L, tail.endUs)
        assertTrue(tail.valid)
        val clamp = ProjectClipRules.validateRange(11_000_000L, 15_000_000L, ProjectClipRules.rangeDurationUs(shortVideo, 120_000_000L), 30)
        assertEquals(ClipRangeError.OutOfBounds, clamp.error)
    }

    @Test
    fun overlappingAndDuplicateManualClipsAreAllowed() {
        val duration = 100_000_000L
        val first = ProjectClipRules.manualClip(
            "m1", "片段 1", ExportRange(1_000_000L, 5_000_000L), "asset-1", "fp-1",
        )
        val duplicate = ProjectClipRules.manualClip(
            "m2", "片段 1", ExportRange(1_000_000L, 5_000_000L), "asset-1", "fp-1",
        )
        val overlap = ProjectClipRules.manualClip(
            "m3", "片段 2", ExportRange(3_000_000L, 9_000_000L), "asset-1", "fp-1",
        )
        val contract = ProjectClipRules.buildContract("p", video, listOf(first, duplicate, overlap), duration, 30)
        assertEquals(3, contract.validClips.size)
        assertEquals(3, contract.selectedCount)
        assertEquals(14_000_000L, contract.totalSelectedDurationUs)
        assertNull(ProjectClipRules.validateRange(1_000_000L, 5_000_000L, duration, 30).error)
    }

    @Test
    fun recommendationRefIsOpaqueDeterministicAndScoped() {
        val address = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
        val scopeA = AiAccountScope.of(address, "demo")
        val scopeB = AiAccountScope.of(address, "other")
        val ref = ProjectClipRules.recommendationRef("${scopeA.server.baseUrl}|${scopeA.account}", "job-secret", 2L, "highlight-secret")
        assertEquals(ref, ProjectClipRules.recommendationRef("${scopeA.server.baseUrl}|${scopeA.account}", "job-secret", 2L, "highlight-secret"))
        assertFalse(ref.contains("job-secret"))
        assertFalse(ref.contains("highlight-secret"))
        assertFalse(ref.contains("demo"))
        assertNotEquals(
            ref,
            ProjectClipRules.recommendationRef("${scopeA.server.baseUrl}|${scopeA.account}", "job-secret", 3L, "highlight-secret"),
        )
        assertNotEquals(
            ref,
            ProjectClipRules.recommendationRef("${scopeB.server.baseUrl}|${scopeB.account}", "job-secret", 2L, "highlight-secret"),
        )
        assertNotEquals(
            ref,
            ProjectClipRules.recommendationRef("${scopeA.server.baseUrl}|${scopeA.account}", "job-secret", 2L, "highlight-2"),
        )
        assertTrue(ref.startsWith("ai:"))
    }
}
