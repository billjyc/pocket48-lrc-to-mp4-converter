package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.abs

/** 预览页共用的视频素材绑定：按素材重载、切换素材暂停、静音跟随样式，再接入统一播放状态。 */
@Composable
internal fun RunVideoAsset(
    player: VideoPlayer?,
    asset: VideoAsset?,
    playback: EditorPlayback,
    style: VideoStyle,
    initialUs: Long,
    durationUs: Long,
) {
    if (player == null) return
    val assetKey = asset?.playbackKey
    var lastAssetKey by remember(player) { mutableStateOf<String?>(null) }
    var boundOnce by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player, assetKey) {
        // 同一 id 的素材重新关联后 URI/路径/指纹/版本会变化，必须与 Exo 播放器共用同一身份口径重载。
        val changed = boundOnce && lastAssetKey != assetKey
        lastAssetKey = assetKey
        boundOnce = true
        // 无视频项目也会在全屏切换时重新进入组合。仅真实移除/切换素材才打断弹幕时钟。
        val removingVideo = asset == null && player.loadedAssetKey != null
        if (changed || removingVideo) {
            playback.pause()
            // 旧素材的失败提示不得污染当前素材；新素材加载成功后由播放状态再次确认清除。
            playback.clearPlaybackError()
        }
        if (asset == null) {
            player.unload()
            player.detachSurface()
        } else if (changed || player.loadedAssetKey != assetKey) {
            // 工作台 ↔ 全屏交接时同一素材已在播放器中，不重复 load；身份变化才重载。
            player.load(asset)
        }
    }
    val hasAudio = asset?.metadata?.hasAudio == true
    LaunchedEffect(player, assetKey, style.videoKeepAudio, hasAudio) {
        player.setMuted(!style.videoKeepAudio || !hasAudio)
    }
    if (asset != null) RunVideoPlayback(player, playback, active = true, initialUs = initialUs, durationUs = durationUs)
}

/**
 * 把视频播放器接到编辑器的单一时间基准上。
 *
 * - 播放时位置由播放器驱动（`projectTimeUs = player.currentPositionUs`），
 *   用户 seek 时反向驱动播放器；两条路径互斥，避免互相回写导致抖动。
 * - load 后等待播放器 Ready 再定位/播放，丢弃旧素材加载期间的回调。
 * - 退到前台/后台切换时暂停，恢复前台默认保持暂停，不重复播放音频。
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
    val status by player.status.collectAsStateWithLifecycle()
    val playerState = status.state
    val ready = status.canPlay
    val failed = playerState == VideoPlayerStatus.PlaybackState.Failed
    val failureMessage = androidx.compose.ui.res.stringResource(
        com.pockt48.lrc_to_cc_video.R.string.video_playback_failed,
    )
    val seekHandler = remember(player, playback) { { targetUs: Long -> player.seekTo(targetUs) } }
    val bindingToken = remember(playback, player) { playback.beginPlaybackBinding() }
    DisposableEffect(playback, player) {
        playback.onSeek = seekHandler
        onDispose {
            if (playback.onSeek === seekHandler) playback.onSeek = null
            if (playback.releasePlaybackBinding(bindingToken)) player.pause()
        }
    }
    val activity = LocalContext.current.hostActivity()
    DisposableEffect(lifecycle, playback, player, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (activity?.isChangingConfigurations != true) playback.pause()
                player.pause()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playback, active, initialUs, durationUs, playback.clip) {
        if (active) playback.initialize(initialUs, durationUs)
    }
    // 失败反馈独立于播放循环：首次加载失败、暂停态失败与播放中失败都必须执行，
    // 不能依赖 ready 或播放协程是否已启动。恢复 Ready/Ended 后清除过期错误。
    LaunchedEffect(playback, player, active, playerState) {
        if (!active) return@LaunchedEffect
        when (playerState) {
            VideoPlayerStatus.PlaybackState.Failed -> {
                player.pause()
                playback.pause()
                playback.reportPlaybackError(failureMessage)
            }
            VideoPlayerStatus.PlaybackState.Ready,
            VideoPlayerStatus.PlaybackState.Ended -> playback.clearPlaybackError()
            VideoPlayerStatus.PlaybackState.Idle -> Unit
        }
    }
    // 仅在用户显式再次播放/重播（retryVersion 递增）时重新加载一次，不自动循环重试。
    val retryVersion = playback.retryVersion
    var handledRetryVersion by remember(playback, player) { mutableIntStateOf(retryVersion) }
    LaunchedEffect(playback, player, active, retryVersion) {
        if (!active || retryVersion == handledRetryVersion) return@LaunchedEffect
        handledRetryVersion = retryVersion
        player.retry()
        if (player.status.value.state == VideoPlayerStatus.PlaybackState.Failed) {
            player.pause()
            playback.pause()
            playback.reportPlaybackError(failureMessage)
        }
    }
    val playing = playback.playing
    val run = playback.run
    LaunchedEffect(playback, player, lifecycle, active, ready, failed, playing, run, durationUs, playback.clip) {
        if (!active || durationUs <= 0L) {
            player.pause()
            return@LaunchedEffect
        }
        if (failed) {
            player.pause()
            return@LaunchedEffect
        }
        if (!ready) {
            // 原片切换/加载中：暂停并等待 Ready 再定位，避免旧 generation 回调推进时间轴。
            player.pause()
            return@LaunchedEffect
        }
        val logicalUs = playback.timeUs(initialUs).coerceIn(0L, durationUs)
        val targetUs = playback.videoPositionUs(logicalUs)
        if (!playing) {
            player.pause()
            val currentUs = player.currentPositionUs()
            val outsideClip = playback.clip?.let { currentUs >= it.endUs } == true
            if (outsideClip || abs(currentUs - targetUs) > POSITION_TOLERANCE_US) player.seekTo(targetUs)
            return@LaunchedEffect
        }
        val seekOnStart = abs(player.currentPositionUs() - targetUs) > POSITION_TOLERANCE_US
        if (seekOnStart) player.seekTo(targetUs)
        player.play()
        var frames = 0
        // 解码器尚未完成 seek 前，保持时间轴停在目标位置，避免旧位置回调覆盖用户拖动/定位。
        var pendingSeekTargetUs = targetUs.takeIf { seekOnStart }
        val settleStartedNs = System.nanoTime()
        try {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (playback.playing && playback.run == run) {
                    withFrameNanos { }
                    frames++
                    if (!playback.playing || playback.run != run) break
                    val current = player.status.value
                    if (current.state == VideoPlayerStatus.PlaybackState.Failed) {
                        playback.pause()
                        playback.reportPlaybackError(failureMessage)
                        break
                    }
                    if (current.state == VideoPlayerStatus.PlaybackState.Ended) {
                        // 媒体实际时长可能短于项目元数据时长：播完后统一收敛到项目末尾并暂停。
                        playback.advance(durationUs, durationUs)
                        break
                    }
                    // 音频焦点丢失/耳机拔出时 ExoPlayer 会取消 playWhenReady；同步暂停时间轴。
                    if (frames > PLAY_GRACE_FRAMES && current.state != VideoPlayerStatus.PlaybackState.Idle &&
                        !current.playWhenReady
                    ) {
                        playback.pause()
                        player.pause()
                        break
                    }
                    val actualUs = player.currentPositionUs()
                    val pending = pendingSeekTargetUs
                    if (pending != null) {
                        // 向前 seek 允许解码/播放带来少量合理前进；向后 seek 需等实际位置落回目标区间。
                        val reached = actualUs >= pending - POSITION_TOLERANCE_US &&
                            actualUs <= pending + MAX_SEEK_OVERSHOOT_US
                        val timedOut = System.nanoTime() - settleStartedNs >= SEEK_SETTLE_TIMEOUT_NS
                        if (!reached && !timedOut) {
                            playback.advance(pending, durationUs)
                            continue
                        }
                        pendingSeekTargetUs = null
                        playback.advance(maxOf(actualUs, pending), durationUs)
                        continue
                    }
                    playback.advance(actualUs, durationUs)
                }
            }
        } finally {
            // 离开前台、页面切换或播放被暂停/定位打断时，播放器必须停下来，否则后台仍会出声；
            // 但全屏/工作台已由新绑定接管同一播放器时，旧绑定的延迟清理不得打断新页面播放。
            if (playback.isCurrentPlaybackBinding(bindingToken)) player.pause()
        }
    }
}

private const val POSITION_TOLERANCE_US = 20_000L
private const val MAX_SEEK_OVERSHOOT_US = 500_000L
private const val PLAY_GRACE_FRAMES = 3
private const val SEEK_SETTLE_TIMEOUT_NS = 1_000_000_000L
