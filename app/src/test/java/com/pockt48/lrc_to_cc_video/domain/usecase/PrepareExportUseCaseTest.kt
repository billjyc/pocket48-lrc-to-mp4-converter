package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PrepareExportUseCaseTest {
    private val prepare = PrepareExportUseCase()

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

}
