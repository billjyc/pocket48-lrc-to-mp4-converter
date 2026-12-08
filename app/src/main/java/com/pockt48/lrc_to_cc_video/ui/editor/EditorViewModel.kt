package com.pockt48.lrc_to_cc_video.ui.editor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@HiltViewModel
internal class EditorViewModel @Inject constructor(
    private val comments: CommentRepository,
    private val settings: StyleRepository,
    private val exports: ExportRepository,
    private val prepareExport: PrepareExportUseCase,
    @param:Named("cpu") private val cpuDispatcher: CoroutineDispatcher,
    private val recent: RecentImports,
) : ViewModel() {
    private val state = MutableStateFlow(EditorUiState())
    val uiState = state.asStateFlow()
    private val edits = Channel<VideoStyle>(Channel.CONFLATED)
    private var approval: PendingApproval? = null
    private var timelineWork: Job? = null

    private data class PendingApproval(val permission: ExportPermission, val plan: ExportPlan)

    init {
        viewModelScope.launch {
            try {
                val entries = recent.list()
                state.update { it.copy(recentImports = entries) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore recent imports", error)
            }
        }
        viewModelScope.launch { exports.state.collect { task -> state.update { it.copy(export = task) } } }
        viewModelScope.launch {
            try {
                exports.restore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore the previous export", error)
                state.update { it.copy(exportError = "无法恢复上次的导出状态") }
            }
        }
        viewModelScope.launch {
            try {
                val style = settings.read()
                state.update {
                    it.copy(
                        style = style,
                        nicknameInput = String.format(Locale.ROOT, "#%06X", style.nickname and 0xffffff),
                        offsetInput = secondsInput(style.offsetMs),
                        durationInput = if (style.durationMs == 0) "" else secondsInput(style.durationMs),
                    )
                }
                computeTimeline()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read settings", error)
                state.update { it.copy(settingsError = "上次的样式设置无法读取，已使用默认值") }
            }
            state.update { it.copy(ready = true) }
            for (edit in edits) save(edit)
        }
    }

    fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.AddressChanged -> state.update { it.copy(address = event.value, linkError = false, importError = if (it.linkError) null else it.importError) }
            EditorUiEvent.ImportLink -> load(CommentSource.Link(state.value.address.trim()))
            is EditorUiEvent.ImportFile -> load(CommentSource.File(event.uri))
            is EditorUiEvent.ImportRecent -> {
                if (state.value.canImport) {
                    val source = event.entry.source
                    if (source is CommentSource.Link) state.update { it.copy(address = source.address) }
                    load(source)
                }
            }
            EditorUiEvent.ResetStyle -> changeStyle(VideoStyle()) {
                it.copy(nicknameInput = "#C8DF78", offsetInput = "0", durationInput = "",
                    nicknameError = false, offsetError = false, durationError = false)
            }
            is EditorUiEvent.StyleChanged -> changeStyle(event.value)
            is EditorUiEvent.NicknameChanged -> {
                val color = parseColor(event.input)
                changeStyle(state.value.style.let { if (color != null) it.copy(nickname = color) else it }) {
                    it.copy(nicknameInput = event.input, nicknameError = color == null)
                }
            }
            is EditorUiEvent.OffsetChanged -> {
                val ms = parseSeconds(event.input, allowNegative = true)
                changeStyle(state.value.style.let { if (ms != null) it.copy(offsetMs = ms) else it }) {
                    it.copy(offsetInput = event.input, offsetError = ms == null)
                }
            }
            is EditorUiEvent.DurationChanged -> {
                val ms = if (event.input.isBlank()) 0 else parseSeconds(event.input)?.takeIf { it > 0 }
                changeStyle(state.value.style.let { if (ms != null) it.copy(durationMs = ms) else it }) {
                    it.copy(durationInput = event.input, durationError = ms == null)
                }
            }
            is EditorUiEvent.Generate -> requestExport(event.permission)
            is EditorUiEvent.PermissionReturned -> onPermissionReturned(event)
            is EditorUiEvent.PermissionLaunchFailed -> {
                if (approval?.permission == event.permission) {
                    approval = null
                    state.update {
                        it.copy(awaitingPermission = false, permissionToLaunch = null, exportError = "无法打开权限请求，请重试")
                    }
                }
            }
            is EditorUiEvent.CancelExport -> exports.cancel(event.id)
        }
    }

    private fun requestExport(permission: ExportPermission?) {
        val current = state.value
        if (!current.canExport) return
        state.update { it.copy(submitting = true, exportError = null) }
        viewModelScope.launch {
            val plan = try {
                withContext(cpuDispatcher) { prepareExport(current.timeline, current.style) }
            } catch (cancelled: CancellationException) {
                state.update { it.copy(submitting = false) }
                throw cancelled
            } catch (invalid: IllegalArgumentException) {
                state.update { it.copy(submitting = false, exportError = invalid.message ?: "导出参数无效") }
                return@launch
            } catch (error: Exception) {
                Log.e(TAG, "Could not prepare export", error)
                state.update { it.copy(submitting = false, exportError = "无法准备导出，请重试") }
                return@launch
            }
            if (permission == null) {
                submit(plan)
            } else {
                approval = PendingApproval(permission, plan)
                state.update {
                    it.copy(submitting = false, awaitingPermission = true, permissionToLaunch = permission)
                }
            }
        }
    }

    fun takePermissionRequest(permission: ExportPermission): Boolean =
        state.getAndUpdate { current ->
            if (current.permissionToLaunch == permission) current.copy(permissionToLaunch = null) else current
        }.permissionToLaunch == permission

    private fun onPermissionReturned(event: EditorUiEvent.PermissionReturned) {
        val pending = approval?.takeIf { it.permission == event.permission && state.value.permissionToLaunch == null } ?: return
        approval = null
        if (event.permission == ExportPermission.Storage && !event.granted) {
            state.update { it.copy(awaitingPermission = false, exportError = "Android 9 需要存储权限才能保存到相册") }
        } else {
            submit(pending.plan)
        }
    }

    private fun submit(plan: ExportPlan) {
        state.update { it.copy(submitting = true, awaitingPermission = false, exportError = null) }
        viewModelScope.launch {
            try {
                exports.submit(plan)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not submit export", error)
                state.update { it.copy(exportError = error.localizedMessage ?: "无法启动导出") }
            } finally {
                state.update { it.copy(submitting = false, export = exports.state.value) }
            }
        }
    }

    private fun load(source: CommentSource) {
        if (!state.value.canImport) return
        state.update {
            it.copy(loading = true, importError = null, linkError = false, exportError = null,
                importProgress = ImportProgress.Reading())
        }
        viewModelScope.launch {
            try {
                val imported = comments.load(source) { progress ->
                    state.update { it.copy(importProgress = progress) }
                }
                if (imported.document.comments.isEmpty() && state.value.document != null) {
                    state.update { it.copy(importError = "新文件里没有可用的留言，已保留当前素材") }
                    return@launch
                }
                state.update {
                    it.copy(
                        sourceName = imported.name,
                        document = imported.document,
                        importError = if (imported.document.comments.isEmpty()) "文件里没有可用的留言" else null,
                    )
                }
                computeTimeline(imported.document)
                if (imported.document.comments.isNotEmpty()) {
                    try {
                        val recentName = if (source is CommentSource.Link) java.net.URI(source.address).host.orEmpty()
                        else imported.name
                        val entries = recent.remember(RecentImport(recentName.ifBlank { imported.name }, source))
                        state.update { it.copy(recentImports = entries) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not save recent import", error)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not import LRC", error)
                state.update {
                    it.copy(importError = error.localizedMessage ?: "无法读取 LRC", linkError = source is CommentSource.Link)
                }
            } finally {
                state.update { it.copy(loading = false, importProgress = null) }
            }
        }
    }

    private fun computeTimeline(document: LrcDocument? = state.value.document) {
        timelineWork?.cancel()
        val style = state.value.style
        state.update { it.copy(preparingTimeline = true) }
        timelineWork = viewModelScope.launch {
            try {
                val timeline = withContext(cpuDispatcher) {
                    style.timeline(document?.comments.orEmpty()) { ensureActive() }
                }
                state.update { it.copy(timeline = timeline, preparingTimeline = false) }
            } catch (cancelled: CancellationException) {
                // The replacement job owns the loading state.
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not build timeline", error)
                state.update {
                    it.copy(timeline = emptyList(), preparingTimeline = false, importError = "无法计算留言时间线")
                }
            }
        }
    }

    private fun changeStyle(style: VideoStyle, editDraft: (EditorUiState) -> EditorUiState = { it }) {
        val current = state.value
        if (!current.ready) return
        val rebuilding = current.style.offsetMs != style.offsetMs
        state.update {
            val updated = editDraft(it)
            if (style == current.style) {
                updated
            } else {
                updated.copy(
                    style = style,
                    exportError = null,
                    preparingTimeline = it.preparingTimeline || rebuilding,
                )
            }
        }
        if (style == current.style) return
        if (edits.trySend(style).isFailure) Log.w(TAG, "Could not queue settings update")
        if (rebuilding) computeTimeline()
    }

    private suspend fun save(style: VideoStyle) {
        try {
            settings.save(style)
            state.update { it.copy(settingsError = null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not save settings", error)
            state.update { it.copy(settingsError = "无法保存样式设置") }
        }
    }

    private companion object {
        const val TAG = "EditorViewModel"
        val RGB_HEX = Regex("[0-9A-Fa-f]{6}")

        fun parseColor(value: String): Int? {
            val rgb = value.trim().removePrefix("#")
            if (!rgb.matches(RGB_HEX)) return null
            return rgb.toInt(16) or 0xff000000.toInt()
        }

        fun parseSeconds(value: String, allowNegative: Boolean = false): Int? {
            val ms = (value.trim().replace(',', '.').toDoubleOrNull() ?: return null) * 1000
            val min = if (allowNegative) -Int.MAX_VALUE.toDouble() else 0.0
            return ms.takeIf { it in min..Int.MAX_VALUE.toDouble() }?.roundToInt()
        }

        fun secondsInput(ms: Int): String =
            if (ms % 1000 == 0) (ms / 1000).toString() else (ms / 1000.0).toString()
    }
}
