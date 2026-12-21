package com.pockt48.lrc_to_cc_video.domain.model

import java.util.UUID

internal enum class ClipRangeError(val message: String) {
    NegativeStart("片段时间不能为负数"),
    MissingEnd("片段缺少结束时间"),
    ZeroDurationSource("当前素材时长为 0，无法创建片段"),
    NonPositiveDuration("片段结束时间必须晚于开始时间"),
    OutOfBounds("片段区间超出当前素材可播放范围"),
    TooShort("片段至少需要 1 帧时长"),
}

internal data class ClipRangeCheck(
    val startUs: Long,
    val endUs: Long,
    val valid: Boolean,
    val error: ClipRangeError? = null,
) {
    val durationUs: Long get() = (endUs - startUs).coerceAtLeast(0L)
}

internal enum class ClipEdge { Start, End }

internal enum class ClipIssueReason(val message: String) {
    AssetMissing("片段引用的原片不存在，等待重新关联"),
    AssetUnavailable("片段引用的原片权限失效或不可用"),
    AssetChanged("片段原片已更换或指纹变化，请复核片段"),
    MissingEnd("片段缺少结束时间"),
    NegativeStart("片段时间不能为负数"),
    ZeroDurationSource("当前素材时长为 0，无法使用片段"),
    NonPositiveDuration("片段结束时间必须晚于开始时间"),
    OutOfBounds("片段区间超出当前素材可播放范围"),
    TooShort("片段不足 1 帧"),
}

internal data class ClipIssue(
    val clipId: String,
    val title: String,
    val reason: ClipIssueReason,
    val message: String = reason.message,
)

internal data class ResolvedProjectClip(
    val clip: ProjectClip,
    val startUs: Long,
    val endUs: Long,
    val durationUs: Long,
)

/**
 * 供 UE-07/UE-08 读取的片段导出契约：按用户顺序返回全部片段、有效片段、选中片段与无效原因。
 * 本阶段只提供只读解析，不修改现有导出引擎。
 */
internal data class ClipExportContract(
    val projectId: String?,
    val orderedClips: List<ProjectClip>,
    val validClips: List<ResolvedProjectClip>,
    val selectedClips: List<ProjectClip>,
    val orderedSelected: List<ResolvedProjectClip>,
    val invalidClips: List<ClipIssue>,
    val invalidSelected: List<ClipIssue>,
    val selectedCount: Int,
    val totalSelectedDurationUs: Long,
) {
    val hasInvalidSelected: Boolean get() = invalidSelected.isNotEmpty()
    val hasSelected: Boolean get() = selectedClips.isNotEmpty()
}

/** 从 AI 高光生成的本地片段输入：recommendationRef 为账号私有记录的不透明引用。 */
internal data class AiClipImport(
    val recommendationRef: String,
    val effectiveRange: ExportRange,
    val originalRange: ExportRange,
    val sourceResultVersion: Long,
    val assetId: String?,
    val fingerprint: String?,
    val projectId: String? = null,
)

internal object ProjectClipRules {
    const val DEFAULT_CLIP_DURATION_US = 10_000_000L

    fun validateRange(
        startUs: Long,
        endUs: Long?,
        durationUs: Long,
        frameRateFps: Int,
    ): ClipRangeCheck {
        if (startUs < 0L || (endUs != null && endUs < 0L)) {
            return ClipRangeCheck(startUs, endUs ?: startUs, valid = false, error = ClipRangeError.NegativeStart)
        }
        if (endUs == null) {
            return ClipRangeCheck(startUs, startUs, valid = false, error = ClipRangeError.MissingEnd)
        }
        if (durationUs <= 0L) {
            return ClipRangeCheck(startUs, endUs, valid = false, error = ClipRangeError.ZeroDurationSource)
        }
        if (endUs <= startUs) {
            return ClipRangeCheck(startUs, endUs, valid = false, error = ClipRangeError.NonPositiveDuration)
        }
        if (endUs > durationUs) {
            return ClipRangeCheck(startUs, endUs, valid = false, error = ClipRangeError.OutOfBounds)
        }
        if (endUs - startUs < frameStepUs(frameRateFps)) {
            return ClipRangeCheck(startUs, endUs, valid = false, error = ClipRangeError.TooShort)
        }
        return ClipRangeCheck(startUs, endUs, valid = true)
    }

    /** 新建片段：从播放头开始默认 10 秒，并限制在合法范围；尾部不足一帧时收紧到最后一帧。 */
    fun defaultNewRange(
        playheadUs: Long,
        durationUs: Long,
        frameRateFps: Int,
        defaultDurationUs: Long = DEFAULT_CLIP_DURATION_US,
    ): ClipRangeCheck {
        if (durationUs <= 0L) {
            return ClipRangeCheck(0L, 0L, valid = false, error = ClipRangeError.ZeroDurationSource)
        }
        val min = frameStepUs(frameRateFps)
        if (durationUs < min) {
            return ClipRangeCheck(0L, durationUs, valid = false, error = ClipRangeError.TooShort)
        }
        val start = playheadUs.coerceIn(0L, durationUs - min)
        val safeDefault = defaultDurationUs.coerceAtLeast(min)
        val rawEnd = if (start > Long.MAX_VALUE - safeDefault) durationUs else start + safeDefault
        val end = rawEnd.coerceAtMost(durationUs)
        return validateRange(start, end, durationUs, frameRateFps)
    }

    /** 前后逐帧微调边界；保持合法范围与至少一帧的限制，返回的 check 可能为 invalid 供界面就地提示。 */
    fun nudgeEdge(
        current: ClipRangeCheck,
        edge: ClipEdge,
        deltaFrames: Int,
        durationUs: Long,
        frameRateFps: Int,
    ): ClipRangeCheck {
        val step = frameStepUs(frameRateFps)
        val delta = deltaFrames.toLong() * step
        return if (edge == ClipEdge.Start) {
            val maxStart = (current.endUs - step).coerceAtLeast(0L)
            val raw = addClamped(current.startUs, delta)
            val nextStart = raw.coerceIn(0L, maxStart)
            validateRange(nextStart, current.endUs, durationUs, frameRateFps)
        } else {
            val minEnd = addClamped(current.startUs, step).coerceAtMost(durationUs)
            val raw = addClamped(current.endUs, delta)
            val nextEnd = raw.coerceIn(minEnd, durationUs.coerceAtLeast(minEnd))
            validateRange(current.startUs, nextEnd, durationUs, frameRateFps)
        }
    }

    fun frameStepUs(frameRateFps: Int): Long =
        ExportRange.minimumDurationUs(frameRateFps.coerceAtLeast(1))

    /**
     * 片段时间上限：存在可用原片元数据时以原片真实时长为界（避免仅因输出时长/留言更长而保存超出原片的片段）；
     * 纯弹幕或无原片元数据时回落到可访问时长。
     */
    fun rangeDurationUs(video: VideoAsset?, fallbackDurationUs: Long): Long {
        val sourceUs = video?.metadata?.durationUs ?: 0L
        return if (video != null && sourceUs > 0L) sourceUs else fallbackDurationUs.coerceAtLeast(0L)
    }

    /** 目标片段在最新草稿中完全未变，才允许条件提交冲突重放。 */
    fun clipUnchanged(latest: List<ProjectClip>, target: ProjectClip): Boolean =
        latest.firstOrNull { it.id == target.id } == target

    private fun addClamped(value: Long, delta: Long): Long = when {
        delta > 0 && value > Long.MAX_VALUE - delta -> Long.MAX_VALUE
        delta < 0 && value < Long.MIN_VALUE - delta -> Long.MIN_VALUE
        else -> value + delta
    }

    fun normalizeTitle(raw: String, fallbackIndex: Int): String =
        raw.trim().ifBlank { defaultTitle(fallbackIndex) }

    fun defaultTitle(index: Int): String = "片段 ${index.coerceAtLeast(1)}"

    /** 为用户自动生成下一个未被占用的「片段 N」本地名（不保存 AI 云端标题到普通草稿）。 */
    fun nextDefaultTitle(clips: List<ProjectClip>): String {
        val used = clips.mapTo(HashSet()) { it.title.trim() }
        var index = 1
        while (used.contains(defaultTitle(index))) index++
        return defaultTitle(index)
    }

    fun manualClip(
        id: String,
        title: String,
        range: ExportRange,
        assetId: String?,
        fingerprint: String?,
        selected: Boolean = true,
    ): ProjectClip = ProjectClip(
        id = id,
        title = title,
        range = range,
        selected = selected,
        assetId = assetId,
        fingerprint = fingerprint,
        recommendationRef = null,
        origin = ClipOrigin.Manual,
        originalRange = null,
        sourceResultVersion = null,
    )

    fun aiClip(
        id: String,
        title: String,
        import: AiClipImport,
        keepContext: Boolean = true,
        selected: Boolean = true,
    ): ProjectClip = ProjectClip(
        id = id,
        title = title,
        range = import.effectiveRange.copy(endUs = import.effectiveRange.endUs, keepContext = keepContext),
        selected = selected,
        assetId = import.assetId,
        fingerprint = import.fingerprint,
        recommendationRef = import.recommendationRef,
        origin = ClipOrigin.AiHighlight,
        originalRange = import.originalRange,
        sourceResultVersion = import.sourceResultVersion,
    )

    /** 编辑片段只改本地标题与区间，保留来源、原推荐区间、素材引用与选择状态。 */
    fun editedClip(
        existing: ProjectClip,
        title: String,
        range: ExportRange,
    ): ProjectClip = existing.copy(
        title = title,
        range = existing.range.copy(
            startUs = range.startUs,
            endUs = range.endUs ?: existing.range.endUs,
            keepContext = existing.range.keepContext,
        ),
    )

    /** 仅重置所选 AI 片段的当前区间到原始推荐区间；普通手动片段返回 null。 */
    fun restoredRecommendation(
        clip: ProjectClip,
        durationUs: Long,
        frameRateFps: Int,
    ): ProjectClip? {
        if (!clip.isAiHighlight) return null
        val original = clip.originalRange ?: return null
        val check = validateRange(original.startUs, original.endUs, durationUs, frameRateFps)
        if (!check.valid) return null
        return clip.copy(
            range = clip.range.copy(
                startUs = check.startUs,
                endUs = check.endUs,
                keepContext = clip.range.keepContext,
            ),
        )
    }

    fun moveClip(
        clips: List<ProjectClip>,
        clipId: String,
        anchorClipId: String?,
        placeAfter: Boolean,
    ): List<ProjectClip> {
        if (anchorClipId == clipId) return clips
        val moving = clips.firstOrNull { it.id == clipId } ?: return clips
        val remaining = clips.filterNot { it.id == clipId }
        if (anchorClipId == null) {
            return if (placeAfter) remaining + moving else listOf(moving) + remaining
        }
        val anchorIndex = remaining.indexOfFirst { it.id == anchorClipId }
        if (anchorIndex < 0) return clips
        val insertIndex = when {
            placeAfter -> (anchorIndex + 1).coerceAtMost(remaining.size)
            else -> anchorIndex.coerceAtLeast(0)
        }
        return remaining.toMutableList().apply { add(insertIndex, moving) }
    }

    fun withSelection(clips: List<ProjectClip>, clipId: String, selected: Boolean): List<ProjectClip> =
        clips.map { if (it.id == clipId) it.copy(selected = selected) else it }

    fun selectAll(clips: List<ProjectClip>): List<ProjectClip> =
        clips.map { if (it.selected) it else it.copy(selected = true) }

    fun clearSelection(clips: List<ProjectClip>): List<ProjectClip> =
        clips.map { if (it.selected) it.copy(selected = false) else it }

    /**
     * 账号作用域 + jobId + 结果版本 + highlightId 的不透明引用；哈希后写入草稿，
     * 不把云端任务 ID、标题或总结明文写入普通项目草稿。
     */
    fun recommendationRef(
        scopeKey: String,
        jobId: String,
        resultVersion: Long,
        highlightId: String,
    ): String {
        val payload = buildString {
            listOf(scopeKey, jobId, resultVersion.toString(), highlightId).forEach { part ->
                append(part.length).append(':').append(part)
            }
        }
        return "ai:" + UUID.nameUUIDFromBytes(
            "muke-clip-recommendation:$payload".toByteArray(Charsets.UTF_8),
        )
    }

    /** 解析片段导出契约；不修改片段，不静默删除或修正用户数据。 */
    fun buildContract(
        projectId: String?,
        video: VideoAsset?,
        clips: List<ProjectClip>,
        durationUs: Long,
        frameRateFps: Int,
    ): ClipExportContract {
        val rangeLimitUs = rangeDurationUs(video, durationUs)
        val issues = ArrayList<ClipIssue>()
        val resolved = ArrayList<ResolvedProjectClip>()
        clips.forEach { clip ->
            val issue = validateClip(clip, video, rangeLimitUs, frameRateFps)
            if (issue != null) {
                issues += issue
            } else {
                val check = validateRange(clip.range.startUs, clip.range.endUs, rangeLimitUs, frameRateFps)
                resolved += ResolvedProjectClip(clip, check.startUs, check.endUs, check.durationUs)
            }
        }
        val selected = clips.filter { it.selected }
        val selectedIssues = ArrayList<Pair<ProjectClip, ClipIssue>>()
        selected.forEach { clip ->
            val issue = validateClip(clip, video, rangeLimitUs, frameRateFps)
            if (issue != null) selectedIssues += clip to issue
        }
        val orderedSelected = selected.mapNotNull { clip ->
            if (selectedIssues.any { it.first.id == clip.id }) null else resolved.firstOrNull { it.clip.id == clip.id }
        }
        return ClipExportContract(
            projectId = projectId,
            orderedClips = clips,
            validClips = resolved,
            selectedClips = selected,
            orderedSelected = orderedSelected,
            invalidClips = issues.toList(),
            invalidSelected = selectedIssues.map { it.second },
            selectedCount = selected.size,
            totalSelectedDurationUs = orderedSelected.sumOf { it.durationUs },
        )
    }

    private fun validateClip(
        clip: ProjectClip,
        video: VideoAsset?,
        durationUs: Long,
        frameRateFps: Int,
    ): ClipIssue? {
        val assetId = clip.assetId
        if (assetId != null) {
            if (video == null) return ClipIssue(clip.id, clip.title, ClipIssueReason.AssetMissing)
            if (!video.available) return ClipIssue(clip.id, clip.title, ClipIssueReason.AssetUnavailable)
            if (video.id != assetId) return ClipIssue(clip.id, clip.title, ClipIssueReason.AssetChanged)
            val expectedFingerprint = clip.fingerprint
            if (!expectedFingerprint.isNullOrBlank() && video.fingerprint != expectedFingerprint) {
                return ClipIssue(clip.id, clip.title, ClipIssueReason.AssetChanged)
            }
        }
        val range = validateRange(clip.range.startUs, clip.range.endUs, durationUs, frameRateFps)
        if (range.valid) return null
        val reason = when (range.error) {
            ClipRangeError.NegativeStart -> ClipIssueReason.NegativeStart
            ClipRangeError.MissingEnd -> ClipIssueReason.MissingEnd
            ClipRangeError.ZeroDurationSource -> ClipIssueReason.ZeroDurationSource
            ClipRangeError.NonPositiveDuration -> ClipIssueReason.NonPositiveDuration
            ClipRangeError.OutOfBounds -> ClipIssueReason.OutOfBounds
            ClipRangeError.TooShort -> ClipIssueReason.TooShort
            null -> ClipIssueReason.NonPositiveDuration
        }
        return ClipIssue(clip.id, clip.title, reason)
    }
}
