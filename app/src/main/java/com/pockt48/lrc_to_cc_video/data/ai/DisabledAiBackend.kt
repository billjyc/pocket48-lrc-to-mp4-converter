package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 正式 AI 服务门禁关闭时装配的无网络实现。
 *
 * 所有会触发真实业务 API 的操作直接返回能力禁用失败，不创建 HTTP/OSS 请求，
 * 不恢复任何会话或缓存任务；保证 Release 默认无法触发真实 AI 网络或潜在付费操作。
 */
internal class DisabledAiRepository : AiRepository {
    private val sessionState = MutableStateFlow<AiSessionState>(AiSessionState.LoggedOut)
    override val session: StateFlow<AiSessionState> = sessionState.asStateFlow()

    private val capabilitiesState = MutableStateFlow(AiCapabilitiesState.Disabled)
    override val capabilities: StateFlow<AiCapabilitiesState> = capabilitiesState.asStateFlow()

    private val disabled: AiCallResult.Failure
        get() = AiCallResult.Failure(AiFailure.CapabilityDisabled(CAPABILITY))

    override suspend fun restoreSession() = Unit

    override suspend fun login(
        server: AiServiceAddress,
        username: String,
        password: String,
    ): AiCallResult<AiSessionState.Active> = disabled

    override suspend fun logout(): AiCallResult<Unit> = AiCallResult.Success(Unit)

    override suspend fun refreshCapabilities(): AiCallResult<AiCapabilities> = disabled

    override suspend fun declareAudioUpload(
        operationId: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> = disabled

    override suspend fun completeAudioUpload(uploadId: String): AiCallResult<AiVerifiedUpload> = disabled

    override suspend fun discardAudioUpload(uploadId: String): AiCallResult<Unit> = disabled

    override suspend fun createJob(
        operationId: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> = disabled

    override suspend fun retryJob(jobId: String): AiCallResult<AiJobStatus> = disabled

    override suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus> = disabled

    override suspend fun reanalyzeHighlights(
        jobId: String,
        operationId: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> = disabled

    override suspend fun jobSnapshot(jobId: String): AiJobSnapshot? = null

    override suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot> = disabled

    override suspend fun lookupByLive(liveId: String): AiCallResult<AiLiveLookup> = disabled

    override suspend fun highlightReviews(jobId: String): AiCallResult<AiCloudReviewSnapshot> = disabled

    override suspend fun updateHighlightReview(
        jobId: String,
        highlightId: String,
        requestId: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> = disabled

    override suspend fun updateHighlightReviews(
        jobId: String,
        requestId: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> = disabled

    companion object {
        const val CAPABILITY = "ai_service_disabled"
    }
}

internal class DisabledAiAudioUploads : AiAudioUploads {
    private val mutableStates = MutableStateFlow<Map<String, AiUploadTaskState>>(emptyMap())
    override val states: StateFlow<Map<String, AiUploadTaskState>> = mutableStates.asStateFlow()
    private val missing = MutableStateFlow<AiUploadTaskState?>(null)

    override fun observe(taskId: String): StateFlow<AiUploadTaskState?> = missing

    override suspend fun submit(request: AiAudioUploadRequest, forceNew: Boolean): AiUploadTaskStart =
        AiUploadTaskStart.Rejected(
            AiUploadTaskError(
                code = DisabledAiRepository.CAPABILITY,
                message = "正式 AI 服务尚未启用",
                retryable = false,
            ),
        )

    override suspend fun restore(): List<AiUploadTaskState> = emptyList()

    override suspend fun resume(taskId: String): Boolean = false

    override suspend fun cancel(taskId: String) = Unit
}
