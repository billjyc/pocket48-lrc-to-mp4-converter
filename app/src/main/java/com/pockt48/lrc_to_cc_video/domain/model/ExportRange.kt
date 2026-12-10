package com.pockt48.lrc_to_cc_video.domain.model

internal data class ExportRange(
    val startUs: Long = 0,
    val endUs: Long? = null,
    val keepContext: Boolean = true,
) {
    val isFull get() = startUs == 0L && endUs == null

    fun resolve(projectDurationUs: Long): ExportClip? {
        val end = endUs ?: projectDurationUs
        if (startUs < 0 || end > projectDurationUs || end <= startUs) return null
        if (!isFull && end - startUs < minimumDurationUs) return null
        return ExportClip(startUs, end, keepContext)
    }

    companion object {
        val minimumDurationUs = (1_000_000L + VideoStyle.FPS - 1) / VideoStyle.FPS
    }
}

internal data class ExportClip(val startUs: Long, val endUs: Long, val keepContext: Boolean) {
    init {
        require(startUs >= 0 && endUs > startUs)
    }

    val durationUs get() = endUs - startUs
    val frameCount get() = (durationUs * VideoStyle.FPS + 999_999) / 1_000_000
    val presentationEndUs get() = outputPtsUs(frameCount)

    fun outputPtsUs(frameIndex: Long): Long = frameIndex * 1_000_000 / VideoStyle.FPS

    fun projectTimeUs(frameIndex: Long): Long = startUs + outputPtsUs(frameIndex)

    fun previewTimeUs(positionUs: Long): Long {
        val outputUs = (positionUs - startUs).coerceIn(0L, durationUs - 1)
        val frameIndex = ((outputUs + 1) * VideoStyle.FPS - 1) / 1_000_000
        return projectTimeUs(frameIndex)
    }

    fun comments(timeline: List<Comment>): List<Comment> {
        val from = if (keepContext) 0 else lowerBound(timeline, startUs)
        return timeline.subList(from, lowerBound(timeline, endUs))
    }
}

private fun lowerBound(timeline: List<Comment>, timeUs: Long): Int {
    var low = 0
    var high = timeline.size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (timeline[mid].timeMs * 1_000 < timeUs) low = mid + 1 else high = mid
    }
    return low
}

internal fun exportTimelineDensity(timeline: List<Comment>, durationUs: Long): List<Int> {
    if (timeline.isEmpty() || durationUs <= 0) return emptyList()
    val buckets = 54
    var previous = 0
    return List(buckets) { bucket ->
        val next = lowerBound(timeline, durationUs * (bucket + 1) / buckets)
        (next - previous).also { previous = next }
    }
}

private val preciseTime = Regex("""(\d{2}):([0-5]\d):([0-5]\d)\.(\d{3})""")

internal fun parseExportTimeUs(input: String): Long? {
    val parts = preciseTime.matchEntire(input.trim())?.groupValues ?: return null
    return (parts[1].toLong() * 3_600_000 + parts[2].toLong() * 60_000 +
        parts[3].toLong() * 1_000 + parts[4].toLong()) * 1_000
}
