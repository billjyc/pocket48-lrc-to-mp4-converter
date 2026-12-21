package com.pockt48.lrc_to_cc_video.ui.editor

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import kotlinx.coroutines.flow.StateFlow

/** 播放器对界面暴露的状态；位置由 [VideoPlayer.currentPositionUs] 逐帧读取，不进状态流。 */
internal data class VideoPlayerStatus(
    val state: PlaybackState = PlaybackState.Idle,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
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

    /** 当前已绑定素材身份；null 表示未加载或已解除，用于跨页面交接时跳过重复加载。 */
    val loadedAssetKey: String? get() = null

    fun load(asset: VideoAsset)

    /** 加载/播放失败后重新准备当前素材；仅由显式用户重试触发，不自动循环重试。 */
    fun retry() = Unit

    /** 素材被移除或不可用时解除当前媒体并回到 Idle，避免继续持有旧素材。 */
    fun unload() = Unit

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

    /**
     * 仅当 [owner] 仍是当前绑定的输出面时才解绑，避免旧页面/Float 在销毁时误清理新页面的画面。
     */
    fun detachSurface(owner: TextureView) = detachSurface()

    fun release()
}

/** 退到后台时暂停播放器，避免切后台后继续出声；回前台默认保持暂停。 */
@Composable
internal fun PauseVideoOnBackground(player: VideoPlayer?, onPaused: (() -> Unit)? = null) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player?.pause()
                onPaused?.invoke()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
