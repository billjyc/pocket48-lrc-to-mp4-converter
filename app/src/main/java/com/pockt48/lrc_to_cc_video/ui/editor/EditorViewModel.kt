package com.pockt48.lrc_to_cc_video.ui.editor

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.BuildConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityResolution
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.exportTimelineDensity
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.OpenTarget
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDurationPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ProjectFrameRate
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.policy.SpecCategoryClassifier
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.CorruptProjectException
import com.pockt48.lrc_to_cc_video.domain.repository.UnsupportedProjectVersionException
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraftMutation
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import com.pockt48.lrc_to_cc_video.domain.model.withVisuals
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoRelinkMismatchException
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportActionResult
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportRules
import com.pockt48.lrc_to_cc_video.domain.usecase.displayText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
    private val replayDownloads: ReplayDownloads,
    private val environmentCollector: DeviceEnvironmentCollector,
    private val declarationQuery: DeclarationCapabilityQuery,
    private val capabilityCoordinator: CapabilityQueryCoordinator,
    private val projectExportPlanner: ProjectExportPlanner,
    private val projectExports: ProjectExportCoordinator,
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val foreground: com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession =
        com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession(),
    templates: CustomTemplates? = null,
    private val aiRepository: AiRepository? = null,
) : ViewModel() {
    private val state = MutableStateFlow(EditorUiState())
    val uiState = state.asStateFlow()
    /** 按项目合并待写样式：拖动期间防抖，切项目/切面板时刷新，避免全局 conflated 吞掉 A 的最后一次写入。 */
    private val pendingStyleEdits = LinkedHashMap<String, StyleEdit>()
    private val styleSaveJobs = HashMap<String, Job>()
    private val styleSaveMutex = Mutex()
    // 设置提示可被其他操作替换，不能据此判断当前样式是否已写入。
    private var failedStyleProjectId: String? = null
    private var frameRateSaveError: String? = null
    private var frameRateWrites: FrameRateWrites? = null
    private var defaultTextWork: Job? = null
    /** 片段增删改排串行执行，避免同一项目的连续操作互相冲突。 */
    private val clipEditMutex = Mutex()
    private val projectEdits: ProjectEditRepository? get() = drafts as? ProjectEditRepository
    private var importWork: Job? = null
    private var videoWork: Job? = null
    private var draftId: String? = null
    private var lastReplayDownload: ReplayDownloadState = ReplayDownloadState.Idle
    private var currentReplayTaskId: String? = null
    private var replayResumeGeneration = 0L
    private val replayCancelRequests = HashSet<String>()
    private var savedPositionUs: Long? = null
    private var videoSourceId: String? = null
    /** 当前项目持久的底片绑定来源；区分自动关联、手动选择/替换与主动移除。 */
    private var videoSelection: VideoSelection = VideoSelection.Automatic
    /** 底片绑定代际：项目切换或用户/自动更换底片时递增，异步校验结果必须复核。 */
    private var videoBindingGeneration = 0L
    private var verifyingVideoGeneration: Long? = null
    private var pendingOpenTarget: OpenTarget? = null
    private var pendingPermission: PendingPermission? = null
    private var pendingProjectExport: PendingProjectExport? = null
    /** 当前已签发但尚未被确认/提交消费的警告确认令牌；失败、取消、权限拒绝或快照失效时撤销。 */
    private var timelineWork: Job? = null
    private var timelineGeneration = 0L
    private var activeSource: CommentSource? = null
    private var projectBaseline = VideoStyle()
    private var manualExportMode: ExportMode? = null
    private var preselection: String? = null
    private var trialConflict: TrialConflict? = null
    private val trials = VisualTrialController(
        viewModelScope, state, templates, declarationQuery, ::commitTrial, ::publishTrial,
    )
    private val debugBuild = BuildConfig.DEBUG
    private var capabilityJob: Job? = null
    private var capabilityGeneration = 0L
    private var capabilityCollectsEnvironment = false
    private var collectedEnvironment: DeviceEnvironmentCollection? = null
    private var lastRegistryVersion: RegistryVersion? = null
    /** 本 ViewModel 作为独立消费者在共享协调器中的请求令牌作用域。 */
    private val capabilityScope = Any()
    private data class StyleEdit(val draftId: String, val style: VideoStyle, val range: ExportRange)
    private class FrameRateWrites(var savedFps: Int?, var invalidType: Boolean, var pending: Int = 0)
    private data class TrialConflict(val attemptedRevision: Long, val latest: ProjectDraft)

    /** 导出快照：权限等待和实际提交都必须与当前编辑器状态保持一致。 */
    private data class ExportSnapshot(
        val projectId: String?,
        val spec: OutputSpec,
        val mode: ExportMode,
        val style: VideoStyle,
        val exportRange: ExportRange,
        val output: OutputPreferences,
        val timeline: List<Comment>,
        val video: VideoAsset?,
        val sourceName: String,
        val frameRateAuthorized: Boolean,
    )

    private data class PendingPermission(val permission: ExportPermission, val snapshot: ExportSnapshot)

    private data class PendingProjectExport(
        val permission: ExportPermission,
        val input: ProjectExportInput,
        val choice: ProjectExportChoice,
    )

    /** 能力查询触发上下文：项目身份 + 当前项目实际输出规格 + 生效导出模式。 */
    private data class CapabilityTrigger(
        val projectId: String?,
        val size: VideoFrameSize,
        val frameRateFps: Int,
        val mode: ExportMode,
    )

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
            projectExports.state.collect { batch ->
                state.update { current ->
                    if (current.projectExport == batch) current else current.copy(projectExport = batch)
                }
            }
        }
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
                state.update { it.withStyleFields(style) }
                drafts.restore()?.let { draft ->
                    draftId = draft.id
                    projectBaseline = draft.baseline
                    manualExportMode = draft.exportMode
                    activeSource = draft.source
                    savedPositionUs = draft.previewPositionUs
                    // 历史草稿迁移（UX-03-04）：合法项目级 FPS > 可恢复的合法历史全局 FPS > 默认 30 FPS。
                    // 仅当项目级帧率缺失/类型异常/业务非法时写入迁移结果，合法值原样保留（含 24/25）。
                    val frameRateFps = resolveRestoredProjectFrameRate(draft)
                    val migrateFrameRate = draft.frameRateFps != frameRateFps ||
                        draft.frameRateFieldState != FrameRateFieldState.Parsed
                    state.update {
                        restoreTransientInputs(it.withStyleFields(draft.style), draft.id).copy(
                            document = draft.imported.document, sourceName = draft.imported.name,
                            currentSource = draft.source, restoredPositionUs = draft.previewPositionUs, exportRange = draft.exportRange,
                            replayDownloadable = replayDownloadable(draft.source),
                            replayInfo = draft.replay,
                            projectId = draft.id,
                            revision = draft.revision,
                            clips = draft.clips,
                            activeClipId = draft.activeClipId,
                            panel = savedPanel(draft.id), canvasTab = savedCanvasTab(draft.id),
                            pendingPanel = null,
                            frameRateFps = frameRateFps,
                            frameRateInvalidType = false,
                        )
                    }
                    if (migrateFrameRate) {
                        try {
                            drafts.updateFrameRate(draft.id, frameRateFps)
                            // 迁移写入会推进磁盘 revision，同步到状态避免首次片段严格操作误判冲突。
                            val migratedRevision = projectEdits?.read(draft.id)?.revision
                            if (migratedRevision != null) {
                                state.update {
                                    if (it.projectId == draft.id) it.copy(revision = migratedRevision) else it
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w(TAG, "Could not migrate project frame rate", error)
                            frameRateSaveError = FRAME_RATE_MIGRATION_ERROR
                            state.update { it.copy(settingsError = frameRateSaveError) }
                        }
                    }
                    videoSourceId = draft.videoSourceId
                    videoSelection = draft.videoSelection
                    videoBindingGeneration++
                    syncReplayTask(draft.source)
                    maybeAdoptSavedReplay()
                    draft.videoSourceId?.let { restoreVideo(it, draft) }
                    if (draft.videoSourceId != null) restoreRelinkPromptIfNeeded(draft, state.value.video)
                    draft.source?.let { source ->
                        try {
                            // 稳定项目 ID 写回最近记录；旧记录只补 projectId，不改变顺序与编辑时间。
                            val entries = recent.remember(
                                RecentImport(
                                    draft.imported.name,
                                    source,
                                    title = draft.replay?.title,
                                    streamerName = draft.replay?.streamerName,
                                    startedAtMs = draft.replay?.startedAtMs,
                                    projectId = draft.id,
                                ),
                                System.currentTimeMillis(),
                            )
                            state.update { it.copy(recentImports = entries) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w(TAG, "Could not bind restored project id to recent imports", error)
                        }
                    }
                }
                computeTimeline()
                restoreProjectExportQueue(draftId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read settings", error)
                val message = when (error) {
                    is UnsupportedProjectVersionException -> error.message
                    is CorruptProjectException -> "项目清单已损坏，原文件已隔离保留；可重新导入素材或打开其他项目"
                    else -> "无法恢复草稿或上次的样式，请重新导入素材"
                }
                state.update { it.copy(settingsError = message) }
            }
            state.update { it.copy(ready = true) }
            pendingOpenTarget?.let { target ->
                pendingOpenTarget = null
                openTarget(target)
            }
        }
        viewModelScope.launch {
            try {
                drafts.repairIndex()
                val entries = recent.list()
                state.update { it.copy(recentImports = entries) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not repair project index", error)
            }
        }
        viewModelScope.launch {
            try {
                replayDownloads.restore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore the replay download", error)
            }
        }
        viewModelScope.launch {
            replayDownloads.state.collect { download ->
                lastReplayDownload = download
                applyReplayDownload()
                // 同场回放可由 AI 或编辑器发起，用户手动选择的底片优先。
                if (download is ReplayDownloadState.Saved && download.id == currentReplayTaskId) {
                    adoptDownloadedReplay(download.assetId)
                }
            }
        }
        viewModelScope.launch {
            state.map {
                CapabilityTrigger(it.projectId, it.style.size, it.effectiveFrameRateFps, it.effectiveExportMode)
            }
                .distinctUntilChanged()
                .collect { scheduleCapabilityRefresh(collectEnvironment = collectedEnvironment == null) }
        }
        viewModelScope.launch {
            // 环境/Registry 失效联动：已发布结果若使用本消费者令牌且已失效，立即进入不可执行并重新查询。
            capabilityCoordinator.invalidations.collect {
                val capability = state.value.capability
                val token = capability.requestToken
                if (token != 0L && !capabilityCoordinator.isCurrent(token)) {
                    // 全局失效已清空/作废旧环境基线；清空本地基线避免刷新时再次全局失效，
                    // 误伤其他消费者（如导出前评估器）刚签发的新令牌。
                    collectedEnvironment = null
                    lastRegistryVersion = null
                    scheduleCapabilityRefresh(collectEnvironment = true)
                }
            }
        }
    }

    /** 生命周期恢复时重新采集设备环境；环境变化会使旧缓存失效并重新解析当前规格。 */
    fun refreshCapabilityEnvironment() {
        if (capabilityJob?.isActive == true && capabilityCollectsEnvironment) return
        scheduleCapabilityRefresh(collectEnvironment = true)
    }

    /**
     * 结果接收与生命周期控制校验：当前项目、请求代际、实际输出规格、生效导出模式，
     * 以及（提供时）协调器令牌仍有效。任何不一致都不得发布结果。
     */
    private fun isCurrentCapability(request: EditorCapabilityRequest, token: Long? = null): Boolean {
        val current = state.value
        if (request.generation != capabilityGeneration) return false
        if (request.projectId != current.projectId) return false
        if (request.spec != current.outputSpec) return false
        if (request.mode != current.effectiveExportMode) return false
        if (token != null && !capabilityCoordinator.isCurrent(token)) return false
        return true
    }

    private fun scheduleCapabilityRefresh(collectEnvironment: Boolean) {
        val generation = ++capabilityGeneration
        capabilityJob?.cancel()
        val shouldCollect = collectEnvironment || collectedEnvironment == null
        capabilityCollectsEnvironment = shouldCollect
        val snapshot = state.value
        val request = EditorCapabilityRequest(
            projectId = snapshot.projectId,
            generation = generation,
            spec = snapshot.outputSpec,
            mode = snapshot.effectiveExportMode,
        )
        state.update {
            it.copy(
                capability = EditorCapabilityState(
                    projectId = request.projectId,
                    request = request,
                    spec = request.spec,
                    environment = it.capability.environment,
                    loading = true,
                ),
            )
        }
        capabilityJob = viewModelScope.launch {
            try {
                var collect = shouldCollect
                var invalidatedCollectAttempts = 0
                while (isActive) {
                    val invalidationEpochBeforeCollect = capabilityCoordinator.invalidations.value
                    val collected = if (collect || collectedEnvironment == null) {
                        environmentCollector.collect()
                    } else {
                        collectedEnvironment ?: environmentCollector.collect()
                    }
                    if (!isCurrentCapability(request)) return@launch
                    if (capabilityCoordinator.invalidations.value != invalidationEpochBeforeCollect) {
                        // 采集期间发生全局失效：丢弃该快照并重新采集，避免把失效前环境结果重新发布。
                        // 清空本地环境/版本基线，避免重采后再次全局失效误伤其他消费者新令牌。
                        collectedEnvironment = null
                        lastRegistryVersion = null
                        collect = true
                        if (++invalidatedCollectAttempts >= MAX_INVALIDATED_COLLECT_ATTEMPTS) {
                            state.update {
                                it.copy(
                                    capability = EditorCapabilityState(
                                        projectId = request.projectId,
                                        request = request,
                                        spec = request.spec,
                                        environment = it.capability.environment,
                                        loading = false,
                                        error = "无法读取设备能力信息",
                                    ),
                                )
                            }
                            return@launch
                        }
                        continue
                    }
                    invalidatedCollectAttempts = 0
                    val previousEnvironment = collectedEnvironment
                    val currentRegistryVersion = capabilityCoordinator.currentRegistryVersion()
                    if (previousEnvironment != null && previousEnvironment != collected) {
                        capabilityCoordinator.invalidateEnvironment()
                    } else if (lastRegistryVersion != null && lastRegistryVersion != currentRegistryVersion) {
                        capabilityCoordinator.invalidateRegistryVersion()
                    }
                    collectedEnvironment = collected
                    lastRegistryVersion = currentRegistryVersion
                    if (!isCurrentCapability(request)) return@launch
                    val resolutionEpoch = capabilityCoordinator.invalidations.value

                    val resolution = capabilityCoordinator.resolve(
                        device = collected.device,
                        environment = collected.resolution,
                        spec = request.spec,
                        mode = request.mode,
                        specCategory = SpecCategoryClassifier.categoryOf(request.spec),
                        queryDeclaration = { key -> declarationQuery.query(key.spec) },
                        queryDeclarationWithoutEnvironment = { _, querySpec -> declarationQuery.query(querySpec) },
                        scope = capabilityScope,
                    )
                    if (!isCurrentCapability(request)) return@launch
                    if (capabilityCoordinator.invalidations.value != resolutionEpoch) {
                        // 解析期间发生全局失效：丢弃本次结果并重新采集，不发布旧环境结果。
                        collectedEnvironment = null
                        lastRegistryVersion = null
                        collect = true
                        if (++invalidatedCollectAttempts >= MAX_INVALIDATED_COLLECT_ATTEMPTS) {
                            state.update {
                                it.copy(
                                    capability = EditorCapabilityState(
                                        projectId = request.projectId,
                                        request = request,
                                        spec = request.spec,
                                        environment = it.capability.environment,
                                        loading = false,
                                        error = "无法读取设备能力信息",
                                    ),
                                )
                            }
                            return@launch
                        }
                        continue
                    }
                    val resolvedToken = (resolution as? CapabilityResolution.Resolved)?.token
                    val superseded = resolution is CapabilityResolution.Superseded ||
                        resolvedToken == null ||
                        !capabilityCoordinator.isCurrent(resolvedToken)
                    if (superseded) {
                        // Superseded 不是成功解析：保持未解析/加载态并重新采集环境后重试，
                        // 避免旧结果污染状态或让未解析状态被误呈现为可导出。
                        state.update {
                            it.copy(
                                capability = EditorCapabilityState(
                                    projectId = request.projectId,
                                    request = request,
                                    spec = request.spec,
                                    environment = it.capability.environment,
                                    loading = true,
                                ),
                            )
                        }
                        collect = true
                        continue
                    }
                    val resolved = resolution
                    state.update {
                        it.copy(
                            capability = EditorCapabilityState(
                                projectId = request.projectId,
                                request = request,
                                spec = request.spec,
                                environment = collected.resolution,
                                declaration = resolved.declaration,
                                verifiedMatch = resolved.verifiedMatch,
                                capabilityState = resolved.capabilityState,
                                policy = resolved.policy,
                                loading = false,
                                requestToken = resolved.token,
                                error = null,
                            ),
                        )
                    }
                    return@launch
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not resolve device capability", error)
                if (isCurrentCapability(request)) {
                    state.update {
                        it.copy(capability = it.capability.copy(loading = false, error = "无法读取设备能力信息"))
                    }
                }
            }
        }
    }

    private suspend fun commitTrial(trial: TemplateTrial, style: VideoStyle): ProjectEditResult =
        styleSaveMutex.withLock {
            flushPendingStyleEditsLocked()
            val current = state.value
            val repository = projectEdits ?: return@withLock ProjectEditResult.Missing
            if (current.projectId != trial.project || current.trial?.sequence != trial.sequence ||
                current.effectiveFrameRateFps != trial.fps || current.effectiveExportMode != trial.mode ||
                current.style != trial.base || failedStyleProjectId == trial.project
            ) return@withLock ProjectEditResult.StorageFailure(IllegalStateException("预览已失效"))
            val result = repository.commit(trial.project, current.revision, ProjectDraftMutation { latest ->
                latest.copy(style = latest.style.withVisuals(style, style.size))
            })
            if (result is ProjectEditResult.Conflict && state.value.trial?.sequence == trial.sequence) {
                trialConflict = TrialConflict(current.revision, result.latest)
            }
            result
        }

    /** 取消仍回到试用前的预览。下次操作前同步冲突快照，避免用旧样式覆盖外部修改。 */
    private fun refreshConflictedTrial(): Boolean {
        val (attemptedRevision, latest) = trialConflict ?: return false
        trialConflict = null
        val current = state.value
        if (draftId != latest.id || current.projectId != latest.id || current.revision != attemptedRevision) return false
        if (current.style.offsetMs != latest.style.offsetMs) savedState.remove<String>(offsetKey(latest.id))
        if (current.style.durationMs != latest.style.durationMs) savedState.remove<String>(durationKey(latest.id))
        val videoChanged = syncVideoBinding(latest)
        val previousError = settingsSaveError()
        resetSettingsWrites()
        projectBaseline = latest.baseline
        manualExportMode = latest.exportMode
        state.update {
            val video = it.video.takeUnless { videoChanged }
            restoreTransientInputs(it.withStyleFields(latest.style), latest.id).copy(
                revision = latest.revision, exportRange = latest.exportRange,
                settingsError = it.settingsError.takeUnless { message -> message == previousError },
                frameRateFps = latest.frameRateFps ?: it.frameRateFps,
                video = video, exportMode = exportModeFor(video),
                videoRangeConflict = it.videoConflict(latest.exportRange, video),
                relink = it.relink.takeUnless { videoChanged },
                clips = latest.clips, activeClipId = latest.activeClipId, clipUndo = null,
                document = latest.imported.document, sourceName = latest.imported.name,
                preparingTimeline = true,
            )
        }
        if (videoChanged) latest.videoSourceId?.let { restoreVideo(it, latest) }
        computeTimeline()
        return true
    }

    private fun publishTrial(trial: TemplateTrial, result: ProjectEditResult.Applied) {
        val stored = result.snapshot
        state.update {
            it.copy(
                style = stored.style, trial = null, revision = stored.revision, exportError = null,
            )
        }
        persistPanel(trial.project, state.value.panel)
        viewModelScope.launch { touchRecentProject(trial.project, stored.style.size.aspectLabel) }
    }

    private fun previewPreselection() {
        val id = preselection ?: return
        preselection = null
        trials.start(id = id, justCreated = true)
    }

    private var captionWork: Job? = null

    private fun setCaptions(binding: CaptionBinding?) {
        if (binding != null && !binding.matches(state.value)) return
        captionWork?.cancel()
        state.update { it.copy(captions = binding?.let { key -> EditorCaptions(key) }) }
        if (binding == null) return
        captionWork = viewModelScope.launch {
            val result = withContext(cpuDispatcher) {
                aiRepository?.captions(binding.result.scope, binding.result.jobId)
            }
            val track = (result as? AiCallResult.Success)?.value
            state.update {
                if (it.captions?.binding != binding || !binding.matches(it)) it
                else it.copy(captions = EditorCaptions(binding, track, failed = track == null))
            }
        }
    }

    fun onEvent(event: EditorUiEvent) {
        val exportRequest = event is EditorUiEvent.Generate || event is EditorUiEvent.StartProjectExport ||
            event is EditorUiEvent.RetryProjectExportItem
        if (exportRequest && (state.value.trial != null || state.value.exportInProgress)) return
        if (state.value.trial != null) {
            when (event) {
                is EditorUiEvent.StyleChanged, is EditorUiEvent.TextStyleChanged, EditorUiEvent.ApplyDefaultTextStyle,
                EditorUiEvent.ResetStyle, is EditorUiEvent.FrameRateChanged, is EditorUiEvent.ExportModeChanged,
                is EditorUiEvent.OffsetChanged, is EditorUiEvent.DurationChanged, is EditorUiEvent.ExportRangeChanged -> return
                is EditorUiEvent.OpenProject, is EditorUiEvent.OpenProjectTarget, is EditorUiEvent.ImportRecent,
                EditorUiEvent.ImportLink, is EditorUiEvent.CreateVideoProject, EditorUiEvent.DeleteCurrentProject,
                is EditorUiEvent.PickCanvasTab, is EditorUiEvent.PickPanel, EditorUiEvent.OpenClipRange, EditorUiEvent.OpenClipList -> {
                    if (state.value.trial?.committing == true) return
                    trials.cancel()
                }
                is EditorUiEvent.SelectTrialSize -> if (trialConflict != null) return
                else -> Unit
            }
        }
        // 读取默认样式可能挂起。后续编辑或试用一旦开始，即使试用已结束也不能再套用旧请求。
        when (event) {
            is EditorUiEvent.StyleChanged, is EditorUiEvent.TextStyleChanged,
            EditorUiEvent.ResetStyle, EditorUiEvent.ApplyDefaultTextStyle -> defaultTextWork?.cancel()
            is EditorUiEvent.PreviewTemplate, is EditorUiEvent.PreviewRatio,
            is EditorUiEvent.PreviewPicture, is EditorUiEvent.SolidBackgroundChanged -> {
                defaultTextWork?.cancel()
                if (trialConflict != null) trials.cancel()
            }
            else -> Unit
        }
        val displayedStyle = state.value.style
        val refreshed = state.value.trial == null && refreshConflictedTrial()
        if (refreshed) {
            // 保存弹窗确认的是刷新前的预览。先展示新版本，禁止把未确认的样式写入模板库。
            if (event is EditorUiEvent.SaveVisualTemplate) {
                state.update { it.copy(videoNotice = "项目已更新，请确认最新画面后重新保存模板") }
                return
            }
            // 这些事件携带基于旧界面构造的整份值。先呈现最新版本，不能用旧值覆盖外部修改。
            if ((event is EditorUiEvent.StyleChanged && displayedStyle != state.value.style) ||
                (event is EditorUiEvent.TextStyleChanged && displayedStyle.text != state.value.style.text)
            ) {
                state.update { it.copy(videoNotice = "项目已更新，请在最新画面上重新调整") }
                return
            }
        }
        // 刷新前的确认只适用于旧项目快照。即便时间线同步算完，也须重新确认导出内容。
        if (exportRequest && (refreshed || state.value.preparingTimeline)) {
            val message = if (refreshed) "项目已更新，请重新确认导出内容" else "时间线正在更新，请稍后重新导出"
            if (event is EditorUiEvent.Generate) failExport(message) else failProjectExport(message)
            return
        }
        when (event) {
            is EditorUiEvent.AddressChanged -> state.update { it.copy(address = event.value, linkError = false, importError = if (it.linkError) null else it.importError) }
            EditorUiEvent.ImportLink -> {
                // 允许直接粘贴口袋48 分享文案，导入前归一化为其中的直播链接。
                val address = SharedLink.urlIn(state.value.address) ?: state.value.address.trim()
                if (address != state.value.address) state.update { it.copy(address = address) }
                // 正式新建入口仅接受口袋48成员直播分享链接；独立 LRC 地址不再是用户创作入口。
                // debug 构建保留 localhost 测试入口，供自动化测试注入本地 LRC 夹具（非正式用户入口）。
                if (!replayDownloads.downloadable(address) && !localTestAddress(address)) {
                    state.update { it.copy(linkError = true, importError = "请输入有效的口袋48成员直播分享链接") }
                    return
                }
                val current = state.value
                val previous = current.currentSource as? CommentSource.Link
                val taskId = replayDownloads.taskId(address)
                if (taskId != null && previous != null && taskId == replayDownloads.taskId(previous.address) &&
                    current.canImport && current.document?.comments?.isNotEmpty() == true
                ) {
                    state.update { it.copy(importRevision = it.importRevision + 1, importError = null, linkError = false) }
                    return
                }
                load(CommentSource.Link(address))
            }
            EditorUiEvent.CancelImport -> if (!state.value.committingImport) importWork?.cancel()
            is EditorUiEvent.ImportRecent -> {
                if (state.value.canImport) {
                    val source = event.entry.source
                    if (source is CommentSource.Link) state.update { it.copy(address = source.address) }
                    val id = event.entry.projectId
                    if (id != null) {
                        openTarget(OpenTarget(projectId = id, requestId = "recent:$id:${UUID.randomUUID()}"))
                    } else {
                        load(source)
                    }
                }
            }
            is EditorUiEvent.OpenProject -> openProject(event.projectId)
            is EditorUiEvent.OpenProjectTarget -> openTarget(event.target)
            is EditorUiEvent.PickCanvasTab -> state.update { it.copy(canvasTab = event.tab) }
            is EditorUiEvent.ConsumeClipTarget -> state.update {
                if (it.clipRangeRequest == event.request) it.copy(clipRangeRequest = 0L) else it
            }
            EditorUiEvent.OpenClipList, EditorUiEvent.OpenClipRange -> {
                val request = if (event == EditorUiEvent.OpenClipRange) 1L else -1L
                state.update { it.copy(panel = Panel.Clips, clipRangeRequest = request, pendingPanel = null) }
                state.value.projectId?.let { persistPanel(it, Panel.Clips) }
            }
            is EditorUiEvent.PickPanel -> {
                val current = state.value
                if (current.panel == event.panel && current.pendingPanel == null && current.clipRangeRequest == 0L) return
                state.update { it.copy(panel = event.panel, pendingPanel = null, clipRangeRequest = 0L) }
                current.projectId?.let { persistPanel(it, event.panel) }
                // 切面板视为一次交互提交点，刷新当前项目的待写样式，避免跨项目覆盖。
                viewModelScope.launch { flushPendingStyleEdits() }
            }
            is EditorUiEvent.RenameProject -> renameProject(event)
            EditorUiEvent.DeleteCurrentProject -> deleteCurrentProject()
            is EditorUiEvent.DeleteRecentProject -> deleteRecentProject(event.source)
            EditorUiEvent.ResetStyle -> {
                val projectId = state.value.projectId
                changeStyle(projectBaseline) { it.withStyleFields(projectBaseline) }
                clearTransientTimingInputs(projectId)
            }
            is EditorUiEvent.PreselectTemplate -> {
                preselection = event.id
                state.update { it.copy(videoNotice = "已选择模板，新建项目后可预览") }
            }
            is EditorUiEvent.PreviewTemplate -> trials.start(id = event.id)
            is EditorUiEvent.PreviewRatio -> trials.start(ratio = event.aspect.label)
            is EditorUiEvent.PreviewPicture -> {
                val current = state.value
                if (current.projectId == event.projectId && current.panel == Panel.Canvas &&
                    current.canvasTab == CanvasTab.Background
                ) trials.start(uri = event.uri)
            }
            is EditorUiEvent.SolidBackgroundChanged -> trials.start(color = event.color)
            is EditorUiEvent.SelectTrialSize -> trials.select(event.size)
            EditorUiEvent.ConfirmTrial -> if (verifyingVideoGeneration == videoBindingGeneration) {
                state.update { it.copy(videoNotice = "正在核对原片尺寸，请稍后确认预览") }
            } else trials.confirm()
            EditorUiEvent.CancelTrial -> trials.cancel()
            is EditorUiEvent.SaveVisualTemplate -> trials.save(event.id, event.name)
            is EditorUiEvent.StyleChanged -> changeStyle(event.value)
            is EditorUiEvent.TextStyleChanged -> changeStyle(state.value.style.copy(text = event.value))
            EditorUiEvent.ApplyDefaultTextStyle -> {
                val project = draftId
                val importRevision = state.value.importRevision
                defaultTextWork = viewModelScope.launch {
                    val defaults = readProjectDefaults()
                    val current = state.value
                    if (isActive && defaults != null && draftId == project &&
                        current.importRevision == importRevision && current.trial == null
                    ) {
                        changeStyle(current.style.copy(text = defaults.text))
                    }
                }
            }
            is EditorUiEvent.ExportModeChanged -> {
                val current = state.value
                if (current.exportMode != event.mode && event.mode.allowedFor(current.video)) {
                    val previous = manualExportMode
                    manualExportMode = event.mode
                    state.update { it.copy(exportMode = event.mode) }
                    saveExportMode(event.mode, previous)
                }
            }
            is EditorUiEvent.FrameRateChanged -> changeProjectFrameRate(event.frameRateFps)
            is EditorUiEvent.ExportRangeChanged -> {
                val current = state.value
                if (current.ready && !current.loading && event.value != current.exportRange &&
                    event.value.resolve(current.durationUs, current.effectiveFrameRateFps) != null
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
                state.value.projectId?.let { savedState[offsetKey(it)] = event.input }
            }
            is EditorUiEvent.DurationChanged -> {
                val ms = if (event.input.isBlank()) 0 else parseSeconds(event.input)?.takeIf { it in 1..PrepareExportUseCase.MAX_DURATION_MS }
                changeStyle(state.value.style.let { if (ms != null) it.copy(durationMs = ms) else it }) {
                    it.copy(durationInput = event.input, durationError = ms == null)
                }
                state.value.projectId?.let { savedState[durationKey(it)] = event.input }
            }
            is EditorUiEvent.Generate -> requestExport(event.permission)
            is EditorUiEvent.StartProjectExport -> requestProjectExport(event)
            is EditorUiEvent.RetryProjectExportItem -> {
                val current = state.value
                val projectId = current.projectId
                val batchId = current.projectExport?.batchId
                viewModelScope.launch {
                    state.update { it.copy(projectExportVisible = true, projectExportError = null) }
                    when (val result = projectExports.retry(projectId, batchId, event.itemId)) {
                        is ProjectExportActionResult.Rejected -> state.update {
                            if (it.projectId == projectId) it.copy(projectExportError = result.message) else it
                        }
                        ProjectExportActionResult.Accepted,
                        ProjectExportActionResult.Ignored -> state.update {
                            if (it.projectId == projectId) it.copy(projectExportVisible = true, projectExportError = null) else it
                        }
                    }
                }
            }
            is EditorUiEvent.RecheckProjectExportItem -> {
                val current = state.value
                val projectId = current.projectId
                val batchId = current.projectExport?.batchId
                viewModelScope.launch {
                    state.update { it.copy(projectExportVisible = true, projectExportError = null) }
                    when (val result = projectExports.recheck(projectId, batchId, event.itemId)) {
                        is ProjectExportActionResult.Rejected -> state.update {
                            if (it.projectId == projectId) it.copy(projectExportError = result.message) else it
                        }
                        ProjectExportActionResult.Accepted,
                        ProjectExportActionResult.Ignored -> state.update {
                            if (it.projectId == projectId) it.copy(projectExportVisible = true, projectExportError = null) else it
                        }
                    }
                }
            }
            EditorUiEvent.CancelProjectExport -> {
                val current = state.value
                val projectId = current.projectId
                val batchId = current.projectExport?.batchId
                viewModelScope.launch {
                    projectExports.cancel(projectId, batchId)
                }
            }
            EditorUiEvent.DismissProjectExport -> state.update {
                it.copy(projectExportVisible = false, projectExportError = null)
            }
            is EditorUiEvent.PermissionReturned -> onPermissionReturned(event)
            is EditorUiEvent.PermissionLaunchFailed -> {
                if (pendingProjectExport?.permission == event.permission) {
                    failProjectExport("无法打开权限请求，请重试")
                } else if (pendingPermission?.permission == event.permission) {
                    failExport("无法打开权限请求，请重试")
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
            EditorUiEvent.RelinkVideo -> if (!state.value.videoLoading) {
                state.update {
                    it.copy(
                        videoPick = VideoPick.Reauthorize,
                        videoError = null,
                        relink = it.relink?.copy(error = null),
                    )
                }
            }
            EditorUiEvent.DismissRelink -> state.update { it.copy(relink = null) }
            EditorUiEvent.RequestRelinkVideo -> {
                val current = state.value
                if (current.videoSourceIdOrNull() != null) {
                    state.update { it.copy(relink = current.relink ?: relinkUi(asset = current.video)) }
                }
            }
            is EditorUiEvent.CreateVideoProject -> createVideoProject(event.uri)
            is EditorUiEvent.VideoPicked -> importVideo(event.uri)
            EditorUiEvent.RemoveVideo -> removeVideo()
            EditorUiEvent.CancelVideoImport -> videoWork?.cancel()
            EditorUiEvent.ResolveReplayVideo -> resolveReplayVideo()
            EditorUiEvent.ConfirmReplayDownload -> confirmReplayDownload()
            EditorUiEvent.DismissReplayConfirm -> state.update {
                it.copy(replaySource = null, replayRedownload = false)
            }
            EditorUiEvent.CancelReplayDownload -> {
                val working = state.value.replayDownload as? ReplayDownloadState.Working ?: return
                if (working.cancelling || !replayCancelRequests.add(working.id)) return
                replayDownloads.cancel(working.id)
            }
            EditorUiEvent.ResumeReplayDownload -> resumeReplayDownload()
            EditorUiEvent.RedownloadReplay -> startReplayRedownload()
            is EditorUiEvent.SaveClip -> saveClip(event)
            is EditorUiEvent.MoveClip -> moveClip(event)
            is EditorUiEvent.RemoveClip -> removeClip(event)
            EditorUiEvent.UndoRemoveClip -> undoRemoveClip()
            is EditorUiEvent.SetClipSelected -> setClipSelected(event)
            EditorUiEvent.SelectAllClips -> selectAllClips()
            EditorUiEvent.ClearClipSelection -> clearClipSelection()
            is EditorUiEvent.RestoreRecommendation -> restoreRecommendation(event)
            is EditorUiEvent.SetCaptions -> setCaptions(event.binding)
            is EditorUiEvent.AddAiClip -> addAiClip(event)
            is EditorUiEvent.AckClipOperation -> state.update { current ->
                if (current.clipOperationResult?.requestId == event.requestId) {
                    current.copy(clipOperationResult = null)
                } else current
            }
            EditorUiEvent.ClearClipFeedback -> state.update {
                it.copy(clipFeedback = null, clipOperationResult = null)
            }
            EditorUiEvent.DismissReplayResult -> {
                state.update {
                    it.copy(
                        replayError = null,
                        replayDownload = ReplayDownloadState.Idle,
                        replayResume = ReplayResumeState.None,
                        replayRedownload = false,
                    )
                }
                currentReplayTaskId?.let { taskId ->
                    viewModelScope.launch {
                        try {
                            replayDownloads.discard(taskId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w(TAG, "Could not discard replay download $taskId", error)
                        }
                    }
                }
            }
        }
    }

    /** 界面消费一次视频选择请求，避免旋转重建后重复启动系统选择器。 */
    fun takeVideoPick(expected: VideoPick): Boolean {
        val before = state.getAndUpdate { current ->
            if (current.videoPick == expected) current.copy(videoPick = null) else current
        }
        if (before.videoPick != expected) return false
        // 选择器可能跨过配置重建。保留发起时的意图和原片身份，不能按返回时的可用性重新推断。
        savedState[KEY_VIDEO_PICK] = arrayListOf(
            expected.name, before.projectId.orEmpty(), videoSourceId.orEmpty(), before.video?.fingerprint.orEmpty(),
        )
        return true
    }

    fun finishVideoPick(uri: String?) {
        if (uri == null) {
            savedState.remove<ArrayList<String>>(KEY_VIDEO_PICK)
        } else if (savedState.contains(KEY_VIDEO_PICK)) {
            onEvent(EditorUiEvent.VideoPicked(uri))
        }
    }

    /** 界面消费一次原片关联结果提示。 */
    fun takeVideoNotice(): String? =
        state.getAndUpdate { current -> current.copy(videoNotice = null) }.videoNotice

    // ---- 统一片段集合（手动片段与 AI 高光共用） ----

    private fun launchClipOperation(
        requestId: String,
        fallbackClipId: String? = null,
        trackSave: Boolean = false,
        operation: suspend (base: EditorUiState, projectId: String) -> Unit,
    ) {
        val current = state.value
        val projectId = current.projectId
        if (!current.ready || projectId.isNullOrBlank() || draftId != projectId) {
            publishClipFailure(
                projectId = projectId ?: state.value.projectId,
                requestId = requestId,
                clipId = fallbackClipId,
                message = "当前项目尚未就绪，无法修改片段",
            )
            return
        }
        val pendingSave = trackSave && requestId.isNotBlank()
        if (pendingSave) state.update { it.copy(pendingClipSaveRequestId = requestId) }
        val job = viewModelScope.launch {
            clipEditMutex.withLock {
                // 与样式保存串行并先刷新待写样式，保证条件提交读取到最新 revision。
                styleSaveMutex.withLock {
                    try {
                        flushPendingStyleEditsLocked()
                        if (state.value.projectId != projectId || draftId != projectId) return@withLock
                        if (projectEdits == null) {
                            publishClipFailure(projectId, requestId, fallbackClipId, "项目存储不可用，无法保存片段")
                            return@withLock
                        }
                        val base = state.value
                        if (base.projectId != projectId) return@withLock
                        operation(base, projectId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Clip operation failed", error)
                        publishClipFailure(projectId, requestId, fallbackClipId, "保存片段失败，请重试")
                    }
                }
            }
        }
        if (pendingSave) job.invokeOnCompletion {
            state.update { current ->
                if (current.projectId == projectId && current.pendingClipSaveRequestId == requestId) {
                    current.copy(pendingClipSaveRequestId = null)
                } else current
            }
        }
    }

    private suspend fun commitClipMutation(
        base: EditorUiState,
        projectId: String,
        requestId: String,
        clipId: String?,
        successNotice: String?,
        undo: ClipUndo?,
        mutation: ProjectDraftMutation,
        rejection: () -> String? = { null },
    ) {
        val repo = projectEdits ?: run {
            publishClipFailure(projectId, requestId, clipId, "项目存储不可用，无法保存片段")
            return
        }
        when (val result = repo.commit(projectId, base.revision, mutation)) {
            is ProjectEditResult.Applied -> {
                val rejected = rejection()
                if (rejected != null) {
                    publishClipConflict(projectId, requestId, clipId, result.snapshot, rejected)
                } else {
                    publishClipApplied(projectId, requestId, clipId, result.snapshot, successNotice, undo)
                }
            }
            is ProjectEditResult.Conflict -> {
                publishClipConflict(projectId, requestId, clipId, result.latest, rejection())
            }
            ProjectEditResult.Missing -> publishClipFailure(
                projectId, requestId, clipId, "当前项目草稿不存在，无法保存片段",
            )
            is ProjectEditResult.StorageFailure -> {
                Log.w(TAG, "Could not commit clip edit", result.cause)
                publishClipFailure(projectId, requestId, clipId, "保存片段失败，请重试")
            }
        }
    }

    private fun publishClipApplied(
        projectId: String,
        requestId: String,
        clipId: String?,
        snapshot: ProjectDraft,
        successNotice: String?,
        undo: ClipUndo?,
    ) {
        if (state.value.projectId != projectId || draftId != projectId) return
        state.update { cur ->
            cur.copy(
                revision = snapshot.revision,
                clips = snapshot.clips,
                activeClipId = snapshot.activeClipId,
                clipFeedback = ClipFeedback(projectId, notice = successNotice, error = null),
                clipOperationResult = if (requestId.isNotBlank()) {
                    ClipOperationResult(projectId, requestId, clipId, success = true, message = successNotice)
                } else cur.clipOperationResult,
                clipUndo = undo,
            )
        }
    }

    /** 冲突快照可能已换片或移除原片。先使旧校验失效，再按最新绑定异步恢复。 */
    private fun syncVideoBinding(latest: ProjectDraft): Boolean {
        videoSelection = latest.videoSelection
        if (videoSourceId == latest.videoSourceId) return false
        videoBindingGeneration++
        videoSourceId = latest.videoSourceId
        return true
    }

    private fun publishClipConflict(
        projectId: String,
        requestId: String,
        clipId: String?,
        latest: ProjectDraft,
        overrideMessage: String? = null,
    ) {
        if (state.value.projectId != projectId || draftId != projectId) return
        val videoChanged = syncVideoBinding(latest)
        val message = overrideMessage ?: if (videoChanged) {
            "项目原片已变更，请确认最新素材后重试"
        } else "片段已被其他修改更新，请重试当前操作"
        state.update { cur ->
            val video = cur.video.takeUnless { videoChanged }
            cur.copy(
                video = video,
                exportMode = if (videoChanged) exportModeFor(video) else cur.exportMode,
                videoRangeConflict = cur.videoConflict(cur.exportRange, video),
                relink = cur.relink.takeUnless { videoChanged },
                revision = latest.revision,
                clips = latest.clips,
                activeClipId = latest.activeClipId,
                clipFeedback = ClipFeedback(projectId, error = message),
                clipOperationResult = if (requestId.isNotBlank()) {
                    ClipOperationResult(projectId, requestId, clipId, success = false, message = message)
                } else cur.clipOperationResult,
                clipUndo = null,
            ).let { if (videoChanged) it.copy(timelineDensity = it.densityForTimeline()) else it }
        }
        if (videoChanged) latest.videoSourceId?.let { restoreVideo(it, latest) }
    }

    private fun publishClipFailure(
        projectId: String?,
        requestId: String,
        clipId: String?,
        message: String,
    ) {
        val target = projectId ?: return
        if (state.value.projectId != target) return
        state.update { cur ->
            cur.copy(
                clipFeedback = ClipFeedback(target, error = message),
                clipOperationResult = if (requestId.isNotBlank()) {
                    ClipOperationResult(target, requestId, clipId, success = false, message = message)
                } else cur.clipOperationResult,
            )
        }
    }

    /** 新建片段时同时核对提交时的草稿和当前预览。只有两边都没有原片才允许纯弹幕片段。 */
    private fun matchesClipSource(latest: ProjectDraft, video: VideoAsset?): Boolean {
        val current = state.value
        val bound = current.video
        if (current.projectId != latest.id || latest.videoSourceId != video?.id) return false
        if (video == null) return bound == null && current.relink == null
        return bound != null && bound.available && bound.id == video.id && bound.fingerprint == video.fingerprint
    }

    private fun saveClip(event: EditorUiEvent.SaveClip) {
        val input = event.clip
        val submittedBinding = videoBindingGeneration
        launchClipOperation(event.requestId, input.id.takeIf { it.isNotBlank() }, trackSave = true) { base, projectId ->
            // 非空 ID 明确表示编辑既有片段；目标不存在时失败重试，不得静默降级为新的手动片段。
            val isEdit = input.id.isNotBlank()
            val existing = if (isEdit) base.clips.firstOrNull { it.id == input.id } else null
            if (isEdit && existing == null) {
                publishClipFailure(projectId, event.requestId, input.id, "片段不存在，可能已被删除")
                return@launchClipOperation
            }
            val clipId = existing?.id ?: UUID.randomUUID().toString()
            val video = base.video?.takeIf { it.available }
            if (!isEdit && submittedBinding != videoBindingGeneration) {
                publishClipFailure(projectId, event.requestId, null, "项目原片已变更，请确认最新素材后重试")
                return@launchClipOperation
            }
            if (!isEdit && ((base.video != null && !base.video.available) || base.relink != null)) {
                publishClipFailure(projectId, event.requestId, null, "原片不可用，重新关联后才能创建片段")
                return@launchClipOperation
            }
            val rangeLimitUs = ProjectClipRules.rangeDurationUs(base.video, base.playbackDurationUs)
            val check = ProjectClipRules.validateRange(
                startUs = input.range.startUs,
                endUs = input.range.endUs,
                durationUs = rangeLimitUs,
                frameRateFps = base.effectiveFrameRateFps,
            )
            if (!check.valid) {
                publishClipFailure(
                    projectId, event.requestId, clipId,
                    "片段区间无效：${check.error?.message ?: "请调整起止时间"}",
                )
                return@launchClipOperation
            }
            val title = input.title.trim().ifBlank {
                existing?.title?.takeIf { it.isNotBlank() } ?: ProjectClipRules.nextDefaultTitle(base.clips)
            }
            val range = ExportRange(
                startUs = check.startUs,
                endUs = check.endUs,
                keepContext = existing?.range?.keepContext ?: input.range.keepContext,
            )
            val newClip = if (!isEdit) {
                ProjectClipRules.manualClip(
                    id = clipId,
                    title = title,
                    range = range,
                    assetId = video?.id,
                    fingerprint = video?.fingerprint,
                )
            } else null
            var rejection: String? = null
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    val target = latest.clips.firstOrNull { it.id == clipId }
                    return if (!isEdit) {
                        if (!matchesClipSource(latest, video)) {
                            rejection = "项目原片已变更，请确认最新素材后重试"
                            latest
                        } else if (target != null || newClip == null) {
                            rejection = "片段 ID 冲突，请重试"
                            latest
                        } else {
                            latest.copy(clips = latest.clips + newClip, activeClipId = clipId)
                        }
                    } else {
                        if (target == null) {
                            rejection = "片段不存在，可能已被删除"
                            latest
                        } else {
                            latest.copy(
                                clips = latest.clips.map {
                                    if (it.id == clipId) ProjectClipRules.editedClip(it, title, range) else it
                                },
                                activeClipId = clipId,
                            )
                        }
                    }
                }

                override fun canReplayOnConflict(latest: ProjectDraft): Boolean =
                    if (!isEdit) matchesClipSource(latest, video) && latest.clips.none { it.id == clipId }
                    else existing != null && ProjectClipRules.clipUnchanged(latest.clips, existing)
            }
            commitClipMutation(
                base = base,
                projectId = projectId,
                requestId = event.requestId,
                clipId = clipId,
                successNotice = if (!isEdit) "已创建片段「$title」" else "已保存片段「$title」",
                undo = null,
                mutation = mutation,
                rejection = { rejection },
            )
        }
    }

    private fun addAiClip(event: EditorUiEvent.AddAiClip) {
        val import = event.import
        launchClipOperation(event.requestId) { base, projectId ->
            if (import.projectId != null && import.projectId != projectId) {
                publishClipFailure(projectId, event.requestId, null, "AI 高光不属于当前项目，无法加入片段")
                return@launchClipOperation
            }
            val existing = base.clips.firstOrNull { it.recommendationRef == import.recommendationRef }
            if (existing != null) {
                publishClipDuplicate(projectId, event.requestId, existing.id, "该 AI 推荐已在片段列表中")
                return@launchClipOperation
            }
            val video = base.video?.takeIf { it.available }
            if (video == null || import.assetId == null || import.assetId != video.id ||
                import.fingerprint != video.fingerprint
            ) {
                publishClipFailure(projectId, event.requestId, null, "AI 高光与原片不一致或原片不可用，无法加入片段")
                return@launchClipOperation
            }
            val rangeLimitUs = ProjectClipRules.rangeDurationUs(base.video, base.playbackDurationUs)
            val effectiveCheck = ProjectClipRules.validateRange(
                import.effectiveRange.startUs, import.effectiveRange.endUs,
                rangeLimitUs, base.effectiveFrameRateFps,
            )
            val originalCheck = ProjectClipRules.validateRange(
                import.originalRange.startUs, import.originalRange.endUs,
                rangeLimitUs, base.effectiveFrameRateFps,
            )
            if (!effectiveCheck.valid || !originalCheck.valid) {
                publishClipFailure(projectId, event.requestId, null, "AI 高光区间无效或超出当前素材范围，无法加入片段")
                return@launchClipOperation
            }
            val normalizedImport = import.copy(
                effectiveRange = import.effectiveRange.copy(
                    startUs = effectiveCheck.startUs, endUs = effectiveCheck.endUs,
                ),
                originalRange = import.originalRange.copy(
                    startUs = originalCheck.startUs, endUs = originalCheck.endUs,
                ),
            )
            val clipId = UUID.randomUUID().toString()
            var appliedTitle = ProjectClipRules.nextDefaultTitle(base.clips)
            var duplicate: ProjectClip? = null
            var bindingMismatch = false
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    // 同版本提交不会调用 canReplayOnConflict，必须在真正追加时再次校验。
                    if (!matchesClipSource(latest, video)) {
                        bindingMismatch = true
                        return latest
                    }
                    latest.clips.firstOrNull { it.recommendationRef == normalizedImport.recommendationRef }?.let {
                        duplicate = it
                        return latest
                    }
                    // 标题基于最新草稿重新计算，避免冲突重放后与其他新片段重名。
                    appliedTitle = ProjectClipRules.nextDefaultTitle(latest.clips)
                    val newClip = ProjectClipRules.aiClip(clipId, appliedTitle, normalizedImport)
                    return latest.copy(clips = latest.clips + newClip, activeClipId = clipId)
                }

                override fun canReplayOnConflict(latest: ProjectDraft): Boolean =
                    matchesClipSource(latest, video) && latest.clips.none { it.id == clipId }
            }
            val repo = projectEdits ?: run {
                publishClipFailure(projectId, event.requestId, clipId, "项目存储不可用，无法保存片段")
                return@launchClipOperation
            }
            when (val result = repo.commit(projectId, base.revision, mutation)) {
                is ProjectEditResult.Applied -> {
                    // 没有修改的提交也返回 Applied，不能把失效的原片误报为导入成功。
                    if (bindingMismatch) {
                        publishClipConflict(projectId, event.requestId, clipId, result.snapshot, "原片已变更，无法加入该高光")
                        return@launchClipOperation
                    }
                    duplicate?.let { existingClip ->
                        if (state.value.projectId == projectId && draftId == projectId) {
                            state.update { cur ->
                                cur.copy(
                                    revision = result.snapshot.revision,
                                    clips = result.snapshot.clips,
                                    activeClipId = result.snapshot.activeClipId,
                                )
                            }
                        }
                        publishClipDuplicate(projectId, event.requestId, existingClip.id, "该 AI 推荐已在片段列表中")
                    } ?: publishClipApplied(
                        projectId, event.requestId, clipId, result.snapshot,
                        "已加入片段「$appliedTitle」", undo = null,
                    )
                }
                is ProjectEditResult.Conflict ->
                    publishClipConflict(projectId, event.requestId, clipId, result.latest)
                ProjectEditResult.Missing ->
                    publishClipFailure(projectId, event.requestId, clipId, "当前项目草稿不存在，无法保存片段")
                is ProjectEditResult.StorageFailure -> {
                    Log.w(TAG, "Could not add AI clip", result.cause)
                    publishClipFailure(projectId, event.requestId, clipId, "保存片段失败，请重试")
                }
            }
        }
    }

    private fun publishClipDuplicate(
        projectId: String,
        requestId: String,
        existingClipId: String,
        message: String,
    ) {
        if (state.value.projectId != projectId || draftId != projectId) return
        state.update { cur ->
            cur.copy(
                clipFeedback = ClipFeedback(projectId, notice = message, error = null),
                clipOperationResult = if (requestId.isNotBlank()) {
                    ClipOperationResult(
                        projectId, requestId, existingClipId,
                        success = false, message = message, duplicateClipId = existingClipId,
                    )
                } else cur.clipOperationResult,
            )
        }
    }

    private fun moveClip(event: EditorUiEvent.MoveClip) {
        launchClipOperation(event.requestId, event.clipId) { base, projectId ->
            if (base.clips.none { it.id == event.clipId }) {
                publishClipFailure(projectId, event.requestId, event.clipId, "片段不存在，可能已被删除")
                return@launchClipOperation
            }
            if (event.anchorClipId != null && base.clips.none { it.id == event.anchorClipId }) {
                publishClipFailure(projectId, event.requestId, event.clipId, "目标片段不存在，无法调整顺序")
                return@launchClipOperation
            }
            val movedPreview = ProjectClipRules.moveClip(base.clips, event.clipId, event.anchorClipId, event.placeAfter)
            if (movedPreview == base.clips) return@launchClipOperation
            var missing: String? = null
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    val moved = ProjectClipRules.moveClip(latest.clips, event.clipId, event.anchorClipId, event.placeAfter)
                    if (moved == latest.clips) {
                        missing = "片段不存在，可能已被删除"
                        return latest
                    }
                    return latest.copy(clips = moved)
                }
            }
            commitClipMutation(
                base, projectId, event.requestId, event.clipId,
                successNotice = "已调整片段顺序", undo = null,
                mutation = mutation, rejection = { missing },
            )
        }
    }

    private fun removeClip(event: EditorUiEvent.RemoveClip) {
        launchClipOperation(event.requestId, event.clipId) { base, projectId ->
            val index = base.clips.indexOfFirst { it.id == event.clipId }
            if (index < 0) {
                publishClipFailure(projectId, event.requestId, event.clipId, "片段不存在，可能已被删除")
                return@launchClipOperation
            }
            val removed = base.clips[index]
            var missing = false
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    val targetIndex = latest.clips.indexOfFirst { it.id == event.clipId }
                    if (targetIndex < 0) {
                        missing = true
                        return latest
                    }
                    return latest.copy(
                        clips = latest.clips.filterNot { it.id == event.clipId },
                        activeClipId = if (latest.activeClipId == event.clipId) null else latest.activeClipId,
                    )
                }
            }
            commitClipMutation(
                base, projectId, event.requestId, event.clipId,
                successNotice = "已删除片段「${removed.title}」",
                undo = ClipUndo(projectId, removed, index),
                mutation = mutation,
                rejection = { if (missing) "片段不存在，可能已被删除" else null },
            )
        }
    }

    private fun undoRemoveClip() {
        val undo = state.value.clipUndo ?: return
        val projectId = state.value.projectId ?: return
        if (undo.projectId != projectId) return
        launchClipOperation("", undo.clip.id) { base, currentProject ->
            if (base.clips.any { it.id == undo.clip.id }) {
                publishClipDuplicate(currentProject, "", undo.clip.id, "片段已存在，无需撤销")
                return@launchClipOperation
            }
            var collision = false
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    if (latest.clips.any { it.id == undo.clip.id }) {
                        collision = true
                        return latest
                    }
                    val targetIndex = undo.index.coerceIn(0, latest.clips.size)
                    val inserted = latest.clips.toMutableList().apply { add(targetIndex, undo.clip) }
                    return latest.copy(
                        clips = inserted,
                        activeClipId = latest.activeClipId ?: undo.clip.id,
                    )
                }

                override fun canReplayOnConflict(latest: ProjectDraft): Boolean =
                    latest.clips.none { it.id == undo.clip.id }
            }
            commitClipMutation(
                base, currentProject, "", undo.clip.id,
                successNotice = "已恢复片段「${undo.clip.title}」",
                undo = null,
                mutation = mutation,
                rejection = { if (collision) "片段已存在，无法撤销" else null },
            )
        }
    }

    private fun setClipSelected(event: EditorUiEvent.SetClipSelected) {
        launchClipOperation("", event.clipId) { base, projectId ->
            val target = base.clips.firstOrNull { it.id == event.clipId } ?: run {
                publishClipFailure(projectId, "", event.clipId, "片段不存在，可能已被删除")
                return@launchClipOperation
            }
            var missing = false
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    if (latest.clips.none { it.id == event.clipId }) {
                        missing = true
                        return latest
                    }
                    return latest.copy(clips = ProjectClipRules.withSelection(latest.clips, event.clipId, event.selected))
                }

                override fun canReplayOnConflict(latest: ProjectDraft): Boolean =
                    ProjectClipRules.clipUnchanged(latest.clips, target)
            }
            commitClipMutation(
                base, projectId, "", event.clipId,
                successNotice = null, undo = base.clipUndo,
                mutation = mutation,
                rejection = { if (missing) "片段不存在，可能已被删除" else null },
            )
        }
    }

    private fun selectAllClips() {
        launchClipOperation("") { base, projectId ->
            if (base.clips.all { it.selected }) return@launchClipOperation
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft =
                    latest.copy(clips = ProjectClipRules.selectAll(latest.clips))
                override fun canReplayOnConflict(latest: ProjectDraft): Boolean = true
            }
            commitClipMutation(
                base, projectId, "", null,
                successNotice = null, undo = base.clipUndo, mutation = mutation,
            )
        }
    }

    private fun clearClipSelection() {
        launchClipOperation("") { base, projectId ->
            if (base.clips.none { it.selected }) return@launchClipOperation
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft =
                    latest.copy(clips = ProjectClipRules.clearSelection(latest.clips))
                override fun canReplayOnConflict(latest: ProjectDraft): Boolean = true
            }
            commitClipMutation(
                base, projectId, "", null,
                successNotice = null, undo = base.clipUndo, mutation = mutation,
            )
        }
    }

    private fun restoreRecommendation(event: EditorUiEvent.RestoreRecommendation) {
        launchClipOperation(event.requestId, event.clipId) { base, projectId ->
            val target = base.clips.firstOrNull { it.id == event.clipId } ?: run {
                publishClipFailure(projectId, event.requestId, event.clipId, "片段不存在，可能已被删除")
                return@launchClipOperation
            }
            if (!target.isAiHighlight) {
                publishClipFailure(projectId, event.requestId, event.clipId, "手动片段没有可恢复的 AI 推荐范围")
                return@launchClipOperation
            }
            if (target.originalRange == null) {
                publishClipFailure(projectId, event.requestId, event.clipId, "该片段没有保存 AI 原始推荐范围")
                return@launchClipOperation
            }
            val restoreLimitUs = ProjectClipRules.rangeDurationUs(base.video, base.playbackDurationUs)
            val restoredPreview = ProjectClipRules.restoredRecommendation(
                target, restoreLimitUs, base.effectiveFrameRateFps,
            )
            if (restoredPreview == null) {
                publishClipFailure(projectId, event.requestId, event.clipId, "原始推荐区间超出当前素材范围，暂无法恢复")
                return@launchClipOperation
            }
            if (restoredPreview.range == target.range) {
                if (state.value.projectId == projectId) {
                    state.update { cur ->
                        cur.copy(
                            clipFeedback = ClipFeedback(projectId, notice = "当前已是 AI 推荐区间"),
                            clipOperationResult = if (event.requestId.isNotBlank()) {
                                ClipOperationResult(
                                    projectId, event.requestId, event.clipId,
                                    success = true, message = "当前已是 AI 推荐区间",
                                )
                            } else cur.clipOperationResult,
                        )
                    }
                }
                return@launchClipOperation
            }
            var invalid = false
            val mutation = object : ProjectDraftMutation {
                override fun apply(latest: ProjectDraft): ProjectDraft {
                    val current = latest.clips.firstOrNull { it.id == event.clipId } ?: run {
                        invalid = true
                        return latest
                    }
                    val restored = ProjectClipRules.restoredRecommendation(
                        current, restoreLimitUs, base.effectiveFrameRateFps,
                    ) ?: run {
                        invalid = true
                        return latest
                    }
                    return latest.copy(
                        clips = latest.clips.map { if (it.id == event.clipId) restored else it },
                        activeClipId = event.clipId,
                    )
                }

                override fun canReplayOnConflict(latest: ProjectDraft): Boolean =
                    ProjectClipRules.clipUnchanged(latest.clips, target)
            }
            commitClipMutation(
                base, projectId, event.requestId, event.clipId,
                successNotice = "已恢复 AI 推荐区间", undo = null,
                mutation = mutation,
                rejection = { if (invalid) "原始推荐区间无效或超出当前素材范围，暂无法恢复" else null },
            )
        }
    }

    private fun EditorUiState.videoSourceIdOrNull(): String? = videoSourceId

    private fun panelKey(id: String) = "editor_panel_$id"
    private fun offsetKey(id: String) = "editor_offset_input_$id"
    private fun durationKey(id: String) = "editor_duration_input_$id"

    private fun savedPanel(id: String): Panel =
        Panel.restore(savedState.get<String>(panelKey(id)))

    private fun savedCanvasTab(id: String?): CanvasTab =
        if (id != null && savedState.get<String>(panelKey(id)) == "Ratio") CanvasTab.Ratio else CanvasTab.Background

    private fun persistPanel(id: String, panel: Panel) {
        savedState[panelKey(id)] = panel.name
    }

    /** 重置/模板等明确替换时间参数后清理旧输入缓存，避免重开或重建时旧文本与错误状态回流。 */
    private fun clearTransientTimingInputs(id: String?) {
        val projectId = id ?: return
        savedState.remove<String>(offsetKey(projectId))
        savedState.remove<String>(durationKey(projectId))
    }

    /** 恢复该项目未提交的时间输入；A 的临时输入不会污染 B，返回 A 时仍保留。 */
    private fun restoreTransientInputs(base: EditorUiState, id: String): EditorUiState {
        if (id.isBlank()) return base
        val offset = savedState.get<String>(offsetKey(id))
        val duration = savedState.get<String>(durationKey(id))
        if (offset == null && duration == null) return base
        val offsetInput = offset ?: base.offsetInput
        val durationInput = duration ?: base.durationInput
        val offsetMs = parseSeconds(offsetInput, allowNegative = true)
        val durationMs = if (durationInput.isBlank()) 0 else parseSeconds(durationInput)?.takeIf { it in 1..PrepareExportUseCase.MAX_DURATION_MS }
        return base.copy(
            offsetInput = offsetInput,
            offsetError = offsetMs == null,
            durationInput = durationInput,
            durationError = durationMs == null,
        )
    }

    private fun relinkUi(
        draft: ProjectDraft? = null,
        asset: VideoAsset? = state.value.video,
        error: String? = null,
    ): EditorRelinkUi {
        val current = state.value
        val metadata = asset?.metadata
        val clips = draft?.clips ?: current.clips
        return EditorRelinkUi(
            videoName = metadata?.displayName?.takeIf(String::isNotBlank)
                ?: draft?.imported?.name?.takeIf(String::isNotBlank)
                ?: current.sourceName.takeIf(String::isNotBlank)
                ?: "原视频",
            durationMs = metadata?.durationUs?.div(1_000)?.takeIf { it > 0 },
            widthPx = metadata?.displayWidth?.takeIf { it > 0 },
            heightPx = metadata?.displayHeight?.takeIf { it > 0 },
            clipCount = clips.size,
            error = error,
            busy = current.videoLoading,
        )
    }

    private fun restoreRelinkPromptIfNeeded(draft: ProjectDraft, asset: VideoAsset?) {
        if (draft.videoSourceId != null && (asset == null || !asset.available)) {
            state.update { it.copy(relink = relinkUi(draft, asset)) }
        }
    }

    private fun restoreVideo(id: String, draft: ProjectDraft) {
        val project = draftId
        val generation = videoBindingGeneration
        fun stillOwnsBinding() = draftId == project && videoSourceId == id &&
            videoBindingGeneration == generation
        verifyingVideoGeneration = generation
        viewModelScope.launch {
            try {
                val asset = videos.verify(id)
                // 校验挂起期间发生替换/移除或切换项目时，旧校验结果不得覆盖最新选择。
                if (!stillOwnsBinding()) return@launch
                state.update {
                    val updated = it.copy(
                        video = asset,
                        exportMode = exportModeFor(asset),
                        videoRangeConflict = it.videoConflict(it.exportRange, asset),
                        relink = if (asset == null || !asset.available) relinkUi(draft, asset) else null,
                    )
                    trials.refreshVideoPreview(updated.copy(timelineDensity = updated.densityForTimeline()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not refresh the video asset", error)
                if (stillOwnsBinding()) {
                    state.update {
                        it.copy(
                            videoError = "无法验证视频素材，请重新授权",
                            relink = relinkUi(draft, it.video, error = "无法验证视频素材，请重新选择原片"),
                        )
                    }
                }
            } finally {
                if (verifyingVideoGeneration == generation) verifyingVideoGeneration = null
            }
        }
    }

    private fun createVideoProject(uri: String) {
        if (!state.value.canImport || state.value.videoLoading) return
        state.update { it.copy(loading = true, importProgress = ImportProgress.Reading(), importError = null) }
        importWork = viewModelScope.launch {
            try {
                val asset = videos.import(uri) { }
                val name = asset.metadata.displayName.ifBlank { "本地视频" }
                val imported = ImportedComments(name, LrcDocument(emptyList(), emptyList()), "")
                val baseline = readProjectDefaults() ?: VideoStyle()
                val style = baseline.copy(durationMs = 0)
                val id = UUID.randomUUID().toString()
                val source = CommentSource.VideoProject(id)
                ensureActive()
                state.update { it.copy(committingImport = true) }
                withContext(NonCancellable) {
                    drafts.replace(ProjectDraft(id, imported, style, source = source, baseline = baseline, videoSourceId = asset.id,
                        videoSelection = VideoSelection.ManualPick,
                        frameRateFps = ProjectFrameRate.DEFAULT_FPS, frameRateFieldState = FrameRateFieldState.Parsed))
                    clearPendingExport()
                    resetSettingsWrites()
                    projectBaseline = baseline
                    activeSource = source
                    draftId = id
                    videoSourceId = asset.id
                    videoSelection = VideoSelection.ManualPick
                    videoBindingGeneration++
                    savedPositionUs = null
                    manualExportMode = null
                    state.update {
                        EditorUiState(
                            ready = true, projectId = id, video = asset, document = imported.document,
                            sourceName = name, currentSource = source, importRevision = it.importRevision + 1,
                            output = it.output, recentImports = it.recentImports, export = it.export,
                            frameRateFps = ProjectFrameRate.DEFAULT_FPS,
                            revision = 0L, clips = emptyList(), activeClipId = null,
                            relink = null, videoNotice = null, pendingPanel = null,
                        ).withStyleFields(style)
                    }
                    previewPreselection()
                    syncReplayTask(null)
                    computeTimeline(imported.document)
                    val entries = recent.remember(RecentImport(name, source, projectId = id), System.currentTimeMillis())
                    state.update { it.copy(recentImports = entries) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.update { it.copy(importError = error.localizedMessage ?: "无法导入视频") }
            } finally {
                state.update { it.copy(loading = false, committingImport = false, importProgress = null) }
            }
        }
    }

    private fun importVideo(uri: String) {
        val current = state.value
        if (current.videoLoading) return
        val ownerDraft = draftId
        val ownerProject = current.projectId
        val existing = current.video
        val pending = savedState.remove<ArrayList<String>>(KEY_VIDEO_PICK)
        if (pending != null && (pending.getOrNull(1) != ownerProject.orEmpty() ||
                pending.getOrNull(2) != videoSourceId.orEmpty() || pending.getOrNull(3) != existing?.fingerprint.orEmpty())
        ) return
        val mode = pending?.firstOrNull()?.let(VideoPick::valueOf) ?: current.videoPick ?: when {
            existing == null -> VideoPick.Import
            existing.access is VideoAssetAccess.Unavailable -> VideoPick.Reauthorize
            current.relink != null -> VideoPick.Reauthorize
            else -> VideoPick.Replace
        }
        state.update {
            it.copy(
                videoPick = null, videoLoading = true,
                videoProgress = ImportVideoProgress.Inspecting,
                videoError = null,
                relink = if (mode == VideoPick.Reauthorize) it.relink?.copy(busy = true, error = null) else it.relink,
            )
        }
        videoWork = viewModelScope.launch {
            val isOwner = { draftId == ownerDraft && state.value.projectId == ownerProject }
            val progress: (ImportVideoProgress) -> Unit = { value ->
                if (isOwner()) state.update { it.copy(videoProgress = value) }
            }
            try {
                val asset = when (mode) {
                    VideoPick.Import, VideoPick.Replace -> videos.import(uri, progress)
                    VideoPick.Reauthorize -> {
                        val target = checkNotNull(existing) { "缺少待恢复关联的视频引用" }
                        videos.relink(target.id, uri, target.fingerprint, progress)
                    }
                }
                // 切换项目后返回的旧导入结果不得回写到当前项目。
                if (!isOwner()) return@launch
                val selection = when (mode) {
                    VideoPick.Import -> VideoSelection.ManualPick
                    VideoPick.Replace, VideoPick.Reauthorize -> VideoSelection.ManualReplace
                }
                saveVideoBinding(asset.id, selection)
                state.update {
                    val withVideo = it.copy(
                        video = asset,
                        exportMode = exportModeFor(asset),
                        videoLoading = false,
                        videoProgress = null,
                        videoRangeConflict = it.videoConflict(it.exportRange, asset),
                        relink = null,
                        videoError = null,
                        videoNotice = if (mode == VideoPick.Reauthorize) "原片匹配，已恢复关联" else it.videoNotice,
                    )
                    trials.refreshVideoPreview(withVideo.copy(timelineDensity = withVideo.densityForTimeline()))
                }
            } catch (cancelled: CancellationException) {
                if (isOwner()) {
                    state.update {
                        it.copy(
                            videoLoading = false,
                            videoProgress = null,
                            relink = it.relink?.copy(busy = false),
                        )
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not import the selected video", error)
                if (!isOwner()) return@launch
                val message = when (error) {
                    is VideoRelinkMismatchException -> error.message ?: "原片指纹不匹配，请选择原视频"
                    else -> error.localizedMessage ?: "无法导入该视频，请重新选择"
                }
                state.update {
                    it.copy(
                        videoLoading = false,
                        videoProgress = null,
                        videoError = message,
                        relink = it.relink?.copy(busy = false, error = message),
                    )
                }
            }
        }
    }

    private fun removeVideo() {
        if (state.value.video == null || state.value.document?.comments.isNullOrEmpty()) return
        saveVideoBinding(null, VideoSelection.Removed)
        state.update {
            val updated = it.copy(
                video = null,
                exportMode = ExportMode.PureDanmu,
                videoProgress = null,
                videoError = null,
                videoRangeConflict = false,
                relink = null,
                videoNotice = null,
                replaySource = null,
                replayDownload = ReplayDownloadState.Idle,
                replayResume = ReplayResumeState.None,
                replayRedownload = false,
                replayError = null,
                replayResolving = false,
            )
            updated.copy(timelineDensity = updated.densityForTimeline())
        }
        // 解除当前项目引用；已提交的 AI 任务和其他草稿仍可能依赖该素材。
    }

    /** 视频/时长变化后按统一可访问时长重算时间轴密度。 */
    private fun EditorUiState.densityForTimeline(): List<Int> =
        if (timeline.isEmpty()) emptyList()
        else exportTimelineDensity(timeline, ProjectDurationPolicy.accessibleDurationUs(style, timeline, video))

    /** 分享链接是否为可下载回放；仅本地校验，不触发网络。 */
    private fun replayDownloadable(source: CommentSource?): Boolean =
        source is CommentSource.Link && replayDownloads.downloadable(source.address)

    /** debug 构建下允许自动化测试用本地 HTTP 夹具直接注入 LRC，正式用户入口不提供该能力。 */
    private fun localTestAddress(address: String): Boolean {
        if (!debugBuild) return false
        val host = runCatching { URI(address.trim()).host }.getOrNull() ?: return false
        return host == "127.0.0.1" || host == "localhost"
    }

    /**
     * 导入时 best-effort 解析回放信息：成功则持久化到草稿，失败不阻断 LRC 导入（回退纯弹幕/现场解析）。
     * 只重新抛出 [CancellationException]，其余异常静默降级为 null。
     */
    private suspend fun resolveReplayForSource(source: CommentSource?): ReplayMediaSource? {
        if (source !is CommentSource.Link) return null
        if (!replayDownloads.downloadable(source.address)) return null
        return try {
            replayDownloads.resolve(source.address)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not resolve replay during import", error)
            null
        }
    }

    private val ReplayDownloadState.taskIdOrNull: String?
        get() = when (this) {
            ReplayDownloadState.Idle -> null
            is ReplayDownloadState.Working -> id
            is ReplayDownloadState.Saved -> id
            is ReplayDownloadState.Failed -> id
            is ReplayDownloadState.Cancelled -> id
            is ReplayDownloadState.Interrupted -> id
        }

    /** 把当前项目的回放任务绑定到全局下载状态，避免其他项目的任务串台到本页。 */
    private fun syncReplayTask(source: CommentSource?) {
        currentReplayTaskId = (source as? CommentSource.Link)?.let { replayDownloads.taskId(it.address) }
        applyReplayDownload()
    }

    private fun applyReplayDownload() {
        val taskId = currentReplayTaskId
        val visible = lastReplayDownload.takeIf { taskId != null && it.taskIdOrNull == taskId }
            ?: ReplayDownloadState.Idle
        val previousResume = state.value.replayResume
        val resumeState = when {
            visible is ReplayDownloadState.Interrupted ->
                if (previousResume is ReplayResumeState.Checking ||
                    previousResume is ReplayResumeState.Available ||
                    previousResume is ReplayResumeState.NeedsReparse
                ) {
                    previousResume
                } else {
                    ReplayResumeState.Checking
                }
            else -> ReplayResumeState.None
        }
        if (visible !is ReplayDownloadState.Interrupted) replayResumeGeneration++
        if (visible !is ReplayDownloadState.Working) {
            replayCancelRequests.clear()
        } else {
            replayCancelRequests.removeAll { it != visible.id }
        }
        state.update { it.copy(replayDownload = visible, replayResume = resumeState) }
        if (visible is ReplayDownloadState.Interrupted && resumeState == ReplayResumeState.Checking) {
            checkReplayResumable(visible)
        }
    }

    private fun checkReplayResumable(interrupted: ReplayDownloadState.Interrupted) {
        val generation = ++replayResumeGeneration
        val current = state.value
        val expectedLiveId = (current.currentSource as? CommentSource.Link)?.let { SharedLink.liveIdInUrl(it.address) }
        viewModelScope.launch {
            val check = try {
                replayDownloads.checkResumable(interrupted.id, expectedLiveId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not check replay resume state", error)
                ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, error.localizedMessage)
            }
            if (generation != replayResumeGeneration) return@launch
            if (state.value.replayDownload != interrupted) return@launch
            state.update {
                it.copy(
                    replayResume = if (check.resumable) {
                        ReplayResumeState.Available
                    } else {
                        ReplayResumeState.NeedsReparse(check.reason)
                    },
                )
            }
        }
    }

    /**
     * 项目恢复/切换回已绑定同一回放的项目时，如果共享下载任务已经完成，
     * 补一次自动关联（仍遵守手动选择与主动移除保护）。
     */
    private fun maybeAdoptSavedReplay() {
        if (videoSelection != VideoSelection.Automatic) return
        val saved = lastReplayDownload as? ReplayDownloadState.Saved
        if (saved != null && saved.id == currentReplayTaskId) {
            adoptDownloadedReplay(saved.assetId)
            return
        }
        // 共享任务只记录最后一场下载。返回空底片项目时按来源找回已完成的回放。
        if (videoSourceId != null) return
        val project = draftId ?: return
        val link = activeSource as? CommentSource.Link ?: return
        val generation = videoBindingGeneration
        viewModelScope.launch {
            val asset = reusableReplayAsset(link) ?: return@launch
            if (draftId == project && activeSource == link && videoBindingGeneration == generation &&
                videoSourceId == null && videoSelection == VideoSelection.Automatic
            ) {
                attachReplayAsset(asset)
            }
        }
    }

    private fun resolveReplayVideo() {
        val current = state.value
        if (current.replayResolving || current.replayDownload is ReplayDownloadState.Working) return
        val link = current.currentSource as? CommentSource.Link ?: return
        val redownload = current.replayRedownload
        // 显式重新下载承诺不自动替换当前已选素材；手动选择/主动移除同样受保护，不静默改绑。
        val protectedSelection = videoSelection != VideoSelection.Automatic
        state.update { it.copy(replayResolving = true, replayError = null, replaySource = null) }
        viewModelScope.launch {
            try {
                val reusable = reusableReplayAsset(link)
                if (state.value.projectId != current.projectId) return@launch
                if (current.video?.id != state.value.video?.id) {
                    state.update { it.copy(replayResolving = false) }
                    return@launch
                }
                if (reusable != null && !redownload && !protectedSelection) {
                    state.update { it.copy(replayResolving = false, replaySource = null, replayError = null) }
                    attachReplayAsset(reusable)
                    return@launch
                }
                val media = replayDownloads.resolve(link.address)
                if (state.value.projectId == current.projectId) {
                    state.update { it.copy(replayResolving = false, replaySource = media) }
                }
            } catch (cancelled: CancellationException) {
                if (state.value.projectId == current.projectId) state.update { it.copy(replayResolving = false) }
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not resolve the replay link", error)
                if (state.value.projectId != current.projectId) return@launch
                state.update {
                    it.copy(
                        replayResolving = false,
                        replayRedownload = false,
                        replayError = error.localizedMessage ?: "无法解析该回放链接，请重试",
                    )
                }
            }
        }
    }

    /** 按回放来源复用已下载且文件有效的本地素材，避免同一场回放被编辑与 AI 分析重复下载。 */
    private suspend fun reusableReplayAsset(source: CommentSource?): VideoAsset? {
        val link = source as? CommentSource.Link ?: return null
        val assetId = try {
            replayDownloads.reusableAssetId(link.address)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not check reusable replay asset", error)
            null
        } ?: return null
        return try {
            videos.verify(assetId)?.takeIf { it.available }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not verify reusable replay asset", error)
            null
        }
    }

    private fun attachReplayAsset(asset: VideoAsset) {
        saveVideoBinding(asset.id, VideoSelection.Automatic)
        state.update {
            val updated = it.copy(
                video = asset,
                exportMode = exportModeFor(asset),
                videoRangeConflict = it.videoConflict(it.exportRange, asset),
                replaySource = null,
                replayRedownload = false,
                replayResolving = false,
                replayError = null,
                relink = null,
                videoError = null,
            )
            trials.refreshVideoPreview(updated.copy(timelineDensity = updated.densityForTimeline()))
        }
    }

    private fun confirmReplayDownload() {
        val media = state.value.replaySource ?: return
        submitReplayDownload(media)
    }

    /**
     * 中断后继续下载：点击时再次按权威记录与分片复核；仅确实可续传才提交原任务。
     * 不可续传时明确切换为“重新解析”，不把重新下载描述为断点续传。
     */
    private fun resumeReplayDownload() {
        val current = state.value
        val interrupted = current.replayDownload as? ReplayDownloadState.Interrupted ?: return
        if (!interrupted.resumable || current.replayResume != ReplayResumeState.Available) {
            state.update { it.copy(replayResume = ReplayResumeState.NeedsReparse("not_verified")) }
            return
        }
        val source = current.replayInfo
        if (source == null) {
            resolveReplayVideo()
            return
        }
        val generation = ++replayResumeGeneration
        val expectedLiveId = (current.currentSource as? CommentSource.Link)?.let { SharedLink.liveIdInUrl(it.address) }
        state.update { it.copy(replayResume = ReplayResumeState.Checking) }
        viewModelScope.launch {
            val check = try {
                replayDownloads.checkResumable(interrupted.id, expectedLiveId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not recheck replay resume state", error)
                ReplayResumeCheck(ReplayResumeStatus.NeedsReparse, error.localizedMessage)
            }
            if (generation != replayResumeGeneration || state.value.replayDownload != interrupted) return@launch
            if (!check.resumable) {
                state.update { it.copy(replayResume = ReplayResumeState.NeedsReparse(check.reason)) }
                return@launch
            }
            state.update { it.copy(replayResume = ReplayResumeState.Available) }
            submitReplayDownload(source)
        }
    }

    /**
     * 用户显式重新解析并下载：保留 journal 与已确认分片，按当前播放列表逐片复核；
     * 仅重新下载来源身份/完整性不再匹配的分片，不自动替换底片或覆盖有效成片。
     */
    private fun startReplayRedownload() {
        val current = state.value
        if (current.currentSource !is CommentSource.Link) return
        if (current.replayResolving || current.replayDownload is ReplayDownloadState.Working) return
        replayResumeGeneration++
        state.update {
            it.copy(
                replayRedownload = true,
                replayResume = ReplayResumeState.None,
                replayError = null,
                replaySource = null,
            )
        }
        lastReplayDownload = ReplayDownloadState.Idle
        applyReplayDownload()
        resolveReplayVideo()
    }

    private fun submitReplayDownload(source: ReplayMediaSource) {
        val current = state.value
        if (current.replayDownload is ReplayDownloadState.Working) return
        val redownload = current.replayRedownload
        val bindingGeneration = videoBindingGeneration
        state.update { it.copy(replaySource = null, replayRedownload = false, replayError = null) }
        viewModelScope.launch {
            if (redownload) {
                // 仅重置本地可见状态，不删除旧分片与 journal；由协调器按当前播放列表逐片复核复用/重下。
                lastReplayDownload = ReplayDownloadState.Idle
                applyReplayDownload()
            }
            try {
                // 显式“重新下载”允许在旧分片不可续传时继续；普通提交仍执行严格续传复核。
                if (redownload) replayDownloads.redownload(source) else replayDownloads.submit(source)
                // 普通下载确认文案承诺“将自动作为当前合成底片”：仅在提交已被接受且期间未改选素材时解除手动保护。
                // 显式重新下载文案承诺“不会自动替换当前项目已选择的素材”，因此绝不清除手动保护。
                if (!redownload && videoBindingGeneration == bindingGeneration &&
                    videoSelection != VideoSelection.Automatic
                ) {
                    saveVideoBinding(videoSourceId, VideoSelection.Automatic)
                }
                // 提交被合并时状态流不会重复发射，主动同步一次共享结果（含已由另一入口完成的情况）。
                val latest = replayDownloads.state.value
                if (latest.taskIdOrNull == currentReplayTaskId) {
                    lastReplayDownload = latest
                    applyReplayDownload()
                    if (latest is ReplayDownloadState.Saved) {
                        adoptDownloadedReplay(latest.assetId)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not submit the replay download", error)
                state.update {
                    val stillInterrupted = it.replayDownload is ReplayDownloadState.Interrupted
                    it.copy(
                        replayError = error.localizedMessage ?: "无法开始下载，请重试",
                        // 实际执行续传前校验失败或文件已变化时，回到需要重新解析/下载的状态。
                        replayResume = if (stillInterrupted) {
                            ReplayResumeState.NeedsReparse(error.localizedMessage)
                        } else {
                            it.replayResume
                        },
                    )
                }
            }
        }
    }

    /** 下载完成后把登记好的素材设为当前底片，复用本地导入的落点。 */
    private fun adoptDownloadedReplay(assetId: String) {
        val project = draftId ?: return
        // 项目已经绑定同一回放素材时无需重复关联与回写，避免无意义 revision 推进。
        if (videoSourceId == assetId) return
        val previousVideo = videoSourceId
        val generation = videoBindingGeneration
        fun canAttach() = draftId == project && videoSourceId == previousVideo &&
            videoSelection == VideoSelection.Automatic &&
            videoBindingGeneration == generation
        if (!canAttach()) return
        viewModelScope.launch {
            try {
                val asset = videos.verify(assetId)
                if (!canAttach()) return@launch
                if (asset == null || !asset.available) {
                    state.update { it.copy(replayError = "下载已完成，但未找到视频素材，请重试") }
                    return@launch
                }
                attachReplayAsset(asset)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not adopt the downloaded replay", error)
                if (canAttach()) {
                    state.update { it.copy(replayError = "无法载入已下载的回放视频，请重试") }
                }
            }
        }
    }

    /** 更换或恢复底片时保持用户手动选择的模式；未选择过或该模式对素材不可用时按素材可用性取默认值。 */
    private fun exportModeFor(video: VideoAsset?): ExportMode =
        manualExportMode?.takeIf { it.allowedFor(video) } ?: ExportMode.defaultFor(video)

    private fun saveExportMode(mode: ExportMode, previousMode: ExportMode?) {
        val id = draftId ?: return
        viewModelScope.launch {
            try {
                drafts.updateExportMode(id, mode)
                state.update { if (it.projectId == id) it.copy(revision = it.revision + 1) else it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not save the export mode", error)
                // 仅对仍属于该项目的界面回滚并提示，避免旧项目的失败信息或状态污染当前项目。
                if (draftId == id && manualExportMode == mode) {
                    manualExportMode = previousMode
                    state.update {
                        if (it.projectId == id) {
                            it.copy(exportMode = exportModeFor(it.video), settingsError = "无法保存导出模式")
                        } else it
                    }
                }
            }
        }
    }

    private fun resetSettingsWrites() {
        frameRateWrites = null
        frameRateSaveError = null
        failedStyleProjectId = null
    }

    private fun settingsSaveError(): String? {
        val styleError = "无法保存样式设置".takeIf { failedStyleProjectId != null }
        return listOfNotNull(styleError, frameRateSaveError).joinToString("，").ifEmpty { null }
    }

    /** 界面立即显示选择，连续写入按顺序执行，末次失败只回退到最近一次已保存的值。 */
    private fun changeProjectFrameRate(frameRateFps: Int) {
        if (frameRateFps !in OutputPresets.FRAME_RATES) return
        val current = state.value
        val id = draftId ?: return
        if (!current.ready || current.frameRateFps == frameRateFps) return
        val writes = frameRateWrites ?: FrameRateWrites(current.frameRateFps, current.frameRateInvalidType)
            .also { frameRateWrites = it }
        writes.pending++
        state.update { it.copy(frameRateFps = frameRateFps, frameRateInvalidType = false) }
        viewModelScope.launch {
            styleSaveMutex.withLock {
                val changed = writes.savedFps != frameRateFps || writes.invalidType
                val saved = try {
                    if (changed) drafts.updateFrameRate(id, frameRateFps)
                    writes.savedFps = frameRateFps
                    writes.invalidType = false
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not save the project frame rate", error)
                    false
                }
                if (frameRateWrites !== writes || draftId != id) return@withLock
                writes.pending--
                val last = writes.pending == 0
                val previousError = settingsSaveError()
                if (last) {
                    frameRateWrites = null
                    frameRateSaveError = if (saved) null else FRAME_RATE_SAVE_ERROR
                }
                state.update {
                    it.copy(
                        revision = if (changed && saved) it.revision + 1 else it.revision,
                        frameRateFps = if (last) writes.savedFps else it.frameRateFps,
                        frameRateInvalidType = if (last) writes.invalidType else it.frameRateInvalidType,
                        settingsError = if (last && (!saved || it.settingsError == previousError)) {
                            settingsSaveError()
                        } else it.settingsError,
                    )
                }
            }
        }
    }

    private fun saveVideoBinding(videoSourceId: String?, selection: VideoSelection) {
        videoBindingGeneration++
        if (this.videoSourceId == videoSourceId && this.videoSelection == selection) return
        this.videoSourceId = videoSourceId
        this.videoSelection = selection
        val id = draftId ?: return
        viewModelScope.launch {
            // 预览可先显示新素材。模板提交须等绑定写入和本次修订同步完成，仍由仓库检查外部冲突。
            styleSaveMutex.withLock {
                try {
                    drafts.updateVideoBinding(id, videoSourceId, selection)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not save the video reference", error)
                    state.update { if (it.projectId == id) it.copy(settingsError = "无法保存视频引用") else it }
                    return@launch
                }
                state.update { if (it.projectId == id) it.copy(revision = it.revision + 1) else it }
            }
            touchRecentProject(id, state.value.style.size.aspectLabel)
        }
    }

    private fun EditorUiState.videoConflict(range: ExportRange, asset: VideoAsset?): Boolean =
        videoRangeConflict(range, asset?.metadata?.durationUs)

    /** 从当前状态固化导出快照；实际规格、模式、项目与设置都在快照中固定。 */
    private fun exportSnapshotOf(state: EditorUiState) = ExportSnapshot(
        projectId = state.projectId,
        spec = state.outputSpec,
        mode = state.effectiveExportMode,
        style = state.style.copy(speech = state.speechTrack.takeIf { state.effectiveExportMode == ExportMode.Composition }),
        exportRange = state.exportRange,
        output = state.output,
        timeline = state.timeline,
        video = state.video,
        sourceName = state.sourceName,
        frameRateAuthorized = state.frameRateAuthorizedForExport,
    )

    /** 快照一致性校验：项目、规格（含分辨率/FPS）、模式、样式、区间、输出设置、时间线与素材均未变化。 */
    private fun isSnapshotCurrent(snapshot: ExportSnapshot): Boolean {
        val current = state.value
        return current.projectId == snapshot.projectId &&
            current.outputSpec == snapshot.spec &&
            current.effectiveFrameRateFps == snapshot.spec.fps &&
            current.effectiveExportMode == snapshot.mode &&
            exportSnapshotOf(current).style == snapshot.style &&
            current.exportRange == snapshot.exportRange &&
            current.output == snapshot.output &&
            current.timeline == snapshot.timeline &&
            current.video == snapshot.video &&
            current.sourceName == snapshot.sourceName &&
            current.frameRateAuthorizedForExport == snapshot.frameRateAuthorized
    }

    private fun clearPendingExport() {
        pendingPermission = null
        pendingProjectExport = null
    }

    private fun failExport(message: String) {
        clearPendingExport()
        state.update {
            it.copy(
                submitting = false,
                awaitingPermission = false,
                permissionToLaunch = null,
                exportError = message,
            )
        }
    }

    private fun failProjectExport(message: String) {
        clearPendingExport()
        state.update {
            it.copy(
                submitting = false,
                awaitingPermission = false,
                permissionToLaunch = null,
                projectExportError = message,
            )
        }
    }

    private fun previewErrorMessage(preview: com.pockt48.lrc_to_cc_video.domain.model.ProjectExportPreview): String {
        val issues = preview.invalidIssues.joinToString("\n") { it.displayText() }
        val blocked = preview.blockedReason.orEmpty()
        return when {
            blocked.isNotBlank() && issues.isNotBlank() -> "$blocked\n$issues"
            blocked.isNotBlank() -> blocked
            issues.isNotBlank() -> issues
            else -> "导出参数无效"
        }
    }

    /** UE-07 统一导出入口：校验当前快照与权限，再按交付方式提交单段或批量队列。 */
    private fun requestProjectExport(event: EditorUiEvent.StartProjectExport) {
        val current = state.value
        if (!current.ready || current.exportInProgress) return
        if (current.projectExport?.items?.any { it.status == com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus.Unknown } == true) {
            failProjectExport("上次导出结果尚未确认，请先重新核对状态")
            return
        }
        if (!current.frameRateAuthorizedForExport) {
            failProjectExport("项目保存的输出帧率无效，请重新选择帧率后再导出")
            return
        }
        if (event.content == ExportContent.Composition && current.captions?.loading == true) {
            failProjectExport("中文字幕仍在加载，请稍后再导出")
            return
        }
        val input = current.projectExportInput()
        val preview = ProjectExportRules.preview(input, ProjectExportChoice(event.content, event.scope, event.delivery))
        if (!preview.canSubmit) {
            failProjectExport(previewErrorMessage(preview))
            return
        }
        if (event.permission != null) {
            pendingProjectExport = PendingProjectExport(event.permission, input, preview.choice)
            state.update {
                it.copy(
                    awaitingPermission = true,
                    permissionToLaunch = event.permission,
                    projectExportError = null,
                    exportError = null,
                )
            }
        } else {
            executeProjectExport(input, preview.choice)
        }
    }

    private fun executeProjectExport(input: ProjectExportInput, choice: ProjectExportChoice) {
        // 同步登记已接受的请求，供界面决定是否进入任务页，并拦住同帧重复提交。
        state.update { it.copy(submitting = true, awaitingPermission = false, projectExportError = null, exportError = null) }
        viewModelScope.launch {
            try {
                val preview = ProjectExportRules.preview(input, choice)
                if (!preview.canSubmit) throw IllegalArgumentException(previewErrorMessage(preview))
                val normalized = preview.choice
                if (normalized.scope == ExportScope.Selected && normalized.delivery == Delivery.Separate && preview.outputCount > 1) {
                    val spec = withContext(cpuDispatcher) {
                        projectExportPlanner.buildBatchSpec(
                            input = input,
                            rawChoice = normalized,
                            batchId = UUID.randomUUID().toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    }
                    projectExports.start(spec)
                    state.update {
                        it.copy(
                            submitting = false,
                            awaitingPermission = false,
                            projectExportVisible = true,
                            projectExportError = null,
                        )
                    }
                } else {
                    val plan = withContext(cpuDispatcher) { projectExportPlanner.buildSinglePlan(input, normalized) }
                    exports.submit(plan)
                    state.update {
                        it.copy(
                            submitting = false,
                            awaitingPermission = false,
                            projectExportVisible = false,
                            export = exports.state.value,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                state.update { it.copy(submitting = false, awaitingPermission = false) }
                throw cancelled
            } catch (invalid: IllegalArgumentException) {
                state.update {
                    it.copy(
                        submitting = false,
                        awaitingPermission = false,
                        projectExportError = invalid.message ?: "导出参数无效",
                    )
                }
            } catch (error: Exception) {
                Log.e(TAG, "Could not submit project export", error)
                state.update {
                    it.copy(
                        submitting = false,
                        awaitingPermission = false,
                        projectExportError = error.localizedMessage ?: "无法启动导出",
                    )
                }
            } finally {
                state.update { it.copy(export = exports.state.value) }
            }
        }
    }

    /** 由快照构建计划。 */
    private suspend fun buildSnapshotPlan(snapshot: ExportSnapshot): ExportPlan = withContext(cpuDispatcher) {
        prepareExport(
            timeline = snapshot.timeline,
            style = snapshot.style,
            range = snapshot.exportRange,
            output = snapshot.output,
            video = snapshot.video,
            mode = snapshot.mode,
            frameRateFps = snapshot.spec.fps,
            frameRateAuthorized = snapshot.frameRateAuthorized,
            allowEmptyTimeline = snapshot.mode == ExportMode.Composition && snapshot.video?.available == true,
        ).copy(projectName = snapshot.sourceName.takeUnless(String::isBlank))
    }

    private fun requestExport(permission: ExportPermission?) {
        val current = state.value
        if (!current.canExport || current.exportInProgress) return
        if (!current.frameRateAuthorizedForExport) {
            state.update { it.copy(exportError = "项目保存的输出帧率无效，请重新选择帧率后再导出") }
            return
        }
        val snapshot = exportSnapshotOf(current)
        if (permission != null) pendingPermission = PendingPermission(permission, snapshot)
        state.update {
            it.copy(
                submitting = permission == null,
                awaitingPermission = permission != null,
                permissionToLaunch = permission,
                exportError = null,
                projectExportError = null,
            )
        }
        if (permission == null) submitSnapshot(snapshot)
    }

    fun takePermissionRequest(permission: ExportPermission): Boolean =
        state.getAndUpdate { current ->
            if (current.permissionToLaunch == permission) current.copy(permissionToLaunch = null) else current
        }.permissionToLaunch == permission

    private fun onPermissionReturned(event: EditorUiEvent.PermissionReturned) {
        if (state.value.permissionToLaunch != null) return
        val pendingNew = pendingProjectExport?.takeIf { it.permission == event.permission }
        if (pendingNew != null) {
            if (event.permission == ExportPermission.Storage && !event.granted) {
                failProjectExport("Android 9 需要存储权限才能保存到相册")
                return
            }
            if (!foreground.canRequestStart()) {
                pendingProjectExport = null
                failProjectExport("请保持幕刻在前台后再开始导出")
                return
            }
            if (state.value.projectExportInput() != pendingNew.input) {
                failProjectExport("项目或导出设置已变更，请重新导出")
                return
            }
            pendingProjectExport = null
            executeProjectExport(pendingNew.input, pendingNew.choice)
            return
        }
        val pending = pendingPermission?.takeIf { it.permission == event.permission } ?: return
        if (event.permission == ExportPermission.Storage && !event.granted) {
            failExport("Android 9 需要存储权限才能保存到相册")
            return
        }
        // 权限对话框返回时应用可能已进入后台：只允许在交互前台实际提交，不把后台/锁屏当成用户取消。
        if (!foreground.canRequestStart()) {
            pendingPermission = null
            failExport("请保持幕刻在前台后再开始导出")
            return
        }
        if (!isSnapshotCurrent(pending.snapshot)) {
            failExport("项目或导出设置已变更，请重新导出")
            return
        }
        pendingPermission = null
        state.update { it.copy(awaitingPermission = false, submitting = true, exportError = null) }
        submitSnapshot(pending.snapshot)
    }

    private fun submitSnapshot(snapshot: ExportSnapshot) {
        viewModelScope.launch {
            try {
                if (!isSnapshotCurrent(snapshot)) {
                    failExport("项目或导出设置已变更，请重新导出")
                    return@launch
                }
                val plan = buildSnapshotPlan(snapshot)
                if (!isSnapshotCurrent(snapshot)) {
                    failExport("项目或导出设置已变更，请重新导出")
                    return@launch
                }
                exports.submit(plan)
            } catch (cancelled: CancellationException) {
                state.update { it.copy(submitting = false) }
                throw cancelled
            } catch (invalid: IllegalArgumentException) {
                state.update { it.copy(submitting = false, exportError = invalid.message ?: "导出参数无效") }
            } catch (error: Exception) {
                Log.e(TAG, "Could not submit export", error)
                failExport(error.localizedMessage ?: "无法启动导出")
            } finally {
                state.update {
                    it.copy(
                        submitting = false,
                        awaitingPermission = false,
                        export = exports.state.value,
                    )
                }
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
            val target = if (recentSource == null) id else current.recentImports.firstOrNull {
                it.source == recentSource
            }?.projectId
            if (target != null && (target != current.projectId || current.sourceName != name)) {
                drafts.rename(target, name)
                state.update { if (it.projectId == target) it.copy(sourceName = name, revision = it.revision + 1) else it }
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
        clearPendingExport()
        val replayTaskId = currentReplayTaskId
        styleSaveJobs.remove(id)?.cancel()
        pendingStyleEdits.remove(id)
        savedState.remove<String>(panelKey(id))
        savedState.remove<String>(offsetKey(id))
        savedState.remove<String>(durationKey(id))
        videoWork?.cancel()
        videoWork = null

        updateProject("无法删除项目，请重试") {
            val style = readProjectDefaults() ?: VideoStyle()
            val source = current.currentSource
            if (source != null) {
                val entries = recent.remove(source)
                state.update { it.copy(recentImports = entries) }
            }
            drafts.delete(id)
            replayTaskId?.let { replayDownloads.discard(it) }
            timelineWork?.cancel()
            draftId = null
            resetSettingsWrites()
            activeSource = null
            videoSourceId = null
            videoSelection = VideoSelection.Automatic
            videoBindingGeneration++
            savedPositionUs = null
            manualExportMode = null
            projectBaseline = style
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
                    settingsError = null,
                    projectActionError = null,
                    clipFeedback = null,
                    clipUndo = null,
                    pendingClipSaveRequestId = null,
                    clipOperationResult = null,
                    awaitingPermission = false,
                    permissionToLaunch = null,
                    submitting = false,
                    video = null,
                    exportMode = ExportMode.PureDanmu,
                    projectId = null,
                    revision = 0L,
                    clips = emptyList(),
                    activeClipId = null,
                    projectExport = null,
                    projectExportVisible = false,
                    projectExportError = null,
                    relink = null,
                    videoNotice = null,
                    panel = Panel.Style,
                    pendingPanel = null,
                    frameRateFps = null,
                    frameRateInvalidType = false,
                    videoProgress = null,
                    videoError = null,
                    videoLoading = false,
                    videoRangeConflict = false,
                    replayDownloadable = false,
                    replayInfo = null,
                    replayResolving = false,
                    replaySource = null,
                    replayDownload = ReplayDownloadState.Idle,
                    replayResume = ReplayResumeState.None,
                    replayRedownload = false,
                    replayError = null,
                )
            }
            syncReplayTask(null)
        }
    }

    private fun deleteRecentProject(source: CommentSource) {
        val current = state.value
        if (!current.canImport || current.currentSource == source || current.recentImports.none { it.source == source }) return
        // 被删除的记录不是当前项目，但它可能挂着同一场回放的下载分片：只有当前项目不用这个任务时才释放。
        val taskId = (source as? CommentSource.Link)?.let { replayDownloads.taskId(it.address) }
            ?.takeIf { it != currentReplayTaskId }
        updateProject("无法删除项目记录，请重试") {
            current.recentImports.firstOrNull { it.source == source }?.projectId?.let { drafts.delete(it) }
            val entries = recent.remove(source)
            state.update { it.copy(recentImports = entries) }
            taskId?.let { replayDownloads.discard(it) }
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

    private fun load(source: CommentSource, preferredProjectId: String? = null) {
        if (!state.value.canImport) return
        state.update {
            it.copy(loading = true, importError = null, linkError = false, exportError = null, projectActionError = null,
                settingsError = null, importProgress = ImportProgress.Reading())
        }
        importWork = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val savedId = preferredProjectId ?: state.value.recentImports.firstOrNull { it.source == source }?.projectId
                if (savedId != null && savedId != draftId) {
                    ensureActive()
                    state.update { it.copy(committingImport = true) }
                    val opened = withContext(NonCancellable) {
                        val saved = drafts.open(savedId) ?: return@withContext false
                        activateDraft(saved)
                        true
                    }
                    if (opened) return@launch
                    state.update { it.copy(committingImport = false) }
                }
                val imported = comments.load(source) { progress ->
                    state.update { it.copy(importProgress = progress) }
                }
                if (imported.document.comments.isEmpty() && state.value.document != null) {
                    state.update { it.copy(importError = "新文件里没有可用的留言，已保留当前素材") }
                    return@launch
                }
                val current = state.value
                val recentEntry = current.recentImports.firstOrNull { it.source == source }
                val newProject = draftId == null || source != activeSource ||
                    (preferredProjectId != null && preferredProjectId != current.projectId)
                if (newProject) {
                    videoWork?.cancel()
                    videoWork = null
                }
                val customName = recentEntry?.customName
                val defaults = if (newProject && imported.document.comments.isNotEmpty()) readProjectDefaults() else null
                val projectStyle = if (newProject) defaults ?: VideoStyle() else current.style
                val projectRange = if (newProject) ExportRange() else current.exportRange
                ensureActive()
                // 共享素材索引：同一回放已有有效下载时直接复用，不重复下载整场回放。
                val reusableAsset = if (newProject) reusableReplayAsset(source) else null
                val replay = if (newProject) resolveReplayForSource(source) else state.value.replayInfo
                // 优先使用真实直播标题，无可用信息时回退「直播回放」；主播与开播时间只用于首页副标题。
                val title = replay?.title?.takeIf(String::isNotBlank)
                val projectName = if (newProject) customName ?: title ?: imported.name else current.sourceName
                state.update { it.copy(committingImport = true) }
                clearPendingExport()
                // 新建项目统一使用 30 FPS（UX-03-04-D02）；同来源重新导入保留当前项目级 FPS。
                var nextProjectId = current.projectId
                var nextFrameRateFps = current.frameRateFps
                var nextFrameRateInvalidType = current.frameRateInvalidType
                val nextRevision = if (newProject) 0L else current.revision + 1
                val nextVideoSourceId = if (newProject) reusableAsset?.id else current.video?.id ?: videoSourceId
                val nextVideoSelection = if (newProject) VideoSelection.Automatic else videoSelection
                var targetPanel = current.panel
                withContext(NonCancellable) {
                    if (imported.document.comments.isNotEmpty()) {
                        flushPendingStyleEdits()
                        val id = if (newProject) {
                            preferredProjectId ?: recentEntry?.projectId ?: UUID.randomUUID().toString()
                        } else {
                            current.projectId ?: draftId ?: UUID.randomUUID().toString()
                        }
                        targetPanel = state.value.pendingPanel ?: if (newProject) savedPanel(id) else current.panel
                        val baseline = if (newProject) defaults ?: VideoStyle() else projectBaseline
                        val projectFrameRate = if (newProject) ProjectFrameRate.DEFAULT_FPS else {
                            current.frameRateFps?.takeIf(ProjectFrameRate::isValid) ?: ProjectFrameRate.DEFAULT_FPS
                        }
                        drafts.replace(ProjectDraft(
                            id, imported.copy(name = projectName), projectStyle, source,
                            baseline, exportRange = projectRange, replay = replay,
                            videoSourceId = nextVideoSourceId,
                            videoSelection = nextVideoSelection,
                            exportMode = if (newProject) null else manualExportMode,
                            previewPositionUs = if (newProject) null else savedPositionUs,
                            frameRateFps = projectFrameRate,
                            frameRateFieldState = FrameRateFieldState.Parsed,
                            clips = if (newProject) emptyList() else current.clips,
                            activeClipId = if (newProject) null else current.activeClipId,
                        ))
                        projectBaseline = baseline
                        resetSettingsWrites()
                        activeSource = source
                        draftId = id
                        videoSourceId = nextVideoSourceId
                        videoSelection = nextVideoSelection
                        if (newProject) {
                            videoBindingGeneration++
                            savedPositionUs = null
                            manualExportMode = null
                        }
                        nextProjectId = id
                        nextFrameRateFps = projectFrameRate
                        nextFrameRateInvalidType = false
                    }
                    state.update {
                        val styled = it.withStyleFields(projectStyle).let { base ->
                            if (newProject) restoreTransientInputs(base, nextProjectId.orEmpty())
                            else base.copy(
                                offsetInput = it.offsetInput,
                                durationInput = it.durationInput,
                                offsetError = it.offsetError,
                                durationError = it.durationError,
                            )
                        }
                        styled.copy(
                            sourceName = projectName,
                            currentSource = source,
                            video = if (newProject) reusableAsset else it.video,
                            // 同来源重新加载保留既有项目 ID、素材与编辑参数，不新建项目副本。
                            exportMode = if (newProject) exportModeFor(reusableAsset) else it.exportMode,
                            videoRangeConflict = if (newProject) {
                                reusableAsset?.let { asset -> it.videoConflict(projectRange, asset) } ?: false
                            } else it.videoRangeConflict,
                            replayDownloadable = replayDownloadable(source),
                            replayInfo = replay,
                            importRevision = if (imported.document.comments.isEmpty()) it.importRevision else it.importRevision + 1,
                            document = imported.document,
                            restoredPositionUs = null,
                            exportRange = projectRange,
                            preparingTimeline = true,
                            committingImport = false,
                            importError = if (imported.document.comments.isEmpty()) "文件里没有可用的留言" else null,
                            projectId = nextProjectId, trial = null, videoPick = null,
                            revision = nextRevision,
                            clips = if (newProject) emptyList() else it.clips,
                            activeClipId = if (newProject) null else it.activeClipId,
                            projectExport = if (newProject) null else it.projectExport,
                            projectExportVisible = if (newProject) false else it.projectExportVisible,
                            projectExportError = null,
                            relink = if (newProject) null else it.relink,
                            videoNotice = null,
                            videoLoading = if (newProject) false else it.videoLoading,
                            videoProgress = if (newProject) null else it.videoProgress,
                            settingsError = if (newProject) null else it.settingsError,
                            videoError = if (newProject) null else it.videoError,
                            replayError = if (newProject) null else it.replayError,
                            replaySource = if (newProject) null else it.replaySource,
                            replayResolving = if (newProject) false else it.replayResolving,
                            clipFeedback = if (newProject) null else it.clipFeedback,
                            clipUndo = if (newProject) null else it.clipUndo,
                            pendingClipSaveRequestId = if (newProject) null else it.pendingClipSaveRequestId,
                            clipOperationResult = if (newProject) null else it.clipOperationResult,
                            panel = targetPanel,
                            canvasTab = if (newProject) savedCanvasTab(nextProjectId) else it.canvasTab,
                            clipRangeRequest = if (newProject) 0L else it.clipRangeRequest,
                            pendingPanel = null,
                            frameRateFps = nextFrameRateFps,
                            frameRateInvalidType = nextFrameRateInvalidType,
                        )
                    }
                    if (newProject && imported.document.comments.isNotEmpty() && preferredProjectId == null &&
                        recentEntry?.projectId == null
                    ) previewPreselection()
                    syncReplayTask(source)
                    maybeAdoptSavedReplay()
                    computeTimeline(imported.document)
                    if (newProject) restoreProjectExportQueue(nextProjectId)
                }
                if (imported.document.comments.isNotEmpty()) {
                    try {
                        // 与当前项目行共用同一套默认命名，避免首页出现「网络链接」和主机名两种叫法。
                        val entries = recent.remember(
                            RecentImport(
                                imported.name,
                                source,
                                aspectLabel = projectStyle.size.aspectLabel,
                                title = title,
                                streamerName = replay?.streamerName,
                                startedAtMs = replay?.startedAtMs,
                                projectId = nextProjectId,
                            ),
                            System.currentTimeMillis(),
                        )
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
                    it.copy(importError = ImportFailure.message(error), linkError = source is CommentSource.Link)
                }
            } finally {
                state.update { it.copy(loading = false, committingImport = false, importProgress = null) }
            }
        }
    }

    private suspend fun activateDraft(draft: ProjectDraft) {
        flushPendingStyleEdits()
        videoWork?.cancel()
        videoWork = null
        val fps = resolveRestoredProjectFrameRate(draft)
        val asset = try {
            draft.videoSourceId?.let { videos.verify(it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not verify saved project video", error)
            null
        }
        val targetPanel = state.value.pendingPanel ?: savedPanel(draft.id)
        trials.cancel()
        clearPendingExport()
        draftId = draft.id
        resetSettingsWrites()
        activeSource = draft.source
        videoSourceId = draft.videoSourceId
        videoSelection = draft.videoSelection
        videoBindingGeneration++
        projectBaseline = draft.baseline
        manualExportMode = draft.exportMode
        savedPositionUs = draft.previewPositionUs
        state.update {
            restoreTransientInputs(it.withStyleFields(draft.style), draft.id).copy(
                document = draft.imported.document, sourceName = draft.imported.name,
                currentSource = draft.source, projectId = draft.id, video = asset, trial = null, videoPick = null,
                restoredPositionUs = draft.previewPositionUs, exportRange = draft.exportRange,
                exportMode = exportModeFor(asset), videoRangeConflict = it.videoConflict(draft.exportRange, asset),
                replayDownloadable = replayDownloadable(draft.source), replayInfo = draft.replay,
                replaySource = null, replayResolving = false, replayError = null,
                videoError = if (draft.videoSourceId != null && asset == null) "无法验证视频素材，请重新选择" else null,
                revision = draft.revision,
                clips = draft.clips,
                activeClipId = draft.activeClipId,
                projectExport = null,
                projectExportVisible = false,
                projectExportError = null,
                relink = if (draft.videoSourceId != null && (asset == null || !asset.available)) {
                    relinkUi(draft, asset)
                } else null,
                settingsError = null,
                clipFeedback = null,
                clipUndo = null,
                pendingClipSaveRequestId = null,
                clipOperationResult = null,
                videoNotice = null,
                panel = targetPanel, canvasTab = savedCanvasTab(draft.id), clipRangeRequest = 0L,
                pendingPanel = null,
                frameRateFps = fps, frameRateInvalidType = false,
                videoLoading = false, videoProgress = null,
                importRevision = it.importRevision + 1, preparingTimeline = true,
            )
        }
        syncReplayTask(draft.source)
        maybeAdoptSavedReplay()
        computeTimeline(draft.imported.document)
        restoreProjectExportQueue(draft.id)
    }

    /** 切换/恢复项目时加载该项目最近一批分别导出状态；中断项对账为可重试。 */
    private fun restoreProjectExportQueue(projectId: String?) {
        viewModelScope.launch {
            try {
                projectExports.restore(projectId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore project export queue", error)
                state.update {
                    if (it.projectId == projectId) it.copy(projectExportError = "无法恢复上次导出状态") else it
                }
                return@launch
            }
            val batch = projectExports.state.value
            state.update { current ->
                if (current.projectId == projectId) {
                    current.copy(
                        projectExport = batch,
                        projectExportVisible = batch != null && (batch.active || batch.failedCount > 0 || batch.unknownCount > 0),
                    )
                } else current
            }
        }
    }

    private fun openProject(projectId: String) {
        openTarget(OpenTarget(projectId = projectId, requestId = "project:$projectId"))
    }

    /**
     * 统一项目路由：等编辑器 ready 且可切换后消费一次；requestId 持久化于 SavedStateHandle，
     * 旋转重建不重复打开。目标不存在时保留当前项目并给出可恢复错误。
     */
    private fun openTarget(target: OpenTarget) {
        if (isOpenRequestConsumed(target.requestId)) return
        val current = state.value
        if (!current.ready) {
            pendingOpenTarget = target
            return
        }
        if (!current.canImport) return
        markOpenRequestConsumed(target.requestId)
        pendingOpenTarget = null
        if (current.projectId == target.projectId && draftId == target.projectId) {
            val chosenPanel = target.panel ?: current.panel
            state.update {
                it.copy(
                    importRevision = it.importRevision + 1,
                    panel = chosenPanel,
                    pendingPanel = null,
                )
            }
            target.panel?.let { persistPanel(target.projectId, it) }
            return
        }
        val entry = current.recentImports.firstOrNull { it.projectId == target.projectId }
        if (entry != null) {
            state.update { it.copy(pendingPanel = target.panel) }
            load(entry.source, preferredProjectId = target.projectId)
        } else {
            updateProject("无法打开项目，目标不存在或已移除") {
                withContext(NonCancellable) {
                    val saved = drafts.open(target.projectId)
                    if (saved != null) {
                        state.update { it.copy(pendingPanel = target.panel) }
                        activateDraft(saved)
                    } else {
                        state.update { it.copy(projectActionError = "目标项目不存在或已移除，已保留当前项目") }
                    }
                }
            }
        }
    }

    private fun isOpenRequestConsumed(requestId: String): Boolean =
        savedState.get<ArrayList<String>>(KEY_OPEN_REQUEST_ID)?.contains(requestId) == true

    private fun markOpenRequestConsumed(requestId: String) {
        val consumed = ArrayList(savedState.get<ArrayList<String>>(KEY_OPEN_REQUEST_ID).orEmpty())
        consumed.remove(requestId)
        consumed.add(requestId)
        while (consumed.size > MAX_CONSUMED_OPEN_REQUESTS) consumed.removeAt(0)
        savedState[KEY_OPEN_REQUEST_ID] = consumed
    }

    fun savePreviewPosition(projectId: String?, positionUs: Long) {
        val id = draftId ?: return
        // 异步保存前复核项目归属，旧项目的播放位置不得写入新项目草稿。
        if (projectId != null && projectId != id) return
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
        val generation = ++timelineGeneration
        val ownerDraft = draftId
        val ownerProject = state.value.projectId
        val style = state.value.style
        state.update { it.copy(preparingTimeline = true) }
        timelineWork = viewModelScope.launch {
            try {
                val timeline = withContext(cpuDispatcher) {
                    style.timeline(document?.comments.orEmpty()) { ensureActive() }
                }
                if (generation != timelineGeneration) return@launch
                state.update { current ->
                    if (generation != timelineGeneration || current.projectId != ownerProject || draftId != ownerDraft) {
                        current
                    } else {
                        current.copy(
                            timeline = timeline,
                            preparingTimeline = false,
                            timelineDensity = exportTimelineDensity(
                                timeline,
                                ProjectDurationPolicy.accessibleDurationUs(current.style, timeline, current.video),
                            ),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                // The replacement job owns the loading state.
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not build timeline", error)
                if (generation != timelineGeneration) return@launch
                state.update { current ->
                    if (generation != timelineGeneration || current.projectId != ownerProject || draftId != ownerDraft) {
                        current
                    } else {
                        current.copy(
                            timeline = emptyList(),
                            timelineDensity = emptyList(),
                            preparingTimeline = false,
                            importError = "无法计算留言时间线",
                        )
                    }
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
                        exportTimelineDensity(
                            it.timeline,
                            ProjectDurationPolicy.accessibleDurationUs(style, it.timeline, it.video),
                        ) else it.timelineDensity,
                )
            }
        }
        if (style == current.style) return
        queueStyle(style)
        if (rebuilding) computeTimeline()
    }

    private fun queueStyle(style: VideoStyle) {
        val id = draftId ?: return
        pendingStyleEdits[id] = StyleEdit(id, style, state.value.exportRange)
        styleSaveJobs.remove(id)?.cancel()
        styleSaveJobs[id] = viewModelScope.launch {
            delay(STYLE_SAVE_DEBOUNCE_MS)
            flushStyleEdit(id)
        }
    }

    private suspend fun flushStyleEdit(id: String) {
        // 等锁期间仍让切页或模板提交看见待写内容，防止旧快照在新候选提交后才落盘。
        styleSaveMutex.withLock {
            val edit = pendingStyleEdits.remove(id) ?: return
            styleSaveJobs.remove(id)
            save(edit)
        }
    }

    /** 切项目、切面板等提交点刷新全部待写样式；按项目保留各自最后一次编辑。 */
    private suspend fun flushPendingStyleEdits() {
        styleSaveMutex.withLock { flushPendingStyleEditsLocked() }
    }

    /** 调用方已持有 styleSaveMutex 时刷新全部待写样式。 */
    private suspend fun flushPendingStyleEditsLocked() {
        val pendingIds = pendingStyleEdits.keys.toList()
        for (id in pendingIds) {
            styleSaveJobs.remove(id)?.cancel()
            val edit = pendingStyleEdits.remove(id) ?: continue
            save(edit)
        }
    }

    private suspend fun save(edit: StyleEdit) {
        try {
            drafts.updateStyle(edit.draftId, edit.style, edit.range)
            if (failedStyleProjectId == edit.draftId) failedStyleProjectId = null
            state.update {
                if (it.projectId == edit.draftId) {
                    it.copy(settingsError = settingsSaveError(), revision = it.revision + 1)
                } else it
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not save settings", error)
            if (state.value.projectId == edit.draftId) failedStyleProjectId = edit.draftId
            state.update { if (it.projectId == edit.draftId) it.copy(settingsError = settingsSaveError()) else it }
            return
        }
        touchRecentProject(edit.draftId, edit.style.size.aspectLabel)
    }

    /**
     * 项目配置真实写盘后才刷新最近项目的最后编辑时间。
     * 浏览、打开、播放与切换工具都不经过这里，同一项目的连续编辑由存储层按间隔合并。
     */
    private suspend fun touchRecentProject(id: String, aspectLabel: String?) {
        val source = activeSource ?: return
        if (id != draftId) return
        try {
            val entries = recent.touch(source, System.currentTimeMillis(), aspectLabel)
            state.update { it.copy(recentImports = entries) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not update the recent project time", error)
        }
    }

    /** 恢复草稿时的历史 FPS 迁移：合法项目值原样保留；否则一次性读取旧全局 FPS 安全回落。 */
    private suspend fun resolveRestoredProjectFrameRate(draft: ProjectDraft): Int {
        draft.frameRateFps?.takeIf(ProjectFrameRate::isValid)?.let { return it }
        val legacyFrameRateFps = try {
            preferences.legacyFrameRateFps()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read legacy frame rate", error)
            null
        }
        return ProjectFrameRate.migrate(draft.frameRateFps, legacyFrameRateFps)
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

    override fun onCleared() {
        clearPendingExport()
        // 释放本 ViewModel 在共享协调器中的消费者作用域，避免旧结果与作用域追踪残留。
        capabilityCoordinator.releaseScope(capabilityScope)
        super.onCleared()
    }

    private companion object {
        const val TAG = "EditorViewModel"
        const val FRAME_RATE_SAVE_ERROR = "无法保存输出帧率"
        const val FRAME_RATE_MIGRATION_ERROR = "无法保存项目帧率"
        const val MAX_INVALIDATED_COLLECT_ATTEMPTS = 3
        const val MAX_CONSUMED_OPEN_REQUESTS = 32
        const val KEY_VIDEO_PICK = "editor_video_pick"
        const val KEY_OPEN_REQUEST_ID = "editor_open_request_ids"
        const val STYLE_SAVE_DEBOUNCE_MS = 250L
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
