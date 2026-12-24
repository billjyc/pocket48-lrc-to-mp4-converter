package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.visualSize
import com.pockt48.lrc_to_cc_video.domain.model.withBackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.withVisuals
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class CanvasTab { Background, Ratio, Video, Danmu }

internal data class TemplateTrial(
    val project: String,
    val sequence: Long,
    val id: String?,
    val fps: Int,
    val mode: ExportMode,
    val base: VideoStyle,
    val source: VideoStyle? = null,
    val style: VideoStyle? = null,
    val options: List<VideoFrameSize> = emptyList(),
    val loading: Boolean = true,
    val committing: Boolean = false,
    val error: String? = null,
    val description: String = "",
    val ownedImage: BackgroundImage? = null,
)

/** 只保存临时选择。项目快照的唯一写入口由 EditorViewModel 注入。 */
internal class VisualTrialController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<EditorUiState>,
    private val library: CustomTemplates?,
    private val query: DeclarationCapabilityQuery,
    private val commit: suspend (TemplateTrial, VideoStyle) -> ProjectEditResult,
    private val publish: (TemplateTrial, ProjectEditResult.Applied) -> Unit,
) {
    private var sequence = 0L

    private fun current(trial: TemplateTrial) = state.value.let {
        it.projectId == trial.project && it.trial?.sequence == trial.sequence
    }

    private suspend fun release(image: BackgroundImage?) {
        if (image == null || !image.id.startsWith("draft-")) return
        withContext(NonCancellable) {
            // 仅清理本次加载得到的临时副本。失败的回收由模板库下次启动补做。
            runCatching { library?.discardDraft(image) }
        }
    }

    fun cancel() {
        val previous = state.value.trial ?: return
        if (previous.committing) return
        state.update { it.copy(trial = null) }
        previous.ownedImage?.let { scope.launch { release(it) } }
    }

    fun start(
        id: String? = null,
        uri: String? = null,
        ratio: String? = null,
        color: Int? = null,
        justCreated: Boolean = false,
    ) {
        val now = state.value
        val project = now.projectId ?: return
        if ((!justCreated && (now.loading || now.updatingProject || now.committingImport)) ||
            now.exportInProgress || now.trial?.committing == true || now.savingTemplate
        ) return
        cancel()
        val next = TemplateTrial(project, ++sequence, id, now.effectiveFrameRateFps, now.effectiveExportMode, now.style)
        state.update { it.copy(trial = next, panel = if (id != null) Panel.Template else Panel.Canvas) }
        scope.launch {
            var owned: BackgroundImage? = null
            try {
                val source = when {
                    id != null -> checkNotNull(library).open(id, use = true).also { owned = it.customBackground?.image }
                    uri != null -> {
                        owned = checkNotNull(library).importImage(uri)
                        now.style.withBackgroundImage(owned)
                    }
                    color != null -> now.style.withBackgroundImage(null).copy(background = color)
                    else -> now.style
                }
                if (!current(next)) return@launch
                val aspect = ratio ?: source.size.visualAspect
                val target = ratioTargetSize(now.style.size, aspect)
                val loaded = next.copy(source = source, ownedImage = owned, loading = false)
                val result = when {
                    target == now.style.size -> loaded.select(target)
                    target != null && supported(next, target) -> loaded.select(target)
                    else -> {
                        val choices = visualSizeChoices(aspect, source.size)
                            .filter { it != target && current(next) && supported(next, it) }
                        if (choices.isEmpty()) loaded.copy(error = "没有可用的 $aspect 输出规格，请取消并保留当前设置")
                        else loaded.copy(options = choices, description = "无法保留原档位，请选择 $aspect 输出尺寸")
                    }
                }
                if (current(next)) {
                    state.update { it.copy(trial = result) }
                    owned = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current(next)) state.update {
                    it.copy(trial = next.copy(loading = false, error = "无法载入预览，请检查图片和输出规格"))
                }
            } finally {
                release(owned)
            }
        }
    }

    private suspend fun supported(trial: TemplateTrial, size: VideoFrameSize): Boolean =
        query.query(OutputSpec(size.width, size.height, trial.fps)) is CapabilityQueryResult.Supported

    private fun TemplateTrial.select(size: VideoFrameSize): TemplateTrial {
        val change = if (size.visualAspect != base.size.visualAspect) {
            "${base.size.visualAspect} → ${size.visualAspect}，布局将随比例变化"
        } else "预览"
        return copy(
            style = base.withVisuals(checkNotNull(source), size),
            description = "$change · $size · $fps fps",
            error = null,
        )
    }

    fun select(size: VideoFrameSize) {
        val trial = state.value.trial ?: return
        if (!current(trial) || trial.committing || size !in trial.options) return
        state.update { it.copy(trial = trial.select(size)) }
    }

    fun confirm() {
        val trial = state.value.trial ?: return
        val visual = trial.style ?: return
        if (!current(trial) || trial.committing || trial.error != null || state.value.exportInProgress) return
        state.update { it.copy(trial = trial.copy(committing = true)) }
        scope.launch {
            val result = try {
                commit(trial, visual)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ProjectEditResult.StorageFailure(failure)
            }
            if (result is ProjectEditResult.Applied) {
                if (current(trial)) publish(trial, result)
                release(trial.ownedImage)
                // 最近使用记录独立于已提交的项目，不允许元数据失败导致二次提交。
                trial.id?.let { id ->
                    try {
                        library?.markUsed(id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        notify(trial.project, "模板已应用，最近使用时间未更新")
                    }
                }
            } else if (current(trial)) {
                val reason = when (result) {
                    is ProjectEditResult.Conflict -> "项目已变化，请取消后重新选择"
                    ProjectEditResult.Missing -> "项目已不存在，请取消"
                    else -> "无法保存项目，请取消后重试"
                }
                state.update { it.copy(trial = trial.copy(error = reason)) }
            } else release(trial.ownedImage)
        }
    }

    fun save(id: String?, name: String) {
        val now = state.value
        val project = now.projectId ?: return
        if (now.savingTemplate || now.trial != null || now.exportInProgress || name.trim().length !in 1..80) return
        state.update { it.copy(savingTemplate = true) }
        scope.launch {
            try {
                checkNotNull(library).save(id, name.trim(), now.style)
                notify(project, "模板已保存")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify(project, "模板保存失败，请重试")
            } finally {
                state.update { it.copy(savingTemplate = false) }
            }
        }
    }

    private fun notify(project: String, message: String) {
        state.update { if (it.projectId == project) it.copy(videoNotice = message) else it }
    }
}

/** 非标准约分比例可能不能整除任一短边。列出相邻的偶数倍数，逐个探测，等待明确选择。 */
internal fun visualSizeChoices(aspect: String, original: VideoFrameSize): List<VideoFrameSize> {
    val tiers = listOf(480, 720, 1080)
    val regular = tiers.mapNotNull { visualSize(aspect, it) }
    if (regular.isNotEmpty()) return regular
    val parts = aspect.split(':').map { it.toIntOrNull() ?: return emptyList() }
    val step = (parts.minOrNull() ?: return emptyList()) * 2
    if (step <= 0) return emptyList()
    return buildList {
        if (original.visualAspect == aspect) add(original)
        for (edge in tiers) {
            val factor = edge / step
            visualSize(aspect, step * factor)?.let(::add)
            visualSize(aspect, step * (factor + 1))?.let(::add)
        }
    }.distinctBy { it.width to it.height }
}
