package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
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
 * 同一素材重复 [load]（例如工作台与全屏交接）保持播放进度不重载；最后绑定的输出面会被记住，
 * 重建后自动恢复绑定，避免释放/重建后黑屏。
 */
@OptIn(UnstableApi::class)
@Singleton
internal class ExoVideoPlayer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : VideoPlayer {
    private var player: ExoPlayer? = null
    private var textureView: TextureView? = null
    private var boundSurfaceTexture: SurfaceTexture? = null
    private var boundNativeSurface: Surface? = null
    private var loadedKey: String? = null
    private var loadedAsset: VideoAsset? = null
    private val mutableStatus = MutableStateFlow(VideoPlayerStatus())
    override val status: StateFlow<VideoPlayerStatus> = mutableStatus.asStateFlow()
    override val loadedAssetKey: String? get() = loadedKey

    /** 由 [attachSurface] 挂到 TextureView 上，表面销毁/重建时重新绑定并补一次重绘。 */
    private val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            boundSurfaceTexture = surface
            player?.bindSurface(surface)
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            player?.clearVideoSurface()
            releaseNativeSurface()
            boundSurfaceTexture = null
            return true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    private var muted = false
    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val active = player ?: return
            if (!isCurrentMedia(active)) return
            when (playbackState) {
                Player.STATE_READY -> mutableStatus.value = mutableStatus.value.copy(
                    state = VideoPlayerStatus.PlaybackState.Ready,
                    isPlaying = active.isPlaying,
                    playWhenReady = active.playWhenReady,
                    durationUs = resolveDurationUs(active),
                    hasVideo = active.videoFormat != null,
                )
                Player.STATE_ENDED -> {
                    mutableStatus.value = mutableStatus.value.copy(
                        state = VideoPlayerStatus.PlaybackState.Ended,
                        isPlaying = false,
                        playWhenReady = active.playWhenReady,
                        durationUs = resolveDurationUs(active),
                    )
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val active = player ?: return
            if (!isCurrentMedia(active)) return
            mutableStatus.value = mutableStatus.value.copy(
                isPlaying = isPlaying,
                playWhenReady = active.playWhenReady,
                durationUs = resolveDurationUs(active),
            )
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val active = player ?: return
            if (!isCurrentMedia(active)) return
            mutableStatus.value = mutableStatus.value.copy(playWhenReady = playWhenReady)
        }

        override fun onPlayerError(error: PlaybackException) {
            val active = player ?: return
            if (!isCurrentMedia(active)) return
            mutableStatus.value = mutableStatus.value.copy(
                state = VideoPlayerStatus.PlaybackState.Failed,
                isPlaying = false,
                playWhenReady = false,
            )
        }
    }

    private fun isCurrentMedia(active: ExoPlayer): Boolean =
        loadedKey != null && active.currentMediaItem?.mediaId == loadedKey

    private fun assetKey(asset: VideoAsset): String = asset.playbackKey

    override fun load(asset: VideoAsset) = loadInternal(asset, force = false)

    override fun retry() {
        val asset = loadedAsset ?: return
        loadInternal(asset, force = true)
    }

    private fun loadInternal(asset: VideoAsset, force: Boolean) {
        val access = asset.access
        if (access is VideoAssetAccess.Unavailable) {
            unload()
            return
        }
        val uri = when (access) {
            is VideoAssetAccess.Uri -> Uri.parse(access.uri)
            is VideoAssetAccess.File -> Uri.fromFile(File(access.path))
            VideoAssetAccess.Unavailable -> return
        }
        val key = assetKey(asset)
        // 同一素材重复加载（工作台 ↔ 全屏、切页返回）不重载、不重置播放位置；失败态允许重试。
        if (!force && loadedKey == key && player != null &&
            mutableStatus.value.state != VideoPlayerStatus.PlaybackState.Failed &&
            mutableStatus.value.state != VideoPlayerStatus.PlaybackState.Idle
        ) return
        val active = obtainPlayer()
        active.pause()
        loadedKey = key
        loadedAsset = asset
        mutableStatus.value = VideoPlayerStatus()
        active.setMediaItem(MediaItem.Builder().setUri(uri).setMediaId(key).build())
        active.prepare()
    }

    override fun unload() {
        loadedKey = null
        loadedAsset = null
        mutableStatus.value = VideoPlayerStatus()
        val active = player ?: return
        active.pause()
        active.stop()
        active.clearMediaItems()
    }

    override fun play() {
        val active = player ?: return
        active.playWhenReady = true
        // 同步反映播放意图，避免 RunVideoPlayback 因监听回调延迟误判为音频焦点丢失。
        mutableStatus.value = mutableStatus.value.copy(playWhenReady = true)
    }

    override fun pause() {
        val active = player ?: return
        active.playWhenReady = false
        mutableStatus.value = mutableStatus.value.copy(isPlaying = false, playWhenReady = false)
    }

    override fun seekTo(positionUs: Long) {
        player?.seekTo((positionUs.coerceAtLeast(0L) / 1_000))
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        player?.volume = if (muted) 0f else 1f
    }

    /** 始终返回解码器真实位置，供时间轴推进与定位精度测试核对。 */
    override fun currentPositionUs(): Long = player?.currentPosition?.times(1_000) ?: 0L

    /** 当前视频轨的 Media3 解码格式（含旋转与像素宽高比），用于预览几何核查；无视频轨返回 null。 */
    internal fun currentVideoFormat(): Format? = player?.videoFormat

    override fun attachSurface(view: TextureView) {
        // 组合更新会反复用同一个 View 调用；已绑定就跳过，避免每次重组都重建 Surface 并补一次 seek。
        if (textureView === view && boundSurfaceTexture != null) return
        if (textureView !== null && textureView !== view) {
            textureView?.surfaceTextureListener = null
            player?.clearVideoSurface()
            releaseNativeSurface()
            boundSurfaceTexture = null
        }
        textureView = view
        view.surfaceTextureListener = surfaceTextureListener
        // 纹理已就绪则立即绑定；否则等 onSurfaceTextureAvailable 回调。
        if (view.isAvailable) {
            val surface = requireNotNull(view.surfaceTexture) { "TextureView 纹理不可用" }
            boundSurfaceTexture = surface
            player?.bindSurface(surface)
        }
    }

    override fun detachSurface() {
        unbindSurface()
    }

    override fun detachSurface(owner: TextureView) {
        if (textureView !== owner) return
        unbindSurface()
    }

    private fun unbindSurface() {
        textureView?.surfaceTextureListener = null
        textureView = null
        boundSurfaceTexture = null
        player?.clearVideoSurface()
        releaseNativeSurface()
    }

    private fun releaseNativeSurface() {
        boundNativeSurface?.release()
        boundNativeSurface = null
    }

    override fun release() {
        textureView?.surfaceTextureListener = null
        textureView = null
        boundSurfaceTexture = null
        loadedKey = null
        loadedAsset = null
        releaseNativeSurface()
        player?.let { active ->
            active.removeListener(listener)
            active.release()
        }
        player = null
        mutableStatus.value = VideoPlayerStatus()
    }

    /** 取当前实例，释放后或首次使用时按需创建。 */
    private fun obtainPlayer(): ExoPlayer = player ?: run {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { created ->
                created.addListener(listener)
                created.volume = if (muted) 0f else 1f
                player = created
                boundSurfaceTexture?.let { created.bindSurface(it) }
            }
    }

    /**
     * 预览始终按等比完整显示，与导出的 Fit 几何一致：TextureView 默认把视频等比缩放到
     * 视图内，而 [VideoSurfaceLayer] 把视图尺寸设为 `videoContentBounds`（与视频同比例），
     * 因此画面恰好铺满视图、无额外留边。
     *
     * 新建的输出面不会自动重绘当前帧：暂停在某一帧或播完后切回前台会留黑。
     * 此时补一次定位，让当前帧重新画到新输出面上。
     */
    private fun ExoPlayer.bindSurface(surface: SurfaceTexture) {
        releaseNativeSurface()
        val nativeSurface = Surface(surface)
        boundNativeSurface = nativeSurface
        setVideoSurface(nativeSurface)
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
