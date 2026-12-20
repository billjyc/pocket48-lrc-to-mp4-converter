package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiClipRulesTest {
    private val source = AiSourceIdentity("local", "fp-1", 732_405L)

    private fun metadata(width: Int = 540, height: Int = 960) = VideoMetadata(
        displayName = "12min.mp4",
        durationUs = 732_405_000L,
        rotationDegrees = 0,
        displayWidth = width,
        displayHeight = height,
        frameRate = 30f,
        containerMime = "video/mp4",
        videoMime = VideoMetadata.MIME_VIDEO_AVC,
        audioMime = VideoMetadata.MIME_AUDIO_AAC,
        hasAudio = true,
        sizeBytes = 100L,
        hdr = false,
        seekable = true,
        modifiedMs = 0L,
    )

    private fun asset(meta: VideoMetadata = metadata(), fingerprint: String = "fp-1") = VideoAsset(
        id = "asset-1",
        fingerprint = fingerprint,
        access = VideoAssetAccess.Uri("content://video/1"),
        metadata = meta,
    )

    private fun snapshot(
        range: AiTimeRange = AiTimeRange(324_823, 366_520),
        original: AiTimeRange = AiTimeRange(324_000, 366_000),
        danmaku: AiClipDanmaku = AiClipDanmaku(
            offsetMs = 2_500L,
            items = listOf(
                AiDanmakuItem("d1", 323_000L, "观众", "还在滚"),
                AiDanmakuItem("d2", 362_000L, "观众", "结尾前"),
                AiDanmakuItem("d3", 380_000L, "观众", "结束后"),
            ),
        ),
        meta: VideoMetadata = metadata(),
        frameRateFps: Int = 30,
        mode: ExportMode = ExportMode.Composition,
        fingerprint: String = "fp-1",
    ): AiClipSnapshot {
        val style = AiClipStyleRules.clipsStyle(meta, danmaku.offsetMs, source.durationMs)
        return AiClipSnapshot(
            clipId = "job:h1",
            jobId = "job",
            highlightId = "h1",
            title = "吐槽新发型/容貌焦虑",
            category = "emotion",
            score = 85,
            reason = "主播谈及发型与容貌焦虑",
            evidenceExcerpt = "摘录",
            source = source,
            assetId = "asset-1",
            sourceName = "12min.mp4",
            range = range,
            original = original,
            edited = range != original,
            sourceResultVersion = 2L,
            danmaku = danmaku,
            style = style,
            frameRateFps = frameRateFps,
            mode = mode,
            outputFolder = "直播弹幕",
            createdAtMs = 9L,
        )
    }

    @Test
    fun fileNameSanitizesSpecialCharactersFallsBackAndResolvesCollisions() {
        assertEquals("12min_高光_00h05m24s-00h06m06s.mp4", AiClipFileName.baseName("12min.mp4", "高光", AiTimeRange(324_000, 366_000)))
        val sanitized = AiClipFileName.baseName("a/b:c*?.mp4", "标题\\带/非法<字符>", AiTimeRange(1_000, 2_000))
        assertFalse(sanitized.contains('/'))
        assertFalse(sanitized.contains(':'))
        assertFalse(sanitized.contains('*'))
        assertFalse(sanitized.contains('?'))
        assertFalse(sanitized.contains('\\'))
        assertFalse(sanitized.contains('<'))
        assertTrue(sanitized.endsWith("_00h00m01s-00h00m02s.mp4"))
        assertEquals("原片_高光片段_00h00m01s-00h00m02s.mp4", AiClipFileName.baseName("", "", AiTimeRange(1_000, 2_000)))

        val taken = mutableSetOf("base.mp4", "base_2.mp4")
        assertEquals("base_3.mp4", AiClipFileName.uniqueName("base.mp4", { it in taken }))
        assertEquals("base.mp4", AiClipFileName.uniqueName("base.mp4", { false }))
    }

    @Test
    fun stylePicksOrientationMatchingCanvasWithoutStandardPresetBlock() {
        assertEquals(VideoSize.PORTRAIT_MEDIUM, AiClipStyleRules.sizeFor(540, 960))
        assertEquals(VideoSize.PORTRAIT_MEDIUM, AiClipStyleRules.sizeFor(1080, 1920))
        assertEquals(VideoSize.LANDSCAPE_SMALL, AiClipStyleRules.sizeFor(1920, 1080))
        assertEquals(VideoSize.LANDSCAPE_CLASSIC_MEDIUM, AiClipStyleRules.sizeFor(1280, 960))
        assertEquals(VideoSize.PORTRAIT_CLASSIC_MEDIUM, AiClipStyleRules.sizeFor(960, 1280))
        assertEquals(VideoSize.SQUARE_MEDIUM, AiClipStyleRules.sizeFor(1080, 1080))
        assertEquals(VideoSize.LANDSCAPE_SMALL, AiClipStyleRules.sizeFor(0, 0))
        val style = AiClipStyleRules.clipsStyle(metadata(), 2_500L, 732_405L)
        assertEquals(VideoSize.PORTRAIT_MEDIUM, style.size)
        assertEquals(2_500, style.offsetMs)
        assertEquals(732_405, style.durationMs)
    }

    @Test
    fun planMapsAbsoluteSourceRangeToZeroBasedOutputAndAppliesDanmakuOffsetOnce() {
        val clip = snapshot()
        val plan = AiClipPlanFactory.build(clip, asset(), PrepareExportUseCase())
        assertEquals(324_823_000L, plan.clip.startUs)
        assertEquals(366_520_000L, plan.clip.endUs)
        assertEquals(41_697_000L, plan.clip.durationUs)
        assertEquals(0L, plan.clip.outputPtsUs(0))
        assertFalse(plan.fullProject)
        assertEquals("吐槽新发型/容貌焦虑", plan.projectName)
        assertEquals(
            "12min_吐槽新发型_容貌焦虑_00h05m24s-00h06m06s.mp4",
            plan.outputName,
        )
        // 弹幕偏移只应用一次：原始 323000 + 2500 = 325500，相对片段起点为 +677ms（不是从零重新计时）。
        assertEquals(2_500, plan.style.offsetMs)
        val kept = plan.timeline.map { it.timeMs to it.message }
        assertEquals(listOf(325_500L to "还在滚", 364_500L to "结尾前"), kept)
        assertEquals(732_405, plan.style.durationMs)
        assertEquals(ExportMode.Composition, plan.mode)
        assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original, plan.audio)
        assertEquals(30, plan.frameRateFps)
    }

    @Test
    fun planAllowsDanmakuLessClipButNormalPrepareStillRejectsEmptyTimeline() {
        val emptyDanmaku = snapshot(danmaku = AiClipDanmaku(offsetMs = 0L, items = emptyList()))
        val plan = AiClipPlanFactory.build(emptyDanmaku, asset(), PrepareExportUseCase())
        assertTrue(plan.timeline.isEmpty())
        assertEquals(324_823_000L, plan.clip.startUs)

        var rejected = false
        try {
            PrepareExportUseCase()(
                timeline = emptyList(),
                style = emptyDanmaku.style,
                range = AiClipPlanFactory.exportRange(emptyDanmaku),
                video = asset(),
                mode = ExportMode.Composition,
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("普通项目仍必须存在留言", rejected)
    }

    @Test
    fun validateRejectsMissingAssetFingerprintMismatchAndInvalidRange() {
        val clip = snapshot()
        assertNotNull(AiClipPlanFactory.validate(clip, null))
        assertNotNull(AiClipPlanFactory.validate(clip, asset(fingerprint = "other")))
        val unavailable = asset().copy(access = VideoAssetAccess.Unavailable)
        assertNotNull(AiClipPlanFactory.validate(clip, unavailable))
        assertNotNull(AiClipPlanFactory.validate(snapshot(range = AiTimeRange(10, 5)), asset()))
        assertNotNull(AiClipPlanFactory.validate(snapshot(range = AiTimeRange(0, 900_000)), asset()))
        assertNull(AiClipPlanFactory.validate(clip, asset()))
        assertNull(AiClipPlanFactory.validate(snapshot(meta = metadata(1080, 1920)), asset(metadata(1080, 1920))))
    }

    @Test
    fun separateClipPlansIsolateRangeAndApplyDanmakuOffsetOnlyOnce() {
        val danmaku = AiClipDanmaku(
            offsetMs = 500L,
            items = listOf(
                AiDanmakuItem("d0", 8_200L, "观众", "片段前上下文"),
                AiDanmakuItem("d1", 10_500L, "观众", "第一段内"),
                AiDanmakuItem("d2", 19_500L, "观众", "第二段内"),
                AiDanmakuItem("d3", 23_500L, "观众", "第二段之后"),
            ),
        )
        val first = snapshot(range = AiTimeRange(9_000, 14_000), danmaku = danmaku).let {
            it.copy(title = "第一段", clipId = "job:h1", highlightId = "h1")
        }
        val second = snapshot(range = AiTimeRange(18_000, 23_000), danmaku = danmaku).let {
            it.copy(title = "第二段", clipId = "job:h2", highlightId = "h2")
        }
        val prepare = PrepareExportUseCase()
        val firstPlan = AiClipPlanFactory.build(first, asset(), prepare)
        val secondPlan = AiClipPlanFactory.build(second, asset(), prepare)
        // 同一片段重复构建不会累积应用偏移或修改快照。
        val firstPlanAgain = AiClipPlanFactory.build(first, asset(), prepare)

        assertEquals(9_000_000L, firstPlan.clip.startUs)
        assertEquals(14_000_000L, firstPlan.clip.endUs)
        assertEquals(18_000_000L, secondPlan.clip.startUs)
        assertEquals(23_000_000L, secondPlan.clip.endUs)
        assertEquals(listOf(8_700L, 11_000L), firstPlan.timeline.map { it.timeMs })
        assertEquals(listOf(8_700L, 11_000L, 20_000L), secondPlan.timeline.map { it.timeMs })
        assertEquals(firstPlan, firstPlanAgain)
        assertEquals(500, first.style.offsetMs)
        assertEquals(500, second.style.offsetMs)
        assertEquals(500, secondPlan.style.offsetMs)
        assertEquals("12min_第一段_00h00m09s-00h00m14s.mp4", firstPlan.outputName)
        assertEquals("12min_第二段_00h00m18s-00h00m23s.mp4", secondPlan.outputName)
    }

    @Test
    fun queueProgressTerminalReconcileRetryAndCancelRules() {
        val clip = snapshot()
        val other = clip.copy(clipId = "job:h2", highlightId = "h2", title = "第二段")
        val base = AiClipExportQueue(
            jobId = "job",
            items = listOf(AiClipExportItem(clip), AiClipExportItem(other)),
        )
        val running = base.items.mapIndexed { index, item ->
            if (index == 0) item.copy(status = AiClipExportStatus.Running, exportTaskId = "task-1", updatedAtMs = 1) else item
        }.let { base.copy(items = it, updatedAtMs = 1) }
        val progressed = AiClipExportRules.applyProgress(
            running,
            ExportState.Working("task-1", progress = 38, stage = ExportStage.Encoding),
            nowMs = 2,
        )
        assertEquals(38, progressed.items[0].progress)
        assertEquals(ExportStage.Encoding, progressed.items[0].stage)
        assertEquals((38 + 0) / 2, progressed.overallProgress)

        val succeeded = AiClipExportRules.applyState(
            progressed,
            ExportState.Saved("task-1", "content://media/1", "out.mp4", null, com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original),
            nowMs = 3,
        )
        assertEquals(AiClipExportStatus.Succeeded, succeeded.items[0].status)
        assertEquals("content://media/1", succeeded.items[0].outputUri)
        assertEquals("out.mp4", succeeded.items[0].filename)
        assertEquals(100, succeeded.items[0].progress)

        val failed = AiClipExportRules.applyState(
            succeeded.copy(items = succeeded.items.mapIndexed { i, item ->
                if (i == 1) item.copy(status = AiClipExportStatus.Running, exportTaskId = "task-2") else item
            }),
            ExportState.Failed("task-2", "空间不足", ExportFailureKind.StorageFull),
            nowMs = 4,
        )
        assertEquals(AiClipExportStatus.Failed, failed.items[1].status)
        assertTrue(failed.items[1].retryable)
        assertNull(failed.items[1].outputUri)

        // 重试只重置失败片段，已成功片段永不重置。
        val retried = AiClipExportRules.retry(failed, null, nowMs = 5)
        assertEquals(AiClipExportStatus.Succeeded, retried.items[0].status)
        assertEquals(AiClipExportStatus.Pending, retried.items[1].status)
        assertNull(retried.items[1].exportTaskId)

        // 单片段重试。
        val single = AiClipExportRules.retry(failed, "job:h2", nowMs = 6)
        assertEquals(AiClipExportStatus.Pending, single.items[1].status)
        // 已成功片段不可被单独重试。
        val untouched = AiClipExportRules.retry(failed, "job:h1", nowMs = 7)
        assertEquals(AiClipExportStatus.Succeeded, untouched.items[0].status)
        assertEquals(failed, untouched)

        // 取消剩余只影响 Pending。
        val cancelled = AiClipExportRules.markPendingCancelled(retried, nowMs = 8)
        assertEquals(AiClipExportStatus.Succeeded, cancelled.items[0].status)
        assertEquals(AiClipExportStatus.Cancelled, cancelled.items[1].status)
        assertEquals(100, cancelled.overallProgress)
    }

    @Test
    fun reconcileMarksInterruptedRunningItemsFailedAndMapsMatchingTerminalState() {
        val clip = snapshot()
        val other = clip.copy(clipId = "job:h2", highlightId = "h2", title = "第二段")
        val third = clip.copy(clipId = "job:h3", highlightId = "h3", title = "第三段")
        val queue = AiClipExportQueue(
            jobId = "job",
            items = listOf(
                AiClipExportItem(other.copy(clipId = "job:h3"), status = AiClipExportStatus.Succeeded, outputUri = "u3"),
                AiClipExportItem(clip, status = AiClipExportStatus.Running, exportTaskId = "t1"),
                AiClipExportItem(other, status = AiClipExportStatus.Running, exportTaskId = "t2"),
            ),
        )
        val reconciled = AiClipExportRules.reconcile(
            queue,
            ExportState.Saved("t1", "u1", "f1.mp4", null, com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original),
            nowMs = 10,
        )
        assertEquals(AiClipExportStatus.Succeeded, reconciled.items[0].status)
        assertEquals("u3", reconciled.items[0].outputUri)
        assertEquals(AiClipExportStatus.Succeeded, reconciled.items[1].status)
        assertEquals("u1", reconciled.items[1].outputUri)
        assertEquals(AiClipExportStatus.Failed, reconciled.items[2].status)
        assertTrue(reconciled.items[2].retryable)
        assertEquals("上次导出被中断，可重试", reconciled.items[2].message)
        assertFalse(reconciled.active)
    }
}
