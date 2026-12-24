package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.util.UUID
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.LocateResolution
import com.pockt48.lrc_to_cc_video.domain.model.LocateTarget
import kotlin.math.roundToLong

/** 会话随项目重置。配置重建保留播放意图和临时片段，进程重启仅恢复已保存的位置。 */
@Composable
internal fun rememberEditorPlayback(position: MutableLongState): EditorPlayback {
    val sessionId = rememberSaveable(position) { UUID.randomUUID().toString() }
    val playback = retain(sessionId) { EditorPlayback(position) }
    SideEffect { playback.bindPosition(position) }
    return playback
}

/**
 * 工作台、全屏与时间轴共用的唯一播放状态。
 *
 * 进度由播放器（有视频时）或帧时钟（纯弹幕时）驱动；临时定位/片段预览
 * 首次进入时记录编辑位置、播放意图与选区，连续点击只更新目标，退出时恢复首次锚点。
 */
@Stable
internal class EditorPlayback(position: MutableLongState) {
    private var position by mutableStateOf(position)

    fun bindPosition(restored: MutableLongState) {
        if (restored === position) return
        restored.longValue = position.longValue
        position = restored
    }

    var playing by mutableStateOf(false)
        private set
    var simulate by mutableStateOf(false)
    var run by mutableIntStateOf(0)
        private set
    var clip by mutableStateOf<ExportClip?>(null)
        private set
    /** 临时预览的目标名称（高光/章节/手动片段）；null 表示导出区间预览。 */
    var previewLabel by mutableStateOf<String?>(null)
        private set
    var locateError by mutableStateOf<String?>(null)
        private set
    /** 播放器加载/播放失败提示；与定位错误分离，恢复 Ready 或切换素材后清除。 */
    var playbackError by mutableStateOf<String?>(null)
        private set
    /** 显式重试请求计数：失败后用户再次播放/重播时递增，播放器绑定据此重新加载一次。 */
    var retryVersion by mutableIntStateOf(0)
        private set
    var revealVersion by mutableIntStateOf(0)
        private set
    var revealTimeUs by mutableLongStateOf(0L)
        private set

    private var previewAnchor by mutableStateOf<PreviewAnchor?>(null)
    private var previewOwner by mutableStateOf<PreviewOwner?>(null)
    private var contextKey: Triple<String?, String?, String?>? = null

    private data class PreviewAnchor(
        val positionUs: Long,
        val playing: Boolean,
        val clip: ExportClip?,
        val label: String?,
    )

    private data class PreviewOwner(
        val projectId: String?,
        val assetId: String?,
        val fingerprint: String?,
        val clipId: String? = null,
    )

    val previewingClipId: String? get() = previewOwner?.clipId
    val previewActive: Boolean get() = previewAnchor != null

    /** 用户主动改变位置时回调，用于把 seek 透传给视频播放器；播放中的自然推进不触发。 */
    var onSeek: ((Long) -> Unit)? = null

    private var nextBindingToken = 0
    private var currentBindingToken = 0

    /**
     * 登记视频播放绑定（工作台/全屏各算一次）。新绑定接管同一播放器后，
     * 旧绑定的延迟清理不得再暂停播放器，避免页面交接时把新页面刚启动的播放停掉。
     */
    fun beginPlaybackBinding(): Int {
        nextBindingToken++
        currentBindingToken = nextBindingToken
        return nextBindingToken
    }

    /** 释放绑定；仅当它仍是当前绑定（无后继接管）时返回 true，由调用方暂停播放器。 */
    fun releasePlaybackBinding(token: Int): Boolean {
        if (currentBindingToken != token) return false
        currentBindingToken = 0
        return true
    }

    /** 当前绑定仍是播放器所有者。 */
    fun isCurrentPlaybackBinding(token: Int): Boolean = currentBindingToken == token

    val startUs get() = clip?.startUs ?: 0L
    fun endUs(projectDurationUs: Long) = clip?.endUs ?: projectDurationUs
    fun timeUs(initialUs: Long = 0L) = position.longValue.takeIf { it >= 0 } ?: initialUs
    fun previewTimeUs() = clip?.previewTimeUs(timeUs()) ?: timeUs()

    /** 时间轴可停在结束点，视频必须停在半开区间内最后一帧。区间内部保留连续播放时间。 */
    fun videoPositionUs(logicalUs: Long): Long {
        val range = clip ?: return logicalUs
        return if (logicalUs >= range.endUs) range.previewTimeUs(range.endUs) else logicalUs
    }

    /** 需要持久化的编辑位置：临时预览中保存首次锚点，避免进程重建后恢复到片段内部。 */
    fun savedPositionUs(): Long = previewAnchor?.positionUs ?: timeUs().coerceAtLeast(0L)

    fun initialize(initialUs: Long, durationUs: Long) {
        val activeClip = clip
        val current = position.longValue
        val target = if (current >= 0) current else initialUs
        val clamped = if (activeClip != null) target.coerceIn(activeClip.startUs, activeClip.endUs)
            else target.coerceIn(0L, durationUs.coerceAtLeast(0L))
        if (current < 0 || clamped != current) {
            position.longValue = clamped
            onSeek?.invoke(videoPositionUs(clamped))
        }
    }

    /**
     * 用户主动定位/拖动：结束临时预览但不恢复旧锚点，并暂停播放，
     * 防止播放器进度回调与拖动定位互相覆盖。
     */
    fun seek(timeUs: Long) {
        clearTemporaryPreview()
        locateError = null
        playing = false
        position.longValue = timeUs.coerceAtLeast(0L)
        onSeek?.invoke(position.longValue)
    }

    fun seekFraction(fraction: Float, projectDurationUs: Long) {
        // 全屏进度条以当前片段为范围，不应像项目时间轴那样退出片段。
        val span = (endUs(projectDurationUs) - startUs).coerceAtLeast(0L)
        val target = startUs + (fraction.coerceIn(0f, 1f).toDouble() * span).roundToLong()
        locateError = null
        playing = false
        position.longValue = target
        revealAt(target)
        onSeek?.invoke(videoPositionUs(target))
    }

    fun startClip(value: ExportClip) {
        previewRange(value, label = null, play = true)
    }

    /**
     * 临时定位/预览区间：首次调用记录编辑位置、播放意图与选区；后续连续点击只替换目标。
     * 播放到区间末尾自动停止；[exitPreview] 恢复首次锚点。
     */
    fun previewRange(value: ExportClip, label: String?, play: Boolean = true) {
        previewRange(value, label, play, owner = null)
    }

    /** 定位高光/章节/片段：记录项目与素材归属，跨项目或素材变化时自动丢弃，避免旧目标污染新项目。 */
    fun previewLocate(target: LocateTarget, value: ExportClip, play: Boolean = true, clipId: String? = null) {
        previewRange(
            value = value,
            label = target.title,
            play = play,
            owner = PreviewOwner(target.projectId, target.assetId, target.assetFingerprint, clipId),
        )
    }

    fun previewProjectClip(id: String, resolved: LocateResolution) {
        when (resolved) {
            is LocateResolution.Valid -> previewLocate(resolved.target, resolved.clip, clipId = id)
            is LocateResolution.Invalid -> reportLocateError(resolved.reason)
        }
    }

    /** 只跟踪实际开始预览的片段。排序、选择和改名都不能重置播放进度。 */
    fun refreshProjectClip(state: EditorUiState) {
        val owner = previewOwner ?: return
        val id = owner.clipId ?: return
        val current = state.clips.firstOrNull { it.id == id && state.projectId == owner.projectId }
        if (current == null) {
            exitPreview()
            return
        }
        when (val resolved = state.resolveClipLocate(current)) {
            is LocateResolution.Invalid -> {
                exitPreview()
                reportLocateError(resolved.reason)
            }
            is LocateResolution.Valid -> if (resolved.clip != clip) {
                previewLocate(resolved.target, resolved.clip, play = playing, clipId = id)
            } else {
                previewLabel = resolved.target.title
            }
        }
    }

    private fun previewRange(value: ExportClip, label: String?, play: Boolean, owner: PreviewOwner?) {
        if (previewAnchor == null) {
            previewAnchor = PreviewAnchor(
                positionUs = timeUs().coerceAtLeast(0L),
                playing = playing,
                clip = clip,
                label = previewLabel,
            )
        }
        locateError = null
        previewOwner = owner
        clip = value
        previewLabel = label
        position.longValue = value.startUs
        run++
        playing = play
        revealAt(value.startUs)
        onSeek?.invoke(value.startUs)
    }

    /** 退出临时预览并恢复首次锚点（位置、播放意图与选区）。 */
    fun exitPreview() {
        val anchor = previewAnchor
        if (anchor == null) {
            locateError = null
            pause()
            return
        }
        previewAnchor = null
        previewOwner = null
        locateError = null
        clip = anchor.clip
        previewLabel = anchor.label
        position.longValue = anchor.positionUs.coerceAtLeast(0L)
        playing = anchor.playing
        run++
        revealAt(position.longValue)
        onSeek?.invoke(videoPositionUs(position.longValue))
    }

    /** 播放到末尾或被用户切换后取消临时预览，不恢复旧锚点。 */
    private fun clearTemporaryPreview() {
        if (previewAnchor == null) return
        previewAnchor = null
        previewOwner = null
        clip = null
        previewLabel = null
    }

    /**
     * 项目或可用素材变化时清理旧定位目标与错误提示；旧项目的高光/播放器状态不得污染当前项目。
     * 首次调用只记录上下文，不清理初始范围预览。
     */
    fun onProjectContextChanged(projectId: String?, assetId: String?, fingerprint: String?) {
        val key = Triple(projectId, assetId, fingerprint)
        val previous = contextKey
        contextKey = key
        if (previous == null || previous == key) return
        locateError = null
        playbackError = null
        val anchor = previewAnchor ?: return
        val owner = previewOwner
        val stale = if (owner != null) {
            val projectMismatch = owner.projectId != null && owner.projectId != projectId
            val assetMismatch = owner.assetId != null && owner.assetId != assetId
            val fingerprintMismatch = owner.fingerprint != null && fingerprint != null && owner.fingerprint != fingerprint
            projectMismatch || assetMismatch || fingerprintMismatch
        } else {
            // 普通导出区间预览：仅项目切换时失效，同项目素材异步加载不打断。
            previous.first != projectId
        }
        if (!stale) return
        previewAnchor = null
        previewOwner = null
        clip = null
        previewLabel = null
        position.longValue = anchor.positionUs.coerceAtLeast(0L)
        playing = false
        run++
    }

    /** 重建宿主时无效的导出范围只应结束该范围的预览，保留普通播放或独立片段。 */
    fun syncExportClip(value: ExportClip?) {
        if (previewOwner != null || previewAnchor == null) return
        updateClip(value)
    }

    fun updateClip(value: ExportClip?) {
        if (value == null) {
            if (previewAnchor != null) exitPreview() else pause()
            return
        }
        val current = clip
        if (previewAnchor != null) {
            // 高光/章节/片段定位预览与导出区间独立：编辑导出区间不得覆盖当前定位目标。
            if (previewOwner != null) return
            if (current == value) return
            clip = value
            val now = timeUs()
            val clamped = now.coerceIn(value.startUs, value.endUs)
            if (clamped != now) {
                playing = false
                position.longValue = clamped
                onSeek?.invoke(videoPositionUs(clamped))
            }
            return
        }
        if (current == null || current == value) return
        clip = value
        val now = timeUs()
        val clamped = now.coerceIn(value.startUs, value.endUs)
        if (clamped != now) {
            playing = false
            position.longValue = clamped
            onSeek?.invoke(videoPositionUs(clamped))
        }
    }

    fun reportLocateError(message: String) {
        locateError = message
    }

    fun reportPlaybackError(message: String) {
        playbackError = message
    }

    fun clearPlaybackError() {
        playbackError = null
    }

    fun toggle(projectDurationUs: Long) {
        locateError = null
        val retryFailedPlayback = !playing && playbackError != null
        if (retryFailedPlayback) {
            playbackError = null
            retryVersion++
        }
        if (!playing && timeUs() >= endUs(projectDurationUs)) {
            position.longValue = startUs
            onSeek?.invoke(startUs)
        }
        playing = !playing
    }

    fun replay() {
        locateError = null
        if (playbackError != null) {
            playbackError = null
            retryVersion++
        }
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
        position.longValue = targetUs.coerceIn(0L, end.coerceAtLeast(0L))
        if (targetUs >= end) pause()
    }

    fun revealAt(timeUs: Long) {
        revealTimeUs = timeUs.coerceAtLeast(0L)
        revealVersion++
    }
}

@Composable
internal fun ObserveExportClip(clip: ExportClip?, preparingTimeline: Boolean, playback: EditorPlayback) {
    LaunchedEffect(clip, preparingTimeline, playback) {
        if (!preparingTimeline) playback.syncExportClip(clip)
    }
}

/** 预览生命周期独立于剪辑面板，覆盖切换二级页和全屏交接。 */
@Composable
internal fun ObservePreviewClip(state: EditorUiState, playback: EditorPlayback) {
    val id = playback.previewingClipId ?: return
    LaunchedEffect(
        playback, id, state.projectId, state.clips, state.video, state.playbackDurationUs, state.effectiveFrameRateFps,
    ) {
        playback.refreshProjectClip(state)
    }
}

/**
 * 纯弹幕/无视频时由单调帧时钟推进播放位置。
 * 退出前台时暂停并停止推进；恢复前台默认保持暂停，不把后台时长计入进度。
 */
@Composable
internal fun RunEditorPlayback(playback: EditorPlayback, active: Boolean, initialUs: Long, durationUs: Long) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clip = playback.clip
    LaunchedEffect(playback, active, initialUs, durationUs, clip) {
        if (active) playback.initialize(initialUs, durationUs)
    }
    val activity = LocalContext.current.hostActivity()
    DisposableEffect(lifecycle, playback, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) playback.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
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
                        val elapsedUs = (nowNs - fromNs).coerceAtLeast(0L) / 1_000
                        playback.advance(fromUs + elapsedUs, durationUs)
                    }
                }
            }
        }
    }
}
