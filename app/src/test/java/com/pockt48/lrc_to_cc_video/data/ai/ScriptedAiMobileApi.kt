package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi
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
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload

internal data class CreateCall(
    val server: AiServiceAddress,
    val token: String,
    val idempotencyKey: String,
    val request: AiCreateJobRequest,
)

internal data class JobKeyCall(
    val server: AiServiceAddress,
    val token: String,
    val jobId: String,
    val idempotencyKey: String,
)

internal data class DeclareCall(
    val server: AiServiceAddress,
    val token: String,
    val idempotencyKey: String,
    val declare: AiAudioDeclare,
)

internal data class ReanalyzeCall(
    val server: AiServiceAddress,
    val token: String,
    val jobId: String,
    val idempotencyKey: String,
    val request: AiReanalysisRequest,
)

internal data class LookupByLiveCall(
    val server: AiServiceAddress,
    val token: String,
    val liveId: String,
)

internal data class HighlightReviewsCall(
    val server: AiServiceAddress,
    val token: String,
    val jobId: String,
)

internal data class UpdateHighlightReviewCall(
    val server: AiServiceAddress,
    val token: String,
    val jobId: String,
    val highlightId: String,
    val idempotencyKey: String,
    val request: AiCloudReviewUpdate,
)

internal data class UpdateHighlightReviewsCall(
    val server: AiServiceAddress,
    val token: String,
    val jobId: String,
    val idempotencyKey: String,
    val request: AiCloudReviewBatchUpdate,
)

internal class ScriptedAiMobileApi : AiMobileApi {
    val loginCalls = mutableListOf<Pair<AiServiceAddress, AiLoginRequest>>()
    val logoutCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val capabilityCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val declareCalls = mutableListOf<DeclareCall>()
    val completeCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val discardCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val createCalls = mutableListOf<CreateCall>()
    val statusCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val resultCalls = mutableListOf<Pair<AiServiceAddress, String>>()
    val lookupByLiveCalls = mutableListOf<LookupByLiveCall>()
    val retryCalls = mutableListOf<JobKeyCall>()
    val cancelCalls = mutableListOf<JobKeyCall>()
    val reanalyzeCalls = mutableListOf<ReanalyzeCall>()
    val highlightReviewsCalls = mutableListOf<HighlightReviewsCall>()
    val updateHighlightReviewCalls = mutableListOf<UpdateHighlightReviewCall>()
    val updateHighlightReviewsCalls = mutableListOf<UpdateHighlightReviewsCall>()

    var onLogin: suspend (AiServiceAddress, AiLoginRequest) -> AiCallResult<AiAccessToken> = { _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置登录"))
    }
    var onLogout: suspend (AiServiceAddress, String) -> AiCallResult<Unit> = { _, _ ->
        AiCallResult.Success(Unit)
    }
    var onCapabilities: suspend (AiServiceAddress, String) -> AiCallResult<AiCapabilities> = { _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置能力"))
    }
    var onDeclare: suspend (AiServiceAddress, String, String, AiAudioDeclare) -> AiCallResult<AiUploadGrant> = { _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置授权"))
    }
    var onComplete: suspend (AiServiceAddress, String, String) -> AiCallResult<AiVerifiedUpload> = { _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置核验"))
    }
    var onDiscard: suspend (AiServiceAddress, String, String) -> AiCallResult<Unit> = { _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置放弃上传"))
    }
    var onCreate: suspend (AiServiceAddress, String, String, AiCreateJobRequest) -> AiCallResult<AiJobStatus> = { _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置创建"))
    }
    var onStatus: suspend (AiServiceAddress, String, String) -> AiCallResult<AiJobStatus> = { _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置状态"))
    }
    var onResult: suspend (AiServiceAddress, String, String) -> AiCallResult<AiAnalysisResult> = { _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置结果"))
    }
    var onLookupByLive: suspend (AiServiceAddress, String, String) -> AiCallResult<AiLiveLookup> = { _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置历史查询"))
    }
    var onRetry: suspend (AiServiceAddress, String, String, String) -> AiCallResult<AiJobStatus> = { _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置重试"))
    }
    var onCancel: suspend (AiServiceAddress, String, String, String) -> AiCallResult<AiJobStatus> = { _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置取消"))
    }
    var onReanalyze: suspend (AiServiceAddress, String, String, String, AiReanalysisRequest) -> AiCallResult<AiJobStatus> =
        { _, _, _, _, _ ->
            AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置重分析"))
        }
    var onHighlightReviews: suspend (AiServiceAddress, String, String) -> AiCallResult<AiCloudReviewSnapshot> =
        { _, _, _ ->
            AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置云端审核读取"))
        }
    var onUpdateHighlightReview: suspend (
        AiServiceAddress,
        String,
        String,
        String,
        String,
        AiCloudReviewUpdate,
    ) -> AiCallResult<AiCloudHighlightReview> = { _, _, _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置云端审核更新"))
    }
    var onUpdateHighlightReviews: suspend (
        AiServiceAddress,
        String,
        String,
        String,
        AiCloudReviewBatchUpdate,
    ) -> AiCallResult<AiCloudReviewSnapshot> = { _, _, _, _, _ ->
        AiCallResult.Failure(com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.InvalidRequest("未配置云端批量审核更新"))
    }

    override suspend fun login(server: AiServiceAddress, request: AiLoginRequest): AiCallResult<AiAccessToken> {
        loginCalls += server to request
        return onLogin(server, request)
    }

    override suspend fun logout(server: AiServiceAddress, accessToken: String): AiCallResult<Unit> {
        logoutCalls += server to accessToken
        return onLogout(server, accessToken)
    }

    override suspend fun capabilities(server: AiServiceAddress, accessToken: String): AiCallResult<AiCapabilities> {
        capabilityCalls += server to accessToken
        return onCapabilities(server, accessToken)
    }

    override suspend fun declareAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> {
        declareCalls += DeclareCall(server, accessToken, idempotencyKey, declare)
        return onDeclare(server, accessToken, idempotencyKey, declare)
    }

    override suspend fun completeAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<AiVerifiedUpload> {
        completeCalls += server to uploadId
        return onComplete(server, accessToken, uploadId)
    }

    override suspend fun discardAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<Unit> {
        discardCalls += server to uploadId
        return onDiscard(server, accessToken, uploadId)
    }

    override suspend fun createAnalysisJob(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> {
        createCalls += CreateCall(server, accessToken, idempotencyKey, request)
        return onCreate(server, accessToken, idempotencyKey, request)
    }

    override suspend fun jobStatus(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiJobStatus> {
        statusCalls += server to jobId
        return onStatus(server, accessToken, jobId)
    }

    override suspend fun jobResult(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiAnalysisResult> {
        resultCalls += server to jobId
        return onResult(server, accessToken, jobId)
    }

    override suspend fun lookupAnalysisByLive(
        server: AiServiceAddress,
        accessToken: String,
        liveId: String,
    ): AiCallResult<AiLiveLookup> {
        lookupByLiveCalls += LookupByLiveCall(server, accessToken, liveId)
        return onLookupByLive(server, accessToken, liveId)
    }

    override suspend fun retryJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> {
        retryCalls += JobKeyCall(server, accessToken, jobId, idempotencyKey)
        return onRetry(server, accessToken, jobId, idempotencyKey)
    }

    override suspend fun cancelJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> {
        cancelCalls += JobKeyCall(server, accessToken, jobId, idempotencyKey)
        return onCancel(server, accessToken, jobId, idempotencyKey)
    }

    override suspend fun reanalyzeHighlights(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> {
        reanalyzeCalls += ReanalyzeCall(server, accessToken, jobId, idempotencyKey, request)
        return onReanalyze(server, accessToken, jobId, idempotencyKey, request)
    }

    override suspend fun highlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiCloudReviewSnapshot> {
        highlightReviewsCalls += HighlightReviewsCall(server, accessToken, jobId)
        return onHighlightReviews(server, accessToken, jobId)
    }

    override suspend fun updateHighlightReview(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        highlightId: String,
        idempotencyKey: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> {
        updateHighlightReviewCalls += UpdateHighlightReviewCall(
            server,
            accessToken,
            jobId,
            highlightId,
            idempotencyKey,
            request,
        )
        return onUpdateHighlightReview(server, accessToken, jobId, highlightId, idempotencyKey, request)
    }

    override suspend fun updateHighlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> {
        updateHighlightReviewsCalls += UpdateHighlightReviewsCall(
            server,
            accessToken,
            jobId,
            idempotencyKey,
            request,
        )
        return onUpdateHighlightReviews(server, accessToken, jobId, idempotencyKey, request)
    }
}
