package com.pockt48.lrc_to_cc_video.domain.ai.model

import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

/** 高光片段导出使用的弹幕快照：原始时间 + 单次弹幕偏移，进入工作台后不得重复应用。 */
internal data class AiClipDanmaku(
    val offsetMs: Long = 0L,
    val items: List<AiDanmakuItem> = emptyList(),
)

/** 加入到剪辑工作台的独立高光片段快照（不修改现有项目草稿与模板原件）。 */
internal data class AiClipSnapshot(
    val clipId: String,
    val jobId: String,
    val highlightId: String,
    val title: String,
    val category: String,
    val score: Int,
    val reason: String,
    val evidenceExcerpt: String?,
    val source: AiSourceIdentity,
    val assetId: String,
    val sourceName: String,
    /** 有效起止时间（原片绝对毫秒半开区间 [startMs, endMs)）。 */
    val range: AiTimeRange,
    val original: AiTimeRange,
    val edited: Boolean,
    val sourceResultVersion: Long,
    val danmaku: AiClipDanmaku,
    /** 片段渲染样式快照：包含输出画布尺寸、时间基准与弹幕偏移，创建后独立于模板与项目配置。 */
    val style: VideoStyle,
    val frameRateFps: Int,
    val mode: ExportMode,
    val outputFolder: String,
    val createdAtMs: Long,
)

internal enum class AiClipExportStatus(val wire: String) {
    Pending("pending"),
    Running("running"),
    Succeeded("succeeded"),
    Failed("failed"),
    Cancelled("cancelled"),
    ;

    companion object {
        fun fromWire(value: String?): AiClipExportStatus? = entries.firstOrNull { it.wire == value }
    }
}

internal data class AiClipExportItem(
    val clip: AiClipSnapshot,
    val status: AiClipExportStatus = AiClipExportStatus.Pending,
    val progress: Int = 0,
    val stage: ExportStage? = null,
    val message: String? = null,
    val retryable: Boolean = true,
    val exportTaskId: String? = null,
    val filename: String? = null,
    val outputUri: String? = null,
    val updatedAtMs: Long = 0L,
)

internal data class AiClipExportQueue(
    val jobId: String,
    val warningAccepted: Boolean = false,
    val items: List<AiClipExportItem> = emptyList(),
    val loadError: String? = null,
    val updatedAtMs: Long = 0L,
) {
    val totalCount: Int get() = items.size
    val succeededCount: Int get() = items.count { it.status == AiClipExportStatus.Succeeded }
    val failedCount: Int get() = items.count { it.status == AiClipExportStatus.Failed }
    val cancelledCount: Int get() = items.count { it.status == AiClipExportStatus.Cancelled }
    val active: Boolean get() = items.any { it.status == AiClipExportStatus.Running || it.status == AiClipExportStatus.Pending }
    val running: Boolean get() = items.any { it.status == AiClipExportStatus.Running }

    /** 整体进度：已完成/失败/取消按 100 计，运行中按实际进度，待导出为 0。 */
    val overallProgress: Int
        get() = if (items.isEmpty()) 0 else {
            val sum = items.sumOf {
                when (it.status) {
                    AiClipExportStatus.Succeeded, AiClipExportStatus.Failed, AiClipExportStatus.Cancelled -> 100
                    AiClipExportStatus.Running -> it.progress.coerceIn(0, 100)
                    AiClipExportStatus.Pending -> 0
                }
            }
            sum / items.size
        }
}

/** 导出确认页的单个片段准备结果（能力/策略与参数展示）。 */
internal data class AiClipPrepared(
    val clip: AiClipSnapshot,
    val allowed: Boolean,
    val requiresWarning: Boolean = false,
    val message: String? = null,
    val durationMs: Long,
    val outputWidth: Int = 0,
    val outputHeight: Int = 0,
    val frameRateFps: Int = 0,
    val audio: ExportAudioTrack = ExportAudioTrack.NoTrack,
    val mode: ExportMode = ExportMode.Composition,
)

internal data class AiClipExportPreparation(
    val clips: List<AiClipPrepared> = emptyList(),
    val requiresWarning: Boolean = false,
    val warningMessage: String? = null,
    val blockedReason: String? = null,
) {
    val hasExportable: Boolean get() = clips.any { it.allowed }
}

internal sealed interface AiClipAuthorizeResult {
    data class Allowed(val warningToken: String?) : AiClipAuthorizeResult

    data class RequiresWarning(val message: String) : AiClipAuthorizeResult

    data class Denied(val message: String) : AiClipAuthorizeResult
}
