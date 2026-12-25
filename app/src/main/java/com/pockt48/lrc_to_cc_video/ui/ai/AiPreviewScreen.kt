package com.pockt48.lrc_to_cc_video.ui.ai

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.editor.PauseVideoOnBackground
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
internal fun AiPreviewScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: (AiPickPurpose) -> Unit,
    modifier: Modifier = Modifier,
    videoPlayer: VideoPlayer? = null,
) {
    val preview = state.preview
    val target = preview.target
    val asset = state.source.asset?.takeIf { it.available }
    val canPlay = videoPlayer != null && asset != null && preview.prepared && !preview.sourceMissing && target != null
    val emptyStatus = remember { MutableStateFlow(VideoPlayerStatus()) }
    val playerStatus by (videoPlayer?.status ?: emptyStatus).collectAsStateWithLifecycle()
    val durationMs = state.job.result?.durationMs ?: (asset?.metadata?.durationUs?.div(1_000) ?: 0L)
    val positionMs = remember { mutableLongStateOf(0L) }
    var seeked by remember(videoPlayer, asset?.playbackKey, target?.startMs, canPlay) { mutableStateOf(false) }
    val surfaceView = remember { mutableStateOf<TextureView?>(null) }
    PauseVideoOnBackground(videoPlayer)

    LaunchedEffect(videoPlayer, asset?.playbackKey, canPlay) {
        if (videoPlayer == null) return@LaunchedEffect
        if (canPlay && asset != null) {
            videoPlayer.setMuted(false)
            videoPlayer.load(asset)
        } else {
            videoPlayer.pause()
        }
    }
    // 编辑器复用的播放器可能早已就绪，原片校验完成时也必须触发首次定位。
    LaunchedEffect(videoPlayer, playerStatus.canPlay, canPlay, asset?.playbackKey, target?.startMs) {
        if (videoPlayer != null && playerStatus.canPlay && target != null && !seeked && canPlay) {
            // 仅强制原片绝对毫秒 → 微秒的一次转换，不叠加音频偏移、弹幕偏移或草稿偏移。
            videoPlayer.seekTo(AiHighlightRules.seekPositionUs(target.startMs))
            videoPlayer.pause()
            seeked = true
            positionMs.longValue = target.startMs
        }
    }
    LaunchedEffect(videoPlayer, asset?.playbackKey, canPlay) {
        if (videoPlayer == null || !canPlay) return@LaunchedEffect
        while (true) {
            positionMs.longValue = (videoPlayer.currentPositionUs() / 1_000L).coerceAtLeast(0L)
            delay(150)
        }
    }
    DisposableEffect(videoPlayer) {
        onDispose {
            videoPlayer?.pause()
            surfaceView.value?.let { videoPlayer?.detachSurface(it) } ?: videoPlayer?.detachSurface()
            surfaceView.value = null
        }
    }

    WorkspaceScaffold(
        title = "原片预览",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiPrimaryButton(
                    "返回分析结果",
                    { onEvent(AiEvent.Back) },
                    Modifier.weight(1f).testTag("ai-preview-back"),
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                AiCard {
                    val videoAspect = asset?.let {
                        AiPreviewLayout.videoAspect(it.metadata.displayWidth, it.metadata.displayHeight)
                    }
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(AiPreviewLayout.containerAspect(videoAspect))
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            videoPlayer != null && canPlay -> {
                                // 播放器已按旋转元数据输出正向画面并铺满视图；视图本身按显示宽高比等比
                                // 适配容器（留黑边），因此不拉伸也不裁切。只改预览布局，不改定位与导出。
                                val aspect = videoAspect ?: AiPreviewLayout.DEFAULT_ASPECT
                                AndroidView(
                                    factory = { context ->
                                        TextureView(context).also { view ->
                                            surfaceView.value = view
                                            videoPlayer.attachSurface(view)
                                        }
                                    },
                                    update = { view ->
                                        surfaceView.value = view
                                        videoPlayer.attachSurface(view)
                                    },
                                    modifier = Modifier
                                        .aspectRatio(
                                            aspect,
                                            matchHeightConstraintsFirst =
                                                AiPreviewLayout.fitsByHeight(aspect, AiPreviewLayout.containerAspect(videoAspect)),
                                        )
                                        .testTag("ai-preview-surface"),
                                )
                            }
                            !preview.prepared -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "正在校验原片…",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    LinearProgressIndicator(
                                        Modifier.padding(top = 8.dp).fillMaxWidth(0.5f),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            preview.sourceMissing -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "原片不可用",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        "已保留分析缓存，重新关联后可定位",
                                        Modifier.padding(top = 4.dp),
                                        color = Color.White.copy(alpha = .75f),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            else -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "本地原片预览",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        "当前环境无可用的原生播放器",
                                        Modifier.padding(top = 4.dp),
                                        color = Color.White.copy(alpha = .75f),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                    val fraction = if (durationMs > 0) {
                        (positionMs.longValue.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else 0f
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            AiFormat.time(positionMs.longValue),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "/ ${AiFormat.time(durationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small),
                    ) {
                        AiSecondaryButton(
                            if (playerStatus.isPlaying) "暂停" else "播放",
                            {
                                if (videoPlayer != null && canPlay) {
                                    if (playerStatus.isPlaying) videoPlayer.pause() else videoPlayer.play()
                                }
                            },
                            Modifier.weight(1f).testTag("ai-preview-play"),
                            enabled = canPlay && playerStatus.canPlay,
                        )
                        AiSecondaryButton(
                            target?.let { "定位起点 ${AiFormat.time(it.startMs)}" } ?: "定位起点",
                            {
                                if (videoPlayer != null && target != null && canPlay) {
                                    videoPlayer.seekTo(AiHighlightRules.seekPositionUs(target.startMs))
                                    videoPlayer.pause()
                                    positionMs.longValue = target.startMs
                                }
                            },
                            Modifier.weight(1f).testTag("ai-preview-locate"),
                            enabled = canPlay && playerStatus.canPlay,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            target?.let { "预览片段 ${AiFormat.range(it.startMs, it.endMs)}" } ?: "未选择片段",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            target?.let { AiFormat.seconds(AiHighlightRules.durationMs(it.startMs, it.endMs)) } ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (preview.sourceMissing) {
                    AiNotice(
                        title = "原片暂时不可用",
                        text = preview.missingReason ?: "仍可阅读此账号已缓存的分析结果；重新关联后才能定位。",
                        tone = AiNoticeTone.Warning,
                    ) {
                        TextButton(
                            onClick = { onPickVideo(AiPickPurpose.Relink) },
                            enabled = !preview.relinking,
                        ) { Text(if (preview.relinking) "正在校验原片…" else "重新关联原片") }
                    }
                }
                if (!preview.sourceMissing && preview.prepared && asset == null) {
                    AiNotice("未关联原片，仅可查看分析结果。", tone = AiNoticeTone.Warning)
                }
                if (preview.relinkError != null) {
                    AiNotice(preview.relinkError, tone = AiNoticeTone.Error)
                }
                if (target != null) {
                    AiCard(Modifier.testTag("ai-preview-target")) {
                        Text(target.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "原片绝对时间 · 不再次叠加音频或弹幕偏移",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AiInfoRow("片段区间", AiFormat.range(target.startMs, target.endMs))
                        AiInfoRow("片段时长", AiFormat.seconds(AiHighlightRules.durationMs(target.startMs, target.endMs)))
                        if (target.highlightId != null) {
                            AiSecondaryButton(
                                "审核 / 调整片段",
                                { onEvent(AiEvent.OpenReview(target.highlightId)) },
                                Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ai-preview-adjust"),
                                enabled = !state.review.loading && !state.review.saving,
                            )
                        }
                    }
                }
                AiNotice("当前仅查看和定位原片；可进入审核页调整片段并导出独立 MP4。预览不会修改普通创作工程、原始视频或当前草稿。")
                if (state.fakeMode) {
                    AiNotice("当前为 Fake 环境：分析时间来自离线样例，预览只定位本地素材的绝对时间。")
                }
            }
        }
    }
}

/** AI 原片预览的纯布局规则：容器按视频方向取合适比例，视频视图在容器内等比适配。 */
internal object AiPreviewLayout {
    const val DEFAULT_ASPECT = 16f / 9f
    private const val MIN_CONTAINER = 3f / 4f
    private const val MAX_CONTAINER = 16f / 9f

    /** 显示宽高比（宽/高）；尺寸已包含旋转元数据（见 displayedSize）。无效尺寸返回 null。 */
    fun videoAspect(displayWidth: Int, displayHeight: Int): Float? =
        if (displayWidth > 0 && displayHeight > 0) displayWidth.toFloat() / displayHeight else null

    /** 竖屏不至于过小、横屏不至于过高；实际画面在容器内等比留黑边。 */
    fun containerAspect(videoAspect: Float?): Float =
        (videoAspect ?: DEFAULT_ASPECT).coerceIn(MIN_CONTAINER, MAX_CONTAINER)

    /** 视频比容器更「瘦」时以高度为准，否则以宽度为准；两种情况都完整显示、不裁切。 */
    fun fitsByHeight(videoAspect: Float, containerAspect: Float): Boolean = videoAspect < containerAspect

    /** 视频在容器内的显示尺寸（与容器同单位）。 */
    fun fittedSize(containerWidth: Float, containerHeight: Float, videoAspect: Float): Pair<Float, Float> =
        if (fitsByHeight(videoAspect, containerWidth / containerHeight)) {
            containerHeight * videoAspect to containerHeight
        } else {
            containerWidth to containerWidth / videoAspect
        }
}
