package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedSegment

/** 合并计划共用一个原片。仅连续且无重叠的原声可共用解码窗口，避免在内部切点丢样或重复预卷。 */
internal fun List<ConcatenatedSegment>.audioRuns(): List<ConcatenatedSegment> = buildList {
    for (segment in this@audioRuns) {
        val last = lastOrNull()
        if (last != null && last.endUs == segment.startUs && last.outputEndUs == segment.outputOffsetUs) {
            set(lastIndex, last.copy(endUs = segment.endUs))
        } else {
            add(segment)
        }
    }
}

/** 将解码器时间映射到源音频半开区间。一个采样帧包括全部声道。 */
internal class ConcatenatedAudioWindow(
    startUs: Long,
    endUs: Long,
    offsetUs: Long,
    private val sampleRate: Int,
    private val delayFrames: Int,
    sourceEndUs: Long? = null,
    emptyEditsUs: List<LongRange> = emptyList(),
) {
    init {
        require(startUs >= 0 && endUs > startUs && offsetUs >= 0 && sampleRate > 0 && delayFrames >= 0)
    }

    // 对累计时间取整，避免许多短片段逐段进位。源区间内没有足够样本时由 Media3 补静音。
    val frames = floorFrames(offsetUs + (endUs - startUs)) - floorFrames(offsetUs)
    // SilenceAppendingAudioProcessor 对微秒向上取整到采样帧，此处取反向的下界。
    val durationUs = frames * MICROS / sampleRate
    private val first = ceilFrames(startUs)
    private val limit = minOf(ceilFrames(minOf(endUs, sourceEndUs ?: endUs)), first + frames)
    // elst 的空编辑已按展示时间排序。合并相邻空段，避免为每个解码包遍历整个编辑列表。
    private val silentFrames = buildList<LongRange> {
        for (gap in emptyEditsUs) {
            val from = ceilFrames(gap.first)
            val to = ceilFrames(gap.last + 1)
            if (from >= to) continue
            val previous = lastOrNull()
            if (previous != null && previous.last + 1 == from) {
                set(lastIndex, previous.first until to)
            } else {
                add(from until to)
            }
        }
    }

    data class Slice(val skip: Int, val count: Int, val gap: Long)

    fun intersect(rawTimeUs: Long, frameCount: Int, written: Long = 0L): Slice {
        // 包时间戳已被折算为整微秒，恢复其最近的采样点，再扣一次源 MP4 编辑列表偏移。
        val rounding = if (rawTimeUs < 0) -MICROS / 2 else MICROS / 2
        val start = (rawTimeUs * sampleRate + rounding) / MICROS - delayFrames
        val next = first + written
        var from = maxOf(next, start)
        var end = limit
        if (silentFrames.isNotEmpty()) {
            // Media3 会留下跨越空编辑的完整压缩包。前段的尾包必须止于空段起点，
            // 后段若有预卷则跳过空段内的采样，余下的时间差仍由下游按原位置补静音。
            val found = silentFrames.binarySearchBy(start) { it.last }
            var index = if (found < 0) found.inv() else found
            if (index < silentFrames.size && start >= silentFrames[index].first) {
                from = maxOf(from, silentFrames[index].last + 1)
                index++
            }
            if (index < silentFrames.size) end = minOf(end, silentFrames[index].first)
        }
        val skip = (from - start).coerceAtMost(frameCount.toLong()).toInt()
        val count = (end - from).coerceIn(0L, (frameCount - skip).toLong()).toInt()
        return Slice(skip, count, if (count == 0) 0 else from - next)
    }

    private fun floorFrames(us: Long) = us * sampleRate / MICROS
    private fun ceilFrames(us: Long) = (us * sampleRate + MICROS - 1) / MICROS

    private companion object {
        const val MICROS = 1_000_000L
    }
}
