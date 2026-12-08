package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.Comment

internal class RenderTimeline(
    private val comments: List<Comment>,
    private val visibleRows: Int,
    private val animationUs: Long,
) {
    data class Window(
        val firstSettledRow: Int,
        val lastSettledRow: Int,
        val latestRow: Int,
        val enteringFrom: Int,
    ) {
        inline fun forEachRow(draw: (Int) -> Unit) {
            for (index in latestRow downTo enteringFrom) draw(index)
            for (index in lastSettledRow downTo firstSettledRow) draw(index)
        }
    }

    fun window(timeUs: Long): Window? {
        val latest = lastAt(timeUs)
        if (latest < 0) return null
        val settled = lastAt(timeUs - animationUs)
        // During bursts keep the newest visible rows and at most one departing screen.
        val entering = maxOf(settled + 1, latest - visibleRows + 1)
        return Window(maxOf(0, settled - visibleRows + 1), settled, latest, entering)
    }

    fun needsRedraw(previousUs: Long, currentUs: Long): Boolean {
        if (previousUs < 0 || currentUs < previousUs) return true
        val latest = lastAt(currentUs)
        return latest >= 0 && previousUs < comments[latest].timeMs * 1_000L + animationUs
    }

    fun progress(index: Int, timeUs: Long): Float {
        val elapsedUs = timeUs - comments[index].timeMs * 1_000L
        val fraction = (elapsedUs.toDouble() / animationUs).coerceIn(0.0, 1.0).toFloat()
        return fraction * fraction * (3 - 2 * fraction)
    }

    private fun lastAt(timeUs: Long): Int {
        var low = 0
        var high = comments.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (comments[mid].timeMs * 1_000L <= timeUs) low = mid + 1 else high = mid
        }
        return low - 1
    }
}
