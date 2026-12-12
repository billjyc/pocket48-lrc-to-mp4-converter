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
 *
 * 实例按需创建：[release] 后再次 [load] 会重建底层播放器，因此释放与重新加载可以安全交替。
 * 最后绑定的输出面会被记住，重建后自动恢复绑定，避免释放/重建后黑屏。
 */
@OptIn(UnstableApi::class)
@Singleton
internal class ExoVideoPlayer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : VideoPlayer {
    private var player: ExoPlayer? = null
    private var surfaceView: SurfaceView? = null
    private var boundSurface: SurfaceView? = null
    private val mutableStatus = MutableStateFlow(VideoPlayerStatus())
    override val status: StateFlow<VideoPlayerStatus> = mutableStatus.asStateFlow()

    private var muted = false
    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val active = player ?: return
            when (playbackState) {
                Player.STATE_READY -> mutableStatus.value = mutableStatus.value.copy(
                    state = VideoPlayerStatus.PlaybackState.Ready,
                    durationUs = resolveDurationUs(active),
                    hasVideo = active.videoFormat != null,
                )
                Player.STATE_ENDED -> mutableStatus.value = mutableStatus.value.copy(
                    state = VideoPlayerStatus.PlaybackState.Ended,
                    isPlaying = false,
                    durationUs = resolveDurationUs(active),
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
        val active = obtainPlayer()
        active.setMediaItem(MediaItem.fromUri(uri))
        active.prepare()
        mutableStatus.value = VideoPlayerStatus()
    }

    override fun play() {
        player?.playWhenReady = true
    }

    override fun pause() {
        player?.playWhenReady = false
    }

    override fun seekTo(positionUs: Long) {
        player?.seekTo((positionUs / 1_000).coerceAtLeast(0))
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        player?.volume = if (muted) 0f else 1f
    }

    override fun currentPositionUs(): Long = player?.currentPosition?.times(1_000) ?: 0

    override fun attachSurface(view: SurfaceView) {
        surfaceView = view
        // 组合更新会反复调用；输出面没换就不必重新绑定，更不能因此打断播放进度。
        if (boundSurface === view) return
        player?.bindSurface(view)
    }

    override fun detachSurface() {
        surfaceView = null
        boundSurface = null
        player?.clearVideoSurface()
    }

    override fun release() {
        surfaceView = null
        boundSurface = null
        player?.let { active ->
            active.removeListener(listener)
            active.release()
        }
        player = null
        mutableStatus.value = VideoPlayerStatus()
    }

    /** 取当前实例，释放后或首次使用时按需创建。 */
    private fun obtainPlayer(): ExoPlayer = player ?: ExoPlayer.Builder(context).build().also { created ->
        created.addListener(listener)
        created.volume = if (muted) 0f else 1f
        surfaceView?.let { created.bindSurface(it) }
        player = created
    }

    /**
     * 预览始终按等比完整显示，与导出的 Fit 几何一致。
     *
     * 新建的输出面不会自动重绘当前帧：暂停在某一帧或播完后切回前台会留黑。
     * 此时补一次定位，让当前帧重新画到新输出面上。
     */
    private fun ExoPlayer.bindSurface(view: SurfaceView) {
        setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
        setVideoSurfaceView(view)
        boundSurface = view
        if (isPlaying) return
        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_BUFFERING) return
        // 定位到同一时间点是空操作，必须错开 1ms 才会真正触发一次重绘。
        val repaintPosition = minOf(currentPosition, (duration - 1).coerceAtLeast(0))
        if (repaintPosition > 0) seekTo(repaintPosition - 1)
    }

    private fun resolveDurationUs(active: ExoPlayer): Long =
        active.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.times(1_000) ?: mutableStatus.value.durationUs

    private fun resolveDurationUs(): Long =
        player?.let { resolveDurationUs(it) } ?: mutableStatus.value.durationUs
}
