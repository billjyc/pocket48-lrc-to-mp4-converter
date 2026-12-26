package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.data.ai.DisabledAiRepository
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
 * 真实网络调用边界门禁。
 *
 * [allowed] 仅在独立正式服务开关开启时为 true；关闭时所有方法直接返回
 * [AiFailure.CapabilityDisabled]，绝不触及底层 HTTP 实现。
 * [allowedHost] 非空时（内部联调构建）只放行该主机，其他服务地址同样直接拒绝。
 */
internal class GatedAiMobileApi(
    private val delegate: AiMobileApi,
    private val allowed: Boolean,
    private val allowedHost: String? = null,
) : AiMobileApi {
    private fun permits(server: AiServiceAddress): Boolean {
        if (!allowed) return false
        val expected = allowedHost?.takeIf { it.isNotBlank() } ?: return true
        val host = try {
            java.net.URI(server.baseUrl).host
        } catch (error: java.net.URISyntaxException) {
            null
        }
        return host != null && host.equals(expected, ignoreCase = true)
    }

    private val disabled: AiCallResult.Failure
        get() = AiCallResult.Failure(AiFailure.CapabilityDisabled(DisabledAiRepository.CAPABILITY))

    override suspend fun login(server: AiServiceAddress, request: AiLoginRequest): AiCallResult<AiAccessToken> =
        if (permits(server)) delegate.login(server, request) else disabled

    override suspend fun logout(server: AiServiceAddress, accessToken: String): AiCallResult<Unit> =
        if (permits(server)) delegate.logout(server, accessToken) else disabled

    override suspend fun capabilities(server: AiServiceAddress, accessToken: String): AiCallResult<AiCapabilities> =
        if (permits(server)) delegate.capabilities(server, accessToken) else disabled

    override suspend fun declareAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> =
        if (permits(server)) delegate.declareAudioUpload(server, accessToken, idempotencyKey, declare) else disabled

    override suspend fun completeAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<AiVerifiedUpload> =
        if (permits(server)) delegate.completeAudioUpload(server, accessToken, uploadId) else disabled

    override suspend fun discardAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<Unit> =
        if (permits(server)) delegate.discardAudioUpload(server, accessToken, uploadId) else disabled

    override suspend fun createAnalysisJob(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> =
        if (permits(server)) delegate.createAnalysisJob(server, accessToken, idempotencyKey, request) else disabled

    override suspend fun jobStatus(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiJobStatus> =
        if (permits(server)) delegate.jobStatus(server, accessToken, jobId) else disabled

    override suspend fun jobResult(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiAnalysisResult> =
        if (permits(server)) delegate.jobResult(server, accessToken, jobId) else disabled

    override suspend fun lookupAnalysisByLive(
        server: AiServiceAddress,
        accessToken: String,
        liveId: String,
    ): AiCallResult<AiLiveLookup> =
        if (permits(server)) delegate.lookupAnalysisByLive(server, accessToken, liveId) else disabled

    override suspend fun retryJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> =
        if (permits(server)) delegate.retryJob(server, accessToken, jobId, idempotencyKey) else disabled

    override suspend fun cancelJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> =
        if (permits(server)) delegate.cancelJob(server, accessToken, jobId, idempotencyKey) else disabled

    override suspend fun reanalyzeHighlights(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> =
        if (permits(server)) delegate.reanalyzeHighlights(server, accessToken, jobId, idempotencyKey, request) else disabled

    override suspend fun captions(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<SpeechTrack> =
        if (permits(server)) delegate.captions(server, accessToken, jobId) else disabled

    override suspend fun highlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiCloudReviewSnapshot> =
        if (permits(server)) delegate.highlightReviews(server, accessToken, jobId) else disabled

    override suspend fun updateHighlightReview(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        highlightId: String,
        idempotencyKey: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> =
        if (permits(server)) {
            delegate.updateHighlightReview(server, accessToken, jobId, highlightId, idempotencyKey, request)
        } else {
            disabled
        }

    override suspend fun updateHighlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> =
        if (permits(server)) {
            delegate.updateHighlightReviews(server, accessToken, jobId, idempotencyKey, request)
        } else {
            disabled
        }
}
