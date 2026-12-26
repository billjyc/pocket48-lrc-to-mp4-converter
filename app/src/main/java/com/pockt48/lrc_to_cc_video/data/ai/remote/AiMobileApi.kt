package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack

/**
 * 移动业务 API 契约（`/api/mobile/v1`）。业务令牌只在本接口实现中作为 Bearer 使用，
 * 与 OSS 客户端 [AiOssClient] 完全隔离；不含任务列表、分页或 multipart 接口。
 */
internal interface AiMobileApi {
    suspend fun login(server: AiServiceAddress, request: AiLoginRequest): AiCallResult<AiAccessToken>

    suspend fun logout(server: AiServiceAddress, accessToken: String): AiCallResult<Unit>

    suspend fun capabilities(server: AiServiceAddress, accessToken: String): AiCallResult<AiCapabilities>

    suspend fun declareAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant>

    suspend fun completeAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<AiVerifiedUpload>

    suspend fun discardAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<Unit>

    suspend fun createAnalysisJob(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus>

    suspend fun jobStatus(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiJobStatus>

    suspend fun jobResult(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiAnalysisResult>

    suspend fun lookupAnalysisByLive(
        server: AiServiceAddress,
        accessToken: String,
        liveId: String,
    ): AiCallResult<AiLiveLookup>

    suspend fun retryJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus>

    suspend fun cancelJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus>

    suspend fun reanalyzeHighlights(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus>

    suspend fun captions(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<SpeechTrack> = AiCallResult.Failure(AiFailure.CapabilityDisabled("captions"))

    suspend fun highlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiCloudReviewSnapshot>

    suspend fun updateHighlightReview(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        highlightId: String,
        idempotencyKey: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview>

    suspend fun updateHighlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot>
}
