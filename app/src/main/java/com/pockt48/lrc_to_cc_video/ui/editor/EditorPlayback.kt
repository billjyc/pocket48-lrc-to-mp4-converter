package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

@Stable
internal class EditorPlayback(private val position: MutableFloatState) {
    var playing by mutableStateOf(false)
        private set
    var simulate by mutableStateOf(false)
    var run by mutableIntStateOf(0)
        private set

    fun timeMs(initialMs: Float = 0f) = position.floatValue.takeUnless(Float::isNaN) ?: initialMs

    fun initialize(initialMs: Float, durationMs: Float) {
        position.floatValue = timeMs(initialMs).coerceIn(0f, durationMs)
    }

    fun seek(timeMs: Float) {
        playing = false
        position.floatValue = timeMs
    }

    fun toggle(durationMs: Float) {
        if (!playing && timeMs() >= durationMs) position.floatValue = 0f
        playing = !playing
    }

    fun replay() {
        position.floatValue = 0f
        run++
        playing = true
    }

    fun pause() {
        playing = false
    }

    fun advance(targetMs: Float, durationMs: Float) {
        position.floatValue = targetMs.coerceAtMost(durationMs)
        if (targetMs >= durationMs) pause()
    }
}

@Composable
internal fun RunEditorPlayback(playback: EditorPlayback, active: Boolean, initialMs: Float, durationMs: Float) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playback, active, initialMs, durationMs) {
        if (active) playback.initialize(initialMs, durationMs)
    }
    val playing = playback.playing
    val run = playback.run
    LaunchedEffect(playback, lifecycle, active, playing, run, durationMs) {
        if (!active || !playing || durationMs <= 0f) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val fromMs = playback.timeMs(initialMs)
            val fromNs = withFrameNanos { it }
            while (playback.playing && playback.run == run) {
                withFrameNanos { nowNs ->
                    if (playback.playing && playback.run == run) {
                        playback.advance(fromMs + (nowNs - fromNs) / 1_000_000f, durationMs)
                    }
                }
            }
        }
    }
}
