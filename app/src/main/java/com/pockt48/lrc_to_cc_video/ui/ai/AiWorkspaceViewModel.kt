package com.pockt48.lrc_to_cc_video.ui.ai

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiDanmakuRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryKind
import com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryRules
import com.pockt48.lrc_to_cc_video.domain.ai.AiResultRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectFrameRate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.NoOpAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.SharedLink
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
internal class AiWorkspaceViewModel @Inject constructor(
    private val repository: AiRepository,
    private val uploads: AiAudioUploads,
    private val assets: VideoAssets,
    private val replayDownloads: ReplayDownloads,
    private val runtime: AiRuntimeConfig,
    private val savedState: SavedStateHandle,
    private val reanalysisGuards: AiReanalysisGuardStore,
    private val reviews: AiHighlightReviewStore,
    private val clipExports: AiClipExports,
    private val projectBindings: AiProjectBindingStore = NoOpAiProjectBindingStore,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        AiWorkspaceUiState(
            fakeMode = runtime.fakeMode,
            serviceEnabled = runtime.serviceEnabled,
            danmakuSnapshot = runtime.danmakuSnapshot,
            reanalysis = AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
        ),
    )
    val uiState: StateFlow<AiWorkspaceUiState> = mutableState.asStateFlow()

    private var scopeEpoch = 0L
    private var activeScope: AiAccountScope? = null
    /** 任务页面导航代次：同账号连续打开/切换/退出任务时递增，隔离迟到的读取与确认。 */
    private var taskNavEpoch = 0L
    private var taskOpenJob: Job? = null
    private var extrasJob: Job? = null
    private var returnAfterLogin: AiReturnTarget = AiReturnTarget.Source
    private var pendingLinkTaskId: String? = null
    /** 记录最近一次回放链接，下载取消/失败后可直接重试。 */
    private var pendingLinkAddress: String? = null
    /** 回放项目下载期间保留本次项目弹幕快照，下载完成后用于授权提交，避免退回全局示例或空快照。 */
    private var pendingLinkDanmakuSnapshot: AiDanmakuSnapshot? = null
    private var linkedAssetFingerprint: String? = null
    private var resultSourceFingerprint: String? = null
    private var lastRequest: AiAudioUploadRequest? = null
    private var lastRequestTaskId: String? = null
    private var lastTaskId: String? = null
    /** 待用户确认的恢复动作；绑定账号、任务 ID 与导航代次，切换任务/退出页面后自动失效。 */
    private var pendingRecoveryConfirmation: RecoveryConfirmation? = null
    private val resumingTaskIds = HashSet<String>()
    private var fakeSimulationJob: Job? = null
    private var pollJob: Job? = null
    private var cancelRequestId = 0L
    private var sourceJob: Job? = null
    private var cloudJob: Job? = null
    private var cloudGeneration = 0L
    private var cloudCheckedKey: String? = null
    private var cloudContext: CloudContext? = null
    private var pendingCloudAfterLogin: CloudContext? = null
    private var currentLiveId: String? = null
    /** null=未知，true=后端支持 by-live，false=旧后端 404。 */
    private var liveLookupSupported: Boolean? = null
    private var foreground = false
    private var reanalysisOperationId: String? = null
    private var pendingReanalysisRequest: AiReanalysisRequest? = null
    private var reanalysisGuard: AiReanalysisGuard? = null
    private var reanalysisGuardLoadFailed = false
    /** 当前任务已同步审核记录/导出队列的结果版本，避免轮询重复加载。 */
    private var extrasSyncedFor: Pair<String, Long>? = null
    /** 云端审核接口支持状态；false 表示旧后端 404/门禁关闭，仅使用本地缓存。 */
    private var cloudReviewSupportKey: String? = null
    private var cloudReviewSupported: Boolean? = null
    private var reviewSyncJob: Job? = null
    private var reviewSyncRequested = false
    /** 仅串行化本地审核状态更新与磁盘持久化；不跨越网络请求，避免界面阻塞或死锁。 */
    private val reviewStateMutex = Mutex()
    /** 最新审核保存意图序号：较旧的本地保存不得清空 saving 或用旧界面状态覆盖新意图。 */
    private var reviewSaveIntent = 0L
    private var reviewSaveJob: Job? = null
    /** 近期实际发送到云端的审核请求快照：jobId → highlightId → 请求历史（用于识别超时后服务端已成功的旧请求）。 */
    private val reviewSyncAttempts = HashMap<String, MutableMap<String, MutableList<ReviewSyncAttempt>>>()

    private data class ReviewSyncAttempt(
        val highlightId: String,
        val pendingRequestId: String,
        val expectedReviewVersion: Long,
        val baseResultVersion: Long,
        val status: AiReviewStatus,
        val edited: AiTimeRange?,
    )
    /** 当前界面允许展示的导出队列所属任务（账号切换后清空，避免旧账号队列泄露）。 */
    private var queueOwnerJob: String? = null
    /** 冷启动后从审核记录恢复的提交弹幕快照（任务记录未带 request 时保持弹幕同步）。 */
    private var restoredDanmaku: AiDanmaku.Inline? = null
    /** 本地 taskId → 提交时生成的幂等绑定操作 ID，用于补写 jobId 时合并同一记录。 */
    private val bindingOperationIds = HashMap<String, String>()
    /** 用户刚选择了新素材：登录后应保留新流程，不恢复账号旧任务。 */
    private var hasFreshSourceSelection = false

    private data class ActionContext(
        val epoch: Long,
        val scope: AiAccountScope,
        val navigation: Long,
    )

    private data class RecoveryConfirmation(
        val epoch: Long,
        val scope: AiAccountScope,
        val taskId: String,
        val navigation: Long,
        val kind: AiRecoveryKind,
    )

    private data class CloudContext(
        val liveId: String,
        val projectId: String?,
        val asset: VideoAsset?,
        val danmakuSnapshot: AiDanmakuSnapshot?,
        val replayDisplayName: String?,
        val replayFingerprint: String? = null,
    )

    private sealed interface ClipBuildResult {
        data class Ready(val clips: List<AiClipSnapshot>) : ClipBuildResult

        data class Error(val message: String, val relinkRequired: Boolean = false) : ClipBuildResult
    }

    init {
        viewModelScope.launch {
            repository.session.collect { applySession(it) }
        }
        viewModelScope.launch {
            repository.capabilities.collect { capabilities ->
                mutableState.update { current ->
                    val gateDisabled = capabilities.gate.canAnalyze.not() &&
                        current.session is AiSessionState.Active
                    val nextScreen = if (gateDisabled && (current.screen == AiScreen.Source || current.screen == AiScreen.Consent)) {
                        AiScreen.Blocked
                    } else {
                        current.screen
                    }
                    current.copy(capabilities = capabilities, screen = nextScreen)
                }
            }
        }
        viewModelScope.launch {
            uploads.states.collect { states -> onUploadStates(states) }
        }
        viewModelScope.launch {
            replayDownloads.state.collect { state -> onReplayState(state) }
        }
        viewModelScope.launch {
            restoreSessionAndSavedJob()
        }
        viewModelScope.launch {
            clipExports.state.collect { queue ->
                mutableState.update { state ->
                    when {
                        queue != null && queue.jobId == queueOwnerJob && queue.jobId == state.job.jobId ->
                            state.copy(clipExport = state.clipExport.copy(queue = queue, queueError = queue.loadError))
                        queue == null && state.clipExport.queue != null && queueOwnerJob == state.job.jobId ->
                            state.copy(clipExport = state.clipExport.copy(queue = null))
                        else -> state
                    }
                }
            }
        }
    }

    fun onEvent(event: AiEvent) {
        if (!runtime.serviceEnabled && !allowedWhenServiceDisabled(event)) {
            // 正式服务门禁关闭：入口事件与所有可能触发 AI 操作的事件一律降级到说明页。
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        // 保存成功会自动返回结果，失败则保留表单重试。持久化前不得返回并导入旧记录。
        if (event == AiEvent.Back || event == AiEvent.LeaveToHome) {
            val current = mutableState.value
            if (current.screen == AiScreen.Review && current.review.saving) return
        }
        when (event) {
            AiEvent.Back -> handleBack()
            is AiEvent.VideoPicked -> {
                when (event.purpose) {
                    AiPickPurpose.Source -> importSource(event.uri)
                    AiPickPurpose.Relink -> relinkSource(event.uri)
                }
            }
            is AiEvent.LinkSubmitted -> startLinkDownload(event.raw, event.projectId, event.danmakuSnapshot)
            AiEvent.CancelSourceLoad -> cancelSourceLoad()
            AiEvent.RetryLinkDownload -> pendingLinkAddress?.let { startLinkDownload(it) }
            is AiEvent.ServerAddressChanged -> mutableState.update {
                it.copy(login = it.login.copy(serverInput = event.value, error = null))
            }
            is AiEvent.UsernameChanged -> mutableState.update {
                it.copy(login = it.login.copy(username = event.value, error = null))
            }
            is AiEvent.PasswordChanged -> mutableState.update {
                it.copy(login = it.login.copy(password = event.value, error = null))
            }
            AiEvent.StartLogin -> startLogin()
            AiEvent.OpenLogin -> {
                returnAfterLogin = if (mutableState.value.session is AiSessionState.Expired &&
                    mutableState.value.hasJobState
                ) AiReturnTarget.ResumeJob else AiReturnTarget.Source
                mutableState.update {
                    it.copy(
                        screen = AiScreen.Login,
                        login = it.login.copy(
                            submitting = false,
                            error = null,
                            password = "",
                            serverInput = it.login.serverInput.ifBlank {
                                it.session.scopeOrNull?.server?.baseUrl.orEmpty()
                            },
                            username = it.login.username.ifBlank {
                                it.session.scopeOrNull?.account.orEmpty()
                            },
                        ),
                    )
                }
            }
            AiEvent.SourceConfirmed -> confirmSource()
            AiEvent.ToggleAgreement -> {
                val current = mutableState.value
                if (current.screen != AiScreen.Consent || current.consent.submitting) return
                mutableState.update {
                    it.copy(consent = it.consent.copy(agreed = !it.consent.agreed, error = null))
                }
            }
            AiEvent.ToggleDanmakuUpload -> toggleDanmakuUpload()
            AiEvent.ConfirmAnalysis -> confirmAnalysis()
            AiEvent.ConfirmNewAnalysis -> {
                val current = mutableState.value
                if (current.consent.showNewAnalysisDialog && current.consent.agreed) {
                    mutableState.update { it.copy(consent = it.consent.copy(showNewAnalysisDialog = false)) }
                    submitCurrentRequest(forceNew = true)
                }
            }
            AiEvent.ReuseExistingAnalysis -> {
                val current = mutableState.value
                if (current.consent.showNewAnalysisDialog && current.consent.agreed) {
                    mutableState.update { it.copy(consent = it.consent.copy(showNewAnalysisDialog = false)) }
                    if (current.cloud.restored && current.cloud.liveId == currentLiveId) {
                        openRestoredCloudJobIfNeeded()
                    } else {
                        submitCurrentRequest(forceNew = false)
                    }
                }
            }
            AiEvent.DismissNewAnalysisDialog -> mutableState.update {
                it.copy(consent = it.consent.copy(showNewAnalysisDialog = false))
            }
            AiEvent.CancelLocalUpload -> cancelLocalUpload()
            AiEvent.RetryLocalUpload -> retryLocalUpload()
            AiEvent.ConfirmVerifyOriginalRequest -> confirmVerifyOriginalRequest()
            AiEvent.DismissVerifyOriginalDialog -> dismissPendingRecoveryConfirmation()
            is AiEvent.OpenTaskFromCenter -> openTaskFromCenter(event)
            is AiEvent.CheckCloudHistory -> requestCloudHistory(
                replayDisplayName = event.replayDisplayName,
                liveId = event.liveId,
                projectId = event.projectId,
                asset = event.asset,
                danmakuSnapshot = event.danmakuSnapshot,
            )
            AiEvent.RetryCloudHistory -> retryCloudHistory()
            AiEvent.LeaveToHome -> leaveToHome()
            AiEvent.ResumeTask -> resumeTask()
            AiEvent.SyncJob -> if (
                mutableState.value.cloud.phase == AiCloudRecoveryPhase.Failed && cloudContext != null
            ) {
                retryCloudHistory()
            } else {
                syncCurrentJob()
            }
            AiEvent.RetryHighlights -> retryHighlights()
            AiEvent.RequestCancelJob -> {
                val current = mutableState.value
                if (current.job.jobId != null && current.job.isTerminal.not()) {
                    mutableState.update { it.copy(job = it.job.copy(showCancelDialog = true)) }
                }
            }
            AiEvent.ConfirmCancelJob -> confirmCancelJob()
            AiEvent.DismissCancelDialog -> mutableState.update {
                it.copy(job = it.job.copy(showCancelDialog = false))
            }
            AiEvent.FakeFinishPartial -> fakeFinishSimulation()
            AiEvent.OpenResultsFromPartial -> openResultsFromPartial()
            is AiEvent.OpenProjectResult -> openProjectResult(event)
            is AiEvent.SelectTab -> {
                if (mutableState.value.screen == AiScreen.Results) {
                    mutableState.update { it.copy(results = it.results.copy(tab = event.tab)) }
                }
            }
            is AiEvent.SelectSort -> mutableState.update {
                it.copy(results = it.results.copy(sort = event.sort))
            }
            is AiEvent.SelectFilter -> mutableState.update {
                it.copy(results = it.results.copy(filterCategory = event.categoryKey))
            }
            is AiEvent.PreviewHighlight -> previewHighlight(event.id)
            is AiEvent.PreviewChapter -> previewChapter(event.index)
            is AiEvent.OpenReview -> openReview(event.id)
            is AiEvent.ReviewStartChanged -> if (mutableState.value.screen == AiScreen.Review) {
                mutableState.update { it.copy(review = it.review.copy(startInput = event.input, inputError = null, error = null)) }
            }
            is AiEvent.ReviewEndChanged -> if (mutableState.value.screen == AiScreen.Review) {
                mutableState.update { it.copy(review = it.review.copy(endInput = event.input, inputError = null, error = null)) }
            }
            AiEvent.ResetReviewRange -> resetReviewRange()
            AiEvent.SaveReviewAdopt -> saveReview(AiReviewStatus.Adopted)
            AiEvent.SaveReviewReject -> saveReview(AiReviewStatus.Rejected)
            is AiEvent.ToggleClipSelection -> toggleClipSelection(event.id)
            AiEvent.SelectAllAdoptedClips -> selectAllAdoptedClips()
            AiEvent.ClearClipSelection -> mutableState.update {
                it.copy(
                    review = it.review.copy(selectedIds = emptySet(), error = null, message = null),
                    preview = it.preview.copy(relinkError = null),
                    clipExport = it.clipExport.copy(error = null, relinkRequired = false),
                )
            }
            AiEvent.OpenBatchExport -> openBatchExport()
            AiEvent.DismissBatchConfirm -> mutableState.update { state ->
                if (state.screen != AiScreen.Batch || !state.clipExport.confirming) state
                else state.copy(
                    screen = AiScreen.Results,
                    clipExport = state.clipExport.copy(
                        confirming = false,
                        preparing = false,
                        starting = false,
                        preparation = null,
                        warningRequired = false,
                        warningMessage = null,
                        warningAccepted = false,
                        error = null,
                        relinkRequired = false,
                    ),
                )
            }
            AiEvent.ToggleBatchWarning -> mutableState.update { state ->
                if (state.screen != AiScreen.Batch || !state.clipExport.confirming || !state.clipExport.warningRequired) state
                else state.copy(
                    clipExport = state.clipExport.copy(warningAccepted = !state.clipExport.warningAccepted),
                )
            }
            AiEvent.ConfirmBatchExport -> confirmBatchExport()
            AiEvent.CancelBatchExport -> cancelBatchExport()
            is AiEvent.RetryClip -> retryClip(event.id)
            AiEvent.RetryFailedClips -> retryClip(null)
            AiEvent.OpenBatchQueue -> openBatchQueue()
            AiEvent.OpenReanalysis -> openReanalysis()
            AiEvent.RelinkSource -> relinkSourceFailureIfPickerExpected()
            is AiEvent.SelectBudget -> {
                val current = mutableState.value
                if (current.screen != AiScreen.Reanalysis || current.reanalysis.submitting) return
                if (current.reanalysis.outcomeProtected || current.reanalysis.proceedConfirmationRequired) return
                if (!current.gate.canChooseReviewBudget) return
                if (current.reanalysis.budget == event.budget) return
                mutableState.update {
                    it.copy(reanalysis = it.reanalysis.copy(budget = event.budget, error = null, message = null))
                }
                reanalysisOperationId = runtime.newOperationId()
            }
            is AiEvent.CycleCategory -> {
                val current = mutableState.value
                if (current.screen != AiScreen.Reanalysis || current.reanalysis.submitting) return
                if (current.reanalysis.outcomeProtected || current.reanalysis.proceedConfirmationRequired) return
                if (!current.gate.canChooseReviewBudget) return
                val next = AiPreferenceRules.cycle(current.reanalysis.preferences, event.category)
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            prefer = next.prefer,
                            avoid = next.avoid,
                            error = null,
                            message = null,
                        ),
                    )
                }
                reanalysisOperationId = runtime.newOperationId()
            }
            is AiEvent.SelectEvidenceMode -> {
                val current = mutableState.value
                if (current.screen != AiScreen.Reanalysis || current.reanalysis.submitting) return
                if (current.reanalysis.outcomeProtected || current.reanalysis.proceedConfirmationRequired) return
                if (event.mode == AiEvidenceMode.Reuse && !canReuseDanmaku(current)) return
                mutableState.update {
                    it.copy(reanalysis = it.reanalysis.copy(evidenceMode = event.mode, error = null, message = null))
                }
                reanalysisOperationId = runtime.newOperationId()
            }
            AiEvent.SubmitReanalysis -> submitReanalysis()
            AiEvent.ConfirmPaidReanalysis -> confirmPaidReanalysis()
            AiEvent.VerifyReanalysisOutcome -> verifyReanalysisOutcome()
            AiEvent.ConfirmProceedAfterUnknown -> confirmProceedAfterUnknown()
            AiEvent.DismissPaidReanalysis -> {
                if (mutableState.value.reanalysis.submitting) return
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            paidConfirmationVisible = false,
                            message = "已取消付费扫描，保留当前结果",
                            error = null,
                        ),
                    )
                }
            }
            AiEvent.Logout -> logout()
            AiEvent.ToggleSimulatedOffline -> toggleSimulatedOffline()
        }
    }

    private fun allowedWhenServiceDisabled(event: AiEvent): Boolean = when (event) {
        AiEvent.Back,
        AiEvent.LeaveToHome,
        AiEvent.Logout,
        AiEvent.ToggleSimulatedOffline,
        is AiEvent.OpenTaskFromCenter,
        is AiEvent.ServerAddressChanged,
        is AiEvent.UsernameChanged,
        is AiEvent.PasswordChanged,
        -> true
        else -> false
    }

    fun onForeground(visible: Boolean) {
        if (foreground == visible) return
        foreground = visible
        if (!visible) {
            pollJob?.cancel()
            pollJob = null
            return
        }
        val current = mutableState.value
        if (current.cloud.phase == AiCloudRecoveryPhase.Failed && current.cloud.retryable &&
            cloudContext != null && current.job.uploadTaskId == null
        ) {
            // 网络恢复/回到前台时优先重新查询云端，绝不因查询失败直接创建新任务。
            retryCloudHistory()
        }
        current.job.jobId?.let { jobId ->
            current.job.result?.let { result ->
                currentContext()?.let { context ->
                    schedulePendingReviewSyncIfNeeded(context, jobId, result)
                }
            }
        }
        val jobId = current.job.jobId ?: return
        // 工作台 AI 面板与全屏 AI 页面共用同一后台任务；只要应用在前台且任务未终态就恢复同步。
        val active = current.job.status?.status?.isTerminal != true &&
            current.job.fakeSimulation == null && current.job.simulatedOffline.not()
        if (active) {
            val context = currentContext() ?: return
            viewModelScope.launch { syncJobInternal(context, jobId) }
            schedulePoll(context, jobId)
        }
    }

    // ---- Session / identity ----

    private fun currentContext(): ActionContext? {
        val scope = activeScope ?: return null
        if ((mutableState.value.session as? AiSessionState.Active)?.scope != scope) return null
        return ActionContext(scopeEpoch, scope, taskNavEpoch)
    }

    private fun isCurrent(context: ActionContext): Boolean =
        context.epoch == scopeEpoch && activeScope == context.scope &&
            context.navigation == taskNavEpoch &&
            (mutableState.value.session as? AiSessionState.Active)?.scope == context.scope

    private fun advanceTaskNavigation() {
        taskNavEpoch += 1
        taskOpenJob?.cancel()
        taskOpenJob = null
        extrasJob?.cancel()
        extrasJob = null
        reviewSyncJob?.cancel()
        reviewSyncJob = null
        reviewSyncRequested = false
    }

    private fun clearPendingRecoveryConfirmation() {
        pendingRecoveryConfirmation = null
        mutableState.update { state ->
            if (state.job.showVerifyOriginalDialog || state.job.verifyingOriginal) {
                state.copy(job = state.job.copy(showVerifyOriginalDialog = false, verifyingOriginal = false))
            } else state
        }
    }

    private fun dismissPendingRecoveryConfirmation() {
        pendingRecoveryConfirmation = null
        mutableState.update { it.copy(job = it.job.copy(showVerifyOriginalDialog = false)) }
    }

    private fun leaveTaskView() {
        advanceTaskNavigation()
        pollJob?.cancel()
        pollJob = null
        fakeSimulationJob?.cancel()
        fakeSimulationJob = null
        clearPendingRecoveryConfirmation()
        val state = mutableState.value
        val context = currentContext() ?: return
        val job = state.job
        val jobId = job.jobId
        // 返回编辑器不会切换前后台。用新的导航上下文继续跟踪原任务，绝不重新提交。
        if (jobId != null && !job.isTerminal) {
            if (job.fakeSimulation != null) {
                startFakeCloudSimulation(context, jobId, job.fakeSimulation.currentIndex)
            } else if (!job.simulatedOffline) {
                schedulePoll(context, jobId)
            }
        }
        // 旧页面的审核读取已取消。用当前导航上下文继续合并，完成前仍禁止导入。
        if (!state.review.loading || state.resultIdentity() == null) return
        val result = job.result ?: return
        extrasSyncedFor = null
        ensureJobExtras(context, result.jobId, result)
    }

    private fun leaveToHome() {
        leaveTaskView()
        mutableState.update { it.copy(screen = null) }
    }

    /** 只接受当前任务的权威请求；禁止把其他任务的 lastRequest 当作兜底。 */
    private fun currentAuthoritativeRequest(state: AiWorkspaceUiState): AiAudioUploadRequest? =
        state.job.request ?: lastRequest?.takeIf {
            state.job.uploadTaskId != null && lastRequestTaskId == state.job.uploadTaskId
        }

    private fun applySession(newSession: AiSessionState) {
        val previous = mutableState.value.session
        if (previous == newSession) return
        val newActiveScope = (newSession as? AiSessionState.Active)?.scope
        // 只有「同账号恢复」才保留任务与结果；新账号、退出或不同账号一律清除。
        val keepState = when (newSession) {
            is AiSessionState.Active -> activeScope != null && activeScope == newActiveScope
            is AiSessionState.Expired -> activeScope != null && activeScope == newSession.scope
            AiSessionState.LoggedOut -> false
        }
        if (!keepState) {
            // 首次从持久会话恢复（LoggedOut → Active 且当前无可见任务）时不清 SavedState，
            // 供随后的 restoreSavedJob 恢复上次任务；退出或切换账号才彻底清除。
            val clearSaved = !(newSession is AiSessionState.Active && previous is AiSessionState.LoggedOut &&
                !mutableState.value.hasJobState)
            resetAccountVisibleState(clearSaved)
            activeScope = newActiveScope
        }
        // 任意会话状态/账号/服务地址变化都推进代次，确保旧账号迟到的异步恢复或同步响应被丢弃。
        scopeEpoch++
        mutableState.update { current ->
            var screen = current.screen
            if (newSession is AiSessionState.LoggedOut && screen != null && screen != AiScreen.Login) {
                screen = null
            }
            if (newSession is AiSessionState.Expired && current.hasJobState && current.screen != null) {
                screen = AiScreen.Expired
            }
            val scope = newSession.scopeOrNull
            current.copy(
                session = newSession,
                screen = screen,
                capabilities = repository.capabilities.value,
                login = current.login.copy(
                    serverInput = scope?.server?.baseUrl ?: current.login.serverInput,
                    username = scope?.account ?: current.login.username,
                    password = if (newSession is AiSessionState.LoggedOut) "" else current.login.password,
                    submitting = if (newSession is AiSessionState.Active) false else current.login.submitting,
                ),
            )
        }
        // 旧会话的写入可以完成，但回执不能再更新界面。同账号恢复时即使版本未变也要重读审核。
        val state = mutableState.value
        if (keepState && newSession is AiSessionState.Active && (state.review.saving || state.review.loading)) {
            val context = currentContext() ?: return
            val result = state.job.result ?: return
            extrasSyncedFor = null
            ensureJobExtras(context, result.jobId, result)
        }
    }

    private fun resetAccountVisibleState(clearSaved: Boolean = true) {
        advanceTaskNavigation()
        fakeSimulationJob?.cancel()
        fakeSimulationJob = null
        pollJob?.cancel()
        pollJob = null
        sourceJob?.cancel()
        cloudJob?.cancel()
        cloudJob = null
        cloudGeneration++
        cloudCheckedKey = null
        cloudContext = null
        currentLiveId = null
        liveLookupSupported = null
        if (clearSaved) pendingCloudAfterLogin = null
        pendingLinkTaskId = null
        pendingLinkAddress = null
        pendingLinkDanmakuSnapshot = null
        linkedAssetFingerprint = null
        resultSourceFingerprint = null
        lastRequest = null
        lastRequestTaskId = null
        lastTaskId = null
        pendingRecoveryConfirmation = null
        reanalysisOperationId = null
        pendingReanalysisRequest = null
        reanalysisGuard = null
        reanalysisGuardLoadFailed = false
        extrasSyncedFor = null
        reviewSyncJob?.cancel()
        reviewSyncJob = null
        reviewSyncRequested = false
        reviewSyncAttempts.clear()
        cloudReviewSupportKey = null
        cloudReviewSupported = null
        queueOwnerJob = null
        restoredDanmaku = null
        bindingOperationIds.clear()
        hasFreshSourceSelection = false
        if (clearSaved) clearSavedJob(disableRestore = false)
        mutableState.update {
            it.copy(
                projectId = null,
                projectScope = null,
                danmakuSnapshot = runtime.danmakuSnapshot,
                job = AiJobUi(),
                results = AiResultsUi(),
                reanalysis = AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
                preview = AiPreviewUi(),
                consent = AiConsentUi(),
                review = AiReviewUi(),
                clipExport = AiClipExportUi(),
                cloud = AiCloudRecoveryUi(),
            )
        }
    }

    private suspend fun restoreSessionAndSavedJob() {
        try {
            repository.restoreSession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not restore AI session", error)
        }
        val session = repository.session.value
        applySession(session)
        if (session is AiSessionState.Active) {
            try {
                repository.refreshCapabilities()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not refresh AI capabilities", error)
            }
            mutableState.update { it.copy(capabilities = repository.capabilities.value) }
            applySession(repository.session.value)
            val active = repository.session.value as? AiSessionState.Active ?: return
            restoreAccountState(ActionContext(scopeEpoch, active.scope, taskNavEpoch))
        }
    }

    /**
     * 恢复当前账号的本地任务与最近分析结果（只读本地存储，不自动创建或续跑付费任务）：
     * 1. 调用 [AiAudioUploads.restore] 加载当前账号持久任务并优先按 taskId 恢复无 jobId 的上传任务；
     * 2. 恢复已创建 jobId 的本地快照；
     * 3. 每次挂起后重新校验账号代次，避免迟到恢复响应污染当前账号。
     */
    private suspend fun restoreAccountState(context: ActionContext) {
        val savedServer = savedState.get<String>(KEY_SERVER)
        val savedAccount = savedState.get<String>(KEY_ACCOUNT)
        val savedMatches = savedServer == context.scope.server.baseUrl && savedAccount == context.scope.account
        // 用户已显式选择新素材/项目准备授权后进程重建：不得回退恢复账号历史任务。
        if (savedMatches && savedState.get<Boolean>(KEY_RESTORE_DISABLED) == true) return
        val savedTaskId = if (savedMatches) savedState.get<String>(KEY_TASK_ID) else null
        val savedJobId = if (savedMatches) savedState.get<String>(KEY_JOB_ID) else null
        if (savedMatches) {
            linkedAssetFingerprint = savedState.get(KEY_ASSET_FP)
            resultSourceFingerprint = savedState.get(KEY_RESULT_FP)
            currentLiveId = savedState.get<String>(KEY_LIVE_ID)?.takeIf(AiLiveLookupRules::isValidLiveId)
            savedState.get<String>(KEY_PROJECT_ID)?.let { projectId ->
                mutableState.update { it.copy(projectId = projectId, projectScope = context.scope) }
            }
        }
        val restoredAsset = if (savedMatches) {
            val assetId = savedState.get<String>(KEY_ASSET_ID)
            if (assetId != null) {
                try {
                    assets.verify(assetId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not restore AI source asset", error)
                    null
                }
            } else null
        } else null
        if (!isCurrent(context)) return
        val restored = try {
            uploads.restore()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not restore AI upload tasks", error)
            emptyList()
        }
        if (!isCurrent(context)) return
        val candidate = when {
            savedTaskId != null -> restored.firstOrNull { it.taskId == savedTaskId }
            savedJobId != null -> restored.firstOrNull { it is AiUploadTaskState.Completed && it.jobId == savedJobId }
            else -> restored.lastOrNull { it !is AiUploadTaskState.Cancelled }
        }
        val candidateRecord = if (candidate != null && candidate !is AiUploadTaskState.Completed) {
            try {
                uploads.taskRecord(context.scope, candidate.taskId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read restored AI task record", error)
                null
            }
        } else null
        val restoredAssetId = if (candidate is AiUploadTaskState.Completed) {
            try {
                uploads.assetIdFor(candidate.taskId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read restored AI source id", error)
                null
            }
        } else {
            candidateRecord?.assetId
        }
        val restoredSource = restoredAsset ?: restoredAssetId?.let { assetId ->
            try {
                assets.verify(assetId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore AI source asset", error)
                null
            }
        }
        if (!isCurrent(context)) return
        if (candidate == null && savedJobId != null) {
            restoreSavedSnapshot(context, savedJobId, savedTaskId, restoredSource)
            return
        }
        if (restoredSource != null) {
            mutableState.update { it.copy(source = it.source.copy(asset = restoredSource)) }
            if (linkedAssetFingerprint == null) linkedAssetFingerprint = restoredSource.fingerprint
        }
        if (candidate == null) return
        when (candidate) {
            is AiUploadTaskState.Completed -> {
                val snapshot = try {
                    repository.jobSnapshot(candidate.jobId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not load restored job snapshot", error)
                    null
                }
                if (!isCurrent(context)) return
                applyRestoredCompletedTask(
                    context = context,
                    taskId = candidate.taskId,
                    jobId = candidate.jobId,
                    snapshot = snapshot,
                    savedMatched = savedTaskId == candidate.taskId || savedJobId == candidate.jobId,
                )
            }
            else -> {
                val matchedSaved = savedTaskId == candidate.taskId
                val binding = try {
                    projectBindings.loadByTask(context.scope, candidate.taskId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read restored AI task binding", error)
                    null
                }
                if (!isCurrent(context)) return
                val request = candidateRecord?.request
                val effectiveAsset = restoredSource
                val assetUnavailable = effectiveAsset == null || !effectiveAsset.available
                val effectiveProjectId = mutableState.value.projectId ?: binding?.projectId
                lastRequest = request
                lastRequestTaskId = candidate.taskId
                lastTaskId = candidate.taskId
                linkedAssetFingerprint = candidateRecord?.sourceFingerprint ?: effectiveAsset?.fingerprint
                restoredDanmaku = (request?.danmaku as? AiDanmaku.Inline)
                pendingRecoveryConfirmation = null
                binding?.taskId?.let { bindingOperationIds[it] = binding.operationId }
                mutableState.update { state ->
                    if (!isCurrent(context)) state
                    else state.copy(
                        projectId = effectiveProjectId,
                        projectScope = if (effectiveProjectId != null) context.scope else null,
                        screen = if (matchedSaved && state.screen == null) AiScreen.Transfer else state.screen,
                        source = AiSourceUi(
                            asset = effectiveAsset,
                            fromReplay = false,
                            error = if (assetUnavailable) MISSING_ASSET_MESSAGE else null,
                        ),
                        consent = AiConsentUi(),
                        job = AiJobUi(
                            request = request,
                            uploadTaskId = candidate.taskId,
                            uploadTask = candidate,
                            jobId = null,
                            offline = false,
                            actionMessage = if (assetUnavailable) MISSING_ASSET_MESSAGE else null,
                        ),
                        results = AiResultsUi(),
                        reanalysis = AiReanalysisUi(
                            evidenceMode = request?.let(::evidenceModeFor) ?: defaultEvidenceMode(),
                        ),
                        preview = AiPreviewUi(),
                        review = AiReviewUi(),
                        clipExport = AiClipExportUi(),
                    )
                }
                persistJobIdentity()
            }
        }
    }

    private suspend fun restoreSavedSnapshot(
        context: ActionContext,
        jobId: String,
        taskId: String?,
        asset: VideoAsset?,
    ) {
        val snapshot = try {
            repository.jobSnapshot(jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not load restored job snapshot", error)
            null
        }
        if (!isCurrent(context)) return
        val terminal = snapshot?.status?.status?.isTerminal == true
        mutableState.update { state ->
            if (!isCurrent(context)) state
            else state.copy(
                source = if (asset != null) state.source.copy(asset = asset) else state.source,
                screen = if (snapshot != null && terminal) {
                    if (snapshot.status.status == AiJobState.Completed) AiScreen.Results else AiScreen.Partial
                } else state.screen,
                results = if (snapshot != null && terminal) {
                    state.results.copy(tab = defaultResultTab(snapshot.status, snapshot.result))
                } else state.results,
                job = AiJobUi(
                    uploadTaskId = taskId,
                    uploadTask = taskId?.let { AiUploadTaskState.Completed(it, jobId) },
                    jobId = jobId,
                    status = snapshot?.status,
                    snapshot = snapshot,
                    result = snapshot?.result,
                    revision = snapshot?.status?.revision ?: 0L,
                    resultVersion = snapshot?.latestResultVersion ?: 0L,
                    // 未尝试同步前不标记「离线」；随后单次同步失败才标记离线缓存。
                    offline = false,
                    syncError = if (snapshot != null) "已恢复上次任务记录" else null,
                ),
            )
        }
        restoreBoundProject(context, taskId, jobId)
        persistJobIdentity()
        loadReanalysisGuardFor(context, jobId)
        snapshot?.result?.let { ensureJobExtras(context, jobId, it) }
        confirmRestoredResult(context, jobId, snapshot)
        resumeRestoredJobIfActive(context, jobId)
    }

    /** 进程重建恢复出非终态任务且应用已在前台时，补一次同步并恢复轮询，避免进度停住。 */
    private suspend fun resumeRestoredJobIfActive(context: ActionContext, jobId: String) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        val status = mutableState.value.job.status?.status ?: return
        if (status.isTerminal || !foreground) return
        val now = currentContext()?.takeIf { it.scope == context.scope } ?: return
        syncJobInternal(now, jobId)
        if (isCurrent(now) && mutableState.value.job.jobId == jobId &&
            mutableState.value.job.status?.status?.isTerminal != true &&
            mutableState.value.job.fakeSimulation == null
        ) {
            schedulePoll(now, jobId)
        }
    }

    private suspend fun applyRestoredCompletedTask(
        context: ActionContext,
        taskId: String,
        jobId: String,
        snapshot: AiJobSnapshot?,
        savedMatched: Boolean,
    ) {
        if (!isCurrent(context)) return
        val terminal = snapshot?.status?.status?.isTerminal == true
        mutableState.update { state ->
            if (!isCurrent(context)) state
            else state.copy(
                screen = when {
                    !savedMatched -> state.screen
                    terminal && snapshot != null ->
                        if (snapshot.status.status == AiJobState.Completed) AiScreen.Results else AiScreen.Partial
                    state.screen == null -> AiScreen.Running
                    else -> state.screen
                },
                results = if (terminal && snapshot != null) {
                    state.results.copy(tab = defaultResultTab(snapshot.status, snapshot.result))
                } else state.results,
                job = AiJobUi(
                    uploadTaskId = taskId,
                    uploadTask = AiUploadTaskState.Completed(taskId, jobId),
                    jobId = jobId,
                    status = snapshot?.status,
                    snapshot = snapshot,
                    result = snapshot?.result,
                    revision = snapshot?.status?.revision ?: 0L,
                    resultVersion = snapshot?.latestResultVersion ?: 0L,
                    // 未尝试同步前不标记「离线」；随后单次同步失败才标记离线缓存。
                    offline = false,
                    syncError = if (snapshot != null) "已恢复上次任务记录" else null,
                ),
            )
        }
        restoreBoundProject(context, taskId, jobId)
        persistJobIdentity()
        loadReanalysisGuardFor(context, jobId)
        snapshot?.result?.let { ensureJobExtras(context, jobId, it) }
        confirmRestoredResult(context, jobId, snapshot)
        resumeRestoredJobIfActive(context, jobId)
    }

    /** 已恢复终态缓存后做一次只读状态同步：成功则在线，失败由 handleSyncFailure 标记离线缓存。 */
    private suspend fun confirmRestoredResult(context: ActionContext, jobId: String, snapshot: AiJobSnapshot?) {
        if (snapshot?.result == null || snapshot.status.status.isTerminal.not()) return
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        // 会话事件可能已递增 epoch（同一账号）；用当前上下文，账号不同则 currentContext 不匹配直接跳过。
        val now = currentContext()?.takeIf { it.scope == context.scope } ?: return
        syncJobInternal(now, jobId)
    }

    // ---- Cloud history recovery (AI-04) ----

    private fun requestCloudHistory(
        replayDisplayName: String?,
        liveId: String,
        projectId: String?,
        asset: VideoAsset?,
        danmakuSnapshot: AiDanmakuSnapshot?,
    ) {
        if (!runtime.serviceEnabled) return
        val normalized = liveId.trim().takeIf(AiLiveLookupRules::isValidLiveId) ?: return
        val assetLive = AiLiveLookupRules.liveIdFromSourceId(asset?.sourceId)
        val effectiveAsset = asset?.takeIf { assetLive == null || assetLive == normalized }
        val context = CloudContext(normalized, projectId, effectiveAsset, danmakuSnapshot, replayDisplayName)
        val session = mutableState.value.session
        if (session !is AiSessionState.Active) {
            pendingCloudAfterLogin = context
            mutableState.update { state ->
                if (state.session != session) state
                else state.copy(cloud = AiCloudRecoveryUi(liveId = normalized, phase = AiCloudRecoveryPhase.Idle))
            }
            return
        }
        startCloudLookup(context, session.scope, force = false)
    }

    private fun retryCloudHistory() {
        val context = cloudContext ?: return
        val session = mutableState.value.session as? AiSessionState.Active ?: return
        startCloudLookup(context, session.scope, force = true)
    }

    private fun cloudKey(scope: AiAccountScope, context: CloudContext): String =
        "${scope.server.baseUrl}\n${scope.account}\n${context.projectId.orEmpty()}\n${context.liveId}\n${context.asset?.id.orEmpty()}\n${context.asset?.fingerprint.orEmpty()}\n${context.asset?.available}\n${context.replayDisplayName.orEmpty()}"

    private fun startCloudLookup(context: CloudContext, scope: AiAccountScope, force: Boolean) {
        if (!runtime.serviceEnabled) return
        val key = cloudKey(scope, context)
        if (!force && cloudCheckedKey == key) return
        val state = mutableState.value
        if (state.session !is AiSessionState.Active) return
        // 本地上传/分析仍在执行时不打断既有任务；终态本地结果允许与云端单调合并。
        if (state.job.uploadTaskId != null && state.job.jobId == null) return
        if (state.job.status?.status?.isTerminal == false) return
        cloudCheckedKey = key
        cloudContext = context
        cloudJob?.cancel()
        cloudGeneration++
        val generation = cloudGeneration
        val actionContext = ActionContext(scopeEpoch, scope, taskNavEpoch)
        cloudJob = viewModelScope.launch {
            if (!isCloudCurrent(generation, actionContext)) return@launch
            mutableState.update { current ->
                if (!isCloudCurrent(generation, actionContext)) current
                else current.copy(
                    cloud = AiCloudRecoveryUi(
                        projectId = context.projectId,
                        scope = scope,
                        liveId = context.liveId,
                        phase = AiCloudRecoveryPhase.Checking,
                        message = CLOUD_CHECKING_MESSAGE,
                    ),
                    screen = if (!current.hasJobState && current.screen != AiScreen.Login &&
                        current.screen != AiScreen.Blocked
                    ) {
                        AiScreen.Recovering
                    } else {
                        current.screen
                    },
                )
            }
            val asset = context.asset
            val name = context.replayDisplayName
            if (asset?.available == true && asset.sourceId == null && !name.isNullOrBlank()) {
                val fingerprint = assets.replayFingerprint(asset, name)
                if (!isCloudCurrent(generation, actionContext)) return@launch
                cloudContext = context.copy(replayFingerprint = fingerprint)
            }
            val result = try {
                repository.lookupByLive(context.liveId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not lookup cloud history by live id", error)
                AiCallResult.Failure(AiFailure.Network(error.message ?: "云端查询失败"))
            }
            if (!isCloudCurrent(generation, actionContext)) return@launch
            when (result) {
                is AiCallResult.Failure -> handleCloudLookupFailure(
                    actionContext,
                    generation,
                    scope,
                    context,
                    result.failure,
                )
                is AiCallResult.Success -> handleCloudLookupSuccess(
                    actionContext,
                    generation,
                    scope,
                    context,
                    result.value,
                )
            }
        }
    }

    private fun isCloudCurrent(generation: Long, context: ActionContext): Boolean =
        generation == cloudGeneration && isCurrent(context)

    private suspend fun handleCloudLookupSuccess(
        context: ActionContext,
        generation: Long,
        scope: AiAccountScope,
        cloud: CloudContext,
        lookup: AiLiveLookup,
    ) {
        if (!isCloudCurrent(generation, context)) return
        if (lookup.liveId != cloud.liveId) {
            handleCloudLookupFailure(context, generation, scope, cloud, AiFailure.InvalidResponse("直播标识不一致"))
            return
        }
        liveLookupSupported = true
        if (lookup.status == AiLiveLookupStatus.NotFound) {
            mutableState.update { state ->
                if (!isCloudCurrent(generation, context)) state
                else state.copy(
                    cloud = AiCloudRecoveryUi(
                        projectId = cloud.projectId,
                        scope = scope,
                        liveId = cloud.liveId,
                        phase = AiCloudRecoveryPhase.NotFound,
                    ),
                    screen = if (state.screen == AiScreen.Recovering) null else state.screen,
                )
            }
            return
        }
        val canonical = lookup.snapshot
        if (canonical == null || canonical.jobId != lookup.jobId || canonical.status.jobId != canonical.jobId ||
            (canonical.result ?: lookup.result)?.let { it.jobId != canonical.jobId } == true
        ) {
            handleCloudLookupFailure(
                context,
                generation,
                scope,
                cloud,
                AiFailure.InvalidResponse("云端历史任务缺少可信快照"),
            )
            return
        }
        mutableState.update { state ->
            if (!isCloudCurrent(generation, context)) state
            else state.copy(
                cloud = state.cloud.copy(
                    liveId = cloud.liveId,
                    phase = AiCloudRecoveryPhase.Restoring,
                    message = CLOUD_RESTORING_MESSAGE,
                    retryable = false,
                    fromCache = false,
                    jobId = canonical.jobId,
                ),
            )
        }
        applyCloudSnapshot(
            actionContext = context,
            generation = generation,
            scope = scope,
            cloud = cloud,
            canonical = canonical,
            result = canonical.result ?: lookup.result,
            offline = false,
            fromCache = false,
        )
    }

    private suspend fun handleCloudLookupFailure(
        context: ActionContext,
        generation: Long,
        scope: AiAccountScope,
        cloud: CloudContext,
        failure: AiFailure,
    ) {
        if (!isCloudCurrent(generation, context)) return
        if (AiLiveLookupRules.isUnsupportedEndpoint(failure)) {
            liveLookupSupported = false
            mutableState.update { state ->
                if (!isCloudCurrent(generation, context)) state
                else state.copy(
                    cloud = AiCloudRecoveryUi(
                        projectId = cloud.projectId,
                        scope = scope,
                        liveId = cloud.liveId,
                        phase = AiCloudRecoveryPhase.Unsupported,
                        message = CLOUD_UNSUPPORTED_MESSAGE,
                    ),
                    screen = if (state.screen == AiScreen.Recovering) null else state.screen,
                )
            }
            return
        }
        val cachedBinding = try {
            projectBindings.loadByLive(scope, cloud.liveId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read cached live binding", error)
            null
        }
        val cachedSnapshot = cachedBinding?.jobId?.let { jobId ->
            try {
                repository.jobSnapshot(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read cached live snapshot", error)
                null
            }
        }
        if (!isCloudCurrent(generation, context)) return
        if (cachedSnapshot != null && cachedBinding.jobId == cachedSnapshot.jobId &&
            cachedSnapshot.status.jobId == cachedSnapshot.jobId &&
            cachedSnapshot.result?.let { it.jobId != cachedSnapshot.jobId } != true &&
            (cachedSnapshot.result != null || cachedSnapshot.status.status.isTerminal)
        ) {
            applyCloudSnapshot(
                actionContext = context,
                generation = generation,
                scope = scope,
                cloud = cloud,
                canonical = cachedSnapshot,
                result = cachedSnapshot.result,
                offline = true,
                fromCache = true,
            )
            return
        }
        mutableState.update { state ->
            if (!isCloudCurrent(generation, context)) state
            else state.copy(
                cloud = AiCloudRecoveryUi(
                    projectId = cloud.projectId,
                    scope = scope,
                    liveId = cloud.liveId,
                    phase = AiCloudRecoveryPhase.Failed,
                    message = CLOUD_FAILED_MESSAGE,
                    retryable = true,
                ),
                screen = if (state.job.jobId == null) AiScreen.Recovering else state.screen,
            )
        }
    }

    private suspend fun applyCloudSnapshot(
        actionContext: ActionContext,
        generation: Long,
        scope: AiAccountScope,
        cloud: CloudContext,
        canonical: AiJobSnapshot,
        result: AiAnalysisResult?,
        offline: Boolean,
        fromCache: Boolean,
    ) {
        awaitReviewSave()
        if (!isCloudCurrent(generation, actionContext)) return
        pollJob?.cancel()
        pollJob = null
        fakeSimulationJob?.cancel()
        fakeSimulationJob = null
        extrasJob?.cancel()
        extrasJob = null
        pendingRecoveryConfirmation = null
        reanalysisOperationId = null
        pendingReanalysisRequest = null
        reanalysisGuard = null
        reanalysisGuardLoadFailed = false
        extrasSyncedFor = null
        queueOwnerJob = null
        restoredDanmaku = null
        lastRequest = null
        lastRequestTaskId = null
        lastTaskId = null
        bindingOperationIds.clear()
        hasFreshSourceSelection = false
        currentLiveId = cloud.liveId
        val state = mutableState.value
        val effectiveAsset = cloud.asset
        val complete = if (result != null && canonical.result == null) {
            canonical.copy(result = result, resultVersion = maxOf(canonical.resultVersion, result.resultVersion))
        } else canonical
        val normalized = bindSnapshotToLocalReplay(complete, cloud.liveId, effectiveAsset)
        val sameJob = state.job.jobId == normalized.jobId && state.projectScope == scope &&
            state.projectId == cloud.projectId
        val keepLocalNewer = sameJob && state.job.result != null &&
            (
                state.job.revision > normalized.status.revision ||
                    state.job.resultVersion > normalized.latestResultVersion
                )
        val effectiveSnapshot = if (keepLocalNewer) state.job.snapshot ?: normalized else normalized
        val effectiveResult = if (keepLocalNewer) state.job.result else effectiveSnapshot.result
        val effectiveStatus = if (keepLocalNewer) state.job.status ?: normalized.status else normalized.status
        val statusState = effectiveStatus.status
        val terminal = statusState.isTerminal
        val nextScreen = when (statusState) {
            AiJobState.Completed -> if (offline && effectiveResult == null) AiScreen.Recovering else AiScreen.Results
            AiJobState.PartialFailed, AiJobState.Failed, AiJobState.Cancelled -> AiScreen.Partial
            else -> AiScreen.Running
        }
        val projectId = cloud.projectId
        val sameResult = sameJob && state.job.result != null &&
            state.job.result.resultVersion == effectiveResult?.resultVersion
        val keepScreen = sameResult && state.screen in setOf(
            AiScreen.Results, AiScreen.Review, AiScreen.Preview, AiScreen.Batch, AiScreen.Reanalysis,
        ) && state.source.asset == effectiveAsset
        linkedAssetFingerprint = effectiveAsset?.fingerprint
            ?: effectiveSnapshot.source?.sourceFingerprint
            ?: effectiveResult?.sourceFingerprint
        resultSourceFingerprint = effectiveResult?.sourceFingerprint ?: effectiveSnapshot.source?.sourceFingerprint
        val message = when {
            offline -> CLOUD_CACHE_MESSAGE
            statusState == AiJobState.Completed -> "已从云端恢复分析结果"
            statusState == AiJobState.PartialFailed -> "已从云端恢复部分失败结果"
            statusState == AiJobState.Failed -> "已从云端恢复失败任务状态"
            statusState == AiJobState.Cancelled -> "已从云端恢复已取消任务"
            else -> "已发现云端进行中任务，正在恢复进度"
        }
        clearSavedJob(disableRestore = false)
        mutableState.update { current ->
            if (!isCloudCurrent(generation, actionContext)) current
            else current.copy(
                projectId = projectId,
                projectScope = if (projectId != null) scope else null,
                danmakuSnapshot = cloud.danmakuSnapshot,
                source = AiSourceUi(
                    asset = effectiveAsset,
                    fromReplay = cloud.liveId.isNotBlank(),
                    error = null,
                ),
                consent = AiConsentUi(),
                screen = if (keepScreen) current.screen else nextScreen,
                results = if (sameResult) current.results else AiResultsUi(
                    tab = defaultResultTab(effectiveStatus, effectiveResult),
                ),
                job = AiJobUi(
                    request = if (sameJob) current.job.request else null,
                    uploadTaskId = if (sameJob) current.job.uploadTaskId else null,
                    uploadTask = if (sameJob) current.job.uploadTask else null,
                    cancelling = sameJob && !terminal && current.job.cancelling,
                    cancelFailure = current.job.cancelFailure.takeIf { sameJob && !terminal },
                    jobId = normalized.jobId,
                    status = effectiveStatus,
                    snapshot = effectiveSnapshot,
                    result = effectiveResult,
                    revision = maxOf(
                        if (sameJob) current.job.revision else 0L,
                        effectiveStatus.revision,
                    ),
                    resultVersion = maxOf(
                        effectiveResult?.resultVersion ?: 0L,
                        effectiveSnapshot.latestResultVersion,
                        if (sameJob) current.job.resultVersion else 0L,
                    ),
                    offline = offline,
                    syncError = if (offline) message else null,
                    actionMessage = null,
                    fakeSimulation = null,
                ),
                reanalysis = if (keepScreen) current.reanalysis else AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
                preview = if (keepScreen) current.preview else AiPreviewUi(),
                // 保存项目绑定会挂起。发布结果时就关闭导入，直到本地和云端审核合并完成。
                review = (if (sameResult) current.review else AiReviewUi()).copy(loading = effectiveResult != null),
                clipExport = if (sameResult) current.clipExport else AiClipExportUi(),
                cloud = AiCloudRecoveryUi(
                    projectId = cloud.projectId,
                    scope = scope,
                    liveId = cloud.liveId,
                    phase = if (offline) AiCloudRecoveryPhase.Failed else AiCloudRecoveryPhase.Restored,
                    message = message,
                    retryable = offline,
                    fromCache = fromCache,
                    jobId = normalized.jobId,
                ),
            )
        }
        persistJobIdentity()
        saveCloudBinding(actionContext.scope, cloud, effectiveAsset, effectiveSnapshot)
        if (effectiveResult != null) {
            ensureJobExtras(actionContext, normalized.jobId, effectiveResult)
        }
        loadReanalysisGuardFor(actionContext, normalized.jobId)
        if (!terminal && !offline && foreground) {
            schedulePoll(actionContext, normalized.jobId)
        }
        if (!isCloudCurrent(generation, actionContext)) return
        if (offline && effectiveResult == null) {
            mutableState.update { current ->
                if (current.job.jobId != normalized.jobId) current
                else current.copy(screen = AiScreen.Recovering)
            }
        }
    }

    private fun bindSnapshotToLocalReplay(
        snapshot: AiJobSnapshot,
        liveId: String?,
        asset: VideoAsset?,
    ): AiJobSnapshot {
        if (liveId == null || asset == null) return snapshot
        val result = snapshot.result ?: return snapshot
        val assetLiveId = AiLiveLookupRules.liveIdFromSourceId(asset.sourceId)
        if (assetLiveId != liveId) {
            val binding = cloudContext ?: return snapshot
            if (binding.liveId != liveId || binding.asset != asset ||
                binding.replayFingerprint != result.sourceFingerprint
            ) return snapshot
        }
        val assetDurationMs = asset.metadata.durationUs.coerceAtLeast(0L) / 1_000L
        if (assetDurationMs <= 0L || kotlin.math.abs(result.durationMs - assetDurationMs) > 5L) return snapshot
        if (result.sourceId == asset.id &&
            result.sourceFingerprint == asset.fingerprint &&
            snapshot.source == AiSourceIdentity(asset.id, asset.fingerprint, assetDurationMs)
        ) return snapshot
        val reboundResult = result.copy(
            sourceId = asset.id,
            sourceFingerprint = asset.fingerprint,
            durationMs = assetDurationMs,
        )
        return snapshot.copy(
            source = AiSourceIdentity(asset.id, asset.fingerprint, assetDurationMs),
            result = reboundResult,
            resultVersion = maxOf(snapshot.resultVersion, reboundResult.resultVersion),
        )
    }

    private suspend fun saveCloudBinding(
        scope: AiAccountScope,
        cloud: CloudContext,
        asset: VideoAsset?,
        snapshot: AiJobSnapshot,
    ) {
        val existing = try {
            projectBindings.loadByLive(scope, cloud.liveId)
                ?: projectBindings.loadByJob(scope, snapshot.jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read existing AI project binding", error)
            null
        }
        val projectId = cloud.projectId ?: existing?.projectId ?: return
        val existingVersion = existing?.resultVersion ?: 0L
        if (existing != null && existingVersion > snapshot.latestResultVersion) return
        val sameJob = existing?.jobId == snapshot.jobId || existing?.jobId == null
        val binding = AiProjectBinding(
            operationId = if (sameJob) existing?.operationId ?: "cloud:${cloud.liveId}" else "cloud:${cloud.liveId}",
            projectId = projectId,
            assetId = asset?.id ?: existing?.assetId.orEmpty(),
            fingerprint = asset?.fingerprint ?: existing?.fingerprint.orEmpty(),
            taskId = if (sameJob) existing?.taskId else null,
            jobId = snapshot.jobId,
            resultVersion = maxOf(existingVersion, snapshot.latestResultVersion),
            reviewRef = existing?.reviewRef ?: snapshot.jobId,
            liveId = cloud.liveId,
            updatedAtMs = System.currentTimeMillis(),
        )
        saveProjectBinding(scope, binding)
    }

    private fun cloudBlocksNewAnalysis(liveId: String?): Boolean {
        if (liveId == null) return false
        val state = mutableState.value
        val cloud = state.cloud
        if (cloud.liveId != liveId) return false
        if (cloud.checking) return true
        if (cloud.phase == AiCloudRecoveryPhase.Failed) return true
        if (cloud.phase == AiCloudRecoveryPhase.Restored) {
            val status = state.job.status?.status ?: return true
            return status != AiJobState.Failed && status != AiJobState.Cancelled
        }
        return false
    }

    private fun cloudNeedsExplicitNewAnalysisConfirmation(liveId: String?): Boolean {
        if (liveId == null) return false
        val state = mutableState.value
        if (!state.cloud.restored || state.cloud.liveId != liveId) return false
        val status = state.job.status?.status ?: return false
        return status == AiJobState.Failed || status == AiJobState.Cancelled
    }

    private fun openRestoredCloudJobIfNeeded() {
        val current = mutableState.value
        val jobId = current.job.jobId ?: return
        val jobStatus = current.job.status ?: return
        val screen = when (jobStatus.status) {
            AiJobState.Completed -> AiScreen.Results
            AiJobState.PartialFailed, AiJobState.Failed, AiJobState.Cancelled -> AiScreen.Partial
            else -> AiScreen.Running
        }
        val tab = defaultResultTab(jobStatus, current.job.result)
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(
                screen = screen,
                results = state.results.copy(tab = tab),
            )
        }
    }

    // ---- Source material ----

    private fun startLinkDownload(
        raw: String,
        projectId: String? = null,
        danmakuSnapshot: AiDanmakuSnapshot? = null,
    ) {
        // 其他项目在途任务仍由当前 VM 跟踪：禁止直接覆盖其状态并另起下载/分析。
        if (mutableState.value.hasActiveAiWork()) return
        val address = SharedLink.urlIn(raw) ?: raw.trim()
        val linkLiveId = SharedLink.liveIdInUrl(address)
        if (linkLiveId != null) {
            val cloud = mutableState.value.cloud
            if (cloud.liveId == linkLiveId) {
                when {
                    cloud.checking -> return
                    cloud.phase == AiCloudRecoveryPhase.Failed -> {
                        retryCloudHistory()
                        return
                    }
                    cloudBlocksNewAnalysis(linkLiveId) -> {
                        openRestoredCloudJobIfNeeded()
                        return
                    }
                }
            }
        }
        val snapshot = danmakuSnapshot ?: pendingLinkDanmakuSnapshot ?: runtime.danmakuSnapshot
        pendingLinkDanmakuSnapshot = snapshot
        val switchingProject = projectId != null && projectId != mutableState.value.projectId
        if (switchingProject) {
            advanceTaskNavigation()
            pendingRecoveryConfirmation = null
            fakeSimulationJob?.cancel()
            fakeSimulationJob = null
            pollJob?.cancel()
            pollJob = null
            lastRequest = null
            lastRequestTaskId = null
            lastTaskId = null
            reanalysisOperationId = null
            pendingReanalysisRequest = null
            reanalysisGuard = null
            reanalysisGuardLoadFailed = false
            extrasSyncedFor = null
            queueOwnerJob = null
            restoredDanmaku = null
            bindingOperationIds.clear()
            clearSavedJob()
            mutableState.update { state ->
                state.copy(
                    job = AiJobUi(),
                    results = AiResultsUi(),
                    reanalysis = AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
                    preview = AiPreviewUi(),
                    review = AiReviewUi(),
                    clipExport = AiClipExportUi(),
                    consent = AiConsentUi(),
                )
            }
        }
        if (!replayDownloads.downloadable(address)) {
            pendingLinkAddress = null
            mutableState.update {
                it.copy(
                    screen = AiScreen.Source,
                    projectId = projectId ?: it.projectId,
                    projectScope = if (projectId != null) activeScope else it.projectScope,
                    source = AiSourceUi(error = "请输入有效的口袋48成员直播回放链接"),
                    consent = AiConsentUi(),
                    danmakuSnapshot = snapshot,
                )
            }
            return
        }
        sourceJob?.cancel()
        pendingLinkAddress = address
        pendingLinkTaskId = replayDownloads.taskId(address)
        mutableState.update {
            it.copy(
                screen = AiScreen.Source,
                projectId = projectId ?: it.projectId,
                projectScope = if (projectId != null) activeScope else it.projectScope,
                source = AiSourceUi(loading = AiSourceLoad.ResolvingLink),
                consent = AiConsentUi(),
                danmakuSnapshot = snapshot,
            )
        }
        val epoch = scopeEpoch
        sourceJob = viewModelScope.launch {
            try {
                // 共享素材索引：已由编辑器或前一次分析下载过的同一回放直接复用，不再下载。
                val reusable = replayDownloads.reusableAssetId(address)
                if (reusable != null) {
                    if (epoch != scopeEpoch) return@launch
                    adoptDownloadedAsset(reusable, epoch)
                    return@launch
                }
                val media = replayDownloads.resolve(address)
                if (epoch != scopeEpoch) return@launch
                replayDownloads.submit(media)
                if (epoch != scopeEpoch) return@launch
                // 同一回放的在途请求可能由另一方发起：提交后立即绑定当前共享状态。
                onReplayState(replayDownloads.state.value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (epoch != scopeEpoch) return@launch
                Log.w(TAG, "Could not resolve replay link", error)
                mutableState.update {
                    it.copy(
                        source = it.source.copy(
                            loading = null,
                            error = error.message?.takeIf { msg -> msg.isNotBlank() } ?: "无法解析直播链接，请稍后重试",
                            canRetryLink = pendingLinkAddress != null,
                        ),
                    )
                }
            }
        }
    }

    private fun cancelSourceLoad() {
        val current = mutableState.value
        if (current.screen != AiScreen.Source) return
        when (val loading = current.source.loading) {
            null -> Unit
            AiSourceLoad.ResolvingLink -> {
                sourceJob?.cancel()
                sourceJob = null
                pendingLinkTaskId = null
                mutableState.update {
                    if (it.screen != AiScreen.Source) it
                    else it.copy(
                        source = it.source.copy(
                            loading = null,
                            error = "已取消解析回放链接，链接已保留，可重试",
                            canRetryLink = pendingLinkAddress != null,
                        ),
                    )
                }
            }
            is AiSourceLoad.Downloading -> {
                if (loading.cancelling) return
                mutableState.update {
                    if (it.screen != AiScreen.Source) it
                    else it.copy(
                        source = it.source.copy(loading = loading.copy(cancelling = true)),
                    )
                }
                pendingLinkTaskId?.let(replayDownloads::cancel)
            }
            is AiSourceLoad.Importing -> Unit
        }
    }

    private fun onReplayState(state: ReplayDownloadState) {
        val taskId = pendingLinkTaskId ?: return
        val stateTaskId = when (state) {
            ReplayDownloadState.Idle -> null
            is ReplayDownloadState.Working -> state.id
            is ReplayDownloadState.Saved -> state.id
            is ReplayDownloadState.Failed -> state.id
            is ReplayDownloadState.Cancelled -> state.id
            is ReplayDownloadState.Interrupted -> state.id
        }
        if (stateTaskId != taskId) return
        val epoch = scopeEpoch
        when (state) {
            is ReplayDownloadState.Working -> {
                mutableState.update {
                    if (it.screen == AiScreen.Source) {
                        it.copy(
                            source = it.source.copy(
                                loading = AiSourceLoad.Downloading(state.progress, cancelling = state.cancelling),
                                error = null,
                            ),
                        )
                    } else it
                }
            }
            is ReplayDownloadState.Saved -> {
                pendingLinkTaskId = null
                viewModelScope.launch { adoptDownloadedAsset(state.assetId, epoch) }
            }
            is ReplayDownloadState.Failed -> {
                pendingLinkTaskId = null
                mutableState.update {
                    it.copy(
                        source = it.source.copy(
                            loading = null,
                            error = state.message,
                            canRetryLink = pendingLinkAddress != null,
                        ),
                    )
                }
            }
            is ReplayDownloadState.Cancelled -> {
                pendingLinkTaskId = null
                mutableState.update {
                    it.copy(
                        source = it.source.copy(
                            loading = null,
                            error = "已取消回放下载，链接已保留，可重试",
                            canRetryLink = pendingLinkAddress != null,
                        ),
                    )
                }
                // 显式取消后清理临时分片与 journal；保留链接用于重新开始，不留下未完成文件。
                viewModelScope.launch { replayDownloads.discard(state.id) }
            }
            is ReplayDownloadState.Interrupted -> {
                pendingLinkTaskId = null
                mutableState.update {
                    it.copy(
                        source = it.source.copy(
                            loading = null,
                            error = "回放下载已中断，链接已保留，可重试",
                            canRetryLink = pendingLinkAddress != null,
                        ),
                    )
                }
            }
            ReplayDownloadState.Idle -> Unit
        }
    }

    private suspend fun adoptDownloadedAsset(assetId: String, epoch: Long) {
        val asset = try {
            assets.verify(assetId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not verify downloaded replay", error)
            null
        }
        if (epoch != scopeEpoch) return
        if (asset == null || !asset.available) {
            mutableState.update {
                it.copy(
                    source = it.source.copy(
                        loading = null,
                        error = "未找到已下载的回放素材",
                        canRetryLink = pendingLinkAddress != null,
                    ),
                )
            }
            return
        }
        val snapshot = pendingLinkDanmakuSnapshot ?: runtime.danmakuSnapshot
        val linkLiveId = pendingLinkAddress?.let(SharedLink::liveIdInUrl)
            ?: AiLiveLookupRules.liveIdFromSourceId(asset.sourceId)
        applySelectedAsset(
            asset = asset,
            fromReplay = true,
            projectId = mutableState.value.projectId,
            danmakuSnapshot = snapshot,
            liveId = linkLiveId,
        )
        pendingLinkDanmakuSnapshot = null
    }

    private fun importSource(uri: String) {
        sourceJob?.cancel()
        mutableState.update {
            it.copy(
                screen = AiScreen.Source,
                source = it.source.copy(
                    loading = AiSourceLoad.Importing(com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress.Inspecting),
                    error = null,
                ),
                consent = AiConsentUi(),
            )
        }
        val epoch = scopeEpoch
        sourceJob = viewModelScope.launch {
            try {
                val asset = assets.import(uri) { progress ->
                    if (epoch == scopeEpoch) {
                        mutableState.update {
                            if (it.screen == AiScreen.Source) {
                                it.copy(source = it.source.copy(loading = AiSourceLoad.Importing(progress)))
                            } else it
                        }
                    }
                }
                if (epoch != scopeEpoch) return@launch
                if (!asset.available) {
                    mutableState.update {
                        it.copy(source = it.source.copy(loading = null, asset = null, error = "素材不可读，请检查权限或重新选择"))
                    }
                    return@launch
                }
                applySelectedAsset(asset, fromReplay = false, projectId = mutableState.value.projectId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (epoch != scopeEpoch) return@launch
                Log.w(TAG, "Could not import AI source video", error)
                mutableState.update {
                    it.copy(source = it.source.copy(loading = null, asset = null, error = "无法读取所选视频，请重新选择"))
                }
            }
        }
    }

    fun analyzeVideo(asset: VideoAsset, projectId: String? = null, liveId: String? = null) {
        val resolvedLiveId = liveId?.takeIf(AiLiveLookupRules::isValidLiveId)
            ?: AiLiveLookupRules.liveIdFromSourceId(asset.sourceId)
        if (cloudBlocksNewAnalysis(resolvedLiveId)) return
        if (runtime.serviceEnabled && asset.available) {
            applySelectedAsset(asset, fromReplay = false, projectId = projectId, liveId = resolvedLiveId)
        }
    }

    /**
     * 工作台 AI 面板的显式开始入口：绑定当前项目素材与不可变弹幕快照，并直接进入分析授权。
     * 只做本地状态准备，不上传、不创建任务、不产生费用；未登录或能力不足时由既有门禁路由到对应状态。
     */
    fun prepareProjectAnalysis(
        asset: VideoAsset,
        projectId: String?,
        danmakuSnapshot: AiDanmakuSnapshot? = runtime.danmakuSnapshot,
        liveId: String? = null,
    ) {
        if (!runtime.serviceEnabled || !asset.available) return
        val resolvedLiveId = liveId?.takeIf(AiLiveLookupRules::isValidLiveId)
            ?: AiLiveLookupRules.liveIdFromSourceId(asset.sourceId)
        if (cloudBlocksNewAnalysis(resolvedLiveId)) return
        // 保留在途任务跟踪，禁止开始新分析时静默覆盖上传/云端任务。
        if (mutableState.value.hasActiveAiWork()) return
        applySelectedAsset(
            asset = asset,
            fromReplay = resolvedLiveId != null,
            projectId = projectId,
            danmakuSnapshot = danmakuSnapshot,
            liveId = resolvedLiveId,
        )
        confirmSource()
    }

    private fun applySelectedAsset(
        asset: VideoAsset,
        fromReplay: Boolean,
        projectId: String? = null,
        danmakuSnapshot: AiDanmakuSnapshot? = runtime.danmakuSnapshot,
        liveId: String? = null,
    ) {
        val resolvedLiveId = liveId?.takeIf(AiLiveLookupRules::isValidLiveId)
            ?: AiLiveLookupRules.liveIdFromSourceId(asset.sourceId)
        if (resolvedLiveId != currentLiveId) {
            cloudJob?.cancel()
            cloudJob = null
            cloudGeneration++
            // 首次进入授权页前可能已查询过该项目。保留查询键，账号或素材变化仍由 cloudKey 区分。
            cloudContext = cloudContext?.takeIf { it.liveId == resolvedLiveId && it.projectId == projectId }
            if (cloudContext == null) cloudCheckedKey = null
        }
        currentLiveId = resolvedLiveId
        // 更换/重新选择素材视为新流程：旧任务结果与授权状态不沿用，避免跨素材串台。
        advanceTaskNavigation()
        pendingRecoveryConfirmation = null
        fakeSimulationJob?.cancel()
        pollJob?.cancel()
        sourceJob?.cancel()
        sourceJob = null
        linkedAssetFingerprint = asset.fingerprint
        resultSourceFingerprint = null
        lastRequest = null
        lastRequestTaskId = null
        lastTaskId = null
        reanalysisOperationId = null
        pendingReanalysisRequest = null
        reanalysisGuard = null
        reanalysisGuardLoadFailed = false
        hasFreshSourceSelection = true
        pendingLinkTaskId = null
        pendingLinkAddress = null
        pendingLinkDanmakuSnapshot = null
        clearSavedJob()
        mutableState.update {
            it.copy(
                screen = AiScreen.Source,
                projectId = projectId,
                projectScope = projectId?.let { activeScope },
                danmakuSnapshot = danmakuSnapshot,
                source = AiSourceUi(asset = asset, fromReplay = fromReplay, error = null),
                consent = AiConsentUi(),
                job = AiJobUi(),
                results = AiResultsUi(),
                reanalysis = AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
                preview = AiPreviewUi(),
                cloud = it.cloud.takeIf { cloud ->
                    cloud.liveId == resolvedLiveId && cloud.phase != AiCloudRecoveryPhase.Checking &&
                        cloud.phase != AiCloudRecoveryPhase.Restoring
                } ?: AiCloudRecoveryUi(liveId = resolvedLiveId),
            )
        }
        routeAfterMaterialReady()
    }

    private fun routeAfterMaterialReady() {
        val current = mutableState.value
        when (val session = current.session) {
            is AiSessionState.Active -> {
                if (current.gate.canAnalyze) {
                    mutableState.update { it.copy(screen = AiScreen.Source) }
                } else {
                    mutableState.update { it.copy(screen = AiScreen.Blocked) }
                }
            }
            is AiSessionState.Expired -> {
                returnAfterLogin = AiReturnTarget.ResumeJob.takeIf { current.hasJobState } ?: AiReturnTarget.Source
                mutableState.update {
                    it.copy(
                        screen = if (it.hasJobState) AiScreen.Expired else AiScreen.Login,
                        login = it.login.copy(
                            serverInput = session.scope.server.baseUrl,
                            username = session.scope.account,
                            password = "",
                            error = null,
                        ),
                    )
                }
            }
            AiSessionState.LoggedOut -> {
                returnAfterLogin = AiReturnTarget.Source
                mutableState.update { it.copy(screen = AiScreen.Login, login = it.login.copy(error = null)) }
            }
        }
    }

    private fun confirmSource() {
        val current = mutableState.value
        if (current.screen != AiScreen.Source) return
        if (!current.source.readyForConsent) {
            val message = when {
                current.source.asset == null -> "请先选择本地视频或回放"
                !current.source.asset.available -> "素材不可读，请重新选择"
                else -> "该视频没有音轨，无法进行 AI 分析"
            }
            mutableState.update { it.copy(source = it.source.copy(error = message)) }
            return
        }
        val session = current.session
        if (session !is AiSessionState.Active) {
            returnAfterLogin = AiReturnTarget.Source
            mutableState.update { it.copy(screen = AiScreen.Login) }
            return
        }
        if (!current.gate.canAnalyze) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        mutableState.update {
            it.copy(screen = AiScreen.Consent, consent = AiConsentUi())
        }
    }

    // ---- Consent ----

    private fun toggleDanmakuUpload() {
        val current = mutableState.value
        if (current.screen != AiScreen.Consent || current.consent.submitting) return
        if (!canUploadDanmaku(current)) return
        mutableState.update {
            it.copy(consent = it.consent.copy(uploadDanmaku = !it.consent.uploadDanmaku, error = null))
        }
    }

    private fun canUploadDanmaku(state: AiWorkspaceUiState): Boolean {
        val snapshot = state.danmakuSnapshot ?: return false
        val asset = state.source.asset ?: return false
        if (snapshot.danmaku.items.isEmpty()) return false
        if (!state.gate.canSubmitInlineDanmaku) return false
        return AiDanmakuRules.summarize(snapshot.danmaku, durationMsOf(asset)).submittedCount > 0
    }

    private fun durationMsOf(asset: VideoAsset): Long =
        asset.metadata.durationUs.coerceAtLeast(0L) / 1_000L

    private fun buildRequest(state: AiWorkspaceUiState): AiAudioUploadRequest? {
        val asset = state.source.asset ?: return null
        val snapshot = state.danmakuSnapshot
        val danmaku = if (state.consent.uploadDanmaku && snapshot != null && canUploadDanmaku(state)) {
            snapshot.danmaku
        } else {
            AiDanmaku.None
        }
        val options = AiCreateOptions(language = "zh", highlights = state.gate.canRequestHighlights)
        return AiAudioUploadRequest(
            assetId = asset.id,
            danmaku = danmaku,
            options = options,
            liveId = currentLiveId?.takeIf { liveLookupSupported != false },
        )
    }

    private fun confirmAnalysis() {
        val current = mutableState.value
        if (current.screen != AiScreen.Consent || current.consent.submitting) return
        if (!current.consent.agreed) {
            mutableState.update {
                it.copy(consent = it.consent.copy(error = "请先确认同意本次上传与分析"))
            }
            return
        }
        val session = current.session
        if (session !is AiSessionState.Active) {
            returnAfterLogin = AiReturnTarget.Source
            mutableState.update { it.copy(screen = AiScreen.Login) }
            return
        }
        if (!current.gate.canAnalyze) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        if (!current.source.readyForConsent) {
            mutableState.update { it.copy(consent = it.consent.copy(error = "素材不可用或没有音轨，请返回重新选择")) }
            return
        }
        if (cloudBlocksNewAnalysis(currentLiveId)) {
            mutableState.update {
                it.copy(consent = it.consent.copy(submitting = false, error = CLOUD_EXISTING_JOB_MESSAGE))
            }
            openRestoredCloudJobIfNeeded()
            return
        }
        if (cloudNeedsExplicitNewAnalysisConfirmation(currentLiveId)) {
            mutableState.update {
                it.copy(consent = it.consent.copy(showNewAnalysisDialog = true, error = null))
            }
            return
        }
        val request = buildRequest(current) ?: return
        val existingTask = lastTaskId?.takeIf { lastRequestTaskId == it && it == current.job.uploadTaskId }
        val hasExistingAnalysis = existingTask != null && lastRequest == request &&
            (current.job.status != null || current.job.uploadTask is AiUploadTaskState.Completed)
        if (hasExistingAnalysis) {
            // 已有同参数任务：需要用户明确确认后才可使用 forceNew = true 发起新分析。
            mutableState.update { it.copy(consent = it.consent.copy(showNewAnalysisDialog = true, error = null)) }
            return
        }
        submitUpload(request, forceNew = false)
    }

    private fun submitCurrentRequest(forceNew: Boolean) {
        val current = mutableState.value
        if (!current.consent.agreed || current.consent.submitting) return
        val request = buildRequest(current) ?: return
        submitUpload(request, forceNew)
    }

    private fun submitUpload(request: AiAudioUploadRequest, forceNew: Boolean) {
        if (!runtime.serviceEnabled) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        if (cloudBlocksNewAnalysis(currentLiveId) ||
            (!forceNew && cloudNeedsExplicitNewAnalysisConfirmation(currentLiveId))
        ) {
            mutableState.update {
                it.copy(
                    consent = it.consent.copy(submitting = false, error = CLOUD_EXISTING_JOB_MESSAGE),
                    screen = if (it.job.jobId != null) it.screen else AiScreen.Recovering,
                )
            }
            return
        }
        advanceTaskNavigation()
        pendingRecoveryConfirmation = null
        val context = currentContext()
        if (context == null) {
            mutableState.update { it.copy(screen = AiScreen.Login) }
            return
        }
        val current = mutableState.value
        mutableState.update { it.copy(consent = it.consent.copy(submitting = true, error = null)) }
        val bindingOperationId = runtime.newOperationId()
        val bindingProjectId = current.projectId
        val bindingAsset = current.source.asset
        viewModelScope.launch {
            if (bindingProjectId != null && bindingAsset != null) {
                saveProjectBinding(
                    context.scope,
                    AiProjectBinding(
                        operationId = bindingOperationId,
                        projectId = bindingProjectId,
                        assetId = bindingAsset.id,
                        fingerprint = linkedAssetFingerprint ?: bindingAsset.fingerprint,
                        liveId = currentLiveId,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
            val start = try {
                uploads.submit(request, forceNew)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not submit AI audio upload", error)
                AiUploadTaskStart.Rejected(
                    AiUploadTaskError(
                        code = "submit_failed",
                        message = error.message?.takeIf { it.isNotBlank() } ?: "提交分析任务失败，请重试",
                        retryable = true,
                    ),
                )
            }
            if (!isCurrent(context)) return@launch
            when (start) {
                is AiUploadTaskStart.Started -> {
                    lastRequest = request
                    lastRequestTaskId = start.taskId
                    lastTaskId = start.taskId
                    bindingOperationIds[start.taskId] = bindingOperationId
                    if (bindingProjectId != null && bindingAsset != null) {
                        saveProjectBinding(
                            context.scope,
                            AiProjectBinding(
                                operationId = bindingOperationId,
                                projectId = bindingProjectId,
                                assetId = bindingAsset.id,
                                fingerprint = linkedAssetFingerprint ?: bindingAsset.fingerprint,
                                taskId = start.taskId,
                                liveId = currentLiveId,
                                updatedAtMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    fakeSimulationJob?.cancel()
                    fakeSimulationJob = null
                    pollJob?.cancel()
                    pollJob = null
                    val asset = mutableState.value.source.asset
                    linkedAssetFingerprint = asset?.fingerprint ?: linkedAssetFingerprint
                    extrasSyncedFor = null
                    queueOwnerJob = null
                    restoredDanmaku = null
                    pendingRecoveryConfirmation = null
                    mutableState.update {
                        it.copy(
                            screen = AiScreen.Transfer,
                            consent = it.consent.copy(
                                submitting = false,
                                error = null,
                                showNewAnalysisDialog = false,
                            ),
                            job = AiJobUi(
                                request = request,
                                uploadTaskId = start.taskId,
                                uploadTask = start.state,
                            ),
                            results = AiResultsUi(),
                            reanalysis = AiReanalysisUi(evidenceMode = evidenceModeFor(request)),
                            preview = AiPreviewUi(),
                            review = AiReviewUi(),
                            clipExport = AiClipExportUi(),
                        )
                    }
                    persistJobIdentity()
                    if (start.state is AiUploadTaskState.Completed) {
                        beginJob(context, start.taskId, start.state.jobId)
                    }
                }
                is AiUploadTaskStart.Rejected -> {
                    mutableState.update {
                        it.copy(
                            consent = it.consent.copy(submitting = false, error = start.error.message),
                        )
                    }
                }
            }
        }
    }

    private fun evidenceModeFor(request: AiAudioUploadRequest): AiEvidenceMode = when (val danmaku = request.danmaku) {
        is AiDanmaku.Inline -> if (danmaku.items.isNotEmpty()) AiEvidenceMode.Reuse else AiEvidenceMode.None
        else -> AiEvidenceMode.None
    }

    private fun defaultEvidenceMode(): AiEvidenceMode = AiEvidenceMode.None

    private fun cancelLocalUpload() {
        val taskId = mutableState.value.job.uploadTaskId ?: return
        viewModelScope.launch {
            try {
                uploads.cancel(taskId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not cancel fake upload task", error)
            }
        }
    }

    private fun retryLocalUpload() {
        if (!runtime.serviceEnabled) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        val current = mutableState.value
        if (current.consent.submitting || current.job.verifyingOriginal) return
        val taskId = current.job.uploadTaskId
        val task = current.job.uploadTask
        val authoritativeRequest = currentAuthoritativeRequest(current)
        val decision = AiRecoveryRules.classify(task, authoritativeRequest != null)
        when (decision.kind) {
            AiRecoveryKind.CreateOutcomeUnknown, AiRecoveryKind.PendingCreate -> {
                // 可能产生/已可能产生费用的恢复动作必须绑定当前任务身份并获得明确确认。
                val context = currentContext() ?: return
                val currentTaskId = taskId ?: return
                pendingRecoveryConfirmation = RecoveryConfirmation(
                    epoch = context.epoch,
                    scope = context.scope,
                    taskId = currentTaskId,
                    navigation = context.navigation,
                    kind = decision.kind,
                )
                mutableState.update {
                    it.copy(job = it.job.copy(showVerifyOriginalDialog = true, actionMessage = null))
                }
            }
            AiRecoveryKind.ResumeUpload, AiRecoveryKind.RetryableFailure -> {
                if (taskId != null) {
                    resumeLocalUpload(taskId)
                } else {
                    mutableState.update {
                        it.copy(job = it.job.copy(actionMessage = "当前任务不可恢复；请返回重新选择素材发起分析"))
                    }
                }
            }
            AiRecoveryKind.CancelledResubmit -> {
                if (authoritativeRequest != null && taskId != null) {
                    submitCurrentRequestFromRetry(authoritativeRequest)
                } else {
                    mutableState.update {
                        it.copy(job = it.job.copy(actionMessage = "原任务缺少权威请求记录，无法直接重新提交，请返回重新选择素材发起分析"))
                    }
                }
            }
            AiRecoveryKind.NotRecoverable -> when (task) {
                is AiUploadTaskState.Working -> if (taskId != null) resumeLocalUpload(taskId)
                is AiUploadTaskState.Completed -> Unit
                is AiUploadTaskState.Cancelled -> mutableState.update {
                    it.copy(
                        job = it.job.copy(
                            actionMessage = "原任务缺少权威请求记录，无法直接重新提交，请返回重新选择素材发起分析",
                        ),
                    )
                }
                is AiUploadTaskState.Failed -> mutableState.update {
                    it.copy(
                        job = it.job.copy(
                            actionMessage = if (!task.retryable) {
                                "当前任务失败且不可重试；请返回重新选择素材发起分析"
                            } else {
                                "当前任务不可恢复；请返回重新选择素材发起分析"
                            },
                        ),
                    )
                }
                else -> mutableState.update {
                    it.copy(job = it.job.copy(actionMessage = "当前任务不可恢复；请返回重新选择素材发起分析"))
                }
            }
        }
    }

    private fun confirmVerifyOriginalRequest() {
        val pending = pendingRecoveryConfirmation ?: return
        val context = currentContext()
        val current = mutableState.value
        val matches = context != null &&
            pending.epoch == context.epoch &&
            pending.scope == context.scope &&
            pending.navigation == context.navigation &&
            current.job.uploadTaskId == pending.taskId &&
            !current.job.verifyingOriginal &&
            !current.consent.submitting
        if (!matches) {
            clearPendingRecoveryConfirmation()
            return
        }
        val decision = AiRecoveryRules.classify(
            current.job.uploadTask,
            currentAuthoritativeRequest(current) != null,
        )
        if (!decision.requiresExplicitConfirmation || decision.kind != pending.kind) {
            clearPendingRecoveryConfirmation()
            return
        }
        // 先同步消费确认令牌并置为处理中，连续点击/重复事件不会再次发起恢复请求。
        pendingRecoveryConfirmation = null
        mutableState.update {
            it.copy(
                job = it.job.copy(
                    showVerifyOriginalDialog = false,
                    verifyingOriginal = true,
                    actionMessage = null,
                ),
            )
        }
        resumeLocalUpload(pending.taskId, verifying = true)
    }

    /**
     * 对已有的可恢复本地任务调用 [AiAudioUploads.resume]，复用原 taskId 与幂等创建身份。
     * 不复用新 submit，避免真实协调器返回原失败/中断记录而不启动，或重复创建付费任务。
     */
    private fun resumeLocalUpload(taskId: String, verifying: Boolean = false) {
        val context = currentContext() ?: return
        val current = mutableState.value
        if (current.job.uploadTaskId != taskId) return
        if (!isCurrent(context)) return
        if (!resumingTaskIds.add(taskId)) return
        mutableState.update {
            if (it.job.uploadTaskId != taskId) it
            else it.copy(
                job = it.job.copy(
                    actionMessage = null,
                    verifyingOriginal = verifying || it.job.verifyingOriginal,
                ),
            )
        }
        viewModelScope.launch {
            try {
                if (!isCurrent(context) || mutableState.value.job.uploadTaskId != taskId) return@launch
                val resumed = try {
                    uploads.resume(taskId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not resume AI upload task", error)
                    false
                }
                if (!isCurrent(context) || mutableState.value.job.uploadTaskId != taskId) return@launch
                if (!resumed) {
                    mutableState.update {
                        it.copy(
                            job = it.job.copy(
                                actionMessage = "当前任务无法恢复；请返回重新选择素材发起分析",
                                verifyingOriginal = false,
                            ),
                        )
                    }
                    return@launch
                }
                val latest = uploads.states.value[taskId]
                if (latest != null) {
                    mutableState.update { state ->
                        if (state.job.uploadTaskId != taskId) state
                        else state.copy(
                            screen = if (state.screen == null || state.screen == AiScreen.Transfer) {
                                AiScreen.Transfer
                            } else {
                                state.screen
                            },
                            job = state.job.copy(
                                uploadTask = latest,
                                actionMessage = null,
                                verifyingOriginal = false,
                            ),
                        )
                    }
                    if (latest is AiUploadTaskState.Completed && mutableState.value.job.jobId == null) {
                        beginJob(context, taskId, latest.jobId)
                    }
                } else {
                    mutableState.update {
                        if (it.job.uploadTaskId != taskId) it
                        else it.copy(job = it.job.copy(verifyingOriginal = false))
                    }
                }
            } finally {
                resumingTaskIds.remove(taskId)
            }
        }
    }

    /**
     * 从任务中心定向打开原 AI 任务：只读取当前账号的本地绑定/快照/上传记录，
     * 不调用 submit/resume/create/retry，也不切换编辑器项目。
     * 切换任务会推进导航代次并取消旧任务的页面读取；迟到的 A→B→A 响应按代次丢弃。
     */
    private fun openTaskFromCenter(event: AiEvent.OpenTaskFromCenter) {
        val current = mutableState.value
        val activeScope = current.activeScope ?: return
        if (activeScope != event.scope) return
        // 新任务打开：推进导航代次，取消旧任务读取与页面同步；不取消真实后台上传/导出任务。
        advanceTaskNavigation()
        pollJob?.cancel()
        pollJob = null
        fakeSimulationJob?.cancel()
        fakeSimulationJob = null
        resetTaskScopedContextForOpen(event)
        val context = currentContext() ?: return
        taskOpenJob = viewModelScope.launch {
            if (!isCurrent(context)) return@launch
            var jobId = event.jobId
            var uploadState: AiUploadTaskState? = null
            if (jobId == null && event.taskId != null) {
                uploadState = try {
                    uploads.taskState(event.scope, event.taskId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read AI upload task for task center", error)
                    null
                }
                if (!isCurrent(context)) return@launch
                if (uploadState is AiUploadTaskState.Completed) jobId = uploadState.jobId
            }
            if (!isCurrent(context)) return@launch

            val binding = try {
                if (jobId != null) {
                    projectBindings.loadByJob(event.scope, jobId)
                        ?: event.taskId?.let { projectBindings.loadByTask(event.scope, it) }
                } else {
                    event.taskId?.let { projectBindings.loadByTask(event.scope, it) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not read AI task binding", error)
                null
            }
            if (!isCurrent(context)) return@launch
            val contextTaskId = event.taskId ?: binding?.taskId
            val record = if (contextTaskId != null) {
                try {
                    uploads.taskRecord(event.scope, contextTaskId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read AI task record", error)
                    null
                }
            } else null
            if (!isCurrent(context)) return@launch
            val effectiveProjectId = event.projectId ?: binding?.projectId
            val effectiveAssetId = record?.assetId ?: binding?.assetId ?: contextTaskId?.let { taskId ->
                try {
                    uploads.assetIdFor(taskId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read AI upload asset id", error)
                    null
                }
            }
            val asset = effectiveAssetId?.let { id ->
                try {
                    assets.verify(id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not verify AI task asset", error)
                    null
                }
            }
            if (!isCurrent(context)) return@launch
            val assetUnavailable = asset == null || !asset.available
            val sourceUi = AiSourceUi(
                asset = asset,
                fromReplay = false,
                error = if (assetUnavailable) MISSING_ASSET_MESSAGE else null,
            )
            val contextRequest = record?.request
            if (jobId != null) {
                val snapshot = try {
                    repository.jobSnapshot(jobId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read AI job snapshot for task center", error)
                    null
                }
                if (!isCurrent(context)) return@launch
                val state = snapshot?.status?.status
                val terminalSnapshot = snapshot?.takeIf { it.status.status.isTerminal }
                val screen = when {
                    !runtime.serviceEnabled ->
                        if (snapshot?.result != null) {
                            if (state == AiJobState.PartialFailed || state == AiJobState.Failed) {
                                AiScreen.Partial
                            } else {
                                AiScreen.Results
                            }
                        } else {
                            AiScreen.Blocked
                        }
                    snapshot == null -> AiScreen.Running
                    state == AiJobState.Completed -> AiScreen.Results
                    state == AiJobState.PartialFailed || state == AiJobState.Failed || state == AiJobState.Cancelled ->
                        AiScreen.Partial
                    else -> AiScreen.Running
                }
                lastRequest = contextRequest
                lastRequestTaskId = contextTaskId
                lastTaskId = contextTaskId
                currentLiveId = binding?.liveId
                    ?: AiLiveLookupRules.liveIdFromSourceId(asset?.sourceId)
                    ?: contextRequest?.liveId
                linkedAssetFingerprint = record?.sourceFingerprint ?: asset?.fingerprint
                resultSourceFingerprint = snapshot?.source?.sourceFingerprint ?: snapshot?.result?.sourceFingerprint
                restoredDanmaku = (contextRequest?.danmaku as? AiDanmaku.Inline)
                extrasSyncedFor = null
                queueOwnerJob = null
                binding?.taskId?.let { bindingOperationIds[it] = binding.operationId }
                mutableState.update { existing ->
                    if (!isCurrent(context)) existing
                    else existing.copy(
                        projectId = effectiveProjectId,
                        projectScope = if (effectiveProjectId != null) event.scope else null,
                        screen = screen,
                        source = sourceUi,
                        consent = AiConsentUi(),
                        results = if (terminalSnapshot != null) {
                            existing.results.copy(
                                tab = defaultResultTab(terminalSnapshot.status, terminalSnapshot.result),
                            )
                        } else {
                            AiResultsUi()
                        },
                        job = AiJobUi(
                            request = contextRequest,
                            uploadTaskId = contextTaskId,
                            uploadTask = uploadState,
                            jobId = jobId,
                            status = snapshot?.status,
                            snapshot = snapshot,
                            result = snapshot?.result,
                            revision = snapshot?.status?.revision ?: 0L,
                            resultVersion = snapshot?.latestResultVersion ?: 0L,
                            offline = false,
                            syncError = null,
                            actionMessage = if (assetUnavailable) MISSING_ASSET_MESSAGE else null,
                        ),
                        reanalysis = AiReanalysisUi(
                            evidenceMode = contextRequest?.let(::evidenceModeFor) ?: defaultEvidenceMode(),
                        ),
                        preview = AiPreviewUi(),
                        review = AiReviewUi(),
                        clipExport = AiClipExportUi(),
                    )
                }
                persistJobIdentity()
                loadReanalysisGuardFor(context, jobId)
                if (!isCurrent(context)) return@launch
                snapshot?.result?.let { ensureJobExtras(context, jobId, it) }
                if (event.openClipQueue) {
                    restoreClipQueueForTask(context, jobId)
                }
                if (snapshot == null && foreground && runtime.serviceEnabled) {
                    syncJobInternal(context, jobId)
                    if (isCurrent(context) && mutableState.value.job.jobId == jobId &&
                        mutableState.value.job.status?.status?.isTerminal != true
                    ) {
                        schedulePoll(context, jobId)
                    }
                }
            } else if (event.taskId != null && uploadState != null) {
                lastRequest = contextRequest
                lastRequestTaskId = event.taskId
                lastTaskId = event.taskId
                currentLiveId = binding?.liveId
                    ?: AiLiveLookupRules.liveIdFromSourceId(asset?.sourceId)
                    ?: contextRequest?.liveId
                linkedAssetFingerprint = record?.sourceFingerprint ?: asset?.fingerprint
                resultSourceFingerprint = null
                restoredDanmaku = (contextRequest?.danmaku as? AiDanmaku.Inline)
                extrasSyncedFor = null
                queueOwnerJob = null
                binding?.taskId?.let { bindingOperationIds[it] = binding.operationId }
                mutableState.update { existing ->
                    if (!isCurrent(context)) existing
                    else existing.copy(
                        projectId = effectiveProjectId,
                        projectScope = if (effectiveProjectId != null) event.scope else null,
                        screen = if (!runtime.serviceEnabled) AiScreen.Blocked else AiScreen.Transfer,
                        source = sourceUi,
                        consent = AiConsentUi(),
                        job = AiJobUi(
                            request = contextRequest,
                            uploadTaskId = event.taskId,
                            uploadTask = uploadState,
                            actionMessage = if (assetUnavailable) MISSING_ASSET_MESSAGE else null,
                        ),
                        results = AiResultsUi(),
                        reanalysis = AiReanalysisUi(
                            evidenceMode = contextRequest?.let(::evidenceModeFor) ?: defaultEvidenceMode(),
                        ),
                        preview = AiPreviewUi(),
                        review = AiReviewUi(),
                        clipExport = AiClipExportUi(),
                    )
                }
                persistJobIdentity()
            } else {
                // 任务记录已不存在：不继承旧上下文，返回安全页面。
                if (isCurrent(context)) {
                    mutableState.update { it.copy(screen = null) }
                }
            }
        }
    }

    /** 打开新任务前清空旧任务专属的请求、素材、项目关联、确认与临时 UI 状态。 */
    private fun resetTaskScopedContextForOpen(event: AiEvent.OpenTaskFromCenter) {
        lastRequest = null
        lastRequestTaskId = null
        lastTaskId = null
        linkedAssetFingerprint = null
        resultSourceFingerprint = null
        reanalysisOperationId = null
        pendingReanalysisRequest = null
        reanalysisGuard = null
        reanalysisGuardLoadFailed = false
        extrasSyncedFor = null
        queueOwnerJob = null
        restoredDanmaku = null
        bindingOperationIds.clear()
        pendingRecoveryConfirmation = null
        cloudJob?.cancel()
        cloudJob = null
        cloudGeneration++
        cloudCheckedKey = null
        currentLiveId = null
        clearSavedJob()
        mutableState.update { existing ->
            existing.copy(
                projectId = event.projectId,
                projectScope = if (event.projectId != null) event.scope else null,
                screen = AiScreen.Running,
                source = AiSourceUi(),
                consent = AiConsentUi(),
                job = AiJobUi(),
                results = AiResultsUi(),
                reanalysis = AiReanalysisUi(evidenceMode = defaultEvidenceMode()),
                preview = AiPreviewUi(),
                review = AiReviewUi(),
                clipExport = AiClipExportUi(),
                cloud = AiCloudRecoveryUi(),
            )
        }
    }

    private suspend fun restoreClipQueueForTask(context: ActionContext, jobId: String) {
        try {
            clipExports.restore(context.scope, jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not restore AI clip export queue", error)
        }
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        queueOwnerJob = jobId
        val restoredQueue = clipExports.state.value?.takeIf { it.jobId == jobId }
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(
                screen = AiScreen.Batch,
                clipExport = state.clipExport.copy(
                    confirming = false,
                    preparing = false,
                    starting = false,
                    preparation = null,
                    queue = restoredQueue,
                    queueError = restoredQueue?.loadError,
                ),
            )
        }
    }

    private fun submitCurrentRequestFromRetry(request: AiAudioUploadRequest) {
        if (!runtime.serviceEnabled) return
        val before = mutableState.value
        val startingTaskId = before.job.uploadTaskId ?: return
        if (before.job.verifyingOriginal || before.consent.submitting) return
        val authoritative = currentAuthoritativeRequest(before)
        if (authoritative != request) {
            mutableState.update {
                it.copy(job = it.job.copy(actionMessage = "当前任务缺少可验证的权威请求，已取消重新提交"))
            }
            return
        }
        advanceTaskNavigation()
        pendingRecoveryConfirmation = null
        val context = currentContext() ?: return
        mutableState.update { it.copy(consent = it.consent.copy(submitting = true, error = null)) }
        viewModelScope.launch {
            if (!isCurrent(context) || mutableState.value.job.uploadTaskId != startingTaskId) return@launch
            val start = try {
                uploads.submit(request, forceNew = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiUploadTaskStart.Rejected(AiUploadTaskError("submit_failed", "提交分析任务失败，请重试", true))
            }
            if (!isCurrent(context) || mutableState.value.job.uploadTaskId != startingTaskId) return@launch
            when (start) {
                is AiUploadTaskStart.Started -> {
                    lastRequest = request
                    lastRequestTaskId = start.taskId
                    lastTaskId = start.taskId
                    extrasSyncedFor = null
                    queueOwnerJob = null
                    restoredDanmaku = null
                    pendingRecoveryConfirmation = null
                    mutableState.update {
                        it.copy(
                            screen = AiScreen.Transfer,
                            consent = it.consent.copy(
                                submitting = false,
                                error = null,
                            ),
                            job = AiJobUi(request = request, uploadTaskId = start.taskId, uploadTask = start.state),
                            results = AiResultsUi(),
                            reanalysis = AiReanalysisUi(evidenceMode = evidenceModeFor(request)),
                            preview = AiPreviewUi(),
                            review = AiReviewUi(),
                            clipExport = AiClipExportUi(),
                        )
                    }
                    persistJobIdentity()
                    if (start.state is AiUploadTaskState.Completed) {
                        beginJob(context, start.taskId, start.state.jobId)
                    }
                }
                is AiUploadTaskStart.Rejected -> {
                    mutableState.update {
                        it.copy(
                            screen = AiScreen.Transfer,
                            consent = it.consent.copy(submitting = false, error = start.error.message),
                            job = it.job.copy(actionMessage = start.error.message),
                        )
                    }
                }
            }
        }
    }

    private fun onUploadStates(states: Map<String, AiUploadTaskState>) {
        val current = mutableState.value
        val taskId = current.job.uploadTaskId ?: return
        val task = states[taskId] ?: return
        mutableState.update { state ->
            if (state.job.uploadTaskId != taskId) state
            else state.copy(job = state.job.copy(uploadTask = task))
        }
        if (task is AiUploadTaskState.Completed) {
            val context = currentContext() ?: return
            if (mutableState.value.job.jobId == null) {
                beginJob(context, taskId, task.jobId)
            }
        }
    }

    private fun beginJob(context: ActionContext, taskId: String, jobId: String) {
        if (!isCurrent(context)) return
        recordProjectBindingJob(context, taskId, jobId)
        mutableState.update {
            if (it.job.uploadTaskId != taskId) it
            else it.copy(
                // 用户离开 AI 页面时保持首页不变，后台任务继续推进，仅更新任务状态。
                screen = if (it.screen == AiScreen.Transfer || it.screen == AiScreen.Running) AiScreen.Running else it.screen,
                job = it.job.copy(
                    jobId = jobId,
                    status = null,
                    snapshot = null,
                    result = null,
                    revision = 0L,
                    resultVersion = 0L,
                    syncError = null,
                    offline = false,
                    retrying = false,
                    cancelling = false,
                    actionMessage = null,
                    showCancelDialog = false,
                    fakeSimulation = null,
                ),
                results = AiResultsUi(),
                review = AiReviewUi(),
                clipExport = AiClipExportUi(),
            )
        }
        extrasSyncedFor = null
        restoredDanmaku = null
        persistJobIdentity()
        if (runtime.fakeMode) {
            startFakeCloudSimulation(context, jobId)
        } else {
            viewModelScope.launch { syncJobInternal(context, jobId) }
        }
    }

    private fun startFakeCloudSimulation(context: ActionContext, jobId: String, startIndex: Int = 0) {
        fakeSimulationJob?.cancel()
        val phases = listOf(
            AiCloudPhase.Transcribing,
            AiCloudPhase.Summarizing,
            AiCloudPhase.Highlighting,
            AiCloudPhase.Syncing,
        )
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(job = state.job.copy(fakeSimulation = AiFakeCloudSimulation(phases, startIndex)))
        }
        fakeSimulationJob = viewModelScope.launch {
            for (index in startIndex..phases.lastIndex) {
                delay(runtime.fakeCloudStageDelayMs)
                if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
                if (index < phases.size - 1) {
                    val next = index + 1
                    mutableState.update { state ->
                        if (state.job.jobId != jobId) state
                        else state.copy(job = state.job.copy(fakeSimulation = AiFakeCloudSimulation(phases, next)))
                    }
                }
            }
            syncJobInternal(context, jobId)
        }
    }

    private fun fakeFinishSimulation() {
        if (!runtime.fakeMode) return
        val context = currentContext() ?: return
        val jobId = mutableState.value.job.jobId ?: return
        fakeSimulationJob?.cancel()
        fakeSimulationJob = null
        viewModelScope.launch { syncJobInternal(context, jobId) }
    }

    // ---- Job sync / results ----

    // 编辑器重新授权可能只改变可读性，也可能给同一原片分配新的素材 ID。
    internal fun restoreProjectVideo(identity: AiResultIdentity, video: VideoAsset) {
        val state = mutableState.value
        if (!video.available || video.fingerprint.isBlank() || state.resultIdentity() != identity) return
        if (state.job.result?.sourceFingerprint != video.fingerprint || state.preview.relinking) return
        if (state.source.asset == video && state.canPreviewSource && !state.preview.sourceMissing) return
        linkedAssetFingerprint = video.fingerprint
        mutableState.update {
            if (it.resultIdentity() != identity) it else it.copy(
                source = it.source.copy(asset = video),
                results = it.results.copy(projectSourceAvailable = true),
                preview = it.preview.copy(
                    prepared = false, sourceMissing = false, missingReason = null, relinkError = null,
                ),
                clipExport = if (it.clipExport.relinkRequired) {
                    it.clipExport.copy(error = null, relinkRequired = false)
                } else it.clipExport,
            )
        }
    }

    private fun openProjectResult(event: AiEvent.OpenProjectResult) {
        val previous = mutableState.getAndUpdate { state ->
            if (state.resultIdentity() != event.identity) state
            else state.copy(
                screen = AiScreen.Results,
                results = state.results.copy(tab = event.tab, projectSourceAvailable = event.projectSourceAvailable),
            )
        }
        // 编辑器看到已进入详情就不会再发 ResumeTask。仅从隐藏状态重开终态结果时补一次只读同步。
        if (previous.screen != null || !previous.job.isTerminal || previous.resultIdentity() != event.identity) return
        val context = currentContext() ?: return
        viewModelScope.launch { syncJobInternal(context, event.identity.jobId, reopenedResult = event.identity) }
    }

    // 显式重开的只读刷新不能更换用户已经开始审核的结果版本。
    private fun AiWorkspaceUiState.acceptsRefresh(identity: AiResultIdentity?): Boolean =
        identity == null || (screen == AiScreen.Results && resultIdentity() == identity)

    private fun syncCurrentJob() {
        val context = currentContext() ?: return
        val jobId = mutableState.value.job.jobId ?: return
        viewModelScope.launch { syncJobInternal(context, jobId) }
    }

    private suspend fun syncJobInternal(
        context: ActionContext,
        jobId: String,
        reopenedResult: AiResultIdentity? = null,
    ): Boolean {
        if (!runtime.serviceEnabled) return false
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return false
        if (!mutableState.value.acceptsRefresh(reopenedResult)) return false
        if (mutableState.value.job.simulatedOffline) {
            handleSyncFailure(context, jobId, AiFailure.Network("当前处于模拟离线状态"))
            return false
        }
        val result = try {
            repository.syncJob(jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not sync AI job", error)
            AiCallResult.Failure(AiFailure.Network(error.message ?: "同步失败"))
        }
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return false
        if (!mutableState.value.acceptsRefresh(reopenedResult)) return false
        return when (result) {
            is AiCallResult.Success -> {
                applySnapshot(context, jobId, result.value, reopenedResult)
                true
            }
            is AiCallResult.Failure -> {
                handleSyncFailure(context, jobId, result.failure)
                false
            }
        }
    }

    // 新版本的审核合并必须读到刚完成的本地保存。仅等待本地写入，不等待云端同步。
    private suspend fun awaitReviewSave() {
        while (mutableState.value.review.saving) {
            val pending = reviewSaveJob?.takeUnless { it.isCompleted } ?: return
            pending.join()
        }
    }

    /** 返回本次快照是否应用并解除了重新推荐保护记录。 */
    private suspend fun applySnapshot(
        context: ActionContext,
        jobId: String,
        incoming: AiJobSnapshot,
        reopenedResult: AiResultIdentity? = null,
    ): Boolean {
        awaitReviewSave()
        if (!isCurrent(context)) return false
        val current = mutableState.value
        if (current.job.jobId != jobId) return false
        if (!current.acceptsRefresh(reopenedResult)) return false
        val snapshot = bindSnapshotToLocalReplay(incoming, currentLiveId, current.source.asset)
        if (snapshot.status.jobId != jobId) return false
        val existing = current.job
        // 单调约束：旧响应迟到不得回退状态或结果。
        if (snapshot.status.revision < existing.revision) return false
        if (snapshot.latestResultVersion < existing.resultVersion && existing.result != null) return false
        val result = snapshot.result ?: existing.result
        if (result != null && result.jobId != jobId) return false
        val resultVersion = maxOf(snapshot.latestResultVersion, existing.resultVersion)
        val versionAdvanced = resultVersion > existing.resultVersion
        val activeGuard = reanalysisGuard?.takeIf { it.jobId == jobId && it.uncertain }
        val status = snapshot.status
        // 与 verifyReanalysisOutcome 共用同一判定：完整结果版本、服务端状态版本、终态、非 pending 缺一不可。
        val guardResolved = activeGuard?.isResolvedBy(status, result, snapshot.resultSyncPending) == true
        snapshot.source?.sourceFingerprint?.let { resultSourceFingerprint = it }
        resultSourceFingerprint = result?.sourceFingerprint ?: resultSourceFingerprint
        val terminal = status.status.isTerminal
        var nextScreen = current.screen
        var results = current.results
        if (terminal) {
            fakeSimulationJob?.cancel()
            fakeSimulationJob = null
            pollJob?.cancel()
            pollJob = null
            val onJobFlow = current.screen == AiScreen.Transfer ||
                current.screen == AiScreen.Running ||
                current.screen == AiScreen.Partial ||
                current.screen == AiScreen.Results
            // 用户停留在首页（screen == null）或核验/重排等页面时只更新任务状态，不擅自跳转。
            if (onJobFlow) {
                when (status.status) {
                    AiJobState.PartialFailed, AiJobState.Failed, AiJobState.Cancelled -> {
                        nextScreen = if (current.screen == AiScreen.Results) AiScreen.Results else AiScreen.Partial
                    }
                    AiJobState.Completed -> {
                        nextScreen = AiScreen.Results
                        results = results.copy(
                            tab = if (reopenedResult == null && (versionAdvanced || existing.result == null)) {
                                defaultResultTab(status, result)
                            } else results.tab,
                            filterCategory = if (versionAdvanced) null else results.filterCategory,
                        )
                    }
                    else -> Unit
                }
            } else if (current.screen == null && status.status == AiJobState.Completed) {
                results = results.copy(
                    tab = if (versionAdvanced || existing.result == null) defaultResultTab(status, result) else results.tab,
                    filterCategory = if (versionAdvanced) null else results.filterCategory,
                )
            }
        } else {
            if (current.screen == AiScreen.Transfer) nextScreen = AiScreen.Running
            // 上传期间返回后，首个云端快照也可能直接送达编辑器面板。
            if (reopenedResult == null && (nextScreen == AiScreen.Running || nextScreen == null && pollJob?.isActive != true)) {
                schedulePoll(context, jobId)
            }
        }
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(
                screen = nextScreen,
                results = results,
                reanalysis = if (guardResolved) {
                    state.reanalysis.copy(
                        outcomeProtected = false,
                        verifyingOutcome = false,
                        proceedConfirmationRequired = false,
                        message = "已核验到新的分析结果",
                    )
                } else {
                    state.reanalysis
                },
                job = state.job.copy(
                    status = status,
                    snapshot = snapshot,
                    result = result,
                    revision = maxOf(state.job.revision, status.revision),
                    resultVersion = resultVersion,
                    syncError = null,
                    offline = false,
                    actionMessage = null,
                    cancelling = !terminal && state.job.cancelling,
                    cancelFailure = state.job.cancelFailure.takeUnless { terminal },
                    showCancelDialog = !terminal && state.job.showCancelDialog,
                    fakeSimulation = if (terminal) null else state.job.fakeSimulation,
                ),
            )
        }
        if (guardResolved && activeGuard != null) {
            reanalysisGuard = null
            viewModelScope.launch { clearReanalysisGuardPersisted(context.scope, jobId, activeGuard.operationId) }
        }
        if (result != null) {
            ensureJobExtras(context, jobId, result, syncPendingReviews = reopenedResult == null)
            if (reopenedResult == null) schedulePendingReviewSyncIfNeeded(context, jobId, result)
        }
        recordProjectBindingResult(context, jobId, resultVersion)
        persistJobIdentity()
        return guardResolved
    }

    private fun defaultResultTab(status: AiJobStatus, result: com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult?): AiResultTab {
        if (result == null) return AiResultTab.Summary
        val highlightsCompleted = result.modules.highlights == AiModuleState.Completed ||
            status.modules.highlights == AiModuleState.Completed
        return if (highlightsCompleted) AiResultTab.Highlights else AiResultTab.Summary
    }

    private fun handleSyncFailure(context: ActionContext, jobId: String, failure: AiFailure) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (failure is AiFailure.SessionChanged) return
        if (failure is AiFailure.NotAuthenticated || (failure is AiFailure.Api && failure.status == 401)) {
            applySession(repository.session.value)
            return
        }
        val message = failureMessage(failure)
        val hasCachedResult = mutableState.value.job.result != null
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(
                job = state.job.copy(
                    syncError = message,
                    offline = hasCachedResult,
                    actionMessage = if (hasCachedResult) null else message,
                    fakeSimulation = if (hasCachedResult) null else state.job.fakeSimulation,
                ),
            )
        }
    }

    private fun schedulePoll(context: ActionContext, jobId: String) {
        if (!foreground) return
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (!foreground || !isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
                if (mutableState.value.job.fakeSimulation != null) continue
                syncJobInternal(context, jobId)
                if (mutableState.value.job.status?.status?.isTerminal == true) return@launch
            }
        }
    }

    private fun retryHighlights() {
        if (!runtime.serviceEnabled) return
        val current = mutableState.value
        if (current.job.retrying) return
        val jobId = current.job.jobId ?: return
        if (!current.gate.canAnalyze) return
        val retryable = current.job.status?.error?.retryable == true
        if (!retryable) return
        val context = currentContext() ?: return
        mutableState.update { it.copy(job = it.job.copy(retrying = true, actionMessage = null)) }
        viewModelScope.launch {
            val result = try {
                repository.retryJob(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiCallResult.Failure(AiFailure.Network(error.message ?: "重试失败"))
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            when (result) {
                is AiCallResult.Success -> {
                    mutableState.update { it.copy(job = it.job.copy(retrying = false)) }
                    syncJobInternal(context, jobId)
                }
                is AiCallResult.Failure -> {
                    if (result.failure is AiFailure.NotAuthenticated ||
                        (result.failure is AiFailure.Api && result.failure.status == 401)
                    ) {
                        mutableState.update { it.copy(job = it.job.copy(retrying = false)) }
                        applySession(repository.session.value)
                    } else {
                        mutableState.update {
                            it.copy(job = it.job.copy(retrying = false, actionMessage = failureMessage(result.failure)))
                        }
                    }
                }
            }
        }
    }

    private fun confirmCancelJob() {
        if (!runtime.serviceEnabled) return
        val current = mutableState.value
        if (current.job.cancelling || current.job.isTerminal) return
        val jobId = current.job.jobId ?: return
        val context = currentContext() ?: return
        val requestId = ++cancelRequestId
        mutableState.update {
            it.copy(job = it.job.copy(showCancelDialog = false, cancelling = true, cancelFailure = null, actionMessage = null))
        }
        viewModelScope.launch {
            val result = try {
                repository.cancelJob(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiCallResult.Failure(AiFailure.Network(error.message ?: "取消失败"))
            }
            // 取消属于账号下的任务，返回编辑器不应丢弃回执。换账号、换任务或已终态则丢弃。
            val latest = currentContext() ?: return@launch
            val job = mutableState.value.job
            if (latest.epoch != context.epoch || latest.scope != context.scope || requestId != cancelRequestId ||
                job.jobId != jobId || !job.cancelling || job.isTerminal
            ) return@launch
            when (result) {
                is AiCallResult.Success -> {
                    mutableState.update { it.copy(job = it.job.copy(cancelling = false)) }
                    syncJobInternal(latest, jobId)
                }
                is AiCallResult.Failure -> {
                    if (result.failure is AiFailure.NotAuthenticated ||
                        (result.failure is AiFailure.Api && result.failure.status == 401)
                    ) {
                        mutableState.update { it.copy(job = it.job.copy(cancelling = false)) }
                        applySession(repository.session.value)
                    } else {
                        mutableState.update {
                            it.copy(job = it.job.copy(cancelling = false, cancelFailure = failureMessage(result.failure)))
                        }
                    }
                }
            }
        }
    }

    private fun openResultsFromPartial() {
        val current = mutableState.value
        if (current.job.result == null) return
        val hasHighlights = current.job.result.highlights.isNotEmpty() &&
            current.job.result.modules.highlights == AiModuleState.Completed
        mutableState.update {
            it.copy(
                screen = AiScreen.Results,
                results = it.results.copy(
                    tab = if (hasHighlights) AiResultTab.Highlights else AiResultTab.Summary,
                    filterCategory = null,
                ),
            )
        }
    }

    // ---- Preview ----

    private fun previewHighlight(id: String) {
        val current = mutableState.value
        val result = current.job.result ?: return
        val highlight = result.highlights.firstOrNull { it.id == id } ?: return
        if (!AiHighlightRules.isPlayable(highlight, result.durationMs)) {
            mutableState.update { it.copy(job = it.job.copy(actionMessage = "该时间范围无效，无法定位原片")) }
            return
        }
        openPreview(AiPreviewTarget(highlight.title, highlight.startMs, highlight.endMs, highlightId = highlight.id))
    }

    private fun previewChapter(index: Int) {
        val current = mutableState.value
        val result = current.job.result ?: return
        val chapter = result.summary.chapters.getOrNull(index) ?: return
        if (!AiHighlightRules.isPlayable(chapter, result.durationMs)) {
            mutableState.update { it.copy(job = it.job.copy(actionMessage = "章节时间范围无效，无法定位原片")) }
            return
        }
        openPreview(AiPreviewTarget(chapter.title, chapter.startMs, chapter.endMs, chapterIndex = index))
    }

    private fun openPreview(target: AiPreviewTarget) {
        if (activeScope == null || !mutableState.value.canPreviewSource) return
        mutableState.update {
            it.copy(
                screen = AiScreen.Preview,
                preview = AiPreviewUi(target = target, prepared = false),
            )
        }
        verifyPreviewSource(target)
    }

    private fun verifyPreviewSource(target: AiPreviewTarget) {
        val epoch = scopeEpoch
        if (!mutableState.value.canPreviewSource) {
            updatePreviewMissing(epoch, target, "未关联原片，仅可查看分析结果")
            return
        }
        viewModelScope.launch {
            val asset = mutableState.value.source.asset
            if (asset == null) {
                updatePreviewMissing(epoch, target, "未关联原片，仅可查看分析结果")
                return@launch
            }
            val verified = try {
                assets.verify(asset.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not verify AI source asset", error)
                null
            }
            if (epoch != scopeEpoch) return@launch
            val current = mutableState.value
            if (current.preview.target != target || current.source.asset != asset) return@launch
            when {
                verified == null || !verified.available ->
                    updatePreviewMissing(epoch, target, "原片暂时不可用，仍可阅读已缓存结果；重新关联后才能定位")
                linkedAssetFingerprint != null && verified.fingerprint != linkedAssetFingerprint ->
                    updatePreviewMissing(epoch, target, "原片指纹与关联记录不一致，无法定位")
                else -> mutableState.update {
                    it.copy(
                        source = it.source.copy(asset = verified),
                        preview = it.preview.copy(
                            prepared = true,
                            sourceMissing = false,
                            missingReason = null,
                            relinkError = null,
                            relinking = false,
                        ),
                    )
                }
            }
        }
    }

    private fun updatePreviewMissing(epoch: Long, target: AiPreviewTarget, reason: String) {
        if (epoch != scopeEpoch) return
        mutableState.update { state ->
            if (state.preview.target != target) state
            else state.copy(
                preview = state.preview.copy(
                    prepared = true,
                    sourceMissing = true,
                    missingReason = reason,
                    relinking = false,
                ),
            )
        }
    }

    private fun relinkSourceFailureIfPickerExpected() {
        mutableState.update { it.copy(preview = it.preview.copy(relinkError = null)) }
    }

    private fun relinkSource(uri: String) {
        val current = mutableState.value
        if (current.screen != AiScreen.Preview && current.screen != AiScreen.Review &&
            current.screen != AiScreen.Results
        ) return
        val epoch = scopeEpoch
        mutableState.update { it.copy(preview = it.preview.copy(relinking = true, relinkError = null)) }
        viewModelScope.launch {
            val imported = try {
                assets.import(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not import relinked source", error)
                null
            }
            if (epoch != scopeEpoch) return@launch
            if (imported == null || !imported.available) {
                mutableState.update {
                    it.copy(preview = it.preview.copy(relinking = false, relinkError = "无法读取所选原片，请重试"))
                }
                return@launch
            }
            val expected = linkedAssetFingerprint
            val matches = expected != null && imported.fingerprint == expected
            if (!matches) {
                mutableState.update {
                    it.copy(
                        preview = it.preview.copy(
                            relinking = false,
                            sourceMissing = true,
                            relinkError = "原片指纹不匹配，无法关联；已缓存的分析结果仍可阅读",
                        ),
                    )
                }
                return@launch
            }
            linkedAssetFingerprint = imported.fingerprint
            mutableState.update {
                it.copy(
                    source = it.source.copy(asset = imported),
                    results = it.results.copy(projectSourceAvailable = true),
                    preview = it.preview.copy(
                        relinking = false,
                        prepared = true,
                        sourceMissing = false,
                        missingReason = null,
                        relinkError = null,
                    ),
                    clipExport = it.clipExport.copy(error = null, relinkRequired = false),
                )
            }
        }
    }

    // ---- Reanalysis ----

    private fun canReuseDanmaku(state: AiWorkspaceUiState): Boolean {
        val request = state.job.request ?: return false
        val inline = request.danmaku as? AiDanmaku.Inline ?: return false
        val duration = state.job.result?.durationMs ?: state.source.asset?.let(::durationMsOf) ?: return false
        if (inline.items.isEmpty()) return false
        return AiDanmakuRules.summarize(inline, duration).hasValidData
    }

    private fun openReanalysis() {
        val current = mutableState.value
        val result = current.job.result
        if (!AiResultRules.canReanalyze(current.gate.canReanalyzeHighlights, result)) return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        val canReuse = canReuseDanmaku(current)
        viewModelScope.launch {
            val guard = try {
                reanalysisGuardLoadFailed = false
                reanalysisGuards.load(context.scope, jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not load reanalysis guard", error)
                reanalysisGuardLoadFailed = true
                null
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            val uncertain = guard?.takeIf { it.uncertain }
            if (uncertain != null) {
                reanalysisGuard = uncertain
                reanalysisOperationId = uncertain.operationId
                pendingReanalysisRequest = uncertain.request
                mutableState.update {
                    it.copy(
                        screen = AiScreen.Reanalysis,
                        reanalysis = AiReanalysisUi(
                            budget = uncertain.request.preferences.reviewBudget,
                            prefer = uncertain.request.preferences.prefer,
                            avoid = uncertain.request.preferences.avoid,
                            evidenceMode = evidenceModeForRequest(uncertain.request),
                            outcomeProtected = true,
                            message = OUTCOME_PROTECTED_MESSAGE,
                        ),
                    )
                }
            } else if (reanalysisGuardLoadFailed) {
                // 保护记录无法读取时 fail-closed：不生成新操作 ID，并暂停重新推荐直到可确认状态。
                reanalysisGuard = null
                reanalysisOperationId = null
                pendingReanalysisRequest = null
                mutableState.update {
                    it.copy(
                        screen = AiScreen.Reanalysis,
                        reanalysis = AiReanalysisUi(
                            evidenceMode = if (canReuse) AiEvidenceMode.Reuse else AiEvidenceMode.None,
                            outcomeProtected = true,
                            message = "无法读取上次操作保护记录，已暂停新的重新推荐；请稍后重试。",
                        ),
                    )
                }
            } else {
                reanalysisGuard = null
                reanalysisOperationId = runtime.newOperationId()
                pendingReanalysisRequest = null
                mutableState.update {
                    it.copy(
                        screen = AiScreen.Reanalysis,
                        reanalysis = AiReanalysisUi(
                            evidenceMode = if (canReuse) AiEvidenceMode.Reuse else AiEvidenceMode.None,
                        ),
                    )
                }
            }
        }
    }

    private fun evidenceModeForRequest(request: AiReanalysisRequest): AiEvidenceMode = when (request.danmaku) {
        AiDanmaku.Reuse -> AiEvidenceMode.Reuse
        else -> AiEvidenceMode.None
    }

    private fun submitReanalysis() {
        val current = mutableState.value
        if (current.screen != AiScreen.Reanalysis || current.reanalysis.submitting) return
        if (current.reanalysis.outcomeProtected || current.reanalysis.proceedConfirmationRequired ||
            current.reanalysis.verifyingOutcome || current.reanalysis.authorizationRejected
        ) return
        if (reanalysisGuardLoadFailed) return
        val jobId = current.job.jobId ?: return
        val result = current.job.result ?: return
        if (!current.gate.canReanalyzeHighlights) return
        val activeGuard = reanalysisGuard
        if (activeGuard != null && activeGuard.uncertain && activeGuard.jobId == jobId) return
        val preferences = if (current.gate.canChooseReviewBudget) {
            current.reanalysis.preferences
        } else {
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences()
        }
        val danmaku = when (current.reanalysis.evidenceMode) {
            AiEvidenceMode.Reuse -> if (canReuseDanmaku(current)) AiDanmaku.Reuse else AiDanmaku.None
            AiEvidenceMode.None -> AiDanmaku.None
        }
        val request = AiReanalysisRequest(
            baseResultVersion = result.resultVersion,
            preferences = preferences,
            danmaku = danmaku,
            allowPaidScan = false,
        )
        val operation = reanalysisOperationId ?: runtime.newOperationId().also { reanalysisOperationId = it }
        launchReanalysis(jobId, request, operation)
    }

    private fun confirmPaidReanalysis() {
        val current = mutableState.value
        if (!current.reanalysis.paidConfirmationVisible || current.reanalysis.submitting) return
        if (current.reanalysis.outcomeProtected || current.reanalysis.proceedConfirmationRequired) return
        val previous = pendingReanalysisRequest ?: return
        val jobId = current.job.jobId ?: return
        val newRequest = previous.copy(allowPaidScan = true)
        val newOperation = runtime.newOperationId()
        reanalysisOperationId = newOperation
        launchReanalysis(jobId, newRequest, newOperation)
    }

    private fun launchReanalysis(jobId: String, request: AiReanalysisRequest, operation: String) {
        if (!runtime.serviceEnabled) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        val context = currentContext() ?: return
        val guard = AiReanalysisGuard(
            jobId = jobId,
            operationId = operation,
            request = request,
            reasonCode = REASON_PENDING,
            uncertain = true,
        )
        reanalysisGuard = guard
        pendingReanalysisRequest = request
        reanalysisOperationId = operation
        mutableState.update {
            it.copy(
                reanalysis = it.reanalysis.copy(
                    submitting = true,
                    error = null,
                    message = null,
                    paidConfirmationVisible = false,
                    outcomeProtected = false,
                    verifyingOutcome = false,
                    proceedConfirmationRequired = false,
                ),
            )
        }
        viewModelScope.launch {
            val saved = try {
                reanalysisGuards.save(context.scope, guard)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not persist reanalysis guard", error)
                false
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (!saved) {
                // 无法落库保护记录时 fail-closed，不发起可能计费的重新推荐请求。
                reanalysisGuard = null
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = "无法保存操作保护记录，请稍后重试",
                        ),
                    )
                }
                return@launch
            }
            val result = try {
                repository.reanalyzeHighlights(jobId, operation, request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiCallResult.Failure(AiFailure.Network(error.message ?: "重新推荐失败"))
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            when (result) {
                is AiCallResult.Success -> {
                    mutableState.update {
                        it.copy(
                            screen = AiScreen.Results,
                            reanalysis = it.reanalysis.copy(submitting = false, error = null, message = null),
                            results = it.results.copy(tab = AiResultTab.Highlights),
                        )
                    }
                    // 保护记录只在 applySnapshot 核验到新结果版本且任务终态后清除；
                    // 同步失败、版本未前进或非终态时保留，下次进入仍要求先核验。
                    syncJobInternal(context, jobId)
                    if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
                    if (reanalysisGuard?.takeIf { it.jobId == jobId && it.operationId == operation } != null) {
                        mutableState.update {
                            it.copy(reanalysis = it.reanalysis.copy(outcomeProtected = true, message = OUTCOME_PROTECTED_MESSAGE))
                        }
                    }
                }
                is AiCallResult.Failure -> handleReanalysisFailure(context, jobId, result.failure)
            }
        }
    }

    private fun isAmbiguousReanalysisFailure(failure: AiFailure): Boolean = when (failure) {
        is AiFailure.Network,
        is AiFailure.InvalidResponse,
        is AiFailure.LocalStorage,
        AiFailure.SessionChanged,
        -> true
        is AiFailure.Api -> {
            val status = failure.status
            val code = failure.error.code
            if (
                code == AiErrorCodes.AuthorizationScopeMismatch ||
                code == AiErrorCodes.AuthorizationExpired ||
                code == AiErrorCodes.AuthorizationRevoked ||
                code == AiErrorCodes.AuthorizationGateUnavailable ||
                code == AiErrorCodes.RestoreSafetyGate ||
                code == AiErrorCodes.OneJobLimitReached ||
                code == AiErrorCodes.UnsupportedFeature
            ) {
                false
            } else {
                code == AiErrorCodes.HighlightOutcomeUnknown ||
                    code == AiErrorCodes.RemoteMayBill ||
                    status == 408 || status == 429 || status >= 500
            }
        }
        else -> false
    }

    private suspend fun handleReanalysisFailure(context: ActionContext, jobId: String, failure: AiFailure) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (failure is AiFailure.NotAuthenticated || (failure is AiFailure.Api && failure.status == 401)) {
            val operation = reanalysisGuard?.takeIf { it.jobId == jobId }?.operationId
            clearReanalysisGuardMemory(jobId)
            clearReanalysisGuardPersisted(context.scope, jobId, operation)
            mutableState.update { it.copy(reanalysis = it.reanalysis.copy(submitting = false)) }
            applySession(repository.session.value)
            return
        }
        if (isAmbiguousReanalysisFailure(failure)) {
            val reason = when (failure) {
                is AiFailure.Api -> failure.error.code
                is AiFailure.Network -> "network_unknown"
                is AiFailure.InvalidResponse -> "invalid_response_unknown"
                is AiFailure.LocalStorage -> "local_storage_unknown"
                AiFailure.SessionChanged -> "session_changed_unknown"
                else -> "outcome_unknown"
            }
            val currentGuard = reanalysisGuard?.takeIf { it.jobId == jobId }
                ?: pendingReanalysisRequest?.let { request ->
                    AiReanalysisGuard(jobId, reanalysisOperationId.orEmpty(), request, reason, uncertain = true)
                }
            if (currentGuard != null) {
                val updated = currentGuard.copy(reasonCode = reason, uncertain = true)
                reanalysisGuard = updated
                try {
                    reanalysisGuards.save(context.scope, updated)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not update reanalysis guard", error)
                }
            }
            mutableState.update {
                it.copy(
                    reanalysis = it.reanalysis.copy(
                        submitting = false,
                        outcomeProtected = true,
                        verifyingOutcome = false,
                        proceedConfirmationRequired = false,
                        error = null,
                        message = OUTCOME_PROTECTED_MESSAGE,
                    ),
                )
            }
            return
        }
        // 明确失败（未产生未知结果）：清除保护记录并保留旧结果。
        val failedOperation = reanalysisGuard?.takeIf { it.jobId == jobId }?.operationId
        clearReanalysisGuardMemory(jobId)
        clearReanalysisGuardPersisted(context.scope, jobId, failedOperation)
        val code = (failure as? AiFailure.Api)?.error?.code
        when {
            code == AiErrorCodes.AuthorizationScopeMismatch ||
                code == AiErrorCodes.AuthorizationExpired ||
                code == AiErrorCodes.AuthorizationRevoked ||
                code == AiErrorCodes.OneJobLimitReached -> {
                reanalysisOperationId = null
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            authorizationRejected = true,
                            paidConfirmationVisible = false,
                            message = null,
                            error = "当前授权策略不支持高光重新推荐，已保留原分析结果与审核",
                        ),
                    )
                }
            }
            code == AiErrorCodes.AuthorizationGateUnavailable -> {
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = "授权状态暂时不可用，已保留原分析结果与审核，请稍后重试或检查授权配置",
                        ),
                    )
                }
            }
            code == AiErrorCodes.RestoreSafetyGate -> {
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = "服务已暂停付费分析，已保留原分析结果与审核，请稍后重试",
                        ),
                    )
                }
            }
            code == AiErrorCodes.UnsupportedFeature -> {
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            authorizationRejected = true,
                            error = "当前服务未开放高光重新推荐，已保留原分析结果与审核",
                        ),
                    )
                }
            }
            ApiFailureCode.matches(failure, AiResultRules.PAID_SCAN_REQUIRED) -> {
                // 未付费确认前绝不自动重发；保留旧结果并要求单独付费确认。
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            paidConfirmationVisible = true,
                            error = null,
                            message = null,
                        ),
                    )
                }
            }
            code == AiErrorCodes.VersionConflict -> {
                reanalysisOperationId = null
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = "结果版本已变化，已刷新最新结果，请重新确认后提交",
                        ),
                    )
                }
                viewModelScope.launch { syncJobInternal(context, jobId) }
            }
            code == AiErrorCodes.EvidenceExpired -> {
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = "分析证据已过期，请改为不使用弹幕或重新发起分析",
                        ),
                    )
                }
            }
            else -> {
                mutableState.update {
                    it.copy(
                        reanalysis = it.reanalysis.copy(
                            submitting = false,
                            error = failureMessage(failure),
                        ),
                    )
                }
            }
        }
    }

    private fun verifyReanalysisOutcome() {
        val current = mutableState.value
        if (current.screen != AiScreen.Reanalysis || current.reanalysis.verifyingOutcome ||
            current.reanalysis.submitting
        ) return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        val guard = reanalysisGuard?.takeIf { it.uncertain && it.jobId == jobId }
        if (guard == null) {
            // 保护记录读取失败时，重试读取保护记录而不是直接发起新的推荐。
            if (reanalysisGuardLoadFailed) openReanalysis()
            return
        }
        mutableState.update {
            it.copy(
                reanalysis = it.reanalysis.copy(
                    verifyingOutcome = true,
                    error = null,
                    message = "正在核验云端结果…",
                ),
            )
        }
        viewModelScope.launch {
            val result = try {
                repository.syncJob(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiCallResult.Failure(AiFailure.Network(error.message ?: "核验失败"))
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            when (result) {
                is AiCallResult.Success -> {
                    // 与 applySnapshot 共用 AiReanalysisGuard.isResolvedBy；不再单独比较版本或终态。
                    val resolved = applySnapshot(context, jobId, result.value)
                    if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
                    val latest = mutableState.value
                    if (resolved) {
                        clearReanalysisGuard(context.scope, jobId, unlockMessage = null)
                        mutableState.update {
                            it.copy(
                                screen = AiScreen.Results,
                                results = it.results.copy(tab = AiResultTab.Highlights),
                                reanalysis = it.reanalysis.copy(
                                    verifyingOutcome = false,
                                    outcomeProtected = false,
                                    proceedConfirmationRequired = false,
                                    message = null,
                                    error = null,
                                ),
                            )
                        }
                    } else {
                        val stillRunning = latest.job.status?.status?.isTerminal == false
                        // 服务端状态已前进但本地尚未取得对应完整结果：继续等待，不提供「继续新推荐」。
                        val resultPending = !stillRunning &&
                            (latest.job.status?.resultVersion ?: 0L) > guard.request.baseResultVersion
                        mutableState.update {
                            it.copy(
                                reanalysis = it.reanalysis.copy(
                                    verifyingOutcome = false,
                                    outcomeProtected = true,
                                    proceedConfirmationRequired = !stillRunning && !resultPending,
                                    error = null,
                                    message = if (stillRunning) {
                                        "云端仍在处理，请稍后再次核验；核验前不会发起新的重新推荐。"
                                    } else if (resultPending) {
                                        "云端结果已更新，完整结果仍在同步，请稍后再次核验；核验前不会发起新的重新推荐。"
                                    } else {
                                        "云端未返回新的结果版本。继续发起新的推荐可能新增费用，需要你明确确认。"
                                    },
                                ),
                            )
                        }
                    }
                }
                is AiCallResult.Failure -> {
                    if (result.failure is AiFailure.NotAuthenticated ||
                        (result.failure is AiFailure.Api && result.failure.status == 401)
                    ) {
                        mutableState.update { it.copy(reanalysis = it.reanalysis.copy(verifyingOutcome = false)) }
                        applySession(repository.session.value)
                    } else {
                        mutableState.update {
                            it.copy(
                                reanalysis = it.reanalysis.copy(
                                    verifyingOutcome = false,
                                    error = failureMessage(result.failure),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun confirmProceedAfterUnknown() {
        val current = mutableState.value
        if (current.screen != AiScreen.Reanalysis || !current.reanalysis.proceedConfirmationRequired ||
            current.reanalysis.submitting || current.reanalysis.verifyingOutcome
        ) return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        reanalysisOperationId = runtime.newOperationId()
        clearReanalysisGuard(context.scope, jobId, unlockMessage = "已明确确认；可重新提交新的推荐操作")
    }

    private fun clearReanalysisGuardMemory(jobId: String, unlockMessage: String? = null) {
        val guard = reanalysisGuard
        if (guard != null && guard.jobId != jobId) return
        reanalysisGuard = null
        mutableState.update { state ->
            state.copy(
                reanalysis = state.reanalysis.copy(
                    outcomeProtected = false,
                    verifyingOutcome = false,
                    proceedConfirmationRequired = false,
                    message = unlockMessage ?: state.reanalysis.message,
                ),
            )
        }
    }

    /** 按操作 ID 条件清除；[operationId] 为空（内存中无对应保护记录）时不删除持久记录，保持 fail-closed。 */
    private suspend fun clearReanalysisGuardPersisted(scope: AiAccountScope, jobId: String, operationId: String?) {
        if (operationId == null) return
        try {
            reanalysisGuards.clearIfOperation(scope, jobId, operationId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not clear reanalysis guard", error)
        }
    }

    private fun clearReanalysisGuard(scope: AiAccountScope, jobId: String, unlockMessage: String?) {
        val operation = reanalysisGuard?.takeIf { it.jobId == jobId }?.operationId
        clearReanalysisGuardMemory(jobId, unlockMessage)
        viewModelScope.launch { clearReanalysisGuardPersisted(scope, jobId, operation) }
    }

    private suspend fun loadReanalysisGuardFor(context: ActionContext, jobId: String) {
        val guard = try {
            reanalysisGuards.load(context.scope, jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not load reanalysis guard", error)
            return
        }
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (guard != null && guard.uncertain) {
            reanalysisGuard = guard
        } else if (reanalysisGuard?.jobId == jobId) {
            reanalysisGuard = null
        }
    }

    // ---- Review & clip export (AI-03) ----

    private fun ensureJobExtras(
        context: ActionContext,
        jobId: String,
        result: AiAnalysisResult,
        syncPendingReviews: Boolean = true,
    ) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        val token = jobId to result.resultVersion
        if (extrasSyncedFor == token) return
        extrasSyncedFor = token
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(review = state.review.copy(loading = true, loadError = null, error = null, message = null))
        }
        extrasJob?.cancel()
        extrasJob = viewModelScope.launch {
            awaitReviewSave()
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@launch
            // 本地保存已结束，旧会话的 saving 不再有效。审核重读期间仍由 loading 阻止操作。
            if (mutableState.value.review.saving) {
                mutableState.update { it.copy(review = it.review.copy(saving = false)) }
            }
            try {
                clipExports.restore(context.scope, jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore AI clip export queue", error)
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            queueOwnerJob = jobId
            val restoredQueue = clipExports.state.value?.takeIf { it.jobId == jobId }
            mutableState.update { state ->
                if (state.job.jobId != jobId) state
                else state.copy(clipExport = state.clipExport.copy(queue = restoredQueue, queueError = restoredQueue?.loadError))
            }
            val loaded = try {
                reviews.load(context.scope, jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not load highlight reviews", error)
                AiHighlightReviewLoad.Unreadable
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@launch
            if (loaded is AiHighlightReviewLoad.Unreadable) {
                mutableState.update {
                    it.copy(review = it.review.copy(loadError = REVIEW_LOAD_FAILED, loading = false))
                }
                return@launch
            }
            val identity = AiSourceIdentity.from(result)
            val found = loaded as? AiHighlightReviewLoad.Found
            val rebindable = found != null &&
                found.source != identity &&
                currentLiveId != null &&
                found.source.durationMs == result.durationMs
            if (found != null && found.source != identity && !rebindable) {
                mutableState.update {
                    it.copy(
                        review = it.review.copy(
                            loadError = "审核记录来源与原片不一致，无法加载",
                            loading = false,
                        ),
                    )
                }
                return@launch
            }
            if (found?.danmaku != null) restoredDanmaku = found.danmaku
            val localReviews = found?.reviews.orEmpty()
            val danmaku = found?.danmaku
            val persistLocal = found != null && (localReviews.isNotEmpty() || rebindable)
            if (!runtime.serviceEnabled) {
                applyMergedReviews(context, jobId, localReviews, result, persist = persistLocal, danmaku = danmaku)
                return@launch
            }
            val cloudResult = try {
                repository.highlightReviews(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not load cloud highlight reviews", error)
                AiCallResult.Failure(AiFailure.LocalStorage("云端审核读取失败"))
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@launch
            when (cloudResult) {
                is AiCallResult.Success -> {
                    val cloud = cloudResult.value
                    if (cloud.jobId != jobId) {
                        noteCloudReviewSupport(context.scope, jobId, false)
                        applyMergedReviews(context, jobId, localReviews, result, persist = persistLocal, danmaku = danmaku)
                        return@launch
                    }
                    noteCloudReviewSupport(context.scope, jobId, true)
                    val cloudById = cloud.reviews.associateBy { it.highlightId }
                    val staleLocalOverwritten = localReviews.any { review ->
                        review.pendingSync &&
                            cloudById[review.highlightId]?.let { it.reviewVersion > review.reviewVersion } == true
                    }
                    var selected = AiHighlightReviewRules.mergeCloud(
                        localReviews,
                        cloud.reviews,
                        result,
                        System.currentTimeMillis(),
                    )
                    selected = AiHighlightReviewRules.markLegacyPending(selected, cloudById.keys)
                    selected = selected.map { review ->
                        if (review.pendingSync && review.pendingRequestId == null) {
                            review.copy(pendingRequestId = runtime.newOperationId())
                        } else {
                            review
                        }
                    }
                    val merged = AiHighlightReviewRules.merge(selected, result, System.currentTimeMillis())
                    val persist = (cloud.reviews.isNotEmpty() || persistLocal) && merged != localReviews
                    setReviews(context, jobId, result, merged, persist = persist, danmaku = danmaku)
                    if (staleLocalOverwritten) {
                        mutableState.update { state ->
                            if (state.job.jobId != jobId) state
                            else state.copy(review = state.review.copy(error = REVIEW_CONFLICT_MESSAGE))
                        }
                    }
                    if (syncPendingReviews) schedulePendingReviewSyncIfNeeded(context, jobId, result)
                }
                is AiCallResult.Failure -> {
                    if (isCloudReviewUnsupported(cloudResult.failure)) {
                        noteCloudReviewSupport(context.scope, jobId, false)
                        applyMergedReviews(context, jobId, localReviews, result, persist = persistLocal, danmaku = danmaku)
                    } else {
                        applyMergedReviews(context, jobId, localReviews, result, persist = persistLocal, danmaku = danmaku)
                        if (localReviews.any { it.pendingSync }) {
                            setReviewSyncFeedback(context, jobId, message = REVIEW_OFFLINE_MESSAGE)
                        }
                    }
                }
            }
        }
    }

    private fun currentInlineDanmaku(): AiDanmaku.Inline? =
        (mutableState.value.job.request?.danmaku as? AiDanmaku.Inline) ?: restoredDanmaku

    private fun cloudReviewKey(scope: AiAccountScope, jobId: String): String =
        "${scope.server.baseUrl}\n${scope.account}\n$jobId"

    private fun noteCloudReviewSupport(scope: AiAccountScope, jobId: String, supported: Boolean) {
        cloudReviewSupportKey = cloudReviewKey(scope, jobId)
        cloudReviewSupported = supported
    }

    private fun cloudReviewSupport(scope: AiAccountScope, jobId: String): Boolean? =
        if (cloudReviewSupportKey == cloudReviewKey(scope, jobId)) cloudReviewSupported else null

    private fun isCloudReviewUnsupported(failure: AiFailure): Boolean = when (failure) {
        is AiFailure.CapabilityDisabled, is AiFailure.NotAuthenticated, AiFailure.SessionChanged -> true
        is AiFailure.InvalidResponse -> failure.httpStatus == 404
        is AiFailure.Api -> failure.status == 401 || failure.status == 404
        else -> false
    }

    private fun isReviewConflict(failure: AiFailure): Boolean =
        failure is AiFailure.Api && failure.status == 409 && (
            failure.error.code == AiErrorCodes.ReviewConflict ||
                failure.error.code == AiErrorCodes.ResultVersionConflict
            )

    private fun setReviewSyncFeedback(
        context: ActionContext,
        jobId: String,
        message: String? = null,
        error: String? = null,
    ) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else state.copy(
                review = state.review.copy(
                    pendingSyncCount = state.review.reviews.values.count { it.pendingSync },
                    message = message ?: state.review.message,
                    error = error ?: state.review.error,
                ),
            )
        }
    }

    private suspend fun setReviews(
        context: ActionContext,
        jobId: String,
        result: AiAnalysisResult,
        merged: List<AiHighlightReview>,
        persist: Boolean,
        danmaku: AiDanmaku.Inline? = null,
    ) {
        reviewStateMutex.withLock {
            setReviewsLocked(context, jobId, result, merged, persist, danmaku)
        }
    }

    private suspend fun setReviewsLocked(
        context: ActionContext,
        jobId: String,
        result: AiAnalysisResult,
        merged: List<AiHighlightReview>,
        persist: Boolean,
        danmaku: AiDanmaku.Inline? = null,
    ) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (mutableState.value.job.result?.resultVersion != result.resultVersion) return
        val map = merged.associateBy { it.highlightId }
        val currentIds = result.highlights.mapTo(HashSet()) { it.id }
        mutableState.update { state ->
            if (state.job.jobId != jobId) state
            else {
                val selected = state.review.selectedIds.filter { id ->
                    id in currentIds && map[id]?.status == AiReviewStatus.Adopted
                }.toSet()
                state.copy(
                    review = state.review.copy(
                        reviews = map,
                        loadError = null,
                        loading = false,
                        selectedIds = selected,
                        pendingSyncCount = map.values.count { it.pendingSync },
                    ),
                )
            }
        }
        if (persist) {
            val inline = danmaku ?: currentInlineDanmaku()
            try {
                reviews.save(context.scope, jobId, AiSourceIdentity.from(result), merged, inline)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not persist merged highlight reviews", error)
            }
        }
    }

    private suspend fun applyMergedReviews(
        context: ActionContext,
        jobId: String,
        previous: List<AiHighlightReview>,
        result: AiAnalysisResult,
        persist: Boolean,
        danmaku: AiDanmaku.Inline? = null,
    ) {
        val merged = AiHighlightReviewRules.merge(previous, result, System.currentTimeMillis())
        setReviews(
            context = context,
            jobId = jobId,
            result = result,
            merged = merged,
            persist = persist && merged != previous,
            danmaku = danmaku,
        )
    }

    private fun schedulePendingReviewSyncIfNeeded(
        context: ActionContext,
        jobId: String,
        result: AiAnalysisResult,
    ) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (cloudReviewSupport(context.scope, jobId) == false) return
        val hasActionable = mutableState.value.review.reviews.values.any { review ->
            review.pendingSync && result.highlights.any { it.id == review.highlightId }
        }
        if (!hasActionable) return
        scheduleReviewSync(context, jobId)
    }

    private fun scheduleReviewSync(context: ActionContext, jobId: String) {
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
        if (cloudReviewSupport(context.scope, jobId) == false) return
        if (reviewSyncJob?.isActive == true) {
            reviewSyncRequested = true
            return
        }
        reviewSyncJob = viewModelScope.launch {
            try {
                syncPendingReviews(context, jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not sync highlight reviews", error)
            } finally {
                reviewSyncJob = null
            }
            val again = reviewSyncRequested
            reviewSyncRequested = false
            if (again) {
                val result = mutableState.value.job.result ?: return@launch
                schedulePendingReviewSyncIfNeeded(context, jobId, result)
            }
        }
    }

    /**
     * 顺序同步本地待同步审核记录。网络失败保留 pendingSync 与幂等键等待前台/重试恢复；
     * 冲突时拉取云端最新记录，较新的云端版本优先，不覆盖云端新版本。
     */
    private fun reviewBatchRequestId(jobId: String, requestIds: List<String>): String {
        val material = buildString {
            append(jobId)
            append('\n')
            requestIds.sorted().forEach { append(it); append('\n') }
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private suspend fun syncPendingReviews(context: ActionContext, jobId: String) {
        var conflictAttempts = 0
        while (true) {
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
            val result = mutableState.value.job.result ?: return
            val all = mutableState.value.review.reviews.values.toList()
            val pending = all
                .filter { it.pendingSync && result.highlights.any { highlight -> highlight.id == it.highlightId } }
                .sortedBy { it.highlightId }
            if (pending.isEmpty()) return
            if (pending.any { it.pendingRequestId == null }) {
                reviewStateMutex.withLock {
                    if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@withLock
                    if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@withLock
                    val currentAll = mutableState.value.review.reviews.values.toList()
                    val repairedList = currentAll.map { review ->
                        if (review.pendingSync && review.pendingRequestId == null) {
                            review.copy(pendingRequestId = runtime.newOperationId())
                        } else {
                            review
                        }
                    }
                    setReviewsLocked(
                        context,
                        jobId,
                        result,
                        AiHighlightReviewRules.merge(repairedList, result, System.currentTimeMillis()),
                        persist = true,
                    )
                }
                continue
            }
            val batchRequest = AiCloudReviewBatchUpdate(
                baseResultVersion = result.resultVersion,
                reviews = pending.map { review ->
                    AiCloudReviewBatchItem(
                        highlightId = review.highlightId,
                        expectedReviewVersion = review.reviewVersion,
                        status = review.status,
                        edited = review.edited,
                    )
                },
            )
            // 单条待同步沿用原幂等键，避免与单条 PUT 的超时重试语义分叉；
            // 多条使用由集合内幂等键派生的稳定批次键，保证重复提交可识别。
            val batchKey = if (pending.size == 1) {
                requireNotNull(pending.single().pendingRequestId)
            } else {
                reviewBatchRequestId(jobId, pending.mapNotNull { it.pendingRequestId })
            }
            val attemptMap = reviewSyncAttempts.getOrPut(jobId) { HashMap() }
            val attemptById = pending.associate { review ->
                val pendingRequestId = requireNotNull(review.pendingRequestId)
                val attempt = ReviewSyncAttempt(
                    highlightId = review.highlightId,
                    pendingRequestId = pendingRequestId,
                    expectedReviewVersion = review.reviewVersion,
                    baseResultVersion = result.resultVersion,
                    status = review.status,
                    edited = review.edited,
                )
                val history = attemptMap.getOrPut(review.highlightId) { ArrayList() }
                history += attempt
                while (history.size > 8) history.removeAt(0)
                review.highlightId to attempt
            }
            val outcome = try {
                repository.updateHighlightReviews(jobId, batchKey, batchRequest)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not update cloud highlight reviews", error)
                AiCallResult.Failure(AiFailure.LocalStorage("云端审核同步失败"))
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return
            when (outcome) {
                is AiCallResult.Success -> {
                    conflictAttempts = 0
                    noteCloudReviewSupport(context.scope, jobId, true)
                    val snapshot = outcome.value
                    if (snapshot.jobId != jobId) {
                        setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
                        return
                    }
                    val cloudById = snapshot.reviews.associateBy { it.highlightId }
                    if (pending.any { it.highlightId !in cloudById }) {
                        setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
                        return
                    }
                    val applied = reviewStateMutex.withLock {
                        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@withLock false
                        if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@withLock false
                        val latest = mutableState.value.review.reviews.values.map { local ->
                            val cloudReview = cloudById[local.highlightId] ?: return@map local
                            val highlight = result.highlights.firstOrNull { it.id == local.highlightId }
                                ?: return@map local
                            val attempt = attemptById[local.highlightId]
                            when {
                                attempt != null && local.pendingSync &&
                                    local.pendingRequestId == attempt.pendingRequestId -> {
                                    // 请求发出后用户未再修改：确认云端结果并清除待同步。
                                    pruneReviewSyncAttempts(attemptMap, local.highlightId, cloudReview.reviewVersion)
                                    AiHighlightReviewRules.cloudToLocal(cloudReview, highlight, result)
                                }
                                attempt != null && local.pendingSync -> {
                                    // 请求在途期间用户再次修改：保留最新编辑与幂等键，仅回写已确认的云端版本。
                                    pruneReviewSyncAttempts(attemptMap, local.highlightId, cloudReview.reviewVersion)
                                    local.copy(
                                        reviewVersion = maxOf(local.reviewVersion, cloudReview.reviewVersion),
                                        pendingSync = true,
                                        pendingRequestId = local.pendingRequestId,
                                    )
                                }
                                local.pendingSync -> local
                                cloudReview.reviewVersion >= local.reviewVersion ->
                                    AiHighlightReviewRules.cloudToLocal(cloudReview, highlight, result)
                                else -> local
                            }
                        }
                        setReviewsLocked(
                            context,
                            jobId,
                            result,
                            AiHighlightReviewRules.merge(latest, result, System.currentTimeMillis()),
                            persist = true,
                        )
                        true
                    }
                    if (!applied) return
                }
                is AiCallResult.Failure -> {
                    val failure = outcome.failure
                    when {
                        isCloudReviewUnsupported(failure) -> {
                            noteCloudReviewSupport(context.scope, jobId, false)
                            return
                        }
                        isReviewConflict(failure) -> {
                            conflictAttempts += 1
                            if (conflictAttempts > 3) {
                                setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
                                return
                            }
                            if (!handleReviewSyncConflict(context, jobId, result)) return
                        }
                        else -> {
                            setReviewSyncFeedback(context, jobId, message = REVIEW_OFFLINE_MESSAGE)
                            return
                        }
                    }
                }
            }
        }
    }

    private fun reviewAttemptMatches(cloud: AiCloudHighlightReview, attempt: ReviewSyncAttempt): Boolean =
        cloud.reviewVersion == attempt.expectedReviewVersion + 1 &&
            cloud.baseResultVersion == attempt.baseResultVersion &&
            cloud.resultVersion == attempt.baseResultVersion &&
            cloud.status == attempt.status &&
            cloud.edited == attempt.edited

    private fun pruneReviewSyncAttempts(
        attemptMap: MutableMap<String, MutableList<ReviewSyncAttempt>>?,
        highlightId: String,
        confirmedVersion: Long,
    ) {
        val history = attemptMap?.get(highlightId) ?: return
        history.removeAll { it.expectedReviewVersion < confirmedVersion }
        if (history.isEmpty()) attemptMap.remove(highlightId)
    }

    /**
     * 冲突刷新：若刷新到的云端记录正是本机此前在途请求（例如超时但服务端已成功写入），
     * 则保留其后产生的本地新编辑并推进已确认版本；其他设备的较新版本仍优先。
     * 返回是否仍有待同步记录需要继续上传。
     */
    private suspend fun handleReviewSyncConflict(
        context: ActionContext,
        jobId: String,
        result: AiAnalysisResult,
    ): Boolean {
        val refreshed = try {
            repository.highlightReviews(jobId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not refresh cloud highlight reviews after conflict", error)
            AiCallResult.Failure(AiFailure.LocalStorage("云端审核读取失败"))
        }
        if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return false
        if (mutableState.value.job.result?.resultVersion != result.resultVersion) return false
        if (refreshed is AiCallResult.Failure) {
            if (isCloudReviewUnsupported(refreshed.failure)) {
                noteCloudReviewSupport(context.scope, jobId, false)
            }
            setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
            return false
        }
        noteCloudReviewSupport(context.scope, jobId, true)
        val cloud = (refreshed as AiCallResult.Success).value
        if (cloud.jobId != jobId) {
            setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
            return false
        }
        if (cloud.resultVersion != result.resultVersion) {
            // 服务端结果版本已前进：保留本地待同步记录，等待工作台同步到最新结果后再继续上传。
            setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
            return false
        }
        val attemptMap = reviewSyncAttempts[jobId]
        val cloudById = cloud.reviews.associateBy { it.highlightId }
        val merged = reviewStateMutex.withLock {
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@withLock null
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@withLock null
            val local = mutableState.value.review.reviews.values.toList()
            val localById = local.associateBy { it.highlightId }
            var externalConflict = false
            val selected = ArrayList<AiHighlightReview>()
            for (highlight in result.highlights) {
                val localReview = localById[highlight.id]
                val cloudReview = cloudById[highlight.id]
                val matchedAttempt = attemptMap?.get(highlight.id)
                    ?.firstOrNull { cloudReview != null && reviewAttemptMatches(cloudReview, it) }
                val ownAttemptConfirmed = localReview?.pendingSync == true && cloudReview != null && matchedAttempt != null
                val chosen: AiHighlightReview? = when {
                    ownAttemptConfirmed -> {
                        pruneReviewSyncAttempts(attemptMap, highlight.id, cloudReview.reviewVersion)
                        if (localReview.pendingRequestId == matchedAttempt.pendingRequestId) {
                            AiHighlightReviewRules.cloudToLocal(cloudReview, highlight, result)
                        } else {
                            // 本机旧请求已落云端，但本地已有更新编辑：保留新编辑并基于已确认版本继续同步。
                            localReview.copy(
                                reviewVersion = maxOf(localReview.reviewVersion, cloudReview.reviewVersion),
                                pendingSync = true,
                            )
                        }
                    }
                    localReview?.pendingSync == true && cloudReview != null &&
                        localReview.reviewVersion < cloudReview.reviewVersion -> {
                        externalConflict = true
                        attemptMap?.remove(highlight.id)
                        AiHighlightReviewRules.cloudToLocal(cloudReview, highlight, result)
                    }
                    localReview?.pendingSync == true -> localReview
                    cloudReview != null -> AiHighlightReviewRules.cloudToLocal(cloudReview, highlight, result)
                    else -> localReview
                }
                if (chosen != null) selected += chosen
            }
            val known = result.highlights.mapTo(HashSet()) { it.id }
            val orphans = local.filter { it.highlightId !in known }
            val mergedList = AiHighlightReviewRules.merge(selected + orphans, result, System.currentTimeMillis())
            setReviewsLocked(context, jobId, result, mergedList, persist = true)
            if (externalConflict) setReviewSyncFeedback(context, jobId, error = REVIEW_CONFLICT_MESSAGE)
            mergedList
        } ?: return false
        return merged.any { review ->
            review.pendingSync && result.highlights.any { highlight -> highlight.id == review.highlightId }
        }
    }

    private fun reviewRecord(state: AiWorkspaceUiState, highlight: AiHighlight, result: AiAnalysisResult): AiHighlightReview =
        state.review.reviews[highlight.id] ?: AiHighlightReview(
            highlightId = highlight.id,
            original = AiHighlightReviewRules.originalOf(highlight),
            sourceResultVersion = result.resultVersion,
            updatedAtMs = System.currentTimeMillis(),
        )

    private fun openReview(id: String) {
        val current = mutableState.value
        if (current.review.saving || current.review.loading) return
        val result = current.job.result ?: return
        val highlight = result.highlights.firstOrNull { it.id == id } ?: return
        val review = reviewRecord(current, highlight, result)
        val effective = AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs)
        if (effective == null) {
            mutableState.update { it.copy(job = it.job.copy(actionMessage = "该时间范围无效，无法调整")) }
            return
        }
        val target = AiPreviewTarget(highlight.title, effective.startMs, effective.endMs, highlightId = id)
        mutableState.update {
            it.copy(
                screen = AiScreen.Review,
                preview = AiPreviewUi(target = target, prepared = false),
                clipExport = it.clipExport.copy(error = null, relinkRequired = false),
                review = it.review.copy(
                    reviews = it.review.reviews + (id to review),
                    detailHighlightId = id,
                    startInput = AiHighlightReviewRules.formatSecondsInput(effective.startMs),
                    endInput = AiHighlightReviewRules.formatSecondsInput(effective.endMs),
                    inputError = null,
                    message = null,
                    error = null,
                ),
            )
        }
        if (activeScope == null) return
        verifyPreviewSource(target)
    }

    private fun resetReviewRange() {
        val current = mutableState.value
        if (current.screen != AiScreen.Review || current.review.saving) return
        val id = current.review.detailHighlightId ?: return
        val result = current.job.result ?: return
        val highlight = result.highlights.firstOrNull { it.id == id } ?: return
        val original = AiHighlightReviewRules.originalOf(highlight)
        mutableState.update {
            it.copy(
                review = it.review.copy(
                    startInput = AiHighlightReviewRules.formatSecondsInput(original.startMs),
                    endInput = AiHighlightReviewRules.formatSecondsInput(original.endMs),
                    inputError = null,
                    error = null,
                ),
            )
        }
    }

    private fun saveReview(status: AiReviewStatus) {
        val current = mutableState.value
        if (current.screen != AiScreen.Review || current.review.loading) return
        val id = current.review.detailHighlightId ?: return
        val result = current.job.result ?: return
        val highlight = result.highlights.firstOrNull { it.id == id } ?: return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        current.review.loadError?.let { error ->
            mutableState.update { it.copy(review = it.review.copy(error = error)) }
            return
        }
        val existing = reviewRecord(current, highlight, result)
        var edited = existing.edited
        var inputError: String? = null
        if (status == AiReviewStatus.Adopted) {
            val startMs = AiHighlightReviewRules.parseSecondsInput(current.review.startInput)
            val endMs = AiHighlightReviewRules.parseSecondsInput(current.review.endInput)
            when {
                startMs == null || endMs == null -> inputError = "请输入有效的秒数（最多 3 位小数）"
                !AiHighlightReviewRules.isValidRange(startMs, endMs, result.durationMs) ->
                    inputError = "片段需满足 0 ≤ 开始 < 结束 ≤ 原片时长"
                else -> {
                    val candidate = AiTimeRange(startMs, endMs)
                    edited = candidate.takeIf { it != AiHighlightReviewRules.originalOf(highlight) }
                }
            }
        }
        if (inputError != null) {
            mutableState.update { it.copy(review = it.review.copy(inputError = inputError)) }
            return
        }
        val now = System.currentTimeMillis()
        val updated = AiHighlightReview(
            highlightId = id,
            original = AiHighlightReviewRules.originalOf(highlight),
            edited = edited,
            status = status,
            sourceResultVersion = result.resultVersion,
            updatedAtMs = now,
            reviewVersion = existing.reviewVersion,
            baseResultVersion = result.resultVersion,
            pendingSync = true,
            pendingRequestId = runtime.newOperationId(),
        )
        val intent = ++reviewSaveIntent
        mutableState.update { it.copy(review = it.review.copy(saving = true, inputError = null, error = null)) }
        val inline = currentInlineDanmaku()
        reviewSaveJob = viewModelScope.launch {
            val saved = reviewStateMutex.withLock {
                if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@withLock false
                if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@withLock false
                // 保存期间云端响应可能已推进该高光的 reviewVersion：在锁内基于最新状态重建完整集合，
                // 仅保留用户最新意图，绝不用保存前的旧集合覆盖其他高光。
                val currentReview = mutableState.value.review.reviews[id]
                val latestUpdated = updated.copy(
                    reviewVersion = maxOf(updated.reviewVersion, currentReview?.reviewVersion ?: 0L),
                    baseResultVersion = result.resultVersion,
                    pendingSync = true,
                    pendingRequestId = updated.pendingRequestId,
                )
                val merged = AiHighlightReviewRules.merge(
                    mutableState.value.review.reviews.values.toList().filter { it.highlightId != id } + latestUpdated,
                    result,
                    now,
                )
                try {
                    reviews.save(context.scope, jobId, AiSourceIdentity.from(result), merged, inline)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not save highlight review", error)
                    if (intent == reviewSaveIntent && isCurrent(context) && mutableState.value.job.jobId == jobId) {
                        mutableState.update {
                            it.copy(review = it.review.copy(saving = false, error = "无法保存审核记录，请重试"))
                        }
                    }
                    return@withLock false
                }
                if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@withLock false
                if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@withLock false
                val map = merged.associateBy { it.highlightId }
                val latestIntent = intent == reviewSaveIntent
                mutableState.update { state ->
                    val selected = if (status == AiReviewStatus.Rejected) state.review.selectedIds - id else state.review.selectedIds
                    if (latestIntent) {
                        state.copy(
                            screen = AiScreen.Results,
                            preview = AiPreviewUi(),
                            review = state.review.copy(
                                reviews = map,
                                detailHighlightId = null,
                                startInput = "",
                                endInput = "",
                                inputError = null,
                                saving = false,
                                message = when {
                                    status == AiReviewStatus.Rejected -> "已忽略该片段"
                                    updated.modified -> "已保留片段并保存时间调整"
                                    else -> "已保留片段"
                                },
                                error = null,
                                selectedIds = selected,
                                pendingSyncCount = map.values.count { it.pendingSync },
                            ),
                        )
                    } else {
                        state.copy(
                            review = state.review.copy(
                                reviews = map,
                                pendingSyncCount = map.values.count { it.pendingSync },
                            ),
                        )
                    }
                }
                true
            }
            if (!saved) return@launch
            if (intent == reviewSaveIntent) scheduleReviewSync(context, jobId)
        }
    }

    private fun toggleClipSelection(id: String) {
        val current = mutableState.value
        val result = current.job.result ?: return
        val highlight = result.highlights.firstOrNull { it.id == id } ?: return
        if (current.review.reviews[id]?.status != AiReviewStatus.Adopted) return
        if (AiHighlightReviewRules.effectiveRange(highlight, current.review.reviews[id], result.durationMs) == null) return
        val selected = current.review.selectedIds
        mutableState.update {
            it.copy(
                review = it.review.copy(
                    selectedIds = if (id in selected) selected - id else selected + id,
                    error = null,
                    message = null,
                ),
                preview = it.preview.copy(relinkError = null),
                clipExport = it.clipExport.copy(error = null, relinkRequired = false),
            )
        }
    }

    private fun selectAllAdoptedClips() {
        val current = mutableState.value
        val result = current.job.result ?: return
        val adopted = result.highlights.filter { highlight ->
            val review = current.review.reviews[highlight.id]
            review?.status == AiReviewStatus.Adopted &&
                AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs) != null
        }.mapTo(LinkedHashSet()) { it.id }
        mutableState.update {
            it.copy(
                review = it.review.copy(selectedIds = adopted, error = null, message = null),
                preview = it.preview.copy(relinkError = null),
                clipExport = it.clipExport.copy(error = null, relinkRequired = false),
            )
        }
    }

    private fun buildClipSnapshots(
        state: AiWorkspaceUiState,
        result: AiAnalysisResult,
        selected: Set<String>,
        asset: VideoAsset?,
    ): ClipBuildResult {
        if (asset == null || !asset.available) {
            return ClipBuildResult.Error("原片不可用，请重新关联原片后再导出", relinkRequired = true)
        }
        if (asset.fingerprint != result.sourceFingerprint) {
            return ClipBuildResult.Error("原片指纹与高光来源不一致，不能继续使用旧高光区间导出", relinkRequired = true)
        }
        val inline = (state.job.request?.danmaku as? AiDanmaku.Inline) ?: restoredDanmaku
        val danmaku = AiClipDanmaku(offsetMs = inline?.offsetMs ?: 0L, items = inline?.items.orEmpty())
        val source = AiSourceIdentity.from(result)
        val now = System.currentTimeMillis()
        val clips = mutableListOf<AiClipSnapshot>()
        for (highlight in result.highlights) {
            if (highlight.id !in selected) continue
            val review = state.review.reviews[highlight.id]
            if (review?.status != AiReviewStatus.Adopted) continue
            val range = AiHighlightReviewRules.effectiveRange(highlight, review, result.durationMs)
                ?: return ClipBuildResult.Error("片段「${highlight.title}」时间范围无效，请重新调整")
            clips += AiClipSnapshot(
                clipId = "${result.jobId}:${highlight.id}",
                jobId = result.jobId,
                highlightId = highlight.id,
                title = highlight.title,
                category = highlight.category,
                score = highlight.score,
                reason = highlight.reason,
                evidenceExcerpt = highlight.evidenceExcerpt,
                source = source,
                assetId = asset.id,
                sourceName = asset.metadata.displayName,
                range = range,
                original = AiHighlightReviewRules.originalOf(highlight),
                edited = review.modified,
                sourceResultVersion = result.resultVersion,
                danmaku = danmaku,
                style = AiClipStyleRules.clipsStyle(asset.metadata, danmaku.offsetMs, result.durationMs),
                frameRateFps = ProjectFrameRate.DEFAULT_FPS,
                mode = ExportMode.Composition,
                outputFolder = OutputPreferences.DefaultFolder,
                createdAtMs = now,
            )
        }
        if (clips.isEmpty()) return ClipBuildResult.Error("所选片段当前均不可导出，请重新确认片段")
        return ClipBuildResult.Ready(clips)
    }

    private fun openBatchExport() {
        val current = mutableState.value
        if (current.clipExport.preparing || current.clipExport.starting || current.preview.relinking) return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        val result = current.job.result ?: return
        val selected = current.review.selectedIds
        if (selected.isEmpty()) {
            mutableState.update {
                it.copy(
                    clipExport = it.clipExport.copy(
                        error = "请先保留并勾选要导出的高光片段",
                        relinkRequired = false,
                    ),
                )
            }
            return
        }
        mutableState.update {
            it.copy(
                review = it.review.copy(error = null, message = null),
                preview = it.preview.copy(relinkError = null),
                clipExport = it.clipExport.copy(preparing = true, error = null, relinkRequired = false),
            )
        }
        val epoch = scopeEpoch
        val asset = current.source.asset
        viewModelScope.launch {
            val verified = if (asset == null) null else try {
                assets.verify(asset.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (epoch != scopeEpoch || !isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (mutableState.value.job.result?.resultVersion != result.resultVersion) return@launch
            val built = buildClipSnapshots(mutableState.value, result, selected, verified)
            if (built is ClipBuildResult.Error) {
                mutableState.update {
                    it.copy(
                        clipExport = it.clipExport.copy(
                            preparing = false,
                            error = built.message,
                            relinkRequired = built.relinkRequired,
                        ),
                    )
                }
                return@launch
            }
            val clips = (built as ClipBuildResult.Ready).clips
            val preparation = try {
                clipExports.prepare(context.scope, jobId, clips)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not prepare AI clip export", error)
                if (isCurrent(context)) {
                    mutableState.update {
                        it.copy(
                            clipExport = it.clipExport.copy(
                                preparing = false,
                                error = "无法检查导出能力，请重试",
                                relinkRequired = false,
                            ),
                        )
                    }
                }
                return@launch
            }
            if (epoch != scopeEpoch || !isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            mutableState.update {
                it.copy(
                    screen = AiScreen.Batch,
                    review = it.review.copy(error = null),
                    clipExport = it.clipExport.copy(
                        confirming = true,
                        preparing = false,
                        starting = false,
                        warningRequired = preparation.requiresWarning,
                        warningMessage = preparation.warningMessage,
                        warningAccepted = false,
                        error = preparation.blockedReason,
                        relinkRequired = false,
                        preparation = preparation,
                    ),
                )
            }
        }
    }

    private fun confirmBatchExport() {
        val current = mutableState.value
        val export = current.clipExport
        if (current.screen != AiScreen.Batch || !export.confirming || export.starting || export.preparing) return
        val preparation = export.preparation ?: return
        val clips = preparation.clips.filter { it.allowed }.map { it.clip }
        if (clips.isEmpty()) return
        if (export.warningRequired && !export.warningAccepted) return
        val context = currentContext() ?: return
        val jobId = current.job.jobId ?: return
        val acceptWarning = export.warningRequired && export.warningAccepted
        mutableState.update { it.copy(clipExport = it.clipExport.copy(starting = true, error = null)) }
        viewModelScope.launch {
            try {
                clipExports.start(context.scope, jobId, clips, acceptWarning)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not start AI clip export", error)
                if (isCurrent(context)) {
                    mutableState.update {
                        it.copy(clipExport = it.clipExport.copy(starting = false, error = error.localizedMessage ?: "无法开始导出，请重试"))
                    }
                }
                return@launch
            }
            if (!isCurrent(context)) return@launch
            queueOwnerJob = jobId
            mutableState.update {
                it.copy(
                    screen = AiScreen.Batch,
                    clipExport = it.clipExport.copy(
                        confirming = false,
                        starting = false,
                        preparation = null,
                        warningRequired = false,
                        warningMessage = null,
                        warningAccepted = false,
                        error = null,
                        queue = clipExports.state.value?.takeIf { q -> q.jobId == jobId } ?: it.clipExport.queue,
                    ),
                )
            }
        }
    }

    private fun openBatchQueue() {
        val context = currentContext() ?: return
        val jobId = mutableState.value.job.jobId ?: return
        viewModelScope.launch {
            try {
                clipExports.restore(context.scope, jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not restore AI clip export queue", error)
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            queueOwnerJob = jobId
            val restoredQueue = clipExports.state.value?.takeIf { it.jobId == jobId }
            mutableState.update {
                it.copy(
                    screen = AiScreen.Batch,
                    clipExport = it.clipExport.copy(
                        confirming = false,
                        preparing = false,
                        starting = false,
                        preparation = null,
                        warningRequired = false,
                        warningMessage = null,
                        warningAccepted = false,
                        error = null,
                        queue = restoredQueue,
                    ),
                )
            }
        }
    }

    private fun cancelBatchExport() {
        val context = currentContext() ?: return
        viewModelScope.launch {
            try {
                clipExports.cancel()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not cancel AI clip export", error)
                if (isCurrent(context)) {
                    mutableState.update { it.copy(clipExport = it.clipExport.copy(error = "取消导出失败，请重试")) }
                }
            }
        }
    }

    private fun retryClip(clipId: String?) {
        val context = currentContext() ?: return
        viewModelScope.launch {
            try {
                clipExports.retry(clipId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not retry AI clip export", error)
                if (isCurrent(context)) {
                    val message = error.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "重试导出失败，请稍后再试"
                    mutableState.update { it.copy(clipExport = it.clipExport.copy(error = message)) }
                }
            }
        }
    }

    // ---- Back / settings ----

    private fun handleBack() {
        val current = mutableState.value
        val next = when (current.screen) {
            AiScreen.Login -> null
            AiScreen.Source -> null
            AiScreen.Consent -> AiScreen.Source
            AiScreen.Transfer -> null
            AiScreen.Running -> null
            AiScreen.Partial -> null
            AiScreen.Results -> null
            AiScreen.Reanalysis -> AiScreen.Results
            AiScreen.Preview -> AiScreen.Results
            AiScreen.Review -> AiScreen.Results
            AiScreen.Batch -> AiScreen.Results
            AiScreen.Blocked -> null
            AiScreen.Expired -> null
            AiScreen.Recovering -> null
            null -> null
        }
        if (next == null) {
            // 退出任务页面：让旧任务的读取/同步/确认全部失效，但不取消后台上传或导出任务。
            leaveTaskView()
        }
        mutableState.update {
            val leavingPreview = next != AiScreen.Preview && current.screen == AiScreen.Preview
            val leavingReview = next != AiScreen.Review && current.screen == AiScreen.Review
            it.copy(
                screen = next,
                preview = if (leavingPreview || leavingReview) AiPreviewUi() else it.preview,
                review = if (leavingReview) {
                    it.review.copy(
                        detailHighlightId = null,
                        startInput = "",
                        endInput = "",
                        inputError = null,
                        error = null,
                    )
                } else it.review,
                clipExport = if (next == AiScreen.Results && current.screen == AiScreen.Batch) {
                    it.clipExport.copy(
                        confirming = false,
                        preparation = null,
                        warningRequired = false,
                        warningMessage = null,
                        warningAccepted = false,
                        error = null,
                        relinkRequired = false,
                    )
                } else it.clipExport,
            )
        }
    }

    private fun startLogin() {
        if (!runtime.serviceEnabled) {
            mutableState.update { it.copy(screen = AiScreen.Blocked) }
            return
        }
        val login = mutableState.value.login
        if (login.submitting) return
        val server = AiServiceAddress.parse(login.serverInput)
        if (server == null) {
            mutableState.update { it.copy(login = it.login.copy(error = "请输入有效的 HTTPS 服务地址")) }
            return
        }
        val username = login.username.trim()
        if (username.isEmpty()) {
            mutableState.update { it.copy(login = it.login.copy(error = "请输入用户名")) }
            return
        }
        if (login.password.isEmpty()) {
            mutableState.update { it.copy(login = it.login.copy(error = "请输入密码")) }
            return
        }
        mutableState.update { it.copy(login = it.login.copy(submitting = true, error = null)) }
        viewModelScope.launch {
            val result = try {
                repository.login(server, username, login.password)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AiCallResult.Failure(AiFailure.Network(error.message ?: "登录失败"))
            }
            when (result) {
                is AiCallResult.Success -> {
                    applySession(repository.session.value)
                    try {
                        repository.refreshCapabilities()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not refresh AI capabilities after login", error)
                    }
                    mutableState.update { it.copy(capabilities = repository.capabilities.value) }
                    applySession(repository.session.value)
                    val after = mutableState.value
                    if (after.session !is AiSessionState.Active) {
                        mutableState.update {
                            it.copy(login = it.login.copy(submitting = false, error = "登录状态已变化，请重新登录"))
                        }
                        return@launch
                    }
                    mutableState.update {
                        it.copy(
                            login = it.login.copy(
                                serverInput = server.baseUrl,
                                password = "",
                                submitting = false,
                                error = null,
                            ),
                        )
                    }
                    if (!after.gate.canAnalyze) {
                        mutableState.update { it.copy(screen = AiScreen.Blocked) }
                    } else {
                        val current = mutableState.value
                        if (!current.hasJobState && !hasFreshSourceSelection) {
                            val active = current.session as? AiSessionState.Active
                            if (active != null) restoreAccountState(ActionContext(scopeEpoch, active.scope, taskNavEpoch))
                        }
                        if (mutableState.value.session !is AiSessionState.Active) return@launch
                        val pendingCloud = pendingCloudAfterLogin
                        pendingCloudAfterLogin = null
                        if (pendingCloud != null && !mutableState.value.hasJobState && !hasFreshSourceSelection) {
                            cloudContext = pendingCloud
                            startCloudLookup(
                                pendingCloud,
                                (mutableState.value.session as AiSessionState.Active).scope,
                                force = true,
                            )
                            return@launch
                        }
                        routeAfterLogin()
                    }
                }
                is AiCallResult.Failure -> {
                    mutableState.update {
                        it.copy(
                            login = it.login.copy(
                                submitting = false,
                                error = failureMessage(result.failure),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun routeAfterLogin() {
        val current = mutableState.value
        val target = returnAfterLogin
        returnAfterLogin = AiReturnTarget.Source
        if (target == AiReturnTarget.ResumeJob && current.job.jobId != null) {
            resumeExistingJob()
            return
        }
        if (current.source.asset == null) {
            mutableState.update { it.copy(screen = null) }
            return
        }
        mutableState.update {
            it.copy(screen = if (it.gate.canAnalyze) AiScreen.Source else AiScreen.Blocked)
        }
    }

    private fun resumeExistingJob() {
        val current = mutableState.value
        val jobId = current.job.jobId ?: return
        val context = currentContext() ?: return
        mutableState.update { it.copy(screen = AiHomePresentation.resumeScreen(it)) }
        viewModelScope.launch {
            val cached = try {
                repository.jobSnapshot(jobId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                null
            }
            if (!isCurrent(context) || mutableState.value.job.jobId != jobId) return@launch
            if (cached != null) {
                applySnapshot(context, jobId, cached)
            }
            loadReanalysisGuardFor(context, jobId)
            val screen = mutableState.value.screen
            if (screen == AiScreen.Running || screen == AiScreen.Partial || screen == AiScreen.Results) {
                if (mutableState.value.job.status?.status?.isTerminal == false ||
                    mutableState.value.job.status == null
                ) {
                    syncJobInternal(context, jobId)
                }
            }
        }
    }

    private fun resumeTask() {
        val current = mutableState.value
        val next = AiHomePresentation.resumeScreen(current)
        mutableState.update { it.copy(screen = next) }
        if (next != AiScreen.Running && next != AiScreen.Results && next != AiScreen.Partial) return
        val jobId = current.job.jobId ?: return
        if (current.job.fakeSimulation != null) return
        val context = currentContext() ?: return
        if (current.job.status?.status?.isTerminal == true) {
            // 终态缓存：一次只读同步确认在线/离线，不轮询、不触发任何付费操作。
            if (current.job.result != null) viewModelScope.launch { syncJobInternal(context, jobId) }
            return
        }
        viewModelScope.launch { syncJobInternal(context, jobId) }
        schedulePoll(context, jobId)
    }

    private fun logout() {
        pendingCloudAfterLogin = null
        cloudContext = null
        viewModelScope.launch {
            try {
                repository.logout()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not log out AI service", error)
            }
            applySession(repository.session.value)
            if (mutableState.value.session !is AiSessionState.LoggedOut) {
                applySession(AiSessionState.LoggedOut)
            }
        }
    }

    private fun toggleSimulatedOffline() {
        if (!runtime.fakeMode) return
        val current = mutableState.value
        if (current.job.result == null) return
        val next = !current.job.simulatedOffline
        mutableState.update {
            it.copy(
                job = it.job.copy(
                    simulatedOffline = next,
                    offline = next,
                    syncError = if (next) "当前离线，显示上次成功同步的结果" else null,
                ),
            )
        }
    }

    // ---- Persistence (process recreation) ----

    private fun persistJobIdentity() {
        val current = mutableState.value
        val scope = current.activeScope ?: return
        savedState[KEY_RESTORE_DISABLED] = false
        savedState[KEY_SERVER] = scope.server.baseUrl
        savedState[KEY_ACCOUNT] = scope.account
        savedState[KEY_JOB_ID] = current.job.jobId
        savedState[KEY_TASK_ID] = current.job.uploadTaskId
        savedState[KEY_ASSET_ID] = current.source.asset?.id
        savedState[KEY_ASSET_FP] = linkedAssetFingerprint
        savedState[KEY_RESULT_FP] = resultSourceFingerprint
        currentLiveId?.let { savedState[KEY_LIVE_ID] = it } ?: savedState.remove<String>(KEY_LIVE_ID)
        current.projectId?.let { savedState[KEY_PROJECT_ID] = it } ?: savedState.remove<String>(KEY_PROJECT_ID)
    }

    /** 保存账号私有绑定；失败只记录日志，不阻断已授权的分析流程。 */
    private suspend fun saveProjectBinding(scope: AiAccountScope, binding: AiProjectBinding) {
        try {
            projectBindings.save(scope, binding)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not persist AI project binding", error)
        }
    }

    private fun recordProjectBindingJob(context: ActionContext, taskId: String, jobId: String) {
        val current = mutableState.value
        val projectId = current.projectId ?: return
        val asset = current.source.asset ?: return
        val operationId = bindingOperationIds[taskId] ?: "create-job:$taskId"
        bindingOperationIds[taskId] = operationId
        viewModelScope.launch {
            try {
                if (!isCurrent(context)) return@launch
                projectBindings.updateJob(context.scope, taskId, jobId, System.currentTimeMillis())
                val existing = projectBindings.loadByTask(context.scope, taskId)
                if (existing == null) {
                    saveProjectBinding(
                        context.scope,
                        AiProjectBinding(
                            operationId = operationId,
                            projectId = projectId,
                            assetId = asset.id,
                            fingerprint = linkedAssetFingerprint ?: asset.fingerprint,
                            taskId = taskId,
                            jobId = jobId,
                            liveId = currentLiveId,
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not persist AI project binding job", error)
            }
        }
    }

    private fun recordProjectBindingResult(context: ActionContext, jobId: String, resultVersion: Long) {
        viewModelScope.launch {
            try {
                projectBindings.updateResult(
                    scope = context.scope,
                    jobId = jobId,
                    resultVersion = resultVersion,
                    reviewRef = jobId,
                    updatedAtMs = System.currentTimeMillis(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not update AI project binding result version", error)
            }
        }
    }

    /** 账号私有绑定只解析当前账号；其他账号的绑定不可见，也不改变当前项目。 */
    private suspend fun restoreBoundProject(context: ActionContext, taskId: String?, jobId: String?) {
        val binding = (taskId?.let { projectBindings.loadByTask(context.scope, it) })
            ?: (jobId?.let { projectBindings.loadByJob(context.scope, it) })
            ?: return
        if (!isCurrent(context)) return
        binding.taskId?.let { bindingOperationIds[it] = binding.operationId }
        mutableState.update { state ->
            if (!isCurrent(context) || state.projectId != null) state
            else state.copy(projectId = binding.projectId, projectScope = context.scope)
        }
    }

    private fun clearSavedJob(disableRestore: Boolean = true) {
        savedState[KEY_RESTORE_DISABLED] = disableRestore
        savedState.remove<String>(KEY_PROJECT_ID)
        savedState.remove<String>(KEY_JOB_ID)
        savedState.remove<String>(KEY_TASK_ID)
        savedState.remove<String>(KEY_ASSET_ID)
        savedState.remove<String>(KEY_ASSET_FP)
        savedState.remove<String>(KEY_RESULT_FP)
        savedState.remove<String>(KEY_LIVE_ID)
    }

    private fun failureMessage(failure: AiFailure): String = when (failure) {
        is AiFailure.Api -> when (failure.error.code) {
            AiErrorCodes.InvalidCredentials -> "用户名或密码错误"
            AiErrorCodes.AuthenticationRequired -> "登录已失效，请重新登录"
            AiErrorCodes.RateLimited -> "请求过于频繁，请稍后重试"
            AiErrorCodes.UploadExpired -> "上传授权已过期，请重新上传"
            AiErrorCodes.ReuploadRequired -> "需要重新上传音频"
            AiErrorCodes.EvidenceExpired -> "分析证据已过期"
            AiErrorCodes.VersionConflict -> "结果版本已变化，请刷新后重新确认"
            AiErrorCodes.HighlightOutcomeUnknown, AiErrorCodes.RemoteMayBill ->
                "远端结果未知，可能已产生新费用，请先核对最新结果"
            AiErrorCodes.NotRetryable -> "当前操作不可重试"
            AiErrorCodes.TerminalState -> "任务已结束，无法执行该操作"
            AiErrorCodes.LoginLocked -> "登录尝试过多，请稍后再试"
            AiErrorCodes.AuthorizationScopeMismatch -> "当前授权策略不支持该操作，已保留原分析结果"
            AiErrorCodes.AuthorizationExpired -> "授权已过期，已保留原分析结果"
            AiErrorCodes.AuthorizationRevoked -> "授权已撤销，已保留原分析结果"
            AiErrorCodes.OneJobLimitReached -> "当前授权仅允许一个分析任务"
            AiErrorCodes.AuthorizationGateUnavailable -> "授权状态暂时不可用，请稍后重试"
            AiErrorCodes.RestoreSafetyGate -> "服务已暂停付费分析，请稍后重试"
            AiErrorCodes.UnsupportedFeature -> "当前服务未开放该能力"
            else -> failure.error.message.ifBlank { "服务返回错误（${failure.status}）" }
        }
        is AiFailure.Network -> failure.message.ifBlank { "网络异常，请检查连接后重试" }
        is AiFailure.InvalidResponse -> "服务返回数据异常"
        is AiFailure.InvalidRequest -> failure.message
        AiFailure.NotAuthenticated -> "登录已失效，请重新登录"
        is AiFailure.CapabilityDisabled -> "当前服务未开放该能力"
        AiFailure.SessionChanged -> "登录状态已变化，请重试"
        is AiFailure.LocalStorage -> "本地存储异常：${failure.message}"
    }

    private object ApiFailureCode {
        fun matches(failure: AiFailure, code: String): Boolean =
            failure is AiFailure.Api && failure.error.code == code
    }

    companion object {
        private const val TAG = "AiWorkspaceViewModel"
        private const val POLL_INTERVAL_MS = 3_000L
        private const val REASON_PENDING = "pending"
        private const val OUTCOME_PROTECTED_MESSAGE =
            "远端结果未知，可能已产生费用；已保留原结果与操作记录，请先核验云端结果，暂不能发起新的重新推荐。"
        private const val KEY_SERVER = "ai_server"
        private const val KEY_ACCOUNT = "ai_account"
        private const val KEY_JOB_ID = "ai_job_id"
        private const val KEY_TASK_ID = "ai_task_id"
        private const val KEY_ASSET_ID = "ai_asset_id"
        private const val KEY_ASSET_FP = "ai_asset_fp"
        private const val KEY_RESULT_FP = "ai_result_fp"
        private const val KEY_LIVE_ID = "ai_live_id"
        private const val KEY_PROJECT_ID = "ai_project_id"
        private const val KEY_RESTORE_DISABLED = "ai_restore_disabled"
        private const val REVIEW_LOAD_FAILED = "无法读取已保存的审核记录，请稍后重试"
        private const val REVIEW_OFFLINE_MESSAGE = "审核记录已保存在本地，网络恢复后将自动同步到云端"
        private const val REVIEW_CONFLICT_MESSAGE = "审核记录已在其他设备更新，已采用云端最新版本，请重新确认后再修改"
        private const val MISSING_ASSET_MESSAGE = "原任务素材不可用或已失效，请重新关联素材后再继续。"
        private const val CLOUD_CHECKING_MESSAGE = "正在按当前账号与直播 ID 查询云端历史分析结果。"
        private const val CLOUD_RESTORING_MESSAGE = "正在恢复分析结果"
        private const val CLOUD_FAILED_MESSAGE = "暂时无法确认云端状态，请检查网络后重试；不会创建新任务"
        private const val CLOUD_UNSUPPORTED_MESSAGE = "当前服务暂不支持云端历史查询，仍可正常发起分析"
        private const val CLOUD_CACHE_MESSAGE = "暂时无法确认云端状态，当前显示上次缓存结果；可重试重新查询云端"
        private const val CLOUD_EXISTING_JOB_MESSAGE = "云端已有该直播的分析任务，已恢复，无需重复上传或创建任务"
    }
}
