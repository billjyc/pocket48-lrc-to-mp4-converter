package com.pockt48.lrc_to_cc_video.ui.editor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.PictureBounds
import com.pockt48.lrc_to_cc_video.domain.model.withBackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.withCommentRegion
import com.pockt48.lrc_to_cc_video.domain.model.withVisuals
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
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
    val editingName: String? = null,
    val working: Boolean = false,
    val previewTimeline: List<Comment> = emptyList(),
    val imageMissing: Boolean = false,
    val dirty: Boolean = false,
    val error: String? = null,
    val adjusted: Boolean = false,
    val adjustmentError: String? = null,
    val editReady: Boolean = false,
    val savedName: String? = null,
    val workspaceOutput: WorkspaceOutput? = null,
) {
    val background get() = style.customBackground
    val canSave get() = !working && !imageMissing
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
    data class SolidColor(val color: Int) : CustomTemplateEvent
    /** [asNew] 为 true 时另存为新模板，原模板保持不变。 */
    data class Save(val name: String, val asNew: Boolean = false) : CustomTemplateEvent
    data class Rename(val id: String, val name: String) : CustomTemplateEvent
    data class Duplicate(val id: String, val name: String) : CustomTemplateEvent
    data class Delete(val id: String) : CustomTemplateEvent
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
    private var initialStyle = VideoStyle()
    // 从项目借用的图片只读，只有管理页自己导入或打开的副本能在退出时释放。
    private var ownedDraft: BackgroundImage? = null
    private var outputWork: Job? = null
    private var supportedPresets: Set<VideoFrameSize>? = null
    private var recommendedOutput: Pair<BackgroundImage, List<VideoFrameSize>>? = null
    private var previewWork: Job? = null
    private var listWork: Job? = null

    init {
        // 恢复到工作台时可能没有经过首页。列表读取与编辑操作互不阻塞。
        refresh()
        viewModelScope.launch { repository.changes.collect { refresh() } }
    }

    fun onEvent(event: CustomTemplateEvent) {
        when (event) {
            is CustomTemplateEvent.QueryWorkspaceOutput -> queryWorkspaceOutput(event.style)
            is CustomTemplateEvent.Begin -> runOperation {
                val defaults = VideoStyle()
                val style = defaults.withVisuals(event.style, event.style.size)
                val draft = if (event.fresh) {
                    style.copy(
                        size = if (style.size.visualAspect == VideoAspect.WideComments.label) {
                            VideoSize.LANDSCAPE_MEDIUM
                        } else style.size,
                        customBackground = null,
                        visible = defaults.visible,
                        row = defaults.row,
                    )
                } else style
                replaceDraft(draft)
            }
            is CustomTemplateEvent.PreparePreview -> preparePreview(event.comments)
            is CustomTemplateEvent.PickImage -> runOperation {
                val image = repository.importImage(event.uri)
                replaceBackground(state.value.style.withBackgroundImage(image))
            }
            is CustomTemplateEvent.SolidColor -> runOperation {
                replaceBackground(state.value.style.withBackgroundImage(null).copy(background = event.color))
            }
            // 使用模板由宿主按来源转给项目试用或首页预选，管理页不能直接应用。
            is CustomTemplateEvent.Open -> if (!event.use) runOperation {
                val entry = repository.list().firstOrNull { it.id == event.id }
                val style = repository.open(event.id, use = false)
                replaceDraft(
                    VideoStyle().withVisuals(style, style.size),
                    event.id, entry?.name, entry?.missingImage == true,
                )
                state.update { it.copy(editReady = true) }
            }
            is CustomTemplateEvent.RegionChanged -> updateStyle(state.value.style.withCommentRegion(event.region))
            is CustomTemplateEvent.StyleChanged -> updateStyle(event.style)
            is CustomTemplateEvent.Adjust -> adjust(event.fields, event.pixels)
            is CustomTemplateEvent.Save -> runOperation {
                val current = state.value
                if (current.imageMissing) return@runOperation
                val entry = repository.save(current.editingId.takeUnless { event.asNew }, event.name, current.style)
                val style = current.style.copy(customBackground = current.background?.copy(name = entry.name))
                initialStyle = style
                state.update { it.copy(style = style, editingId = entry.id, editingName = entry.name,
                    dirty = false, savedName = entry.name) }
            }
            is CustomTemplateEvent.Rename -> runOperation { repository.rename(event.id, event.name); refresh() }
            is CustomTemplateEvent.Duplicate -> runOperation { repository.duplicate(event.id, event.name); refresh() }
            is CustomTemplateEvent.Delete -> runOperation { repository.delete(event.id); refresh() }
            CustomTemplateEvent.Refresh -> refresh()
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

    private suspend fun replaceBackground(style: VideoStyle) {
        val old = ownedDraft
        ownedDraft = style.customBackground?.image
        state.update { it.copy(style = style, imageMissing = false, dirty = style != initialStyle, savedName = null) }
        discardIfUnused(old)
    }

    private fun adjust(fields: List<String>, pixels: Boolean) {
        val current = state.value
        val values = fields.mapNotNull { it.trim().replace(',', '.').toFloatOrNull()?.takeIf(Float::isFinite) }
        val size = current.style.size
        val fit = current.background?.image?.fit(size)
            ?: PictureBounds(0f, 0f, size.width.toFloat(), size.height.toFloat())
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
            updateStyle(current.style.withCommentRegion(region))
            state.update { it.copy(adjusted = true) }
        }
    }

    private fun snapEdge(value: Float): Float = when (value) {
        in -.00001f..0f -> 0f
        in 1f..1.00001f -> 1f
        else -> value
    }

    private fun updateStyle(style: VideoStyle) {
        if (state.value.working) return
        state.update { it.copy(style = style, dirty = style != initialStyle, adjustmentError = null, savedName = null) }
    }

    private suspend fun replaceDraft(
        style: VideoStyle,
        editingId: String? = null,
        editingName: String? = null,
        imageMissing: Boolean = false,
    ) {
        val old = ownedDraft
        ownedDraft = style.customBackground?.image?.takeIf { editingId != null && !imageMissing }
        previewWork?.cancel()
        initialStyle = style
        state.update {
            it.copy(style = style, editingId = editingId, editingName = editingName,
                imageMissing = imageMissing, previewTimeline = emptyList(), dirty = false,
                editReady = false, adjusted = false, adjustmentError = null, savedName = null)
        }
        discardIfUnused(old)
    }

    private suspend fun discardIfUnused(image: BackgroundImage?) {
        if (image != null && image != state.value.background?.image) {
            withContext(NonCancellable) { repository.discardDraft(image) }
        }
    }

    private fun refresh() {
        listWork?.cancel()
        listWork = viewModelScope.launch {
            try {
                val items = repository.list()
                ensureActive()
                state.update { it.copy(templates = items) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportError(error)
            }
        }
    }

    private fun reportError(error: Exception) {
        Log.w("CustomTemplateViewModel", "Template operation failed", error)
        state.update { it.copy(error = error.localizedMessage ?: "无法处理模板，请重试") }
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
                reportError(error)
            } finally {
                state.update { it.copy(working = false) }
            }
        }
    }
}
