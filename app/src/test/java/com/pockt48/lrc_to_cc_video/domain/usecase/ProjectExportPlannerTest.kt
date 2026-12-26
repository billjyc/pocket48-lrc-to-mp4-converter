package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueCodec
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueRecord
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedPlan
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportPreviewItem
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectExportPlannerTest {
    private val planner = ProjectExportPlanner(PrepareExportUseCase())

    private val video = VideoAsset(
        id = "asset-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/test/video.mp4"),
        metadata = VideoMetadata(
            displayName = "long.mp4",
            durationUs = 60_000_000L,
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

    private val timeline = listOf(
        Comment(1_000L, "甲", "第一"),
        Comment(12_000L, "乙", "第二"),
        Comment(20_000L, "丙", "第三"),
        Comment(59_000L, "丁", "末尾"),
    )

    private fun clip(id: String, title: String, startUs: Long, endUs: Long, selected: Boolean = true) = ProjectClip(
        id = id,
        title = title,
        range = ExportRange(startUs, endUs, keepContext = true),
        selected = selected,
        assetId = video.id,
        fingerprint = video.fingerprint,
    )

    private fun input(
        style: VideoStyle = VideoStyle(size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM),
        range: ExportRange = ExportRange(),
        timeline: List<Comment> = this.timeline,
        videoAsset: VideoAsset? = video,
        clips: List<ProjectClip> = emptyList(),
        output: OutputPreferences = OutputPreferences(),
        frameRateFps: Int = 30,
        frameRateAuthorized: Boolean = true,
    ) = ProjectExportInput(
        projectId = "project-1",
        projectName = "海边的傍晚",
        style = style,
        exportRange = range,
        timeline = timeline,
        video = videoAsset,
        clips = clips,
        output = output,
        frameRateFps = frameRateFps,
        frameRateAuthorized = frameRateAuthorized,
        accessibleDurationUs = 60_000_000L,
    )

    @Test
    fun speechOnlyBurnsInCompositionAndFollowsSourceTimeAcrossCuts() {
        val track = SpeechTrack(listOf(SpeechCue(2000, 3000, "早"), SpeechCue(10000, 12000, "晚")))
        val editor = input(
            style = VideoStyle(speech = track, offsetMs = 2000),
            clips = listOf(clip("b", "晚", 10_000_000, 13_000_000), clip("a", "早", 2_000_000, 5_000_000)),
        )
        for (content in listOf(ExportContent.SourceOnly, ExportContent.PureDanmu)) {
            val choice = ProjectExportChoice(content, ExportScope.Full, Delivery.Separate)
            assertNull(planner.buildSinglePlan(editor, choice).style.speech)
        }
        val choice = ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate)
        val merged = planner.buildSinglePlan(editor, choice)
        val timeline = requireNotNull(merged.concatenation)
        val speech = requireNotNull(merged.style.speech)
        assertEquals("晚", speech.at(requireNotNull(timeline.sourceTimeUs(0)))?.text)
        assertNull(speech.at(requireNotNull(timeline.sourceTimeUs(2_500_000))))
        assertEquals("早", speech.at(requireNotNull(timeline.sourceTimeUs(3_000_000)))?.text)
        val spec = planner.buildBatchSpec(editor, choice.copy(delivery = Delivery.Separate), "batch", 1L)
        val batch = ProjectExportBatch("batch", editor.projectId, ExportContent.Composition, Delivery.Separate)
        val json = ProjectExportQueueCodec.encode(ProjectExportQueueRecord(spec, batch))
        val saved = requireNotNull(ProjectExportQueueCodec.decode(json)).spec
        assertEquals(track, planner.buildPlanForSpec(saved, saved.items.first(), video).style.speech)
    }

    @Test
    fun availableContentsAndScopesFollowProjectCapabilities() {
        val videoOnly = input(timeline = emptyList())
        assertEquals(listOf(ExportContent.Composition, ExportContent.SourceOnly), ProjectExportRules.contentOptions(videoOnly))
        assertFalse(ProjectExportRules.contentAvailable(videoOnly, ExportContent.PureDanmu))

        val danmuOnly = input(videoAsset = null)
        assertEquals(listOf(ExportContent.PureDanmu), ProjectExportRules.contentOptions(danmuOnly))
        assertEquals(listOf(ExportScope.Full), ProjectExportRules.scopeOptions(danmuOnly))

        val both = input(range = ExportRange(1_000_000L, 8_000_000L), clips = listOf(clip("c1", "一", 1_000_000L, 4_000_000L)))
        assertEquals(
            listOf(ExportContent.PureDanmu, ExportContent.Composition, ExportContent.SourceOnly),
            ProjectExportRules.contentOptions(both),
        )
        assertEquals(listOf(ExportScope.Full, ExportScope.Range, ExportScope.Selected), ProjectExportRules.scopeOptions(both))
    }

    @Test
    fun deliveryOffersConcatenateOnlyForMultipleSelectedClips() {
        val one = input(clips = listOf(clip("c1", "一", 1_000_000L, 4_000_000L)))
        assertEquals(listOf(Delivery.Separate), ProjectExportRules.deliveryOptions(one, ExportScope.Selected))
        val two = input(
            clips = listOf(
                clip("c1", "一", 1_000_000L, 4_000_000L),
                clip("c2", "二", 5_000_000L, 8_000_000L),
            ),
        )
        assertEquals(listOf(Delivery.Separate, Delivery.Concatenate), ProjectExportRules.deliveryOptions(two, ExportScope.Selected))
        assertEquals(listOf(Delivery.Separate), ProjectExportRules.deliveryOptions(two, ExportScope.Full))
    }

    @Test
    fun selectedPreviewUsesUserOrderDurationAndUniqueNames() {
        val input = input(
            clips = listOf(
                clip("c1", "第一段", 10_000_000L, 13_000_000L),
                clip("c2", "第二段", 2_000_000L, 5_000_000L, selected = false),
                clip("c3", "第三段", 4_000_000L, 6_000_000L),
            ),
        )
        val preview = ProjectExportRules.preview(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
        )
        assertTrue(preview.canSubmit)
        assertEquals(listOf("c1", "c3"), preview.items.map { it.clipId })
        assertEquals(5_000_000L, preview.totalDurationUs)
        assertEquals(2, preview.outputCount)
        val names = preview.items.mapNotNull { it.outputName }
        assertEquals(2, names.distinct().size)
        assertTrue(names[0].contains("01"))
        assertTrue(names[1].contains("02"))
    }

    @Test
    fun concatenatedPreviewReportsSingleOutputFile() {
        val input = input(
            clips = listOf(
                clip("c1", "第一段", 10_000_000L, 13_000_000L),
                clip("c3", "第三段", 4_000_000L, 6_000_000L),
            ),
        )
        val preview = ProjectExportRules.preview(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
        )
        assertTrue(preview.canSubmit)
        assertEquals(2, preview.items.size)
        assertEquals(1, preview.outputCount)
        assertTrue(preview.outputFileName.orEmpty().endsWith("_合并.mp4"))
    }

    @Test
    fun invalidSelectedClipBlocksSubmissionWithConcreteReason() {
        val input = input(
            clips = listOf(
                clip("c1", "越界片段", 10_000_000L, 70_000_000L),
                clip("c2", "有效片段", 1_000_000L, 4_000_000L),
            ),
        )
        val preview = ProjectExportRules.preview(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
        )
        assertFalse(preview.canSubmit)
        assertEquals(1, preview.invalidIssues.size)
        val issue = preview.invalidIssues.single()
        assertEquals("c1", issue.clipId)
        assertTrue(issue.displayText().contains("越界片段"))
        assertNotNull(preview.blockedReason)
    }

    @Test
    fun sourceOnlyClearsTimelineBackgroundAndUsesBlackLetterbox() {
        val input = input(
            style = VideoStyle(
                size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM,
                offsetMs = 500,
                durationMs = 5_000,
                videoKeepAudio = true,
            ),
        )
        val plan = planner.buildSinglePlan(
            input,
            ProjectExportChoice(ExportContent.SourceOnly, ExportScope.Full, Delivery.Separate),
        )
        assertEquals(ExportMode.Composition, plan.mode)
        assertTrue(plan.timeline.isEmpty())
        assertEquals(VideoStyle.BLACK, plan.style.background)
        assertNull(plan.style.customBackground)
        assertEquals(0, plan.style.offsetMs)
        assertEquals(60_000_000L, plan.clip.durationUs)
        assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original, plan.audio)
    }

    @Test
    fun compositionClipKeepsOffsetOnceAndAllowsTailBeyondExplicitShortDuration() {
        // 项目时间线已应用一次 offsetMs；导出不得再调用 style.timeline 二次偏移。
        val style = VideoStyle(
            size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM,
            offsetMs = 1_000,
            durationMs = 5_000,
        )
        val clipped = clip("c1", "尾部", 50_000_000L, 59_000_000L)
        val input = input(style = style, clips = listOf(clipped))
        val plan = planner.buildSinglePlan(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
        )
        assertEquals(50_000_000L, plan.clip.startUs)
        assertEquals(9_000_000L, plan.clip.durationUs)
        assertTrue(plan.timeline.isNotEmpty())
        // 输出 PTS 从 0 开始、源时间映射为片段起点。
        assertEquals(0L, plan.clip.outputPtsUs(0))
        assertEquals(50_000_000L, plan.clip.projectTimeUs(0))
        assertEquals(1_000, plan.style.offsetMs)
    }

    @Test
    fun concatenationPlanPreservesOrderOverlapAndCumulativeFrameCount() {
        val items = listOf(
            ProjectClipRules.buildContract("p", video, listOf(clip("a", "A", 10_000_000L, 13_000_000L)), 60_000_000L, 30).orderedSelected.single(),
            ProjectClipRules.buildContract("p", video, listOf(clip("b", "B", 2_000_000L, 5_000_000L)), 60_000_000L, 30).orderedSelected.single(),
            ProjectClipRules.buildContract("p", video, listOf(clip("c", "C", 4_000_000L, 6_000_000L)), 60_000_000L, 30).orderedSelected.single(),
        )
        val plan = ConcatenatedPlan.build(items, 30)
        assertEquals(listOf("a", "b", "c"), plan.segments.map { it.clipId })
        assertEquals(listOf(0L, 3_000_000L, 6_000_000L), plan.segments.map { it.outputOffsetUs })
        assertEquals(8_000_000L, plan.totalDurationUs)
        assertEquals(240L, plan.frameCount)
        assertEquals(8_000_000L, plan.presentationEndUs)
        assertEquals(0, plan.segmentIndexAt(0L))
        assertEquals(0, plan.segmentIndexAt(2_999_999L))
        assertEquals(1, plan.segmentIndexAt(3_000_000L))
        assertEquals(2, plan.segmentIndexAt(6_000_000L))
        assertEquals(0L, plan.segmentStartFrame(0))
        assertEquals(90L, plan.segmentStartFrame(1))
        assertEquals(180L, plan.segmentStartFrame(2))
        assertEquals(10_000_000L, plan.sourceTimeUs(0L))
        assertEquals(12_999_999L, plan.sourceTimeUs(2_999_999L))
        assertEquals(2_000_000L, plan.sourceTimeUs(3_000_000L))
        assertEquals(4_000_000L, plan.sourceTimeUs(6_000_000L))
        assertEquals(5_999_999L, plan.sourceTimeUs(7_999_999L))
    }

    @Test
    fun concatenationDoesNotRoundEachSegmentFrameCountUpSeparately() {
        // 30fps 一帧为 33334µs；两段各 100_001µs 合计 200_002µs。
        val first = ProjectExportPreviewItem(
            itemId = "a", clipId = "a", index = 1, title = "A",
            range = ExportRange(0L, 100_001L), durationUs = 100_001L, keepContext = true, outputName = null,
        )
        val second = first.copy(itemId = "b", clipId = "b", index = 2, title = "B", range = ExportRange(1_000_000L, 1_100_001L))
        fun resolved(item: ProjectExportPreviewItem) = com.pockt48.lrc_to_cc_video.domain.model.ResolvedProjectClip(
            clip = ProjectClip(item.clipId!!, item.title, item.range, true, video.id, video.fingerprint),
            startUs = item.range.startUs,
            endUs = item.range.endUs!!,
            durationUs = item.durationUs,
        )
        val plan = ConcatenatedPlan.build(listOf(resolved(first), resolved(second)), 30)
        // 累计 200_002µs * 30 / 1e6 = 6.00006 → 7 帧；逐段向上取整会得到 4+4=8 帧。
        assertEquals(200_002L, plan.totalDurationUs)
        assertEquals(7L, plan.frameCount)
        assertEquals(7 * 1_000_000L / 30, plan.presentationEndUs)
    }

    @Test
    fun concatenatedSinglePlanUsesTotalDurationFullTimelineAndOneFileName() {
        val input = input(
            clips = listOf(
                clip("c1", "A", 10_000_000L, 13_000_000L),
                clip("c2", "B", 2_000_000L, 5_000_000L),
            ),
        )
        val plan = planner.buildSinglePlan(
            input,
            ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
        )
        assertNotNull(plan.concatenation)
        assertEquals(6_000_000L, plan.clip.durationUs)
        assertEquals(6_000_000L, plan.concatenation!!.totalDurationUs)
        // 10s–13s 片段的弹幕（12s）必须保留在时间线中，即使合并总时长只有 6 秒。
        assertTrue(plan.timeline.any { it.timeMs == 12_000L })
        assertTrue(plan.outputName!!.endsWith("_合并.mp4"))
        assertThrows(IllegalArgumentException::class.java) {
            planner.buildBatchSpec(input, ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate), "b", 1L)
        }
    }

    @Test
    fun batchSpecFreezesIndependentSnapshotsAndRejectsUnrelatedAssetOnRetry() {
        val style = VideoStyle(
            size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM,
            offsetMs = -500,
        )
        val input = input(
            style = style,
            clips = listOf(
                clip("c1", "A", 10_000_000L, 13_000_000L),
                clip("c2", "B", 2_000_000L, 5_000_000L),
            ),
            output = OutputPreferences(folder = "我的导出"),
        )
        val choice = ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate)
        val spec = planner.buildBatchSpec(input, choice, "batch-1", 123L)
        assertEquals(listOf("c1", "c2"), spec.items.map { it.itemId })
        assertEquals("我的导出", spec.outputFolder)
        assertEquals(style.offsetMs, spec.style.offsetMs)
        assertEquals(input.timeline, spec.timeline)
        assertEquals(2, spec.items.mapNotNull { it.outputName }.distinct().size)
        assertEquals(listOf(3_000_000L, 3_000_000L), spec.items.map { it.durationUs })

        val planA = planner.buildPlanForSpec(spec, spec.items[0], video)
        val planB = planner.buildPlanForSpec(spec, spec.items[1], video)
        assertEquals(3_000_000L, planA.clip.durationUs)
        assertEquals(10_000_000L, planA.clip.projectTimeUs(0))
        assertEquals(2_000_000L, planB.clip.projectTimeUs(0))
        assertEquals(spec.items[0].outputName, planA.outputName)

        val changedAsset = video.copy(fingerprint = "fp-2")
        val error = assertThrows(IllegalArgumentException::class.java) {
            planner.buildPlanForSpec(spec, spec.items[0], changedAsset)
        }
        assertTrue(error.message!!.contains("指纹"))
    }

    @Test
    fun rangePreviewUsesResolvedRangeAndRejectsFullRangeSelection() {
        val base = input(range = ExportRange(2_000_000L, 8_000_000L, keepContext = false))
        val preview = ProjectExportRules.preview(
            base,
            ProjectExportChoice(ExportContent.PureDanmu, ExportScope.Range, Delivery.Separate),
        )
        assertTrue(preview.canSubmit)
        assertEquals(6_000_000L, preview.totalDurationUs)
        assertEquals(ExportRange(2_000_000L, 8_000_000L, false), preview.items.single().range)

        val full = ProjectExportRules.preview(
            input(range = ExportRange()),
            ProjectExportChoice(ExportContent.PureDanmu, ExportScope.Range, Delivery.Separate),
        )
        assertFalse(full.canSubmit)
        assertEquals(ExportScope.Range, full.choice.scope)
        assertEquals("当前没有指定导出区间", full.blockedReason)
    }
}
