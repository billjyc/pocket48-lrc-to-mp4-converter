package com.pockt48.lrc_to_cc_video.data.lrc

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {
    @Test
    fun readsProvidedSample() {
        val sample = listOf(File("sample.lrc"), File("../sample.lrc")).first { it.isFile }
        val document = Lrc.parse(Lrc.readText(sample.inputStream()))
        assertEquals(332, document.comments.size)
        assertTrue(document.errors.isEmpty())
        assertEquals(Comment(12528, "小朱同学🍋", "看看吃蛋糕"), document.comments.first())
        assertEquals(Comment(1227980, "FFFFFC", "拜拜"), document.comments.last())
        assertTrue(document.comments.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs })
        assertEquals(1230980L, VideoStyle().duration(document.comments))
    }

    @Test
    fun handlesBomConventionalLrcAndTies() {
        val document = Lrc.parse(
            "\uFEFF[ti:直播]\r\n[00:00:30.49]小猫🐱\t你好\n" +
                "[00:01.250][00:30.490]同样时间\n[00:01.25][直播]\t第三条",
        )
        assertEquals(
            listOf(
                Comment(1250, "", "同样时间"),
                Comment(1250, "[直播]", "第三条"),
                Comment(30490, "小猫🐱", "你好"),
                Comment(30490, "", "同样时间"),
            ),
            document.comments,
        )
        assertTrue(document.errors.isEmpty())
    }

    @Test
    fun reportsMalformedAndEmptyLinesWithoutLosingValidComments() {
        val document = Lrc.parse("garbage\n[00:60]invalid\n[00:02]名字\t \n[00:00:03]ok")
        assertEquals(listOf(1, 2, 3), document.errors.map { it.line })
        assertEquals(listOf(Comment(3000, "", "ok")), document.comments)
        assertThrows(IllegalArgumentException::class.java) {
            Lrc.readText(ByteArrayInputStream(byteArrayOf(0xff.toByte())))
        }
    }

    @Test
    fun offsetKeepsOrderWhenTimestampsClampAndDurationCanBeOverridden() {
        val style = VideoStyle(offsetMs = -500, durationMs = 750)
        val timeline = style.timeline(listOf(Comment(200, "甲", "好"), Comment(400, "乙", "好")))
        assertEquals(listOf(0L, 0L), timeline.map { it.timeMs })
        assertEquals(listOf("甲", "乙"), timeline.map { it.nickname })
        assertEquals(750L, style.duration(timeline))
    }

    @Test
    fun parsingStopsWhenItsCallerIsCancelled() {
        val manyLines = "[00:01]留言\n".repeat(1024)
        var checkpoints = 0
        assertThrows(CancellationException::class.java) {
            Lrc.parse(manyLines) {
                if (++checkpoints == 2) throw CancellationException()
            }
        }
        assertEquals(2, checkpoints)
    }

    @Test
    fun ordersEquivalentTimestampsAtTheFourHourBoundaryBySourceOrder() {
        val document = Lrc.parse(
            "[240:00.000]甲\t你好🍋\n" +
                "[03:59:59.999][04:00:00]乙\t下一条\n" +
                "[240:00.001]丙\t结束",
        )
        assertTrue(document.errors.isEmpty())
        assertEquals(listOf(14_399_999L, 14_400_000L, 14_400_000L, 14_400_001L), document.comments.map { it.timeMs })
        assertEquals(listOf("乙", "甲", "乙", "丙"), document.comments.map { it.nickname })
        assertEquals("你好🍋", document.comments[1].message)
    }

    @Test
    fun rejectsAnOversizedExpansionEvenWhenTheRawFileFits() {
        val manyTags = "[0:00]".repeat(Lrc.MAX_RECORDS + 1) + "x"
        assertTrue(manyTags.length < Lrc.MAX_BYTES)
        val failure = assertThrows(IllegalArgumentException::class.java) { Lrc.parse(manyTags) }
        assertTrue(failure.message.orEmpty().contains("25 万"))
    }

}
