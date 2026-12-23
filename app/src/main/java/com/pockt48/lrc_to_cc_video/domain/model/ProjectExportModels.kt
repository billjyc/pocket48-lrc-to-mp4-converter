package com.pockt48.lrc_to_cc_video.domain.model

internal enum class ProjectExportItemStatus(val wire: String) {
    Pending("pending"),
    Running("running"),
    Succeeded("succeeded"),
    Failed("failed"),
    Cancelled("cancelled"),

    /** 底层任务终态无法确认是否已发布；禁止直接重试，需重新核对并按任务日志对账。 */
    Unknown("unknown"),
    ;

    companion object {
        fun fromWire(value: String?): ProjectExportItemStatus? = entries.firstOrNull { it.wire == value }
    }
}

/** 统一导出内容类型：纯弹幕、完整合成、原片剪辑。 */
internal enum class ExportContent {
    PureDanmu,
    Composition,
    SourceOnly;

    val mode: ExportMode
        get() = when (this) {
            PureDanmu -> ExportMode.PureDanmu
            Composition, SourceOnly -> ExportMode.Composition
        }
}

/** 导出范围：全片、当前指定区间、所选片段。 */
internal enum class ExportScope { Full, Range, Selected }

/** 多片段交付方式：分别导出多个文件，或按顺序合并为一个视频。 */
internal enum class Delivery { Separate, Concatenate }

/** 用户在统一导出设置中的选择；片段选择仍直接读取 EditorUiState.clipExportContract()。 */
internal data class ProjectExportChoice(
    val content: ExportContent = ExportContent.Composition,
    val scope: ExportScope = ExportScope.Full,
    val delivery: Delivery = Delivery.Separate,
)

/** 导出前的单个待导出项（只读展示与计划冻结共用）。 */
internal data class ProjectExportPreviewItem(
    val itemId: String,
    val clipId: String?,
    val index: Int,
    val title: String,
    val range: ExportRange,
    val durationUs: Long,
    val keepContext: Boolean,
    val outputName: String?,
)

/** 导出设置摘要：输出数量、各段时长、总时长、无效原因与命名。 */
internal data class ProjectExportPreview(
    val choice: ProjectExportChoice,
    val items: List<ProjectExportPreviewItem>,
    val totalDurationUs: Long,
    val invalidIssues: List<ClipIssue>,
    val blockedReason: String? = null,
    val outputFileName: String? = null,
) {
    val outputCount: Int
        get() = if (choice.scope == ExportScope.Selected && choice.delivery == Delivery.Concatenate && items.isNotEmpty()) {
            1
        } else {
            items.size
        }
    val hasInvalidSelected: Boolean get() = invalidIssues.isNotEmpty()
    val canSubmit: Boolean get() = blockedReason == null && items.isNotEmpty() && !hasInvalidSelected
}

/** 持久化的单个导出项快照：独立参数在批次创建时冻结，重试不读取之后的编辑。 */
internal data class ProjectExportItemSpec(
    val itemId: String,
    val clipId: String?,
    val index: Int,
    val title: String,
    val range: ExportRange,
    val durationUs: Long,
    val outputName: String?,
)

/** 持久化的批量分别导出快照。 */
internal data class ProjectExportBatchSpec(
    val batchId: String,
    val projectId: String?,
    val projectName: String,
    val sourceName: String,
    val content: ExportContent,
    val scope: ExportScope,
    val style: VideoStyle,
    val timeline: List<Comment>,
    val videoAssetId: String?,
    val videoFingerprint: String?,
    val frameRateFps: Int,
    val outputFolder: String,
    val items: List<ProjectExportItemSpec>,
    val createdAtMs: Long,
)

internal data class ProjectExportItem(
    val itemId: String,
    val clipId: String?,
    val index: Int,
    val title: String,
    val startUs: Long,
    val endUs: Long?,
    val durationUs: Long,
    val outputName: String?,
    val status: ProjectExportItemStatus = ProjectExportItemStatus.Pending,
    val progress: Int = 0,
    val stage: ExportStage? = null,
    val message: String? = null,
    val retryable: Boolean = true,
    val exportTaskId: String? = null,
    val filename: String? = null,
    val outputUri: String? = null,
    val updatedAtMs: Long = 0L,
)

internal data class ProjectExportBatch(
    val batchId: String,
    val projectId: String?,
    val content: ExportContent,
    val delivery: Delivery,
    val items: List<ProjectExportItem> = emptyList(),
    val loadError: String? = null,
    val updatedAtMs: Long = 0L,
) {
    val totalCount: Int get() = items.size
    val succeededCount: Int get() = items.count { it.status == ProjectExportItemStatus.Succeeded }
    val failedCount: Int get() = items.count { it.status == ProjectExportItemStatus.Failed }
    val cancelledCount: Int get() = items.count { it.status == ProjectExportItemStatus.Cancelled }
    val unknownCount: Int get() = items.count { it.status == ProjectExportItemStatus.Unknown }
    val active: Boolean get() = items.any {
        it.status == ProjectExportItemStatus.Running || it.status == ProjectExportItemStatus.Pending
    }
    val running: Boolean get() = items.any { it.status == ProjectExportItemStatus.Running }

    /** 按总计划帧数加权：成功/失败/取消/待核对计满，运行中按实际进度，待导出为 0。 */
    val overallProgress: Int
        get() {
            val totalFrames = items.sumOf { framesOf(it.durationUs) }.coerceAtLeast(1L)
            val done = items.sumOf { item ->
                val frames = framesOf(item.durationUs)
                when (item.status) {
                    ProjectExportItemStatus.Succeeded, ProjectExportItemStatus.Failed,
                    ProjectExportItemStatus.Cancelled, ProjectExportItemStatus.Unknown -> frames
                    ProjectExportItemStatus.Running -> frames * item.progress.coerceIn(0, 100) / 100
                    ProjectExportItemStatus.Pending -> 0L
                }
            }
            return ((done * 100) / totalFrames).toInt().coerceIn(0, 100)
        }

    private fun framesOf(durationUs: Long): Long =
        if (durationUs <= 0L) 1L else (durationUs + 999_999L) / 1_000_000L
}

/** 合并导出的单个片段：输出时间轴上的 [outputOffsetUs, outputOffsetUs + durationUs)。 */
internal data class ConcatenatedSegment(
    val clipId: String,
    val title: String,
    val startUs: Long,
    val endUs: Long,
    val keepContext: Boolean,
    val outputOffsetUs: Long,
) {
    val durationUs: Long get() = endUs - startUs
    val outputEndUs: Long get() = outputOffsetUs + durationUs
}

/**
 * 多片段合并时间轴：按用户列表顺序排列，重叠片段按顺序重复保留，不合并/去重区间。
 * 总帧数按累计时长一次性向上取整，禁止逐段向上取整累加。
 */
internal data class ConcatenatedPlan(
    val segments: List<ConcatenatedSegment>,
    val frameRateFps: Int,
) {
    init {
        require(segments.isNotEmpty()) { "合并导出至少需要一个片段" }
        require(frameRateFps > 0) { "合并导出帧率无效" }
        var expectedOffset = 0L
        segments.forEach { segment ->
            require(segment.startUs >= 0L && segment.endUs > segment.startUs) { "合并片段区间无效" }
            require(segment.outputOffsetUs == expectedOffset) { "合并片段偏移不连续" }
            expectedOffset += segment.durationUs
        }
    }

    val totalDurationUs: Long get() = segments.last().outputEndUs
    val frameCount: Long get() = (totalDurationUs * frameRateFps + 999_999L) / 1_000_000L
    val presentationEndUs: Long get() = frameCount * 1_000_000L / frameRateFps

    fun outputPtsUs(frameIndex: Long): Long = frameIndex * 1_000_000L / frameRateFps

    /** 全局输出 PTS 落在哪一段；半开区间 [S_i, S_i + D_i)，边界归下一段。 */
    fun segmentIndexAt(outputPtsUs: Long): Int? {
        if (outputPtsUs < 0L) return null
        return segments.indexOfFirst { outputPtsUs >= it.outputOffsetUs && outputPtsUs < it.outputEndUs }
            .takeIf { it >= 0 }
    }

    /**
     * 全局输出时间映射回源项目时间；超出最后一段展示结束点时返回 null。
     * 末帧之后到 presentationEndUs 之间的尾部保持最后一段最后一帧时间，便于保持末帧。
     */
    fun sourceTimeUs(outputTimeUs: Long): Long? {
        if (outputTimeUs < 0L) return null
        segments.firstOrNull { outputTimeUs >= it.outputOffsetUs && outputTimeUs < it.outputEndUs }?.let { segment ->
            return segment.startUs + (outputTimeUs - segment.outputOffsetUs)
        }
        if (outputTimeUs >= totalDurationUs && outputTimeUs < presentationEndUs) {
            val last = segments.last()
            return last.endUs - 1L
        }
        return null
    }

    fun segmentAt(outputTimeUs: Long): ConcatenatedSegment? =
        segments.firstOrNull { outputTimeUs >= it.outputOffsetUs && outputTimeUs < it.outputEndUs }

    /** 第 i 段在统一输出帧网格上的起始帧号（累计时间换算，按全局 PTS 边界定位）。 */
    fun segmentStartFrame(index: Int): Long {
        val segment = segments.getOrNull(index) ?: return frameCount
        if (index == 0) return 0L
        return ((segment.outputOffsetUs * frameRateFps) + 999_999L) / 1_000_000L
    }

    companion object {
        fun from(segments: List<ConcatenatedSegment>, frameRateFps: Int): ConcatenatedPlan {
            var offset = 0L
            val normalized = segments.map { segment ->
                segment.copy(outputOffsetUs = offset).also { offset += it.durationUs }
            }
            return ConcatenatedPlan(normalized, frameRateFps)
        }

        /**
         * 由半开区间 [startUs,endUs) 构造：重叠片段按顺序重复，非连续片段保持顺序拼接。
         */
        fun build(
            items: List<ResolvedProjectClip>,
            frameRateFps: Int,
        ): ConcatenatedPlan {
            var offset = 0L
            val segments = items.map { item ->
                ConcatenatedSegment(
                    clipId = item.clip.id,
                    title = item.clip.title,
                    startUs = item.startUs,
                    endUs = item.endUs,
                    keepContext = item.clip.range.keepContext,
                    outputOffsetUs = offset,
                ).also { offset += item.durationUs }
            }
            return ConcatenatedPlan(segments, frameRateFps)
        }
    }
}

/** 批量导出取消/重试操作结果：显式区分接受、过期回调和拒绝，不静默修改队列。 */
internal sealed interface ProjectExportActionResult {
    data object Accepted : ProjectExportActionResult
    data object Ignored : ProjectExportActionResult
    data class Rejected(val message: String) : ProjectExportActionResult
}

/** 统一导出命名：安全清洗，避免非法字符；实际写入由导出协调器负责冲突消解。 */
internal object ProjectExportNaming {
    private val ILLEGAL = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val WHITESPACE = Regex("""\s+""")

    fun sanitize(raw: String, fallback: String, maxChars: Int = 24): String {
        val cleaned = raw.replace(ILLEGAL, "_").replace(WHITESPACE, " ").trim().trim('.', ' ')
        return cleaned.ifBlank { fallback }.take(maxChars).trim('_', ' ', '.').ifBlank { fallback }
    }

    fun clipOutputName(projectName: String, index: Int, title: String): String {
        val base = sanitize(projectName.substringBeforeLast('.'), "幕刻")
        val label = sanitize(title.ifBlank { "片段 $index" }, "片段", maxChars = 32)
        return "${base}_${index.toString().padStart(2, '0')}_$label.mp4".take(160)
    }

    fun concatenatedOutputName(projectName: String): String {
        val base = sanitize(projectName.substringBeforeLast('.'), "幕刻")
        return "${base}_合并.mp4"
    }
}
