package com.pockt48.lrc_to_cc_video.domain.usecase

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedPlan
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDurationPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportNaming
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportPreview
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportPreviewItem
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import javax.inject.Inject

/** 统一导出输入快照：包含计划所需的当前项目状态，不依赖 Android/UI 类型。 */
internal data class ProjectExportInput(
    val projectId: String?,
    val projectName: String,
    val style: VideoStyle,
    val exportRange: ExportRange,
    /** 已应用弹幕偏移的项目时间线；导出规划不再重复应用 offsetMs。 */
    val timeline: List<Comment>,
    val video: VideoAsset?,
    val clips: List<ProjectClip>,
    val output: OutputPreferences,
    val frameRateFps: Int,
    val frameRateAuthorized: Boolean,
    /** 可访问时长（µs），用于片段契约与范围边界校验。 */
    val accessibleDurationUs: Long,
)

/** 纯规则：可用模式/范围/交付方式、导出预览与命名；界面与 ViewModel 共用同一份计算。 */
internal object ProjectExportRules {
    const val ITEM_FULL = "full"
    const val ITEM_RANGE = "range"

    fun contentAvailable(input: ProjectExportInput, content: ExportContent): Boolean = when (content) {
        ExportContent.PureDanmu -> input.timeline.isNotEmpty()
        ExportContent.Composition, ExportContent.SourceOnly -> input.video?.let { video ->
            video.available && video.metadata.supportedForComposition
        } == true
    }

    fun contentOptions(input: ProjectExportInput): List<ExportContent> =
        ExportContent.entries.filter { contentAvailable(input, it) }

    fun scopeOptions(input: ProjectExportInput): List<ExportScope> = buildList {
        add(ExportScope.Full)
        if (!input.exportRange.isFull) add(ExportScope.Range)
        if (input.clips.isNotEmpty()) add(ExportScope.Selected)
    }

    fun deliveryOptions(input: ProjectExportInput, scope: ExportScope): List<Delivery> = buildList {
        add(Delivery.Separate)
        if (scope == ExportScope.Selected && selectedContract(input).selectedClips.size >= 2) {
            add(Delivery.Concatenate)
        }
    }

    fun defaultChoice(input: ProjectExportInput, preferredContent: ExportContent? = null): ProjectExportChoice {
        val contents = contentOptions(input)
        val content = preferredContent?.takeIf { it in contents } ?: contents.firstOrNull() ?: ExportContent.PureDanmu
        val scopes = scopeOptions(input)
        val scope = if (!input.exportRange.isFull && ExportScope.Range in scopes) ExportScope.Range else ExportScope.Full
        return ProjectExportChoice(content, scope, Delivery.Separate)
    }

    fun normalizeChoice(input: ProjectExportInput, choice: ProjectExportChoice): ProjectExportChoice {
        val content = if (contentAvailable(input, choice.content)) choice.content else contentOptions(input).firstOrNull() ?: choice.content
        // 范围与交付方式不做静默降级：Range 无区间、Selected 无片段或片段无效时由预览明确阻止提交。
        val delivery = if (choice.scope == ExportScope.Selected) choice.delivery else Delivery.Separate
        return ProjectExportChoice(content, choice.scope, delivery)
    }

    fun preview(input: ProjectExportInput, rawChoice: ProjectExportChoice): ProjectExportPreview {
        val choice = normalizeChoice(input, rawChoice)
        if (!contentAvailable(input, choice.content)) {
            return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "当前项目没有可用的${choice.content.label()}")
        }
        if (!input.frameRateAuthorized) {
            return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "项目保存的输出帧率无效，请重新选择帧率后再导出")
        }
        return when (choice.scope) {
            ExportScope.Full -> previewFull(input, choice)
            ExportScope.Range -> previewRange(input, choice)
            ExportScope.Selected -> previewSelected(input, choice)
        }
    }

    private fun previewFull(input: ProjectExportInput, choice: ProjectExportChoice): ProjectExportPreview {
        val effectiveStyle = effectiveStyle(input, choice)
        val timeline = effectiveTimeline(input, choice)
        val durationUs = outputDurationUs(effectiveStyle, timeline, input.video)
        if (durationUs <= 0L) {
            return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "没有可导出的时长")
        }
        val item = ProjectExportPreviewItem(
            itemId = ITEM_FULL,
            clipId = null,
            index = 1,
            title = "全片",
            range = ExportRange(),
            durationUs = durationUs,
            keepContext = true,
            outputName = null,
        )
        return ProjectExportPreview(choice, listOf(item), durationUs, emptyList())
    }

    private fun previewRange(input: ProjectExportInput, choice: ProjectExportChoice): ProjectExportPreview {
        if (input.exportRange.isFull) {
            return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "当前没有指定导出区间")
        }
        val effectiveStyle = effectiveStyle(input, choice)
        val timeline = effectiveTimeline(input, choice)
        val projectDurationUs = outputDurationUs(effectiveStyle, timeline, input.video)
        val resolved = input.exportRange.resolve(projectDurationUs, input.frameRateFps)
            ?: return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "当前导出区间无效，请调整起止时间")
        val item = ProjectExportPreviewItem(
            itemId = ITEM_RANGE,
            clipId = null,
            index = 1,
            title = "指定区间",
            range = ExportRange(resolved.startUs, resolved.endUs, resolved.keepContext),
            durationUs = resolved.durationUs,
            keepContext = resolved.keepContext,
            outputName = null,
        )
        return ProjectExportPreview(choice, listOf(item), resolved.durationUs, emptyList())
    }

    private fun previewSelected(input: ProjectExportInput, choice: ProjectExportChoice): ProjectExportPreview {
        val contract = selectedContract(input)
        if (contract.selectedClips.isEmpty()) {
            return ProjectExportPreview(choice, emptyList(), 0L, emptyList(), "请先在剪辑面板选择要导出的片段")
        }
        if (contract.hasInvalidSelected) {
            return ProjectExportPreview(
                choice = choice,
                items = emptyList(),
                totalDurationUs = 0L,
                invalidIssues = contract.invalidSelected,
                blockedReason = "所选片段存在无法导出的项，请先修复或取消选择",
            )
        }
        val resolved = contract.orderedSelected
        val totalUs = resolved.sumOf { it.durationUs }
        val items = resolved.mapIndexed { zeroIndex, item ->
            val index = zeroIndex + 1
            ProjectExportPreviewItem(
                itemId = item.clip.id,
                clipId = item.clip.id,
                index = index,
                title = item.clip.title,
                range = item.clip.range.copy(endUs = item.endUs),
                durationUs = item.durationUs,
                keepContext = item.clip.range.keepContext,
                outputName = if (choice.delivery == Delivery.Separate) {
                    ProjectExportNaming.clipOutputName(input.projectName, index, item.clip.title)
                } else null,
            )
        }
        if (choice.delivery == Delivery.Concatenate && items.size < 2) {
            return ProjectExportPreview(choice, items, totalUs, emptyList(), "至少选择 2 个有效片段才能合并导出")
        }
        val combinedName = if (choice.delivery == Delivery.Concatenate) {
            ProjectExportNaming.concatenatedOutputName(input.projectName)
        } else null
        return ProjectExportPreview(choice, items, totalUs, emptyList(), outputFileName = combinedName)
    }

    /** 统一的有效样式：原片剪辑关闭背景/弹幕装饰并按整画布等比适应；片段导出不锁定项目显式短时长。 */
    fun effectiveStyle(input: ProjectExportInput, choice: ProjectExportChoice): VideoStyle {
        var style = if (choice.content == ExportContent.Composition) input.style else input.style.copy(speech = null)
        if (choice.content == ExportContent.SourceOnly) {
            style = style.copy(
                customBackground = null,
                background = VideoStyle.BLACK,
                solidRegion = NormalizedRect.Full,
                videoRegion = NormalizedRect.Full,
                videoFitMode = VideoFitMode.Fit,
                offsetMs = 0,
                durationMs = 0,
            )
        } else if (choice.scope == ExportScope.Selected && input.video != null) {
            style = style.copy(durationMs = 0)
        }
        return style
    }

    fun effectiveTimeline(input: ProjectExportInput, choice: ProjectExportChoice): List<Comment> =
        if (choice.content == ExportContent.SourceOnly) emptyList() else input.timeline

    fun selectedContract(input: ProjectExportInput) = ProjectClipRules.buildContract(
        projectId = input.projectId,
        video = input.video,
        clips = input.clips,
        durationUs = input.accessibleDurationUs,
        frameRateFps = input.frameRateFps,
    )

    private fun outputDurationUs(style: VideoStyle, timeline: List<Comment>, video: VideoAsset?): Long =
        ProjectDurationPolicy.outputDurationMs(style, timeline, video) * 1_000L

    private fun ExportContent.label(): String = when (this) {
        ExportContent.PureDanmu -> "纯弹幕导出"
        ExportContent.Composition -> "完整合成导出"
        ExportContent.SourceOnly -> "原片剪辑导出"
    }
}

/**
 * UE-07/UE-08 统一导出规划器：在纯规则之上生成可提交的 ExportPlan 与持久化批次快照。
 */
internal class ProjectExportPlanner @Inject constructor(
    private val prepare: PrepareExportUseCase,
) {
    fun contentAvailable(input: ProjectExportInput, content: ExportContent) = ProjectExportRules.contentAvailable(input, content)
    fun contentOptions(input: ProjectExportInput) = ProjectExportRules.contentOptions(input)
    fun scopeOptions(input: ProjectExportInput) = ProjectExportRules.scopeOptions(input)
    fun deliveryOptions(input: ProjectExportInput, scope: ExportScope) = ProjectExportRules.deliveryOptions(input, scope)
    fun defaultChoice(input: ProjectExportInput, preferredContent: ExportContent? = null) =
        ProjectExportRules.defaultChoice(input, preferredContent)
    fun normalizeChoice(input: ProjectExportInput, choice: ProjectExportChoice) = ProjectExportRules.normalizeChoice(input, choice)
    fun preview(input: ProjectExportInput, rawChoice: ProjectExportChoice) = ProjectExportRules.preview(input, rawChoice)
    fun effectiveStyle(input: ProjectExportInput, choice: ProjectExportChoice) = ProjectExportRules.effectiveStyle(input, choice)
    fun effectiveTimeline(input: ProjectExportInput, choice: ProjectExportChoice) = ProjectExportRules.effectiveTimeline(input, choice)

    /** 构建单段导出计划：全片、指定区间、所选单片段、或按顺序合并的多片段。 */
    fun buildSinglePlan(input: ProjectExportInput, rawChoice: ProjectExportChoice): ExportPlan {
        val preview = ProjectExportRules.preview(input, rawChoice)
        preview.blockedReason?.let { throw IllegalArgumentException(it) }
        val choice = preview.choice
        if (choice.scope == ExportScope.Selected && choice.delivery == Delivery.Separate && preview.items.size > 1) {
            throw IllegalArgumentException("多个片段分别导出需要使用批量队列")
        }
        if (preview.items.isEmpty()) throw IllegalArgumentException("没有可导出的内容")
        val effectiveStyle = ProjectExportRules.effectiveStyle(input, choice)
        val timeline = ProjectExportRules.effectiveTimeline(input, choice)
        val projectName = input.projectName.takeUnless(String::isBlank)
        val allowEmpty = choice.content != ExportContent.PureDanmu
        if (choice.scope == ExportScope.Selected && choice.delivery == Delivery.Concatenate) {
            val contract = ProjectExportRules.selectedContract(input)
            val concatenated = ConcatenatedPlan.build(contract.orderedSelected, input.frameRateFps)
            val base = prepare(
                timeline = timeline,
                style = effectiveStyle,
                range = ExportRange(0L, concatenated.totalDurationUs, keepContext = true),
                output = input.output,
                video = input.video,
                mode = choice.content.mode,
                frameRateFps = input.frameRateFps,
                frameRateAuthorized = input.frameRateAuthorized,
                allowEmptyTimeline = true,
                explicitDurationUs = concatenated.totalDurationUs,
            )
            return base.copy(
                projectName = projectName,
                outputName = preview.outputFileName,
                timeline = timeline,
                concatenation = concatenated,
            )
        }
        val item = preview.items.single()
        return buildPlan(
            timeline = timeline,
            style = effectiveStyle,
            range = item.range,
            output = input.output,
            video = input.video,
            content = choice.content,
            frameRateFps = input.frameRateFps,
            frameRateAuthorized = input.frameRateAuthorized,
            projectName = projectName,
            outputName = item.outputName,
            allowEmpty = allowEmpty,
            explicitDurationUs = null,
        )
    }

    /** 构建批量分别导出持久化快照（多个所选片段，按用户顺序）。 */
    fun buildBatchSpec(
        input: ProjectExportInput,
        rawChoice: ProjectExportChoice,
        batchId: String,
        nowMs: Long,
    ): ProjectExportBatchSpec {
        val preview = ProjectExportRules.preview(input, rawChoice)
        preview.blockedReason?.let { throw IllegalArgumentException(it) }
        val choice = preview.choice
        require(choice.scope == ExportScope.Selected && choice.delivery == Delivery.Separate) {
            "批量导出仅用于所选片段的分别导出"
        }
        require(preview.items.size >= 2) { "所选有效片段不足 2 个，不需要批量队列" }
        return ProjectExportBatchSpec(
            batchId = batchId,
            projectId = input.projectId,
            projectName = input.projectName,
            sourceName = input.projectName,
            content = choice.content,
            scope = choice.scope,
            style = ProjectExportRules.effectiveStyle(input, choice),
            timeline = ProjectExportRules.effectiveTimeline(input, choice),
            videoAssetId = input.video?.id,
            videoFingerprint = input.video?.fingerprint,
            frameRateFps = input.frameRateFps,
            outputFolder = input.output.folder,
            items = preview.items.map { item ->
                ProjectExportItemSpec(
                    itemId = item.itemId,
                    clipId = item.clipId,
                    index = item.index,
                    title = item.title,
                    range = item.range,
                    durationUs = item.durationUs,
                    outputName = item.outputName,
                )
            },
            createdAtMs = nowMs,
        )
    }

    /** 由持久化快照重建单段计划；重试时使用最新校验后的素材并复核素材身份。 */
    fun buildPlanForSpec(
        spec: ProjectExportBatchSpec,
        item: ProjectExportItemSpec,
        asset: VideoAsset?,
        warningConfirmationToken: String? = null,
    ): ExportPlan {
        if (spec.videoAssetId != null) {
            if (asset == null || !asset.available) {
                throw IllegalArgumentException("原片不可用，请重新关联后再重试")
            }
            if (asset.id != spec.videoAssetId) {
                throw IllegalArgumentException("原片已更换，无法继续使用原导出快照")
            }
            if (!spec.videoFingerprint.isNullOrBlank() && asset.fingerprint != spec.videoFingerprint) {
                throw IllegalArgumentException("原片指纹已变化，无法继续使用原导出快照")
            }
        }
        val allowEmpty = spec.content != ExportContent.PureDanmu
        return buildPlan(
            timeline = if (spec.content == ExportContent.SourceOnly) emptyList() else spec.timeline,
            style = spec.style,
            range = item.range,
            output = OutputPreferences(folder = spec.outputFolder),
            video = asset,
            content = spec.content,
            frameRateFps = spec.frameRateFps,
            frameRateAuthorized = true,
            projectName = spec.projectName.takeUnless(String::isBlank),
            outputName = item.outputName,
            allowEmpty = allowEmpty,
            explicitDurationUs = null,
            warningConfirmationToken = warningConfirmationToken,
        )
    }

    private fun buildPlan(
        timeline: List<Comment>,
        style: VideoStyle,
        range: ExportRange,
        output: OutputPreferences,
        video: VideoAsset?,
        content: ExportContent,
        frameRateFps: Int,
        frameRateAuthorized: Boolean,
        projectName: String?,
        outputName: String?,
        allowEmpty: Boolean,
        explicitDurationUs: Long?,
        warningConfirmationToken: String? = null,
    ): ExportPlan = prepare(
        timeline = timeline,
        style = style,
        range = range,
        output = output,
        video = video,
        mode = content.mode,
        frameRateFps = frameRateFps,
        frameRateAuthorized = frameRateAuthorized,
        warningConfirmationToken = warningConfirmationToken,
        allowEmptyTimeline = allowEmpty,
        explicitDurationUs = explicitDurationUs,
    ).copy(projectName = projectName, outputName = outputName)
}

/** 片段无效原因的完整展示文本：明确指出具体片段与原因。 */
internal fun com.pockt48.lrc_to_cc_video.domain.model.ClipIssue.displayText(): String =
    "「${title.ifBlank { clipId }}」$message"
