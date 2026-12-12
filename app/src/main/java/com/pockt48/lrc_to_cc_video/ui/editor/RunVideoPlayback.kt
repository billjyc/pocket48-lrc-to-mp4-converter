package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/**
 * 把视频播放器接到编辑器的单一时间基准上。
 *
 * 播放时位置由播放器驱动（`projectTimeUs = player.currentPositionUs`），
 * 用户 seek 时反向驱动播放器；两条路径互斥，避免互相回写导致抖动。
 */
@Composable
internal fun RunVideoPlayback(
    player: VideoPlayer,
    playback: EditorPlayback,
    active: Boolean,
    initialUs: Long,
    durationUs: Long,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(playback, player) {
        playback.onSeek = { player.seekTo(it) }
        onDispose {
            playback.onSeek = null
            player.pause()
        }
    }
    val playing = playback.playing
    val run = playback.run
    LaunchedEffect(playback, player, lifecycle, active, playing, run, durationUs) {
        if (!active || durationUs <= 0L) return@LaunchedEffect
        if (!playing) {
            player.pause()
            player.seekTo(playback.timeUs(initialUs))
            return@LaunchedEffect
        }
        player.play()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (playback.playing && playback.run == run) {
                withFrameNanos { }
                playback.advance(player.currentPositionUs(), durationUs)
            }
        }
        // 离开 STARTED 或播放结束：播放器必须停下来，否则后台仍会出声。
        player.pause()
    }
}
