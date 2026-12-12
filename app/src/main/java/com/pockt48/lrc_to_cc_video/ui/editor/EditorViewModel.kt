package com.pockt48.lrc_to_cc_video.ui.editor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.exportTimelineDensity
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@HiltViewModel
internal class EditorViewModel @Inject constructor(
    private val comments: CommentRepository,
    private val exports: ExportRepository,
    private val prepareExport: PrepareExportUseCase,
    @param:Named("cpu") private val cpuDispatcher: CoroutineDispatcher,
    private val recent: RecentImports,
    private val preferences: AppPreferencesRepository,
    private val drafts: ProjectDrafts,
    private val videos: VideoAssets,
) : ViewModel() {
    private val state = MutableStateFlow(EditorUiState())
    val uiState = state.asStateFlow()
    private val edits = Channel<StyleEdit>(Channel.CONFLATED)
    private var importWork: Job? = null
    private var videoWork: Job? = null
    private var draftId: String? = null
    private var savedPositionUs: Long? = null
    private var approval: PendingApproval? = null
    private var timelineWork: Job? = null
    private var activeSource: CommentSource? = null
    private var projectBaseline = VideoStyle()
    private var pendingTemplate: VideoStyle? = null
    private var solidSize: VideoFrameSize = VideoSize.MEDIUM

    private data class StyleEdit(val draftId: String, val style: VideoStyle, val range: ExportRange)

    private data class PendingApproval(val permission: ExportPermission, val plan: ExportPlan)

    init {
        viewModelScope.launch {
            preferences.preferences.map { it.output }.distinctUntilChanged()
                .catch { Log.w(TAG, "Could not read export preferences", it) }
                .collect { output -> state.update { it.copy(output = output) } }
        }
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
                val style = readProjectDefaults() ?: VideoStyle()
                solidSize = style.size
                state.update { it.withStyleFields(style) }
                drafts.restore()?.let { draft ->
                    draftId = draft.id
                    projectBaseline = draft.baseline
                    activeSource = draft.source
                    savedPositionUs = draft.previewPositionUs
                    state.update { it.withStyleFields(draft.style).copy(
                        document = draft.imported.document, sourceName = draft.imported.name,
                        currentSource = draft.source, restoredPositionUs = draft.previewPositionUs, exportRange = draft.exportRange,
                    ) }
                    draft.videoSourceId?.let(::restoreVideo)
                }
                computeTimeline()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read settings", error)
                state.update { it.copy(settingsError = "无法恢复草稿或上次的样式，请重新导入素材") }
            }
            state.update { it.copy(ready = true) }
            for (edit in edits) save(edit)
        }
    }

    fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.AddressChanged -> state.update { it.copy(address = event.value, linkError = false, importError = if (it.linkError) null else it.importError) }
            EditorUiEvent.ImportLink -> load(CommentSource.Link(state.value.address.trim()))
            EditorUiEvent.CancelImport -> if (!state.value.committingImport) importWork?.cancel()
            is EditorUiEvent.ImportRecent -> {
                if (state.value.canImport) {
                    val source = event.entry.source
                    if (source is CommentSource.Link) state.update { it.copy(address = source.address) }
                    load(source)
                }
            }
            is EditorUiEvent.RenameProject -> renameProject(event)
            EditorUiEvent.DeleteCurrentProject -> deleteCurrentProject()
            is EditorUiEvent.DeleteRecentProject -> deleteRecentProject(event.source)
            EditorUiEvent.ResetStyle -> {
                pendingTemplate = null
                changeStyle(projectBaseline) { it.withStyleFields(projectBaseline) }
            }
            is EditorUiEvent.ApplyTemplate -> {
                val current = state.value.style
                if (state.value.document == null) pendingTemplate = event.style
                val applied = if (!event.keepProjectTiming || state.value.document == null) event.style else event.style.copy(
                    size = current.size, offsetMs = current.offsetMs, durationMs = current.durationMs,
                    solidRegion = current.solidRegion,
                )
                changeStyle(applied) { it.withStyleFields(applied) }
            }
            is EditorUiEvent.SolidBackgroundChanged -> {
                val style = state.value.style
                val size = if (style.customBackground == null) style.size else solidSize
                changeStyle(style.copy(size = size, background = event.color, customBackground = null))
            }
            is EditorUiEvent.StyleChanged -> changeStyle(event.value)
            is EditorUiEvent.TextStyleChanged -> changeStyle(state.value.style.copy(text = event.value))
            EditorUiEvent.ApplyDefaultTextStyle -> {
                val project = draftId
                viewModelScope.launch {
                    val defaults = readProjectDefaults()
                    if (defaults != null && draftId == project) {
                        changeStyle(state.value.style.copy(text = defaults.text))
                    }
                }
            }
            is EditorUiEvent.ExportModeChanged -> state.update {
                if (event.mode.allowedFor(it.video)) it.copy(exportMode = event.mode) else it
            }
            is EditorUiEvent.ExportRangeChanged -> {
                val current = state.value
                if (current.ready && !current.loading && event.value != current.exportRange &&
                    event.value.resolve(current.durationUs, current.output.frameRateFps) != null
                ) {
                    state.update {
                        it.copy(
                            exportRange = event.value,
                            exportError = null,
                            videoRangeConflict = it.videoConflict(event.value, it.video),
                        )
                    }
                    queueStyle(current.style)
                }
            }
            is EditorUiEvent.OffsetChanged -> {
                val ms = parseSeconds(event.input, allowNegative = true)
                changeStyle(state.value.style.let { if (ms != null) it.copy(offsetMs = ms) else it }) {
                    it.copy(offsetInput = event.input, offsetError = ms == null)
                }
            }
            is EditorUiEvent.DurationChanged -> {
                val ms = if (event.input.isBlank()) 0 else parseSeconds(event.input)?.takeIf { it in 1..PrepareExportUseCase.MAX_DURATION_MS }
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
            EditorUiEvent.PickVideo -> if (!state.value.videoLoading) {
                state.update { it.copy(videoPick = VideoPick.Import, videoError = null) }
            }
            EditorUiEvent.ReplaceVideo -> if (!state.value.videoLoading) {
                state.update { it.copy(videoPick = VideoPick.Replace, videoError = null) }
            }
            EditorUiEvent.ReauthorizeVideo -> if (!state.value.videoLoading) {
                state.update { it.copy(videoPick = VideoPick.Reauthorize, videoError = null) }
            }
            is EditorUiEvent.VideoPicked -> importVideo(event.uri)
            EditorUiEvent.RemoveVideo -> removeVideo()
            EditorUiEvent.CancelVideoImport -> videoWork?.cancel()
        }
    }

    /** 界面消费一次视频选择请求，避免旋转重建后重复启动系统选择器。 */
    fun takeVideoPick(expected: VideoPick): Boolean =
        state.getAndUpdate { current ->
            if (current.videoPick == expected) current.copy(videoPick = null) else current
        }.videoPick == expected

    private fun restoreVideo(id: String) {
        viewModelScope.launch {
            try {
                val asset = videos.verify(id)
                state.update { it.copy(video = asset, videoRangeConflict = it.videoConflict(it.exportRange, asset)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not refresh the video asset", error)
                state.update { it.copy(videoError = "无法验证视频素材，请重新授权") }
            }
        }
    }

    private fun importVideo(uri: String) {
        val current = state.value
        if (current.videoLoading) return
        val existing = current.video
        val mode = when {
            existing == null -> VideoPick.Import
            existing.access is VideoAssetAccess.Unavailable -> VideoPick.Reauthorize
            else -> VideoPick.Replace
        }
        state.update { it.copy(videoLoading = true, videoProgress = ImportVideoProgress.Inspecting, videoError = null) }
        videoWork = viewModelScope.launch {
            val progress: (ImportVideoProgress) -> Unit = { value -> state.update { it.copy(videoProgress = value) } }
            try {
                val asset = when (mode) {
                    VideoPick.Import, VideoPick.Replace -> videos.import(uri, progress)
                    VideoPick.Reauthorize -> videos.reauthorize(checkNotNull(existing).id, uri, progress)
                }
                if (mode == VideoPick.Replace) existing?.let { discardVideo(it.id) }
                saveVideoReference(asset.id)
                state.update {
                    it.copy(
                        video = asset,
                        exportMode = ExportMode.defaultFor(asset),
                        videoLoading = false,
                        videoProgress = null,
                        videoRangeConflict = it.videoConflict(it.exportRange, asset),
                    )
                }
            } catch (cancelled: CancellationException) {
                state.update { it.copy(videoLoading = false, videoProgress = null) }
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not import the selected video", error)
                state.update {
                    it.copy(
                        videoLoading = false,
                        videoProgress = null,
                        videoError = error.localizedMessage ?: "无法导入该视频，请重新选择",
                    )
                }
            }
        }
    }

    private fun removeVideo() {
        val asset = state.value.video ?: return
        state.update {
            it.copy(
                video = null,
                exportMode = ExportMode.PureDanmu,
                videoProgress = null,
                videoError = null,
                videoRangeConflict = false,
            )
        }
        saveVideoReference(null)
        discardVideo(asset.id)
    }

    private fun discardVideo(id: String) {
        viewModelScope.launch {
            try {
                videos.remove(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not discard the video asset", error)
            }
        }
    }

    private fun saveVideoReference(videoSourceId: String?) {
        val id = draftId ?: return
        viewModelScope.launch {
            try {
                drafts.updateVideo(id, videoSourceId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not save the video reference", error)
                state.update { it.copy(settingsError = "无法保存视频引用") }
            }
        }
    }

    private fun EditorUiState.videoConflict(range: ExportRange, asset: VideoAsset?): Boolean =
        videoRangeConflict(range, asset?.metadata?.durationUs)

    private fun requestExport(permission: ExportPermission?) {
        val current = state.value
        if (!current.canExport) return
        state.update { it.copy(submitting = true, exportError = null) }
        viewModelScope.launch {
            val plan = try {
                withContext(cpuDispatcher) {
                    prepareExport(
                        timeline = current.timeline,
                        style = current.style,
                        range = current.exportRange,
                        output = current.output,
                        video = current.video,
                        mode = current.effectiveExportMode,
                    ).copy(projectName = current.sourceName.takeUnless(String::isBlank))
                }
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

    private fun renameProject(event: EditorUiEvent.RenameProject) {
        val current = state.value
        val name = event.name.trim()
        if (!current.canImport || name.length !in 1..80) return
        val recentSource = event.recentSource
        val id = draftId
        if (recentSource == null && id == null) return
        if (recentSource != null && current.recentImports.none { it.source == recentSource }) return

        updateProject("无法保存名称，请重试") {
            if (recentSource == null && id != null) {
                drafts.rename(id, name)
                state.update { it.copy(sourceName = name) }
            }
            val source = recentSource ?: current.currentSource
            if (source != null && current.recentImports.any { it.source == source }) {
                val entries = recent.rename(source, name)
                state.update { it.copy(recentImports = entries) }
            }
        }
    }

    private fun deleteCurrentProject() {
        val current = state.value
        val id = draftId ?: return
        if (!current.canImport) return

        updateProject("无法删除项目，请重试") {
            val style = readProjectDefaults() ?: VideoStyle()
            val source = current.currentSource
            if (source != null) {
                val entries = recent.remove(source)
                state.update { it.copy(recentImports = entries) }
            }
            drafts.delete(id)
            timelineWork?.cancel()
            draftId = null
            activeSource = null
            savedPositionUs = null
            pendingTemplate = null
            projectBaseline = style
            solidSize = style.size
            val previousAddress = (source as? CommentSource.Link)?.address
            state.update {
                it.withStyleFields(style).copy(
                    address = it.address.takeUnless { address -> address.trim() == previousAddress }.orEmpty(),
                    document = null,
                    sourceName = "",
                    currentSource = null,
                    restoredPositionUs = null,
                    exportRange = ExportRange(),
                    timeline = emptyList(),
                    timelineDensity = emptyList(),
                    preparingTimeline = false,
                    linkError = false,
                    importError = null,
                    exportError = null,
                    video = null,
                    exportMode = ExportMode.PureDanmu,
                    videoProgress = null,
                    videoError = null,
                    videoRangeConflict = false,
                )
            }
            current.video?.let { discardVideo(it.id) }
        }
    }

    private fun deleteRecentProject(source: CommentSource) {
        val current = state.value
        if (!current.canImport || current.currentSource == source || current.recentImports.none { it.source == source }) return
        updateProject("无法删除项目记录，请重试") {
            val entries = recent.remove(source)
            state.update { it.copy(recentImports = entries) }
        }
    }

    private fun updateProject(errorMessage: String, action: suspend () -> Unit) {
        state.update { it.copy(updatingProject = true, projectActionError = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not update project", error)
                state.update { it.copy(projectActionError = errorMessage) }
            } finally {
                state.update { it.copy(updatingProject = false) }
            }
        }
    }

    private fun load(source: CommentSource) {
        if (!state.value.canImport) return
        state.update {
            it.copy(loading = true, importError = null, linkError = false, exportError = null, projectActionError = null,
                importProgress = ImportProgress.Reading())
        }
        importWork = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val imported = comments.load(source) { progress ->
                    state.update { it.copy(importProgress = progress) }
                }
                if (imported.document.comments.isEmpty() && state.value.document != null) {
                    state.update { it.copy(importError = "新文件里没有可用的留言，已保留当前素材") }
                    return@launch
                }
                val current = state.value
                val newProject = draftId == null || source != activeSource
                val customName = current.recentImports.firstOrNull { it.source == source }?.customName
                val projectName = if (newProject) customName ?: imported.name else current.sourceName
                val defaults = if (newProject && imported.document.comments.isNotEmpty()) readProjectDefaults() else null
                val projectStyle = if (newProject) pendingTemplate ?: defaults ?: current.style else current.style
                val projectRange = if (newProject) ExportRange() else current.exportRange
                ensureActive()
                state.update { it.copy(committingImport = true) }
                withContext(NonCancellable) {
                    if (imported.document.comments.isNotEmpty()) {
                        val id = UUID.randomUUID().toString()
                        val baseline = if (newProject) defaults ?: VideoStyle() else projectBaseline
                        pendingTemplate = null
                        drafts.replace(ProjectDraft(id, imported.copy(name = projectName), projectStyle, source,
                            baseline, exportRange = projectRange))
                        projectBaseline = baseline
                        activeSource = source
                        draftId = id
                        savedPositionUs = null
                    }
                    state.update {
                        it.withStyleFields(projectStyle).copy(
                            sourceName = projectName,
                            currentSource = source,
                            importRevision = if (imported.document.comments.isEmpty()) it.importRevision else it.importRevision + 1,
                            document = imported.document,
                            restoredPositionUs = null,
                            exportRange = projectRange,
                            preparingTimeline = true,
                            committingImport = false,
                            importError = if (imported.document.comments.isEmpty()) "文件里没有可用的留言" else null,
                        )
                    }
                    computeTimeline(imported.document)
                }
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
                state.update { it.copy(loading = false, committingImport = false, importProgress = null) }
            }
        }
    }

    fun savePreviewPosition(positionUs: Long) {
        val id = draftId ?: return
        if (positionUs == savedPositionUs) return
        savedPositionUs = positionUs
        viewModelScope.launch {
            try {
                drafts.updatePosition(id, positionUs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not save draft preview position", error)
                if (draftId == id && savedPositionUs == positionUs) savedPositionUs = null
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
                state.update {
                    it.copy(timeline = timeline, preparingTimeline = false,
                        timelineDensity = exportTimelineDensity(timeline, it.style.duration(timeline) * 1_000))
                }
            } catch (cancelled: CancellationException) {
                // The replacement job owns the loading state.
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not build timeline", error)
                state.update {
                    it.copy(timeline = emptyList(), timelineDensity = emptyList(), preparingTimeline = false, importError = "无法计算留言时间线")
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
                    timelineDensity = if (style.durationMs != current.style.durationMs)
                        exportTimelineDensity(it.timeline, style.duration(it.timeline) * 1_000) else it.timelineDensity,
                )
            }
        }
        if (style == current.style) return
        queueStyle(style)
        if (rebuilding) computeTimeline()
    }

    private fun queueStyle(style: VideoStyle) {
        if (style.customBackground == null) solidSize = style.size
        val id = draftId ?: return
        if (edits.trySend(StyleEdit(id, style, state.value.exportRange)).isFailure) {
            Log.w(TAG, "Could not queue settings update")
        }
    }

    private suspend fun save(edit: StyleEdit) {
        try {
            drafts.updateStyle(edit.draftId, edit.style, edit.range)
            state.update { it.copy(settingsError = null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not save settings", error)
            state.update { it.copy(settingsError = "无法保存样式设置") }
        }
    }

    private suspend fun readProjectDefaults(): VideoStyle? = try {
        preferences.loadDefaults().newStyle()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Could not read new project defaults", error)
        state.update { it.copy(settingsError = "无法读取新项目默认值，已保留当前样式") }
        null
    }

    private fun EditorUiState.withStyleFields(style: VideoStyle) = copy(
        style = style,
        offsetInput = secondsInput(style.offsetMs),
        durationInput = if (style.durationMs == 0) "" else secondsInput(style.durationMs),
        offsetError = false,
        durationError = false,
    )

    private companion object {
        const val TAG = "EditorViewModel"
    }
}

/**
 * 导出区间与视频时长不相交时需要提示（区间整体落在视频之后，或终点晚于视频时长）。
 * 本阶段只提示，不改变区间与时长语义。
 */
internal fun videoRangeConflict(range: ExportRange, videoDurationUs: Long?): Boolean {
    if (videoDurationUs == null || videoDurationUs <= 0) return false
    val startUs = range.startUs
    val endUs = range.endUs ?: return startUs >= videoDurationUs
    return endUs > videoDurationUs || startUs >= videoDurationUs
}

internal fun parseSeconds(value: String, allowNegative: Boolean = false): Int? {
    val ms = (value.trim().replace(',', '.').toDoubleOrNull() ?: return null) * 1000
    val min = if (allowNegative) -Int.MAX_VALUE.toDouble() else 0.0
    return ms.takeIf { it in min..Int.MAX_VALUE.toDouble() }?.roundToInt()
}

internal fun secondsInput(ms: Int): String =
    if (ms % 1000 == 0) (ms / 1000).toString() else (ms / 1000.0).toString()
