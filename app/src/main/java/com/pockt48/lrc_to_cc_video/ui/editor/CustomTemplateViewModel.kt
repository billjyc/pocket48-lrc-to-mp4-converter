package com.pockt48.lrc_to_cc_video.ui.editor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class WorkspaceOutput(
    val image: BackgroundImage?,
    val selected: VideoFrameSize,
    val recommended: List<VideoFrameSize>,
    val supported: Set<VideoFrameSize>,
    val failed: Boolean = false,
)

internal data class CustomTemplateUiState(
    val style: VideoStyle = VideoStyle(),
    val templates: List<CustomVideoTemplate> = emptyList(),
    val editingId: String? = null,
    val sizes: List<VideoFrameSize> = emptyList(),
    val working: Boolean = false,
    val previewTimeline: List<Comment> = emptyList(),
    val imageMissing: Boolean = false,
    val dirty: Boolean = false,
    val error: String? = null,
    val adjusted: Boolean = false,
    val adjustmentError: String? = null,
    val editReady: Boolean = false,
    val offsetInput: String = "0",
    val durationInput: String = "",
    val offsetError: Boolean = false,
    val durationError: Boolean = false,
    val appliedStyle: VideoStyle? = null,
    /** 完整应用时用户是否勾选「同时应用模板的时间设置」；默认 false（保留项目时间）。 */
    val appliedTiming: Boolean = false,
    val savedName: String? = null,
    val workspaceOutput: WorkspaceOutput? = null,
) {
    val background get() = style.customBackground
    val timingError get() = offsetError || durationError
    val canApply get() = !working && !imageMissing && background != null && !timingError
}

internal sealed interface CustomTemplateEvent {
    data class QueryWorkspaceOutput(val style: VideoStyle) : CustomTemplateEvent
    data class Begin(val style: VideoStyle, val fresh: Boolean) : CustomTemplateEvent
    data class PreparePreview(val comments: List<Comment>) : CustomTemplateEvent
    data class PickImage(val uri: String) : CustomTemplateEvent
    data class Open(val id: String, val use: Boolean) : CustomTemplateEvent
    data class RegionChanged(val region: NormalizedRect) : CustomTemplateEvent
    data class StyleChanged(val style: VideoStyle) : CustomTemplateEvent
    data class Adjust(val fields: List<String>, val pixels: Boolean) : CustomTemplateEvent
    data class TimingChanged(val offset: String, val duration: String) : CustomTemplateEvent
    /** [asNew] 为 true 时另存为新模板，原模板保持不变。 */
    data class Save(val name: String, val asNew: Boolean = false) : CustomTemplateEvent
    data class Rename(val id: String, val name: String) : CustomTemplateEvent
    data class Duplicate(val id: String, val name: String) : CustomTemplateEvent
    data class Delete(val id: String) : CustomTemplateEvent
    data class Apply(val applyTiming: Boolean = false) : CustomTemplateEvent
    data object ConsumeApplied : CustomTemplateEvent
    data object Refresh : CustomTemplateEvent
    data object Discard : CustomTemplateEvent
    data object ConsumeEdit : CustomTemplateEvent
    data object ClearAdjustmentError : CustomTemplateEvent
}

@HiltViewModel
internal class CustomTemplateViewModel @Inject constructor(
    private val repository: CustomTemplates,
    @param:Named("cpu") private val cpu: CoroutineDispatcher,
) : ViewModel() {
    private val state = MutableStateFlow(CustomTemplateUiState())
    val uiState = state.asStateFlow()
    private var projectImage: BackgroundImage? = null
    private var initialStyle = VideoStyle()
    private var outputWork: Job? = null
    private var supportedPresets: Set<VideoFrameSize>? = null
    private var recommendedOutput: Pair<BackgroundImage, List<VideoFrameSize>>? = null
    private var previewWork: Job? = null

    fun onEvent(event: CustomTemplateEvent) {
        when (event) {
            is CustomTemplateEvent.QueryWorkspaceOutput -> queryWorkspaceOutput(event.style)
            is CustomTemplateEvent.Begin -> runOperation {
                val style = if (event.fresh) event.style.copy(customBackground = null) else event.style
                val supported = style.customBackground?.image?.let { repository.outputSizes(it) }.orEmpty()
                replaceDraft(style, sizes = supported)
            }
            is CustomTemplateEvent.PreparePreview -> preparePreview(event.comments)
            is CustomTemplateEvent.PickImage -> runOperation {
                val current = state.value
                val image = repository.importImage(event.uri)
                val supported = try {
                    repository.outputSizes(image)
                } catch (error: Throwable) {
                    withContext(NonCancellable) { repository.discardDraft(image) }
                    throw error
                }
                val size = supported.firstOrNull() ?: current.style.size
                val picture = CustomBackground(image, name = current.background?.name)
                val style = current.style.copy(size = size, customBackground = picture)
                state.update { it.copy(style = style, sizes = supported, imageMissing = false,
                    dirty = style != initialStyle, savedName = null) }
                discardIfUnused(current.background?.image)
            }
            is CustomTemplateEvent.Open -> runOperation {
                val entry = state.value.templates.firstOrNull { it.id == event.id }
                val style = repository.open(event.id, event.use)
                val sizes = style.customBackground?.image?.let { repository.outputSizes(it) }.orEmpty()
                replaceDraft(style, if (event.use) null else event.id, sizes, entry?.missingImage == true && !event.use)
                // 模板库/导入页的快速应用保持既有行为：保留项目时间（不覆盖时间设置）。
                if (event.use) apply(applyTiming = false)
                else state.update { it.copy(editReady = true) }
            }
            is CustomTemplateEvent.RegionChanged -> {
                val style = state.value.style
                val picture = style.customBackground ?: return
                updateStyle(style.copy(customBackground = picture.copy(region = event.region)))
            }
            is CustomTemplateEvent.StyleChanged -> {
                val style = event.style
                if (style.size == state.value.style.size || style.size in state.value.sizes) updateStyle(style)
                else runOperation {
                    require(repository.supportsOutput(style.size)) { "设备无法编码 ${style.size} / ${VideoStyle.FPS} FPS 的 H.264 视频" }
                    replaceStyle(style)
                }
            }
            is CustomTemplateEvent.Adjust -> adjust(event.fields, event.pixels)
            is CustomTemplateEvent.TimingChanged -> {
                val offset = parseSeconds(event.offset, allowNegative = true)
                val duration = if (event.duration.isBlank()) 0 else parseSeconds(event.duration)?.takeIf {
                    it in 1..PrepareExportUseCase.MAX_DURATION_MS
                }
                state.update {
                    val style = it.style.copy(offsetMs = offset ?: it.style.offsetMs, durationMs = duration ?: it.style.durationMs)
                    it.copy(style = style, offsetInput = event.offset, durationInput = event.duration, savedName = null,
                        dirty = style != initialStyle || offset == null || duration == null,
                        offsetError = offset == null, durationError = duration == null)
                }
            }
            is CustomTemplateEvent.Save -> runOperation {
                val current = state.value
                val picture = current.background ?: return@runOperation
                if (current.imageMissing || current.timingError) return@runOperation
                val entry = repository.save(current.editingId.takeUnless { event.asNew }, event.name, current.style)
                val style = current.style.copy(customBackground = picture.copy(name = entry.name))
                initialStyle = style
                state.update { it.copy(style = style, editingId = entry.id, dirty = false, savedName = entry.name) }
            }
            is CustomTemplateEvent.Rename -> runOperation { repository.rename(event.id, event.name); refresh() }
            is CustomTemplateEvent.Duplicate -> runOperation { repository.duplicate(event.id, event.name); refresh() }
            is CustomTemplateEvent.Delete -> runOperation { repository.delete(event.id); refresh() }
            CustomTemplateEvent.Refresh -> runOperation { refresh() }
            is CustomTemplateEvent.Apply -> if (state.value.canApply) runOperation {
                state.value.editingId?.let { repository.markUsed(it) }
                apply(event.applyTiming)
            }
            CustomTemplateEvent.ConsumeApplied -> state.update { it.copy(appliedStyle = null, appliedTiming = false) }
            CustomTemplateEvent.ClearAdjustmentError -> state.update { it.copy(adjustmentError = null, adjusted = false) }
            CustomTemplateEvent.Discard -> runOperation { replaceDraft(VideoStyle()); refresh() }
            CustomTemplateEvent.ConsumeEdit -> state.update { it.copy(editReady = false) }
        }
    }

    private fun queryWorkspaceOutput(style: VideoStyle) {
        val image = style.customBackground?.image
        val current = state.value.workspaceOutput
        outputWork?.cancel()
        if (current?.selected == style.size && current.image == image && !current.failed) return
        outputWork = viewModelScope.launch {
            try {
                val recommended = image?.let {
                    recommendedOutput?.takeIf { cached -> cached.first == it }?.second
                        ?: repository.outputSizes(it).also { sizes -> recommendedOutput = it to sizes }
                }.orEmpty()
                val presets = supportedPresets ?: repository.supportedOutputs(VideoSize.entries).also { supportedPresets = it }
                val custom = style.size.takeUnless { it is VideoSize || it in recommended }
                val supported = presets + recommended + if (custom != null && repository.supportsOutput(custom)) {
                    setOf(custom)
                } else emptySet()
                state.update { it.copy(workspaceOutput = WorkspaceOutput(image, style.size, recommended, supported)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("CustomTemplateViewModel", "Could not query output sizes", error)
                state.update { it.copy(workspaceOutput = WorkspaceOutput(image, style.size, emptyList(), emptySet(), failed = true)) }
            }
        }
    }

    private fun preparePreview(comments: List<Comment>) {
        previewWork?.cancel()
        val style = state.value.style
        previewWork = viewModelScope.launch {
            val timeline = withContext(cpu) { style.timeline(comments) { ensureActive() } }
            state.update { it.copy(previewTimeline = timeline) }
        }
    }

    private suspend fun apply(applyTiming: Boolean) {
        val current = state.value
        val old = projectImage
        projectImage = current.background?.image
        state.update { it.copy(appliedStyle = current.style, appliedTiming = applyTiming, dirty = false) }
        discardIfUnused(old)
    }

    private fun adjust(fields: List<String>, pixels: Boolean) {
        val current = state.value
        val picture = current.background ?: return
        val values = fields.mapNotNull { it.trim().replace(',', '.').toFloatOrNull()?.takeIf(Float::isFinite) }
        val fit = picture.image.fit(current.style.size)
        val region = if (values.size == 4) {
            val (x, y, width, height) = values
            if (pixels) NormalizedRect.fromEdges(
                snapEdge(fit.fractionX(x)), snapEdge(fit.fractionY(y)),
                snapEdge(fit.fractionX(x + width)), snapEdge(fit.fractionY(y + height)),
            ) else NormalizedRect.fromEdges(x / 100f, y / 100f, (x + width) / 100f, (y + height) / 100f)
        } else null
        if (region == null) {
            state.update { it.copy(adjustmentError = "请在图片范围内输入 X、Y、宽和高，宽高至少为图片的 2%") }
        } else {
            updateStyle(current.style.copy(customBackground = picture.copy(region = region)))
            state.update { it.copy(adjusted = true) }
        }
    }

    private fun snapEdge(value: Float): Float = when (value) {
        in -.00001f..0f -> 0f
        in 1f..1.00001f -> 1f
        else -> value
    }

    private fun updateStyle(style: VideoStyle) {
        if (!state.value.working) replaceStyle(style)
    }

    private fun replaceStyle(style: VideoStyle) {
        state.update { it.copy(style = style, dirty = style != initialStyle, adjustmentError = null, savedName = null) }
    }

    private suspend fun replaceDraft(
        style: VideoStyle,
        editingId: String? = null,
        sizes: List<VideoFrameSize> = emptyList(),
        imageMissing: Boolean = false,
    ) {
        val old = state.value.background?.image
        previewWork?.cancel()
        initialStyle = style
        state.update {
            it.copy(style = style, editingId = editingId, sizes = sizes, imageMissing = imageMissing, previewTimeline = emptyList(),
                dirty = false, adjustmentError = null, savedName = null,
                offsetInput = secondsInput(style.offsetMs),
                durationInput = if (style.durationMs == 0) "" else secondsInput(style.durationMs),
                offsetError = false, durationError = false)
        }
        discardIfUnused(old)
    }

    private suspend fun discardIfUnused(image: BackgroundImage?) {
        if (image != null && image != projectImage && image != state.value.background?.image) {
            repository.discardDraft(image)
        }
    }

    private suspend fun refresh() {
        val items = repository.list()
        state.update { it.copy(templates = items) }
    }

    private fun runOperation(operation: suspend () -> Unit) {
        if (state.value.working) return
        state.update { it.copy(working = true, error = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("CustomTemplateViewModel", "Template operation failed", error)
                state.update { it.copy(error = error.localizedMessage ?: "无法处理背景模板，请重试") }
            } finally {
                state.update { it.copy(working = false) }
            }
        }
    }
}
