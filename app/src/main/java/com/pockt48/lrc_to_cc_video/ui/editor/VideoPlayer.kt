package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.TextureView
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import kotlinx.coroutines.flow.StateFlow

/** 播放器对界面暴露的状态；位置由 [VideoPlayer.currentPositionUs] 逐帧读取，不进状态流。 */
internal data class VideoPlayerStatus(
    val state: PlaybackState = PlaybackState.Idle,
    val isPlaying: Boolean = false,
    val durationUs: Long = 0,
    val hasVideo: Boolean = false,
) {
    enum class PlaybackState { Idle, Ready, Ended, Failed }

    val canPlay: Boolean get() = state == PlaybackState.Ready || state == PlaybackState.Ended
}

/**
 * 视频预览播放能力。
 *
 * 实现负责主线程归属与资源释放；调用方不得假设 [load] 之后立即可播放。
 */
internal interface VideoPlayer {
    val status: StateFlow<VideoPlayerStatus>

    fun load(asset: VideoAsset)

    fun play()

    fun pause()

    fun seekTo(positionUs: Long)

    /** 单轨模型：静音即「不输出原声」。 */
    fun setMuted(muted: Boolean)

    /** 当前播放位置，供渲染循环逐帧读取。 */
    fun currentPositionUs(): Long

    /**
     * 绑定预览输出面；重复调用以最后一次为准。
     *
     * 预览用 [TextureView] 而非 SurfaceView：视频区域允许局部越界与 Crop 裁剪，需要
     * 父级 `clipToBounds` 真正裁掉超出部分，而 SurfaceView 的输出面是独立图层、不受裁剪。
     */
    fun attachSurface(view: TextureView)

    fun detachSurface()

    fun release()
}
