package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProjectDanmakuTest {
    @Test
    fun snapshotKeepsProjectCommentsOrderTextAndOffset() {
        val comments = listOf(
            Comment(12_528, "小朱同学", "看看吃蛋糕"),
            Comment(12_528, "山仔在这", "来了来了"),
            Comment(18_263, "流浪的小柴", "吃蛋糕咩"),
        )
        val snapshot = buildProjectDanmakuSnapshot(comments, offsetMs = -250)
        val inline = snapshot.danmaku
        assertEquals(-250L, inline.offsetMs)
        assertEquals(listOf("c0", "c1", "c2"), inline.items.map { it.id })
        assertEquals(listOf(12_528L, 12_528L, 18_263L), inline.items.map { it.timeMs })
        assertEquals(listOf("小朱同学", "山仔在这", "流浪的小柴"), inline.items.map { it.nickname })
        assertEquals(listOf("看看吃蛋糕", "来了来了", "吃蛋糕咩"), inline.items.map { it.text })
        assertTrue(snapshot.label.contains("3"))
    }

    @Test
    fun emptyProjectProducesEmptySnapshotWithoutFakeSamples() {
        val snapshot = buildProjectDanmakuSnapshot(emptyList(), offsetMs = 0)
        val inline = snapshot.danmaku
        assertTrue(inline.items.isEmpty())
        assertEquals(0L, inline.offsetMs)
    }

    @Test
    fun calibrationAppliesProjectOffsetExactlyOnce() {
        val snapshot = buildProjectDanmakuSnapshot(
            listOf(Comment(10_000, "小满", "今天的天空好温柔")),
            offsetMs = 500,
        )
        val stats = AiDanmakuRules.summarize(snapshot.danmaku, sourceDurationMs = 30_000)
        assertEquals(1, stats.validCount)
        val calibrated = AiDanmakuRules.calibrate(snapshot.danmaku, 30_000).single()
        assertEquals(10_500L, calibrated.sourceMs)
    }
}
