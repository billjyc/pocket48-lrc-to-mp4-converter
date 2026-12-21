package com.pockt48.lrc_to_cc_video.domain.model

import kotlin.math.roundToLong

/**
 * 项目时长策略：编辑器、预检与实际导出计划共用同一口径，避免预览与导出时长不一致。
 *
 * - 用户显式设置的时长只约束输出，不限制浏览；
 * - 自动输出时长：存在带有效时长元数据的视频素材时以原片时长为准（素材失联时保留已保存元数据口径），
 *   否则沿用留言末条加默认尾段；
 * - 可浏览/可定位时长取输出时长、原片时长与留言有效时长的最大值，允许访问原片尾部。
 */
internal object ProjectDurationPolicy {
    fun sourceDurationMs(video: VideoAsset?): Long? =
        video?.metadata?.durationUs?.div(1_000)?.takeIf { it > 0L }

    /** 留言有效时长（末条留言 + 默认尾段），不受显式时长裁剪。 */
    fun danmuContentDurationMs(timeline: List<Comment>): Long =
        timeline.lastOrNull()?.let { it.timeMs + VideoStyle.DEFAULT_TAIL_MS } ?: 0L

    fun outputDurationMs(style: VideoStyle, timeline: List<Comment>, video: VideoAsset?): Long =
        if (style.durationMs > 0) style.durationMs.toLong()
        else sourceDurationMs(video) ?: style.duration(timeline)

    fun accessibleDurationUs(style: VideoStyle, timeline: List<Comment>, video: VideoAsset?): Long {
        val outputMs = outputDurationMs(style, timeline, video)
        val sourceMs = sourceDurationMs(video) ?: 0L
        val danmuMs = danmuContentDurationMs(timeline)
        return maxOf(outputMs, sourceMs, danmuMs).coerceAtLeast(0L) * 1_000L
    }
}

/**
 * 项目时间轴视口：在项目时间（微秒）与像素间做线性换算，支持双指缩放、单指平移与自动揭示。
 * 所有逆变换结果都会 clamp 到 [0, totalDurationUs]，保证定位不越界。
 */
internal data class TimelineViewport(
    val totalDurationUs: Long,
    val visibleStartUs: Long = 0L,
    val visibleDurationUs: Long = totalDurationUs,
) {
    val visibleEndUs: Long get() = visibleStartUs + visibleDurationUs

    fun normalized(): TimelineViewport {
        val total = totalDurationUs.coerceAtLeast(1L)
        val visible = visibleDurationUs.coerceIn(minVisibleUs(total), total)
        val start = visibleStartUs.coerceIn(0L, (total - visible).coerceAtLeast(0L))
        return TimelineViewport(total, start, visible)
    }

    fun xForTime(timeUs: Long, widthPx: Float): Float {
        if (widthPx <= 0f) return 0f
        val value = normalized()
        return ((timeUs - value.visibleStartUs).toDouble() / value.visibleDurationUs * widthPx).toFloat()
    }

    fun timeAtX(x: Float, widthPx: Float): Long {
        val value = normalized()
        if (widthPx <= 0f) return value.visibleStartUs
        val fraction = (x / widthPx).toDouble().coerceIn(0.0, 1.0)
        return (value.visibleStartUs + (fraction * value.visibleDurationUs).roundToLong())
            .coerceIn(0L, value.totalDurationUs)
    }

    /** 以 [focusTimeUs] 为不动点缩放；[scale] > 1 放大（可见时长缩短）。 */
    fun zoomed(scale: Float, focusTimeUs: Long): TimelineViewport {
        if (!scale.isFinite() || scale <= 0f) return normalized()
        val current = normalized()
        val nextVisible = (current.visibleDurationUs / scale).roundToLong()
            .coerceIn(minVisibleUs(current.totalDurationUs), current.totalDurationUs)
        val focus = focusTimeUs.coerceIn(0L, current.totalDurationUs)
        val focusFraction = ((focus - current.visibleStartUs).toDouble() / current.visibleDurationUs)
            .coerceIn(0.0, 1.0)
        val nextStart = focus - (focusFraction * nextVisible).roundToLong()
        return current.copy(visibleStartUs = nextStart, visibleDurationUs = nextVisible).normalized()
    }

    /** 单指平移：[deltaPx] 为手指水平位移，内容跟随手指移动，视口起点反向移动。 */
    fun panByPixels(deltaPx: Float, widthPx: Float): TimelineViewport {
        if (widthPx <= 0f || deltaPx == 0f) return normalized()
        val current = normalized()
        val deltaUs = (deltaPx.toDouble() / widthPx * current.visibleDurationUs).roundToLong()
        return current.copy(visibleStartUs = current.visibleStartUs - deltaUs).normalized()
    }

    /** 定位跳转后确保目标位于可见窗口内（保留 10% 边距）；已在窗口内则不动。 */
    fun reveal(timeUs: Long): TimelineViewport {
        val current = normalized()
        val time = timeUs.coerceIn(0L, current.totalDurationUs)
        if (time in current.visibleStartUs..current.visibleEndUs) return current
        val margin = current.visibleDurationUs / 10
        val start = (time - margin).coerceIn(0L, (current.totalDurationUs - current.visibleDurationUs).coerceAtLeast(0L))
        return current.copy(visibleStartUs = start).normalized()
    }

    fun tickTimes(divisions: Int = 4): List<Long> {
        val current = normalized()
        val count = divisions.coerceAtLeast(1)
        return List(count + 1) { index ->
            (current.visibleStartUs + current.visibleDurationUs * index / count)
                .coerceIn(0L, current.totalDurationUs)
        }
    }

    companion object {
        const val MIN_VISIBLE_US = 5_000_000L

        fun full(totalDurationUs: Long): TimelineViewport =
            TimelineViewport(totalDurationUs.coerceAtLeast(1L)).normalized()

        private fun minVisibleUs(totalUs: Long): Long = minOf(totalUs.coerceAtLeast(1L), MIN_VISIBLE_US)
    }
}

internal enum class LocateKind { Highlight, Chapter, Clip, Range }

internal data class LocateTarget(
    val projectId: String,
    val assetId: String?,
    val assetFingerprint: String?,
    val startUs: Long,
    val endUs: Long,
    val title: String,
    val kind: LocateKind,
)

internal sealed interface LocateResolution {
    data class Valid(val target: LocateTarget, val clip: ExportClip) : LocateResolution
    data class Invalid(val reason: String) : LocateResolution
}

/**
 * 原片时间 / 推荐区间 / 手动片段的统一校验与微秒换算入口。
 * 原片绝对毫秒只在此转换一次为微秒，不再叠加音频偏移、弹幕偏移或草稿偏移。
 */
internal object ProjectLocator {
    private const val MAX_TIME_MS = Long.MAX_VALUE / 1_000L
    private const val INVALID_RANGE = "时间范围无效，无法定位"
    private const val INVALID_BOUNDS = "时间范围超出原片时长，无法定位"

    fun aiRange(
        projectId: String?,
        video: VideoAsset?,
        startMs: Long,
        endMs: Long,
        sourceDurationMs: Long,
        title: String,
        kind: LocateKind,
        expectedAssetId: String? = null,
        expectedFingerprint: String? = null,
        frameRateFps: Int = VideoStyle.FPS,
    ): LocateResolution {
        if (projectId.isNullOrBlank()) return LocateResolution.Invalid("当前项目尚未就绪，无法定位")
        val usable = video?.takeIf { it.available }
            ?: return LocateResolution.Invalid("原片不可用，暂时无法定位")
        if (!expectedAssetId.isNullOrBlank() && usable.id != expectedAssetId) {
            return LocateResolution.Invalid("原片与高光来源不一致，无法定位")
        }
        if (!expectedFingerprint.isNullOrBlank() && usable.fingerprint != expectedFingerprint) {
            return LocateResolution.Invalid("原片指纹与高光来源不一致，无法定位")
        }
        if (startMs < 0L || endMs <= startMs) return LocateResolution.Invalid(INVALID_RANGE)
        if (startMs > MAX_TIME_MS || endMs > MAX_TIME_MS) return LocateResolution.Invalid(INVALID_BOUNDS)
        val videoDurationMs = usable.metadata.durationUs.div(1_000).takeIf { it > 0L }
        val limitMs = listOfNotNull(sourceDurationMs.takeIf { it > 0L }, videoDurationMs).minOrNull()
        if (limitMs != null && endMs > limitMs) return LocateResolution.Invalid(INVALID_BOUNDS)
        val startUs = startMs * 1_000L
        val endUs = endMs * 1_000L
        if (endUs <= startUs) return LocateResolution.Invalid(INVALID_RANGE)
        val clip = ExportClip(startUs, endUs, keepContext = true, frameRateFps = frameRateFps)
        return LocateResolution.Valid(
            LocateTarget(
                projectId = projectId,
                assetId = usable.id,
                assetFingerprint = usable.fingerprint,
                startUs = startUs,
                endUs = endUs,
                title = title.ifBlank { "片段" },
                kind = kind,
            ),
            clip,
        )
    }

    fun clipRange(
        projectId: String?,
        video: VideoAsset?,
        accessibleDurationUs: Long,
        clip: ProjectClip,
        frameRateFps: Int = VideoStyle.FPS,
    ): LocateResolution {
        if (projectId.isNullOrBlank()) return LocateResolution.Invalid("当前项目尚未就绪，无法定位")
        val referencedAssetId = clip.assetId
        if (referencedAssetId != null) {
            val usable = video?.takeIf { it.available }
                ?: return LocateResolution.Invalid("片段引用的原片不可用，暂时无法定位")
            if (usable.id != referencedAssetId) return LocateResolution.Invalid("片段原片已更换，无法定位")
            val expectedFingerprint = clip.fingerprint
            if (!expectedFingerprint.isNullOrBlank() && usable.fingerprint != expectedFingerprint) {
                return LocateResolution.Invalid("片段原片指纹已变化，无法定位")
            }
        }
        val resolved = clip.range.resolve(accessibleDurationUs.coerceAtLeast(1L), frameRateFps)
            ?: return LocateResolution.Invalid("片段区间无效或超出当前项目时长，无法定位")
        return LocateResolution.Valid(
            LocateTarget(
                projectId = projectId,
                assetId = video?.id,
                assetFingerprint = video?.fingerprint,
                startUs = resolved.startUs,
                endUs = resolved.endUs,
                title = clip.title.ifBlank { "片段" },
                kind = LocateKind.Clip,
            ),
            resolved,
        )
    }
}
