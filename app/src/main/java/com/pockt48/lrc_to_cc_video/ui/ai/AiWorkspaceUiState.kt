package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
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
    Blocked,
    Expired,
}

internal enum class AiResultTab { Highlights, Summary, Danmu }

internal enum class AiPickPurpose { Source, Relink }

internal enum class AiReturnTarget { Source, ResumeJob }

/** 云端分析阶段的统一展示标识（真实状态或明确标记的 Fake 模拟状态）。 */
internal enum class AiCloudPhase { Transcribing, Summarizing, Highlighting, Syncing }

internal sealed interface AiSourceLoad {
    data object ResolvingLink : AiSourceLoad

    data class Downloading(val progress: ReplayDownloadProgress) : AiSourceLoad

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
    val actionMessage: String? = null,
    val showCancelDialog: Boolean = false,
    val fakeSimulation: AiFakeCloudSimulation? = null,
    val simulatedOffline: Boolean = false,
) {
    val statusState: AiJobState? get() = status?.status
    val isTerminal: Boolean get() = statusState?.isTerminal == true
}

internal data class AiResultsUi(
    val tab: AiResultTab = AiResultTab.Highlights,
    val sort: AiHighlightSort = AiHighlightSort.Recommended,
    val filterCategory: String? = null,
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

internal data class AiWorkspaceUiState(
    val screen: AiScreen? = null,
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
) {
    val gate get() = capabilities.gate

    val activeScope get() = (session as? AiSessionState.Active)?.scope

    val hasJobState: Boolean
        get() = job.jobId != null || job.uploadTaskId != null || job.result != null
}

/**
 * 界面事件：仅描述用户操作与明确结果，状态转换由 ViewModel 承担。
 */
internal sealed interface AiEvent {
    data object Back : AiEvent

    data class VideoPicked(val uri: String, val purpose: AiPickPurpose) : AiEvent

    data class LinkSubmitted(val raw: String) : AiEvent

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

    data object LeaveToHome : AiEvent

    data object ResumeTask : AiEvent

    data object SyncJob : AiEvent

    data object RetryHighlights : AiEvent

    data object RequestCancelJob : AiEvent

    data object ConfirmCancelJob : AiEvent

    data object DismissCancelDialog : AiEvent

    data object FakeFinishPartial : AiEvent

    data object OpenResultsFromPartial : AiEvent

    data class SelectTab(val tab: AiResultTab) : AiEvent

    data class SelectSort(val sort: AiHighlightSort) : AiEvent

    data class SelectFilter(val categoryKey: String?) : AiEvent

    data class PreviewHighlight(val id: String) : AiEvent

    data class PreviewChapter(val index: Int) : AiEvent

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

    /** 仅 Debug Fake 链路可用的离线模拟开关，用于验证缓存与无网络展示。 */
    data object ToggleSimulatedOffline : AiEvent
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
