package com.pockt48.lrc_to_cc_video.domain.model

/** Times are on the source video, independent of the danmaku offset and frame rate. */
internal data class SpeechCue(val startMs: Long, val endMs: Long, val text: String)

internal class SpeechTrack(cues: List<SpeechCue>) {
    val cues = cues.toList()

    init {
        require(this.cues.isNotEmpty())
        var previousEnd = 0L
        for (cue in this.cues) {
            require(cue.startMs >= previousEnd && cue.endMs > cue.startMs && cue.text.isNotBlank())
            previousEnd = cue.endMs
        }
    }

    fun at(sourceUs: Long): SpeechCue? {
        if (sourceUs < 0) return null
        val ms = sourceUs / 1_000
        val index = cues.binarySearchBy(ms) { it.startMs }
        return cues.getOrNull(if (index < 0) -index - 2 else index)?.takeIf { ms < it.endMs }
    }

    override fun equals(other: Any?) = this === other || other is SpeechTrack && cues == other.cues
    override fun hashCode() = cachedHash
    private val cachedHash = this.cues.hashCode()
}
