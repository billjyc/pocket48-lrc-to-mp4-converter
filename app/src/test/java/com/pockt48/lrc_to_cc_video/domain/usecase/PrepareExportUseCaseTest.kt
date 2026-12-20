package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PrepareExportUseCaseTest {
    private val prepare = PrepareExportUseCase()

    @Test
    fun rejectsUnauthorizedProjectFrameRate() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            prepare(
                listOf(Comment(0, "", "你好")),
                VideoStyle(),
                frameRateFps = 30,
                frameRateAuthorized = false,
            )
        }
        org.junit.Assert.assertTrue(error.message.orEmpty().contains("帧率"))
    }

    @Test
    fun rejectsFrameRateOutsideFrozenPresetsAtPlanPreparation() {
        for (fps in listOf(0, -1, 20, 29, 120, Int.MIN_VALUE, Int.MAX_VALUE)) {
            val error = assertThrows(IllegalArgumentException::class.java) {
                prepare(
                    listOf(Comment(0, "", "你好")),
                    VideoStyle(),
                    frameRateFps = fps,
                )
            }
            org.junit.Assert.assertTrue("$fps 应被拒绝", error.message.orEmpty().contains("帧率"))
        }
    }

    @Test
    fun acceptsFrozenFrameRatesAtPlanPreparation() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            val plan = prepare(
                listOf(Comment(0, "", "你好")),
                VideoStyle(),
                frameRateFps = fps,
            )
            assertEquals(fps, plan.frameRateFps)
        }
    }

    @Test
    fun rejectsEmptyAndClippedTimelines() {
        assertThrows(IllegalArgumentException::class.java) { prepare(emptyList(), VideoStyle()) }
        assertThrows(IllegalArgumentException::class.java) {
            prepare(listOf(Comment(5000, "观众", "你好")), VideoStyle(durationMs = 5000))
        }
    }

    @Test
    fun rejectsContentBeyondTheLimitUnlessTheUserCropsIt() {
        val max = PrepareExportUseCase.MAX_DURATION_MS
        val late = Comment(max + 1, "观众", "很晚")
        assertThrows(IllegalArgumentException::class.java) { prepare(listOf(late), VideoStyle()) }
        assertThrows(IllegalArgumentException::class.java) {
            prepare(listOf(Comment(0, "", "你好")), VideoStyle(durationMs = (max + 1).toInt()))
        }

        val plan = prepare(listOf(Comment(0, "", "你好"), late), VideoStyle(durationMs = max.toInt()))
        assertEquals(max, plan.durationMs)
        assertEquals(432_000L, plan.frameCount)
    }

    @Test
    fun takesASnapshotAndRoundsDurationUpToAFullFrame() {
        val timeline = mutableListOf(Comment(0, "", "你好"), Comment(1_227_980, "", "拜拜"))
        val plan = prepare(timeline, VideoStyle())
        timeline.clear()

        assertEquals(2, plan.timeline.size)
        assertEquals(1_230_980L, plan.durationMs)
        assertEquals(36_930L, plan.frameCount)
    }

    @Test
    fun generatesFrameAccuratePtsForTwentySixtyAndTwoHundredFortyMinutes() {
        val timeline = listOf(Comment(0, "", "开始"))
        for (minutes in listOf(20, 60, 240)) {
            val durationMs = minutes * 60_000
            val plan = prepare(timeline, VideoStyle(durationMs = durationMs))
            assertEquals(minutes * 1_800L, plan.frameCount)
            assertEquals(0L, plan.presentationTimeUs(0))
            assertEquals(33_333L, plan.presentationTimeUs(1))
            assertEquals(durationMs * 1_000L - 33_334L, plan.presentationTimeUs(plan.frameCount - 1))
            assertEquals(durationMs * 1_000L, plan.presentationEndUs)
        }
    }

    @Test
    fun automaticallyAddsTheTailWhenTheLastMessageIsExactlyAtFourHours() {
        val end = PrepareExportUseCase.MAX_DURATION_MS
        val plan = prepare(listOf(Comment(end, "", "最后一条")), VideoStyle())
        assertEquals(end + 3_000, plan.durationMs)
        assertEquals(432_090L, plan.frameCount)
        assertEquals(14_400_000_000L, plan.presentationTimeUs(432_000))
        assertEquals(14_403_000_000L, plan.presentationEndUs)
    }

    @Test
    fun rejectsCompositionWhoseFitContentIsEntirelyOffCanvas() {
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoRegion = NormalizedRect(-0.92f, 0.2f, 0.08f, 0.8f),
            videoFitMode = VideoFitMode.Fit,
        )
        assertThrows(IllegalArgumentException::class.java) {
            prepare(
                listOf(Comment(0, "", "你好")),
                style,
                video = asset(),
                mode = ExportMode.Composition,
            )
        }
    }

    @Test
    fun acceptsCompositionWhoseFitContentStaysVisible() {
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            videoRegion = NormalizedRect.Full,
            videoFitMode = VideoFitMode.Fit,
        )
        val plan = prepare(
            listOf(Comment(0, "", "你好")),
            style,
            video = asset(),
            mode = ExportMode.Composition,
        )
        assertEquals(ExportMode.Composition, plan.mode)
    }

    @Test
    fun localVideoWithoutCommentsUsesEntireSourceDuration() {
        val plan = prepare(emptyList(), VideoStyle(), video = asset(),
            mode = ExportMode.Composition, allowEmptyTimeline = true)
        assertEquals(2_000_000L, plan.clip.durationUs)
        assertEquals(ExportMode.Composition, plan.mode)
    }

    private fun asset() = VideoAsset(
        id = "v",
        fingerprint = "f".repeat(32),
        access = VideoAssetAccess.File("/tmp/v.mp4"),
        metadata = VideoMetadata(
            displayName = "v.mp4",
            durationUs = 2_000_000,
            rotationDegrees = 0,
            displayWidth = 540,
            displayHeight = 960,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 0,
            hdr = false,
            seekable = true,
            modifiedMs = 0,
        ),
    )
}
