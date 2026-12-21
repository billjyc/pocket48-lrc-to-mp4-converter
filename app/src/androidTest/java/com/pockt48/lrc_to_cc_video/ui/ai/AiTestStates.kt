package com.pockt48.lrc_to_cc_video.ui.ai

import android.view.TextureView
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Compose UI 测试与截图证据共用的显式 Fake 状态夹具，不连接真实服务。 */
internal object AiTestStates {
    val server: AiServiceAddress = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    val demoScope: AiAccountScope = AiAccountScope.of(server, "demo")
    val fakeDa2makuSnapshot = AiDanmakuSnapshot(
        label = "示例弹幕快照（Fake 数据）",
        danmaku = AiDanmaku.Inline(offsetMs = -200L, items = listOf(AiDanmakuItem("d1", 12_200L, "示例", "好听"))),
    )

    val asset = VideoAsset(
        id = "asset-1",
        fingerprint = "demo-fingerprint",
        access = VideoAssetAccess.Uri("content://video/main"),
        metadata = VideoMetadata(
            displayName = "直播回放",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 1080,
            displayHeight = 1920,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 123_456_789L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    val request = AiAudioUploadRequest(
        assetId = "asset-1",
        danmaku = fakeDa2makuSnapshot.danmaku,
        options = AiCreateOptions(language = "zh", highlights = true),
    )

    val capabilities: AiCapabilities = AiCapabilities(
        schemaVersion = 1,
        uploadEnabled = true,
        analysisEnabled = true,
        highlightsEnabled = true,
        profiles = emptyList(),
        features = listOf("inline_danmaku", "highlights", "highlight_reanalysis", "highlight_review_budget"),
        maxJsonBytes = 262_144L,
        maxInlineItems = 2_000,
    )

    val statusV1 = AiJobStatus(
        schemaVersion = 1,
        jobId = "job_demo",
        status = AiJobState.PartialFailed,
        revision = 8L,
        resultVersion = 1L,
        progress = null,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Failed),
        warnings = emptyList(),
        error = com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo(
            code = "highlight_timeout",
            message = "高光分析超时",
            retryable = true,
            requestId = "req_demo",
        ),
    )

    val summaryResultV1: AiAnalysisResult = AiAnalysisResult(
        schemaVersion = 1,
        jobId = "job_demo",
        resultVersion = 1L,
        sourceId = "local_demo",
        sourceFingerprint = "demo-fingerprint",
        durationMs = 901_000L,
        timeBase = "source_video_ms",
        summary = com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary(
            overview = "主播与观众互动。",
            chapters = listOf(
                com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter(11_000L, 15_000L, "开场", "回应留言"),
            ),
        ),
        highlights = emptyList(),
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Failed),
        warnings = emptyList(),
        provenance = com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance("fake", "fake", "v1"),
    )

    val statusV2 = AiJobStatus(
        schemaVersion = 1,
        jobId = "job_demo",
        status = AiJobState.Completed,
        revision = 12L,
        resultVersion = 2L,
        progress = null,
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
        warnings = emptyList(),
        error = null,
    )

    val highlight = AiHighlight(
        id = "h1",
        startMs = 11_000L,
        endMs = 41_000L,
        title = "回应观众",
        category = "interaction",
        score = 82,
        reason = "主播回应观众对演唱的赞美",
        evidenceSegmentIds = listOf("s1"),
        evidenceDanmakuIds = listOf("d1"),
        evidenceExcerpt = null,
        needsReview = true,
    )

    val resultV2: AiAnalysisResult = summaryResultV1.copy(
        resultVersion = 2L,
        highlights = listOf(highlight),
        modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed),
    )

    val snapshotV1: AiJobSnapshot = AiJobSnapshot(
        jobId = "job_demo",
        status = statusV1,
        source = null,
        result = summaryResultV1,
        resultVersion = 1L,
        resultSyncPending = false,
        updatedAtMs = 1_800_000_000_000L,
    )

    val snapshotV2: AiJobSnapshot = AiJobSnapshot(
        jobId = "job_demo",
        status = statusV2,
        source = null,
        result = resultV2,
        resultVersion = 2L,
        resultSyncPending = false,
        updatedAtMs = 1_800_000_000_000L,
    )

    fun baseState(
        screen: AiScreen? = null,
        fakeMode: Boolean = true,
        danmakuSnapshot: AiDanmakuSnapshot? = fakeDa2makuSnapshot,
        loggedIn: Boolean = true,
        serviceEnabled: Boolean = true,
    ): AiWorkspaceUiState = AiWorkspaceUiState(
        screen = screen,
        session = if (loggedIn) AiSessionState.Active(demoScope, 1_900_000_000_000L) else AiSessionState.LoggedOut,
        capabilities = if (loggedIn) AiCapabilitiesState(capabilities) else AiCapabilitiesState.Disabled,
        fakeMode = fakeMode,
        serviceEnabled = serviceEnabled,
        danmakuSnapshot = danmakuSnapshot,
        login = AiLoginUi(serverInput = server.baseUrl, username = "demo", password = ""),
        source = AiSourceUi(asset = asset),
        reanalysis = AiReanalysisUi(evidenceMode = AiEvidenceMode.Reuse),
    )

    fun resultsState(
        result: AiAnalysisResult = resultV2,
        status: AiJobStatus = statusV2,
        snapshot: AiJobSnapshot = snapshotV2,
        tab: AiResultTab = AiResultTab.Highlights,
        filter: String? = null,
        sort: com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort =
            com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort.Recommended,
        request: AiAudioUploadRequest? = this.request,
        capabilities: AiCapabilitiesState = AiCapabilitiesState(this.capabilities),
        offline: Boolean = false,
        screen: AiScreen = AiScreen.Results,
        sourceAsset: VideoAsset? = asset,
    ): AiWorkspaceUiState = baseState(screen = screen).copy(
        capabilities = capabilities,
        source = AiSourceUi(asset = sourceAsset),
        results = AiResultsUi(tab = tab, sort = sort, filterCategory = filter),
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Completed("task-1", "job_demo"),
            jobId = "job_demo",
            status = status,
            snapshot = snapshot,
            result = result,
            revision = status.revision,
            resultVersion = result.resultVersion,
            offline = offline,
            syncError = if (offline) "当前离线，显示上次成功同步的结果" else null,
        ),
    )

    fun runningState(): AiWorkspaceUiState = baseState(screen = AiScreen.Running).copy(
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Completed("task-1", "job_demo"),
            jobId = "job_demo",
            fakeSimulation = AiFakeCloudSimulation(
                phases = listOf(
                    AiCloudPhase.Transcribing,
                    AiCloudPhase.Summarizing,
                    AiCloudPhase.Highlighting,
                    AiCloudPhase.Syncing,
                ),
                currentIndex = 1,
            ),
        ),
    )

    fun partialState(): AiWorkspaceUiState = baseState(screen = AiScreen.Partial).copy(
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Completed("task-1", "job_demo"),
            jobId = "job_demo",
            status = statusV1,
            snapshot = snapshotV1,
            result = summaryResultV1,
            revision = statusV1.revision,
            resultVersion = 1L,
        ),
    )

    fun transferState(): AiWorkspaceUiState = baseState(screen = AiScreen.Transfer).copy(
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Working(
                taskId = "task-1",
                stage = AiAudioUploadStage.Uploading,
                processedBytes = 4_800_000L,
                totalBytes = 12_000_000L,
            ),
        ),
    )

    fun consentState(agreed: Boolean = false, danmaku: Boolean = false): AiWorkspaceUiState =
        baseState(screen = AiScreen.Consent).copy(
            consent = AiConsentUi(agreed = agreed, uploadDanmaku = danmaku),
        )

    fun reanalysisState(
        paidVisible: Boolean = false,
        capabilityState: AiCapabilitiesState = AiCapabilitiesState(capabilities),
        outcomeProtected: Boolean = false,
        proceedRequired: Boolean = false,
        verifying: Boolean = false,
        message: String? = null,
    ): AiWorkspaceUiState = resultsState(
        screen = AiScreen.Reanalysis,
        capabilities = capabilityState,
    ).copy(
        reanalysis = AiReanalysisUi(
            budget = AiReviewBudget.Compact,
            prefer = listOf(AiHighlightCategory.Singing),
            avoid = listOf(AiHighlightCategory.Humor),
            evidenceMode = AiEvidenceMode.Reuse,
            paidConfirmationVisible = paidVisible,
            outcomeProtected = outcomeProtected,
            verifyingOutcome = verifying,
            proceedConfirmationRequired = proceedRequired,
            message = message,
        ),
    )

    fun interruptedTransferState(): AiWorkspaceUiState = baseState(screen = AiScreen.Transfer).copy(
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Interrupted(
                taskId = "task-1",
                stage = AiAudioUploadStage.Uploading,
                recoverable = true,
            ),
        ),
    )

    fun serviceDisabledBlockedState(): AiWorkspaceUiState = baseState(
        screen = AiScreen.Blocked,
        loggedIn = false,
        serviceEnabled = false,
    ).copy(capabilities = AiCapabilitiesState.Disabled)

    fun previewState(
        missing: Boolean = false,
        prepared: Boolean = true,
        relinkError: String? = null,
    ): AiWorkspaceUiState = resultsState(screen = AiScreen.Preview).copy(
        preview = AiPreviewUi(
            target = AiPreviewTarget("回应观众", 11_000L, 41_000L, highlightId = "h1"),
            prepared = prepared,
            sourceMissing = missing,
            missingReason = if (missing) "原片暂时不可用，仍可阅读已缓存结果；重新关联后才能定位" else null,
            relinkError = relinkError,
        ),
    )

    fun blockedState(): AiWorkspaceUiState = baseState(screen = AiScreen.Blocked).copy(
        capabilities = AiCapabilitiesState.Disabled,
    )

    fun expiredState(): AiWorkspaceUiState = partialState().copy(
        screen = AiScreen.Expired,
        session = AiSessionState.Expired(demoScope, 1_700_000_000_000L),
        capabilities = AiCapabilitiesState.Disabled,
    )

    fun uploadFailedState(): AiWorkspaceUiState = baseState(screen = AiScreen.Transfer).copy(
        job = AiJobUi(
            request = request,
            uploadTaskId = "task-1",
            uploadTask = AiUploadTaskState.Failed(
                taskId = "task-1",
                error = AiUploadTaskError("network", "网络异常，请检查连接后重试", true),
                retryable = true,
                stage = AiAudioUploadStage.Verifying,
            ),
        ),
    )

    fun emptyHighlightsState(): AiWorkspaceUiState {
        val emptyResult = resultV2.copy(highlights = emptyList())
        val emptySnapshot = snapshotV2.copy(result = emptyResult)
        return resultsState(result = emptyResult, snapshot = emptySnapshot)
    }

    // ---- AI-03 fixtures ----

    val adoptedReview = com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview(
        highlightId = highlight.id,
        original = com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange(highlight.startMs, highlight.endMs),
        edited = com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange(12_500L, 40_500L),
        status = com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus.Adopted,
        sourceResultVersion = 2L,
        updatedAtMs = 1L,
    )

    fun clipSnapshot(
        range: com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange =
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange(12_500L, 40_500L),
        id: String = highlight.id,
        title: String = highlight.title,
    ) = com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot(
        clipId = "job_demo:$id",
        jobId = "job_demo",
        highlightId = id,
        title = title,
        category = highlight.category,
        score = highlight.score,
        reason = highlight.reason,
        evidenceExcerpt = null,
        source = com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity(
            resultV2.sourceId, resultV2.sourceFingerprint, resultV2.durationMs,
        ),
        assetId = asset.id,
        sourceName = asset.metadata.displayName,
        range = range,
        original = com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange(highlight.startMs, highlight.endMs),
        edited = range.startMs != highlight.startMs || range.endMs != highlight.endMs,
        sourceResultVersion = 2L,
        danmaku = com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku(
            offsetMs = -200L,
            items = listOf(AiDanmakuItem("d1", 12_200L, "示例", "好听")),
        ),
        style = com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules.clipsStyle(
            asset.metadata, -200L, resultV2.durationMs,
        ),
        frameRateFps = 30,
        mode = com.pockt48.lrc_to_cc_video.domain.model.ExportMode.Composition,
        outputFolder = "直播弹幕",
        createdAtMs = 1L,
    )

    fun reviewScreenState(
        status: com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus =
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus.Pending,
        inputError: String? = null,
        loadError: String? = null,
        sourceMissing: Boolean = false,
    ): AiWorkspaceUiState {
        val review = adoptedReview.copy(status = status, edited = if (status == com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus.Pending) null else adoptedReview.edited)
        return resultsState(screen = AiScreen.Review).copy(
            preview = AiPreviewUi(
                target = AiPreviewTarget(highlight.title, 11_000L, 41_000L, highlightId = highlight.id),
                prepared = true,
                sourceMissing = sourceMissing,
                missingReason = if (sourceMissing) "原片暂时不可用" else null,
            ),
            review = AiReviewUi(
                reviews = mapOf(highlight.id to review),
                detailHighlightId = highlight.id,
                startInput = "12.500",
                endInput = "40.500",
                inputError = inputError,
                loadError = loadError,
            ),
        )
    }

    fun batchConfirmState(
        clips: List<com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipPrepared> = listOf(
            prepared(highlight.title),
            prepared("第二段", allowed = false, message = "原片不可用，请重新关联原片后再导出"),
        ),
        warningRequired: Boolean = false,
        warningAccepted: Boolean = false,
        error: String? = null,
    ): AiWorkspaceUiState = resultsState(screen = AiScreen.Batch).copy(
        clipExport = AiClipExportUi(
            confirming = true,
            warningRequired = warningRequired,
            warningMessage = if (warningRequired) "当前输出规格尚未通过设备验证，继续导出可能无法完成。" else null,
            warningAccepted = warningAccepted,
            error = error,
            preparation = com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportPreparation(
                clips = clips,
                requiresWarning = warningRequired,
                warningMessage = if (warningRequired) "当前输出规格尚未通过设备验证，继续导出可能无法完成。" else null,
                blockedReason = if (clips.none { it.allowed }) clips.firstOrNull()?.message else null,
            ),
        ),
    )

    fun prepared(
        title: String,
        allowed: Boolean = true,
        message: String? = null,
        requiresWarning: Boolean = false,
    ) = com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipPrepared(
        clip = clipSnapshot(title = title),
        allowed = allowed,
        requiresWarning = requiresWarning,
        message = message,
        durationMs = 28_000L,
        outputWidth = 720,
        outputHeight = 1280,
        frameRateFps = 30,
        audio = com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack.Original,
        mode = com.pockt48.lrc_to_cc_video.domain.model.ExportMode.Composition,
    )

    fun batchQueueState(queue: com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue) =
        resultsState(screen = AiScreen.Batch).copy(
            clipExport = AiClipExportUi(confirming = false, queue = queue),
        )
}

internal class FakeAiVideoPlayer : VideoPlayer {
    private val mutableStatus = MutableStateFlow(
        VideoPlayerStatus(state = VideoPlayerStatus.PlaybackState.Ready, isPlaying = false, durationUs = 901_000_000L, hasVideo = true),
    )
    override val status: StateFlow<VideoPlayerStatus> = mutableStatus
    val loadedAssets = mutableListOf<VideoAsset>()
    val seeks = mutableListOf<Long>()
    private var mutedValue = true
    var playing = false
    val muted: Boolean get() = mutedValue
    private var positionUs = 0L
    private var attached: TextureView? = null

    override fun load(asset: VideoAsset) {
        loadedAssets += asset
    }

    override fun play() {
        playing = true
        mutableStatus.value = mutableStatus.value.copy(isPlaying = true)
    }

    override fun pause() {
        playing = false
        mutableStatus.value = mutableStatus.value.copy(isPlaying = false)
    }

    override fun seekTo(positionUs: Long) {
        seeks += positionUs
        this.positionUs = positionUs
    }

    override fun setMuted(muted: Boolean) {
        mutedValue = muted
    }

    override fun currentPositionUs(): Long = positionUs

    override fun attachSurface(view: TextureView) {
        attached = view
    }

    override fun detachSurface() {
        attached = null
    }

    override fun release() {
        attached = null
    }
}
