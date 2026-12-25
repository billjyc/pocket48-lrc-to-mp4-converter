package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress

/** AI-02 子流程页面；null 表示停留在创作首页（不占用子流程栈）。 */
internal enum class AiScreen {
    Login,
    Source,
    Consent,
    Transfer,
    Running,
    Partial,
    Results,
    Reanalysis,
    Preview,
    /** AI-03：高光审核与片段时间调整（原片预览 + 半开区间编辑）。 */
    Review,
    /** AI-03：批量导出确认与串行导出队列。 */
    Batch,
    Blocked,
    Expired,
    /** AI-04：按直播 ID 检查/恢复云端历史分析结果。 */
    Recovering,
}

internal enum class AiResultTab { Highlights, Summary, Danmu }

internal enum class AiPickPurpose { Source, Relink }

internal enum class AiReturnTarget { Source, ResumeJob }

/** 云端分析阶段的统一展示标识（真实状态或明确标记的 Fake 模拟状态）。 */
internal enum class AiCloudPhase { Transcribing, Summarizing, Highlighting, Syncing }

internal sealed interface AiSourceLoad {
    data object ResolvingLink : AiSourceLoad

    data class Downloading(
        val progress: ReplayDownloadProgress,
        val cancelling: Boolean = false,
    ) : AiSourceLoad

    data class Importing(val progress: ImportVideoProgress) : AiSourceLoad
}

internal data class AiLoginUi(
    val serverInput: String = "",
    val username: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
)

internal data class AiSourceUi(
    val loading: AiSourceLoad? = null,
    val asset: VideoAsset? = null,
    val fromReplay: Boolean = false,
    val error: String? = null,
    /** 回放下载失败/取消/中断后仍保留原链接，可直接重试而不必重新粘贴。 */
    val canRetryLink: Boolean = false,
) {
    val readyForConsent: Boolean
        get() = loading == null && asset != null && asset.available && asset.metadata.hasAudio
}

internal data class AiConsentUi(
    val agreed: Boolean = false,
    val uploadDanmaku: Boolean = false,
    val submitting: Boolean = false,
    val error: String? = null,
    val showNewAnalysisDialog: Boolean = false,
)

internal data class AiFakeCloudSimulation(
    val phases: List<AiCloudPhase>,
    val currentIndex: Int,
)

internal data class AiJobUi(
    val request: AiAudioUploadRequest? = null,
    val uploadTaskId: String? = null,
    val uploadTask: AiUploadTaskState? = null,
    val jobId: String? = null,
    val status: AiJobStatus? = null,
    val snapshot: AiJobSnapshot? = null,
    val result: AiAnalysisResult? = null,
    val revision: Long = 0L,
    val resultVersion: Long = 0L,
    val syncError: String? = null,
    val offline: Boolean = false,
    val retrying: Boolean = false,
    val cancelling: Boolean = false,
    val cancelFailure: String? = null,
    val actionMessage: String? = null,
    val showCancelDialog: Boolean = false,
    val fakeSimulation: AiFakeCloudSimulation? = null,
    val simulatedOffline: Boolean = false,
    /** 创建结果未知时的核验确认弹窗；用户明确确认前不得重放原收费请求。 */
    val showVerifyOriginalDialog: Boolean = false,
    val verifyingOriginal: Boolean = false,
) {
    val statusState: AiJobState? get() = status?.status
    val isTerminal: Boolean get() = statusState?.isTerminal == true
    val taskFeedback: String? get() = cancelFailure ?: actionMessage?.takeIf { it.isNotBlank() } ?: syncError
}

internal data class AiResultsUi(
    val tab: AiResultTab = AiResultTab.Highlights,
    val sort: AiHighlightSort = AiHighlightSort.Recommended,
    val filterCategory: String? = null,
    val projectSourceAvailable: Boolean = true,
)

internal data class AiReanalysisUi(
    val budget: AiReviewBudget = AiReviewBudget.Standard,
    val prefer: List<AiHighlightCategory> = emptyList(),
    val avoid: List<AiHighlightCategory> = emptyList(),
    val evidenceMode: AiEvidenceMode = AiEvidenceMode.None,
    val submitting: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val paidConfirmationVisible: Boolean = false,
    /** 上次重新推荐结果未知/可能已计费：禁止直接提交新的推荐请求，必须先核验远端结果。 */
    val outcomeProtected: Boolean = false,
    val verifyingOutcome: Boolean = false,
    /** 核验后未发现新版本、等待用户明确确认才可解锁新的付费候选请求。 */
    val proceedConfirmationRequired: Boolean = false,
    /** 服务端已明确拒绝授权范围/授权状态：禁止继续提交同一重分析请求，保留原结果。 */
    val authorizationRejected: Boolean = false,
) {
    val preferences: AiPreferences
        get() = AiPreferences(reviewBudget = budget, prefer = prefer, avoid = avoid)
}

internal data class AiPreviewTarget(
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val highlightId: String? = null,
    val chapterIndex: Int? = null,
)

internal data class AiPreviewUi(
    val target: AiPreviewTarget? = null,
    val prepared: Boolean = false,
    val sourceMissing: Boolean = false,
    val missingReason: String? = null,
    val relinkError: String? = null,
    val relinking: Boolean = false,
)

/** AI-03：本地审核与片段调整状态（按当前任务持久化，不回写 AI 原始结果）。 */
internal data class AiReviewUi(
    val reviews: Map<String, AiHighlightReview> = emptyMap(),
    val detailHighlightId: String? = null,
    val startInput: String = "",
    val endInput: String = "",
    val inputError: String? = null,
    val saving: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val loadError: String? = null,
    /** 正在加载本地/云端审核状态并合并；加载完成前不展示未经合并的推荐状态。 */
    val loading: Boolean = false,
    /** 已采用且勾选参与批量导出的高光 ID。 */
    val selectedIds: Set<String> = emptySet(),
    /** 本地已修改但尚未成功同步到云端的审核记录数量。 */
    val pendingSyncCount: Int = 0,
)

/** AI-03：批量导出确认与串行队列展示状态。 */
/** AI-04 云端历史结果恢复阶段；与任务状态分离，避免把“检查云端”误判为新分析。 */
internal enum class AiCloudRecoveryPhase {
    Idle,
    Checking,
    Restoring,
    NotFound,
    Restored,
    Failed,
    Unsupported,
}

internal data class AiCloudRecoveryUi(
    val liveId: String? = null,
    val phase: AiCloudRecoveryPhase = AiCloudRecoveryPhase.Idle,
    val message: String? = null,
    val retryable: Boolean = false,
    val fromCache: Boolean = false,
    val jobId: String? = null,
    // A lookup can target another project while the previous job remains bound.
    val projectId: String? = null,
    val scope: AiAccountScope? = null,
) {
    val checking: Boolean
        get() = phase == AiCloudRecoveryPhase.Checking || phase == AiCloudRecoveryPhase.Restoring

    /** 云端已恢复出任务；新上传/创建必须走受保护的显式重新分析路径。 */
    val restored: Boolean
        get() = phase == AiCloudRecoveryPhase.Restored && jobId != null
}

internal data class AiClipExportUi(
    /** true 显示批量导出确认页，false 显示导出队列页（screen == Batch 时生效）。 */
    val confirming: Boolean = false,
    val preparing: Boolean = false,
    val starting: Boolean = false,
    val warningRequired: Boolean = false,
    val warningMessage: String? = null,
    val warningAccepted: Boolean = false,
    val error: String? = null,
    /** true 时当前错误可由重新关联原片解决（原片缺失或指纹不一致）。 */
    val relinkRequired: Boolean = false,
    val preparation: AiClipExportPreparation? = null,
    val queue: AiClipExportQueue? = null,
    val queueError: String? = null,
)

internal data class AiWorkspaceUiState(
    val screen: AiScreen? = null,
    /** 关联的本地稳定项目 ID；从编辑器项目启动分析时绑定，恢复 AI 任务时可据此定位对应项目。 */
    val projectId: String? = null,
    /** 项目/任务绑定的账号范围；仅与当前活动账号一致时才允许在当前项目 AI 面板展示任务与结果。 */
    val projectScope: AiAccountScope? = null,
    val session: AiSessionState = AiSessionState.LoggedOut,
    val capabilities: AiCapabilitiesState = AiCapabilitiesState.Disabled,
    val fakeMode: Boolean = false,
    /** 正式 AI 服务门禁 + Fake 开关的综合结果；默认 true 仅用于测试夹具构造，VM 按运行时配置初始化。 */
    val serviceEnabled: Boolean = true,
    val danmakuSnapshot: AiDanmakuSnapshot? = null,
    val login: AiLoginUi = AiLoginUi(),
    val source: AiSourceUi = AiSourceUi(),
    val consent: AiConsentUi = AiConsentUi(),
    val job: AiJobUi = AiJobUi(),
    val results: AiResultsUi = AiResultsUi(),
    val reanalysis: AiReanalysisUi = AiReanalysisUi(),
    val preview: AiPreviewUi = AiPreviewUi(),
    val review: AiReviewUi = AiReviewUi(),
    val clipExport: AiClipExportUi = AiClipExportUi(),
    val cloud: AiCloudRecoveryUi = AiCloudRecoveryUi(),
) {
    val gate get() = capabilities.gate

    val activeScope get() = (session as? AiSessionState.Active)?.scope

    val canPreviewSource: Boolean
        get() = source.asset?.available == true && results.projectSourceAvailable

    val hasJobState: Boolean
        get() = job.jobId != null || job.uploadTaskId != null || job.result != null
}

/**
 * 界面事件：仅描述用户操作与明确结果，状态转换由 ViewModel 承担。
 */
internal sealed interface AiEvent {
    data object Back : AiEvent

    data class VideoPicked(val uri: String, val purpose: AiPickPurpose) : AiEvent

    data class LinkSubmitted(
        val raw: String,
        val projectId: String? = null,
        val danmakuSnapshot: AiDanmakuSnapshot? = null,
    ) : AiEvent

    data object CancelSourceLoad : AiEvent

    data object RetryLinkDownload : AiEvent

    data class ServerAddressChanged(val value: String) : AiEvent

    data class UsernameChanged(val value: String) : AiEvent

    data class PasswordChanged(val value: String) : AiEvent

    data object StartLogin : AiEvent

    data object OpenLogin : AiEvent

    data object SourceConfirmed : AiEvent

    data object ToggleAgreement : AiEvent

    data object ToggleDanmakuUpload : AiEvent

    data object ConfirmAnalysis : AiEvent

    data object ConfirmNewAnalysis : AiEvent

    data object ReuseExistingAnalysis : AiEvent

    data object DismissNewAnalysisDialog : AiEvent

    data object CancelLocalUpload : AiEvent

    data object RetryLocalUpload : AiEvent

    /** 用户明确确认：复用同一幂等键与冻结参数核验原创建请求。 */
    data object ConfirmVerifyOriginalRequest : AiEvent

    data object DismissVerifyOriginalDialog : AiEvent

    /** 从任务中心定向打开原 AI 任务；只读取本地快照/记录，不提交、不续跑、不创建收费任务。 */
    data class OpenTaskFromCenter(
        val scope: AiAccountScope,
        val taskId: String? = null,
        val jobId: String? = null,
        val projectId: String? = null,
        val openClipQueue: Boolean = false,
    ) : AiEvent

    data object LeaveToHome : AiEvent

    data object ResumeTask : AiEvent

    data object SyncJob : AiEvent

    data object RetryHighlights : AiEvent

    data object RequestCancelJob : AiEvent

    data object ConfirmCancelJob : AiEvent

    data object DismissCancelDialog : AiEvent

    data object FakeFinishPartial : AiEvent

    data object OpenResultsFromPartial : AiEvent

    data class OpenProjectResult(
        val identity: AiResultIdentity,
        val tab: AiResultTab,
        val projectSourceAvailable: Boolean = true,
    ) : AiEvent

    data class SelectTab(val tab: AiResultTab) : AiEvent

    data class SelectSort(val sort: AiHighlightSort) : AiEvent

    data class SelectFilter(val categoryKey: String?) : AiEvent

    data class PreviewHighlight(val id: String) : AiEvent

    data class PreviewChapter(val index: Int) : AiEvent

    /** AI-03：进入高光审核/片段调整页。 */
    data class OpenReview(val id: String) : AiEvent

    data class ReviewStartChanged(val input: String) : AiEvent

    data class ReviewEndChanged(val input: String) : AiEvent

    /** 把起止时间恢复为当前 AI 推荐区间（保存前仅修改表单）。 */
    data object ResetReviewRange : AiEvent

    /** 保留片段（同时保存调整后的起止时间）。 */
    data object SaveReviewAdopt : AiEvent

    /** 忽略片段（保留已保存的调整区间不变）。 */
    data object SaveReviewReject : AiEvent

    data class ToggleClipSelection(val id: String) : AiEvent

    data object SelectAllAdoptedClips : AiEvent

    data object ClearClipSelection : AiEvent

    /** 打开批量导出确认页（基于已采用且勾选的片段）。 */
    data object OpenBatchExport : AiEvent

    data object DismissBatchConfirm : AiEvent

    data object ToggleBatchWarning : AiEvent

    data object ConfirmBatchExport : AiEvent

    data object CancelBatchExport : AiEvent

    data class RetryClip(val id: String) : AiEvent

    /** 重试全部可重试失败/中断片段（已成功片段不重复导出）。 */
    data object RetryFailedClips : AiEvent

    /** 重新进入当前任务的导出队列页。 */
    data object OpenBatchQueue : AiEvent

    data object OpenReanalysis : AiEvent

    data object RelinkSource : AiEvent

    data class SelectBudget(val budget: AiReviewBudget) : AiEvent

    data class CycleCategory(val category: AiHighlightCategory) : AiEvent

    data class SelectEvidenceMode(val mode: AiEvidenceMode) : AiEvent

    data object SubmitReanalysis : AiEvent

    data object ConfirmPaidReanalysis : AiEvent

    data object DismissPaidReanalysis : AiEvent

    /** 核验上次未知结果的远端状态/结果（不发起新的重新推荐）。 */
    data object VerifyReanalysisOutcome : AiEvent

    /** 核验无新版本后，用户明确确认仍要发起新的推荐操作。 */
    data object ConfirmProceedAfterUnknown : AiEvent

    data object Logout : AiEvent

    /** AI-04：打开直播项目 AI 工作台时查询云端历史分析结果。 */
    data class CheckCloudHistory(
        val liveId: String,
        val projectId: String? = null,
        val asset: VideoAsset? = null,
        val danmakuSnapshot: AiDanmakuSnapshot? = null,
        val replayDisplayName: String? = null,
    ) : AiEvent

    /** 网络失败或服务暂时不可用时，显式重新查询云端状态；不会创建新任务。 */
    data object RetryCloudHistory : AiEvent

    /** 仅 Debug Fake 链路可用的离线模拟开关，用于验证缓存与无网络展示。 */
    data object ToggleSimulatedOffline : AiEvent
}

/**
 * 当前账号是否存在仍需保留跟踪的 AI 工作（运行中任务、可恢复上传或创建中任务）。
 * 用于阻止切换项目后发起新分析时静默覆盖其他项目的在途任务，避免重复计费或丢失进度。
 */
internal fun AiWorkspaceUiState.hasActiveAiWork(): Boolean {
    val upload = job.uploadTask
    if (upload is AiUploadTaskState.Working) return true
    if (upload is AiUploadTaskState.Interrupted && upload.recoverable) return true
    if (upload is AiUploadTaskState.Completed && job.jobId == null) return true
    if (job.jobId == null) return false
    if (job.fakeSimulation != null) return true
    val statusState = job.status?.status
    if (statusState != null) return !statusState.isTerminal
    return screen == AiScreen.Running || screen == AiScreen.Recovering
}

/** 上传阶段在界面上的稳定顺序（A05）。 */
internal val AiUploadStageOrder: List<AiAudioUploadStage> = listOf(
    AiAudioUploadStage.Extracting,
    AiAudioUploadStage.Hashing,
    AiAudioUploadStage.Declaring,
    AiAudioUploadStage.Uploading,
    AiAudioUploadStage.Verifying,
    AiAudioUploadStage.CreatingJob,
)

internal data class AiResultIdentity(
    val scope: AiAccountScope,
    val projectId: String,
    val jobId: String,
    val version: Long,
)

internal fun AiWorkspaceUiState.resultIdentity(): AiResultIdentity? {
    val scope = activeScope ?: return null
    if (projectScope != scope) return null
    val project = projectId?.takeIf { it.isNotBlank() } ?: return null
    val result = job.result ?: return null
    if (job.jobId != result.jobId || job.resultVersion != result.resultVersion ||
        job.status?.let { it.jobId != result.jobId || it.resultVersion > result.resultVersion } == true ||
        job.snapshot?.let { it.jobId != result.jobId || it.latestResultVersion > result.resultVersion } == true
    ) return null
    return AiResultIdentity(scope, project, result.jobId, result.resultVersion)
}
