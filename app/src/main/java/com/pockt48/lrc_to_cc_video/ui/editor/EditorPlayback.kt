package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import kotlin.math.roundToLong

@Stable
internal class EditorPlayback(private val position: MutableLongState) {
    var playing by mutableStateOf(false)
        private set
    var simulate by mutableStateOf(false)
    var run by mutableIntStateOf(0)
        private set
    var clip by mutableStateOf<ExportClip?>(null)
        private set

    /** 用户主动改变位置时回调，用于把 seek 透传给视频播放器；播放中的自然推进不触发。 */
    var onSeek: ((Long) -> Unit)? = null

    val startUs get() = clip?.startUs ?: 0L
    fun endUs(projectDurationUs: Long) = clip?.endUs ?: projectDurationUs
    fun timeUs(initialUs: Long = 0L) = position.longValue.takeIf { it >= 0 } ?: initialUs
    fun previewTimeUs() = clip?.previewTimeUs(timeUs()) ?: timeUs()

    fun initialize(initialUs: Long, projectDurationUs: Long) {
        position.longValue = timeUs(initialUs).coerceIn(startUs, endUs(projectDurationUs))
        onSeek?.invoke(position.longValue)
    }

    fun seek(timeUs: Long) {
        playing = false
        position.longValue = timeUs
        onSeek?.invoke(timeUs)
    }

    fun seekFraction(fraction: Float, projectDurationUs: Long) {
        seek(startUs + (fraction.toDouble() * (endUs(projectDurationUs) - startUs)).roundToLong())
    }

    fun startClip(value: ExportClip) {
        clip = value
        replay()
    }

    fun updateClip(value: ExportClip?) {
        if (clip == null || clip == value) return
        clip = value
        if (value != null) seek(timeUs().coerceIn(value.startUs, value.endUs)) else pause()
    }

    fun toggle(projectDurationUs: Long) {
        if (!playing && timeUs() >= endUs(projectDurationUs)) {
            position.longValue = startUs
            onSeek?.invoke(startUs)
        }
        playing = !playing
    }

    fun replay() {
        position.longValue = startUs
        run++
        playing = true
        onSeek?.invoke(startUs)
    }

    fun pause() {
        playing = false
    }

    fun advance(targetUs: Long, projectDurationUs: Long) {
        val end = endUs(projectDurationUs)
        position.longValue = targetUs.coerceAtMost(end)
        if (targetUs >= end) pause()
    }
}

@Composable
internal fun RunEditorPlayback(playback: EditorPlayback, active: Boolean, initialUs: Long, durationUs: Long) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clip = playback.clip
    LaunchedEffect(playback, active, initialUs, durationUs, clip) {
        if (active) playback.initialize(initialUs, durationUs)
    }
    val playing = playback.playing
    val run = playback.run
    LaunchedEffect(playback, lifecycle, active, playing, run, durationUs, clip) {
        if (!active || !playing || durationUs <= 0L) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val fromUs = playback.timeUs(initialUs)
            val fromNs = withFrameNanos { it }
            while (playback.playing && playback.run == run) {
                withFrameNanos { nowNs ->
                    if (playback.playing && playback.run == run) {
                        playback.advance(fromUs + (nowNs - fromNs) / 1_000, durationUs)
                    }
                }
            }
        }
    }
}
