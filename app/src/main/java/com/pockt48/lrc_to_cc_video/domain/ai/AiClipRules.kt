package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import kotlin.math.abs
import kotlin.math.ln
import java.util.Locale

/** 片段导出文件名：原视频名_高光标题_开始-结束.mp4，安全清洗且冲突时追加序号。 */
internal object AiClipFileName {
    private val ILLEGAL = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val WHITESPACE = Regex("""\s+""")
    private val UNDERSCORES = Regex("""_+""")

    fun sanitize(raw: String, fallback: String, maxChars: Int = 24): String {
        val cleaned = raw
            .replace(ILLEGAL, "_")
            .replace(WHITESPACE, " ")
            .trim()
            .trim('.', ' ')
        val collapsed = cleaned.replace(UNDERSCORES, "_").ifBlank { fallback }
        return collapsed.take(maxChars).trim('_', ' ', '.').ifBlank { fallback }
    }

    fun formatTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0)
        val totalSeconds = clamped / 1_000
        val hours = totalSeconds / 3_600
        val minutes = (totalSeconds % 3_600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.ROOT, "%02dh%02dm%02ds", hours, minutes, seconds)
    }

    fun baseName(sourceName: String, title: String, range: AiTimeRange): String {
        val source = sanitize(sourceName.substringBeforeLast('.'), "原片")
        val highlight = sanitize(title, "高光片段", maxChars = 32)
        return "${source}_${highlight}_${formatTime(range.startMs)}-${formatTime(range.endMs)}.mp4"
    }

    /** 纯冲突消解：candidate 已被占用时依次尝试 `_2`、`_3`…，穷尽后回退到时间戳后缀避免覆盖。 */
    fun uniqueName(candidate: String, taken: (String) -> Boolean, nowMs: Long = 0L): String {
        val base = candidate.removeSuffix(".mp4")
        for (attempt in 1..MAX_ATTEMPTS) {
            val name = if (attempt == 1) "$base.mp4" else "${base}_$attempt.mp4"
            if (!taken(name)) return name
        }
        return "${base}_$nowMs.mp4"
    }

    private const val MAX_ATTEMPTS = 999
}

/** 片段渲染画布：按原片显示宽高比（已含旋转元数据）选择非标准预设画布，避免未验证标准预设被硬阻断。 */
internal object AiClipStyleRules {
    private val candidates = listOf(
        VideoSize.LANDSCAPE_SMALL,
        VideoSize.LANDSCAPE_CLASSIC_MEDIUM,
        VideoSize.SQUARE_MEDIUM,
        VideoSize.PORTRAIT_CLASSIC_MEDIUM,
        VideoSize.PORTRAIT_MEDIUM,
    )

    fun sizeFor(displayWidth: Int, displayHeight: Int): VideoFrameSize {
        if (displayWidth <= 0 || displayHeight <= 0) return VideoSize.LANDSCAPE_SMALL
        val target = ln(displayWidth.toDouble() / displayHeight)
        return candidates.minBy { candidate ->
            abs(ln(candidate.width.toDouble() / candidate.height) - target)
        }
    }

    fun clipsStyle(
        metadata: VideoMetadata,
        danmakuOffsetMs: Long,
        durationMs: Long,
        base: VideoStyle = VideoStyle(),
    ): VideoStyle = base.copy(
        size = sizeFor(metadata.displayWidth, metadata.displayHeight),
        offsetMs = danmakuOffsetMs.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
        durationMs = durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    )
}

/** 片段 → 生产 ExportPlan 的纯工厂：原片绝对毫秒半开区间 → 导出区间 → 从零输出 PTS。 */
internal object AiClipPlanFactory {
    /** 校验片段来源与区间；返回 null 表示可导出，否则返回用户可读拒绝原因。 */
    fun validate(snapshot: AiClipSnapshot, asset: VideoAsset?): String? {
        if (asset == null || !asset.available) return "原片不可用，请重新关联原片后再导出"
        if (asset.fingerprint != snapshot.source.sourceFingerprint) {
            return "原片指纹与高光来源不一致，不能继续使用旧高光区间导出"
        }
        val duration = minOf(snapshot.source.durationMs, asset.metadata.durationUs / 1_000)
        if (duration <= 0) return "原片时长无效，无法导出"
        if (!AiHighlightReviewRules.isValidRange(snapshot.range, duration)) {
            return "片段起止时间无效，请重新调整"
        }
        return null
    }

    fun exportRange(snapshot: AiClipSnapshot): ExportRange = ExportRange(
        startUs = snapshot.range.startMs * 1_000,
        endUs = snapshot.range.endMs * 1_000,
        keepContext = true,
    )

    /**
     * 构建独立 ExportPlan。弹幕原始时间来自提交快照，偏移只在 `style.timeline` 应用一次；
     * 导出区间始终使用原片绝对毫秒，输出 PTS 由 ExportClip 从 0 开始映射。
     */
    fun build(
        snapshot: AiClipSnapshot,
        asset: VideoAsset,
        prepare: PrepareExportUseCase,
        warningToken: String? = null,
    ): ExportPlan {
        val comments = snapshot.danmaku.items.map { Comment(it.timeMs, it.nickname, it.text) }
        val timeline = snapshot.style.timeline(comments)
        val plan = prepare(
            timeline = timeline,
            style = snapshot.style,
            range = exportRange(snapshot),
            output = OutputPreferences(frameRateFps = snapshot.frameRateFps, folder = snapshot.outputFolder),
            video = asset,
            mode = snapshot.mode,
            frameRateFps = snapshot.frameRateFps,
            frameRateAuthorized = true,
            warningConfirmationToken = warningToken,
            allowEmptyTimeline = comments.isEmpty(),
        )
        return plan.copy(
            projectName = snapshot.title,
            outputName = AiClipFileName.baseName(snapshot.sourceName, snapshot.title, snapshot.range),
        )
    }

    /** 片段输出时长（毫秒，按帧向上取整，与 ExportPlan 保持一致）。 */
    fun durationMs(snapshot: AiClipSnapshot): Long {
        val clip = ExportClip(
            startUs = snapshot.range.startMs * 1_000,
            endUs = snapshot.range.endMs * 1_000,
            keepContext = true,
            frameRateFps = snapshot.frameRateFps,
        )
        return (clip.durationUs + 999) / 1_000
    }
}

/** 批量导出队列的纯状态规则：进度、终态、中断恢复、取消剩余与失败重试。 */
internal object AiClipExportRules {
    fun withItem(queue: AiClipExportQueue, updated: AiClipExportItem, nowMs: Long): AiClipExportQueue =
        queue.copy(
            items = queue.items.map { if (it.clip.clipId == updated.clip.clipId) updated.copy(updatedAtMs = nowMs) else it },
            updatedAtMs = nowMs,
        )

    fun nextPending(queue: AiClipExportQueue): AiClipExportItem? =
        queue.items.firstOrNull { it.status == AiClipExportStatus.Pending }

    fun markPendingCancelled(queue: AiClipExportQueue, nowMs: Long): AiClipExportQueue =
        queue.copy(
            items = queue.items.map {
                if (it.status == AiClipExportStatus.Pending) {
                    it.copy(status = AiClipExportStatus.Cancelled, message = null, retryable = false, updatedAtMs = nowMs)
                } else it
            },
            updatedAtMs = nowMs,
        )

    fun applyProgress(queue: AiClipExportQueue, state: ExportState, nowMs: Long): AiClipExportQueue {
        if (state !is ExportState.Working) return queue
        val index = queue.items.indexOfFirst {
            it.status == AiClipExportStatus.Running && (it.exportTaskId == null || it.exportTaskId == state.id)
        }
        if (index < 0) return queue
        val item = queue.items[index]
        val updated = item.copy(progress = state.progress.coerceIn(0, 100), stage = state.stage)
        return queue.copy(items = queue.items.toMutableList().also { it[index] = updated.copy(updatedAtMs = nowMs) }, updatedAtMs = nowMs)
    }

    fun terminalItem(item: AiClipExportItem, state: ExportState): AiClipExportItem? {
        val taskId = item.exportTaskId ?: return null
        return when (state) {
            is ExportState.Saved -> if (state.id == taskId) item.copy(
                status = AiClipExportStatus.Succeeded,
                progress = 100,
                stage = null,
                message = null,
                retryable = false,
                filename = state.filename,
                outputUri = state.uri,
            ) else null
            is ExportState.Failed -> if (state.id == taskId) item.copy(
                status = AiClipExportStatus.Failed,
                stage = null,
                message = state.message,
                retryable = state.kind.retryable,
            ) else null
            is ExportState.Cancelled -> if (state.id == taskId) item.copy(
                status = AiClipExportStatus.Cancelled,
                stage = null,
                message = null,
                retryable = false,
            ) else null
            is ExportState.Interrupted -> if (state.id == taskId) item.copy(
                status = AiClipExportStatus.Failed,
                stage = null,
                message = "导出被中断，可重试",
                retryable = true,
            ) else null
            else -> null
        }
    }

    /** 把当前导出状态映射到队列中正在进行的片段（终态只更新一次）。 */
    fun applyState(queue: AiClipExportQueue, state: ExportState, nowMs: Long): AiClipExportQueue {
        if (state is ExportState.Working) return applyProgress(queue, state, nowMs)
        val index = queue.items.indexOfFirst { it.status == AiClipExportStatus.Running }
        if (index < 0) return queue
        val item = queue.items[index]
        val terminal = terminalItem(item, state) ?: return queue
        return queue.copy(items = queue.items.toMutableList().also { it[index] = terminal.copy(updatedAtMs = nowMs) }, updatedAtMs = nowMs)
    }

    /**
     * 进程重启/重新进入时的对账：已记录任务 ID 的片段映射当前导出终态；仍标记 Running 但无法对应
     * 任何真实任务的一律标记为可重试失败，绝不自动重复导出；Pending 保持待导出。
     */
    fun reconcile(queue: AiClipExportQueue, state: ExportState, nowMs: Long): AiClipExportQueue {
        var changed = false
        val items = queue.items.map { item ->
            if (item.status != AiClipExportStatus.Running) return@map item
            val terminal = terminalItem(item, state)
            changed = true
            if (terminal != null) terminal.copy(updatedAtMs = nowMs)
            else item.copy(
                status = AiClipExportStatus.Failed,
                stage = null,
                message = "上次导出被中断，可重试",
                retryable = true,
                progress = 0,
                updatedAtMs = nowMs,
            )
        }
        return if (changed) queue.copy(items = items, updatedAtMs = nowMs) else queue
    }

    /** 重试失败片段（clipId 为 null 时重试全部可重试失败项）；已成功片段永不重置。 */
    fun retry(queue: AiClipExportQueue, clipId: String?, nowMs: Long): AiClipExportQueue {
        var changed = false
        val items = queue.items.map { item ->
            val matches = item.status == AiClipExportStatus.Failed && item.retryable &&
                (clipId == null || item.clip.clipId == clipId)
            if (!matches) return@map item
            changed = true
            item.copy(
                status = AiClipExportStatus.Pending,
                progress = 0,
                stage = null,
                message = null,
                exportTaskId = null,
                filename = null,
                outputUri = null,
                updatedAtMs = nowMs,
            )
        }
        return if (changed) queue.copy(items = items, updatedAtMs = nowMs) else queue
    }
}
