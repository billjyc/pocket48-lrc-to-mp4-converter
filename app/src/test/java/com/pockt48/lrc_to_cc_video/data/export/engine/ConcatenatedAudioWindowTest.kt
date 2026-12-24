package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcatenatedAudioWindowTest {

    @Test
    fun reviewProbeAdjacentCuts() {
        val a = ConcatenatedSegment("a", "", 9_000_000, 10_055_000, false, 0)
        val b = ConcatenatedSegment("b", "", 10_055_000, 10_100_000, true, 1_055_000)
        fun samples(parts: List<ConcatenatedSegment>) = parts.audioRuns().flatMap {
            val window = ConcatenatedAudioWindow(it.startUs, it.endUs, it.outputOffsetUs, 44_100, 1024)
            val slice = window.intersect(0, 500_000)
            (slice.skip until slice.skip + slice.count).toList()
        }
        val split = samples(listOf(a, b))
        assertEquals(samples(listOf(a.copy(endUs = b.endUs))), split)
        assertEquals(48_510, split.size)
        assertEquals(443_425 + 1024, split[46_525])
        for (next in listOf(b.copy(startUs = b.startUs - 1), b.copy(startUs = b.startUs + 1),
            b.copy(outputOffsetUs = b.outputOffsetUs + 1), a)) {
            assertEquals(listOf(a, next), listOf(a, next).audioRuns())
        }
    }

    @Test
    fun sourceEditEndsBeforeVideoAndRemainingOutputQuotaIsSilent() {
        val clip = ConcatenatedAudioWindow(0, 1_975_000, 0, 44_100, 2069, sourceEndUs = 1_950_000)
        val slice = clip.intersect(0, 100_000)
        assertEquals(2069, slice.skip)
        assertEquals(85_995, slice.count)
        assertEquals(1_102L, clip.frames - slice.count)
        assertEquals(0, clip.intersect(1_996_916, 1024, written = 85_995).count)
    }

    @Test
    fun longSourceEditRestoresOnlyTheValidPartOfTheNegativeFirstPacket() {
        val clip = ConcatenatedAudioWindow(0, 1_025_000, 0, 44_100, 0, sourceEndUs = 1_000_000)
        // region_marks 从第 2069 帧开始。Media3 保留了从 2048 开始、PTS 为负数的完整包。
        val packetUs = -21L * 1_000_000 / 44_100
        for (pts in packetUs - 1..packetUs + 1) {
            val edit = AudioEdit(0, 1_000_000)
            val first = edit.decoderTimeUs(pts)
            assertEquals(0L, first)
            assertEquals(ConcatenatedAudioWindow.Slice(21, 1003, 0), clip.intersect(edit.sourceTimeUs(first), 1024))
            val next = 1003L * 1_000_000 / 44_100
            assertEquals(next, edit.decoderTimeUs(next))
            assertEquals(ConcatenatedAudioWindow.Slice(0, 1024, 0), clip.intersect(edit.sourceTimeUs(next), 1024, 1003))
        }
        assertEquals(0L, AudioEdit(0, null).sourceTimeUs(0))
    }

    @Test
    fun trailingEmptyEditCutsTheLastAacPacketEvenWhenTrackDurationIncludesTheGap() {
        val clip = ConcatenatedAudioWindow(
            0, 1_500_000, 0, 44_100, 0, sourceEndUs = 2_000_000,
            emptyEditsUs = listOf(1_000_000L until 2_000_000L),
        )
        // region_marks 的第 44 个原始包从 45056 开始。减去 1024 帧后，只有 68 帧仍有效。
        val packetUs = 44_032L * 1_000_000 / 44_100
        for (pts in packetUs - 1..packetUs + 1) {
            assertEquals(ConcatenatedAudioWindow.Slice(0, 68, 0), clip.intersect(pts, 1024, 44_032))
        }
        assertEquals(0, clip.intersect(1_005_000, 1024, 44_100).count)
        assertEquals(22_050L, clip.frames - 44_100)
    }

    @Test
    fun internalEmptyEditDropsPrerollAndPreservesGapAcrossBackpressureRetries() {
        val clip = ConcatenatedAudioWindow(
            900_000, 1_500_000, 0, 48_000, 0,
            emptyEditsUs = listOf(1_000_000L until 1_200_000L),
        )
        // 后段第一个包包含 10ms 预卷。先补齐空编辑，再从同一解码块提交真实内容。
        assertEquals(ConcatenatedAudioWindow.Slice(480, 544, 9600), clip.intersect(1_190_000, 1024, 4800))
        assertEquals(ConcatenatedAudioWindow.Slice(480, 544, 5504), clip.intersect(1_190_000, 1024, 8896))
        assertEquals(ConcatenatedAudioWindow.Slice(480, 544, 0), clip.intersect(1_190_000, 1024, 14_400))
    }

    @Test
    fun packetCannotCrossAShortEmptyEditIntoTheNextAudibleInterval() {
        val clip = ConcatenatedAudioWindow(
            0, 1_500_000, 0, 48_000, 0,
            emptyEditsUs = listOf(0L until 100_000L, 1_000_000L until 1_005_000L),
        )
        assertEquals(ConcatenatedAudioWindow.Slice(480, 544, 4800), clip.intersect(90_000, 1024))
        assertEquals(480, clip.intersect(990_000, 1024, 47_520).count)
        assertEquals(0, clip.intersect(990_000, 1024, 48_000).count)
        assertEquals(ConcatenatedAudioWindow.Slice(0, 1024, 240), clip.intersect(1_005_000, 1024, 48_000))
    }

    @Test
    fun editListMovesPartOfAnOtherwiseExcludedAacPacketInsideTheLastClip() {
        val clip = ConcatenatedAudioWindow(19_010_000, 20_015_000, 2_015_000, 44_100, 1024)
        // 第 862 个包的原始 PTS 比区间终点还晚，包含从 20s 开始的 15ms 脉冲。
        val packet = clip.intersect(20_015_600, 1024)
        assertEquals(0, packet.skip)
        assertEquals(998, packet.count)
        assertEquals(0, clip.intersect(20_038_820, 1024).count)
    }

    @Test
    fun leadingSamplesAndTheExclusiveEndAreDroppedEvenOnExactBoundaries() {
        val clip = ConcatenatedAudioWindow(1_000_000, 1_100_000, 0, 48_000, 0)
        assertEquals(0, clip.intersect(900_000, 1024).count)
        assertEquals(480, clip.intersect(990_000, 1024).skip)
        assertEquals(544, clip.intersect(990_000, 1024).count)
        assertEquals(480, clip.intersect(1_090_000, 1024).count)
        assertEquals(0, clip.intersect(1_100_000, 1024).count)
    }

    @Test
    fun thousandsOfFractionalSegmentsShareOneOutputSampleClock() {
        var frames = 0L
        for (i in 0L until 2000) {
            val clip = ConcatenatedAudioWindow(0, 33_333, i * 33_333, 44_100, 0)
            frames += clip.frames
            assertTrue(clip.frames in 1469L..1470L)
            assertEquals(clip.frames, (clip.durationUs * 44_100 + 999_999) / 1_000_000)
        }
        assertEquals(2_939_970L, frames)
    }

    @Test
    fun timestampsPreserveLeadingGapsAndDoNotDuplicateOverlappingFrames() {
        val clip = ConcatenatedAudioWindow(0, 1_000_000, 0, 48_000, 0)
        assertEquals(480L, clip.intersect(10_000, 1024).gap)
        assertEquals(0, clip.intersect(10_000, 1024, written = 1504).count)
        val overlap = clip.intersect(30_000, 1024, written = 1504)
        assertEquals(64, overlap.skip)
        assertEquals(960, overlap.count)
        assertEquals(0L, overlap.gap)
        assertEquals(0L, clip.intersect(1_200_000, 1024, written = 2464).gap)
    }

    @Test
    fun lowRateEditListCanMoveALaterPacketBackIntoTheSelection() {
        val clip = ConcatenatedAudioWindow(10_000, 1_020_000, 0, 8000, 2112)
        assertEquals(32, clip.intersect(1_280_000, 1024).count)
    }

    @Test
    fun aacDrainPreservesPartialLastPacketAndTwoFramesOfCodecDelay() {
        val frames = 133_182L
        assertEquals(962, AacDrain.align(frames))
        val tail = AacDrain(frames)
        assertEquals(133L, tail.packets)
        assertEquals(1024, tail.nextFrames(frames, 4096))
        assertEquals(962, tail.nextFrames(frames + 2048, 1024))
        assertEquals(0, tail.nextFrames(136_192, 1024))
        assertEquals(tail.packets, AacDrain(frames + AacDrain.align(frames)).packets)
    }

    @Test
    fun aacDrainIsBoundedByCapacityAndDoesNotAddAnExtraPacketOnExactBoundaries() {
        assertEquals(0L, AacDrain(0).packets)
        assertEquals(0, AacDrain.align(1024))
        val drain = AacDrain(1024)
        assertEquals(3L, drain.packets)
        assertEquals(128, drain.nextFrames(1024, 128))
        assertEquals(0, drain.nextFrames(3072, 128))
    }
}
