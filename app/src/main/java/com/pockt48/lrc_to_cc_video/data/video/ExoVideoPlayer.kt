package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Media3 ExoPlayer 实现的预览播放器。
 *
 * 位置由 [currentPositionUs] 逐帧读取，状态流只承载低频的播放状态与时长，
 * 避免 60fps 的位置更新触发整页重组。
 */
@OptIn(UnstableApi::class)
@Singleton
internal class ExoVideoPlayer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : VideoPlayer {
    private val player: ExoPlayer by lazy { ExoPlayer.Builder(context).build() }
    private val mutableStatus = MutableStateFlow(VideoPlayerStatus())
    override val status: StateFlow<VideoPlayerStatus> = mutableStatus.asStateFlow()

    private var muted = false
    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> mutableStatus.value = mutableStatus.value.copy(
                    state = VideoPlayerStatus.PlaybackState.Ready,
                    durationUs = resolveDurationUs(),
                    hasVideo = player.videoFormat != null,
                )
                Player.STATE_ENDED -> mutableStatus.value = mutableStatus.value.copy(
                    state = VideoPlayerStatus.PlaybackState.Ended,
                    isPlaying = false,
                    durationUs = resolveDurationUs(),
                )
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mutableStatus.value = mutableStatus.value.copy(isPlaying = isPlaying, durationUs = resolveDurationUs())
        }

        override fun onPlayerError(error: PlaybackException) {
            mutableStatus.value = mutableStatus.value.copy(
                state = VideoPlayerStatus.PlaybackState.Failed,
                isPlaying = false,
            )
        }
    }

    override fun load(asset: VideoAsset) {
        val uri = when (val access = asset.access) {
            is VideoAssetAccess.Uri -> Uri.parse(access.uri)
            is VideoAssetAccess.File -> Uri.fromFile(File(access.path))
            VideoAssetAccess.Unavailable -> return
        }
        player.removeListener(listener)
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.volume = if (muted) 0f else 1f
        player.prepare()
        mutableStatus.value = VideoPlayerStatus()
    }

    override fun play() {
        player.playWhenReady = true
    }

    override fun pause() {
        player.playWhenReady = false
    }

    override fun seekTo(positionUs: Long) {
        player.seekTo((positionUs / 1_000).coerceAtLeast(0))
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        player.volume = if (muted) 0f else 1f
    }

    override fun currentPositionUs(): Long = player.currentPosition * 1_000

    override fun attachSurface(view: SurfaceView) {
        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
        player.setVideoSurfaceView(view)
    }

    override fun detachSurface() {
        player.clearVideoSurface()
    }

    override fun release() {
        player.removeListener(listener)
        player.release()
    }

    private fun resolveDurationUs(): Long =
        player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.times(1_000) ?: mutableStatus.value.durationUs
}
