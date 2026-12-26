package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.contract.decodeCaptionPage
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
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import java.io.IOException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

/**
 * 移动业务 API 的 HTTP 实现。只拼一次 `/api/mobile/v1` 前缀；业务请求显式带 Bearer；
 * 无体请求发送零字节，204 不解析 JSON；失败响应严格解析 Failure 错误模型。
 */
internal class HttpAiMobileApi @Inject constructor(
    private val transport: AiHttpTransport,
) : AiMobileApi {
    override suspend fun login(
        server: AiServiceAddress,
        request: AiLoginRequest,
    ): AiCallResult<AiAccessToken> {
        val body = try {
            AiJsonCodec.encodeLogin(request)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "登录参数非法"))
        }
        if (body.toByteArray(Charsets.UTF_8).size > LOGIN_MAX_BYTES) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("登录请求超过 4 KiB"))
        }
        val httpRequest = url(server, "auth", "login")
            .header("Content-Type", "application/json")
            .post(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeToken)
        }
    }

    override suspend fun logout(
        server: AiServiceAddress,
        accessToken: String,
    ): AiCallResult<Unit> {
        val httpRequest = authenticated(server, accessToken, "auth", "logout")
            .post(EMPTY_BODY)
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> expectNoContent(response.value)
        }
    }

    override suspend fun capabilities(
        server: AiServiceAddress,
        accessToken: String,
    ): AiCallResult<AiCapabilities> {
        val httpRequest = authenticated(server, accessToken, "capabilities").get().build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeCapabilities)
        }
    }

    override suspend fun declareAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> {
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val body = try {
            AiJsonCodec.encodeDeclare(declare)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "上传声明非法"))
        }
        val httpRequest = authenticated(server, accessToken, "uploads", "audio")
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .header("Content-Type", "application/json")
            .post(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeGrant)
        }
    }

    override suspend fun completeAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<AiVerifiedUpload> {
        val httpRequest = authenticated(server, accessToken, "uploads", "audio", uploadId, "complete")
            .post(EMPTY_BODY)
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeVerified)
        }
    }

    override suspend fun discardAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<Unit> {
        val httpRequest = authenticated(server, accessToken, "uploads", "audio", uploadId)
            .delete()
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> expectNoContent(response.value)
        }
    }

    override suspend fun createAnalysisJob(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> {
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val body = try {
            AiJsonCodec.encodeCreateJob(request)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "创建任务请求非法"))
        }
        val httpRequest = authenticated(server, accessToken, "analysis-jobs")
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .header("Content-Type", "application/json")
            .post(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_ACCEPTED, AiJsonCodec::decodeStatus)
        }
    }

    override suspend fun jobStatus(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiJobStatus> {
        val httpRequest = authenticated(server, accessToken, "analysis-jobs", jobId).get().build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeStatus)
        }
    }

    override suspend fun jobResult(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiAnalysisResult> {
        val httpRequest = authenticated(server, accessToken, "analysis-jobs", jobId, "result").get().build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeResult)
        }
    }

    override suspend fun lookupAnalysisByLive(
        server: AiServiceAddress,
        accessToken: String,
        liveId: String,
    ): AiCallResult<AiLiveLookup> {
        if (!AiLiveLookupRules.isValidLiveId(liveId)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("直播 ID 非法"))
        }
        val httpRequest = authenticated(server, accessToken, "analysis-jobs", "by-live", liveId).get().build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeLiveLookup)
        }
    }

    override suspend fun retryJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> = jobAction(
        server = server,
        accessToken = accessToken,
        jobId = jobId,
        action = "retry",
        idempotencyKey = idempotencyKey,
    )

    override suspend fun cancelJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> = jobAction(
        server = server,
        accessToken = accessToken,
        jobId = jobId,
        action = "cancel",
        idempotencyKey = idempotencyKey,
    )

    private suspend fun jobAction(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        action: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> {
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val httpRequest = authenticated(server, accessToken, "analysis-jobs", jobId, action)
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .post(EMPTY_BODY)
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_ACCEPTED, AiJsonCodec::decodeStatus)
        }
    }

    override suspend fun reanalyzeHighlights(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> {
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val body = try {
            AiJsonCodec.encodeReanalysis(request)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "重分析请求非法"))
        }
        val httpRequest = authenticated(server, accessToken, "analysis-jobs", jobId, "highlight-runs")
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .header("Content-Type", "application/json")
            .post(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> {
                when (response.value.code) {
                    EXPECTED_OK, EXPECTED_ACCEPTED -> decodeBody(response.value, response.value.code, AiJsonCodec::decodeStatus)
                    else -> errorResponse(response.value)
                }
            }
        }
    }

    override suspend fun captions(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<SpeechTrack> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        val endpoint = authenticated(server, accessToken, "analysis-jobs", jobId, "captions").get().build()
        val cues = mutableListOf<SpeechCue>()
        var after = -1
        var version: Int? = null
        // Server pages by source ordinal. Publish the track only after the final page.
        repeat(782) {
            val url = endpoint.url.newBuilder().addQueryParameter("after", after.toString()).build()
            val response = when (val result = execute(endpoint.newBuilder().url(url).build())) {
                is AiCallResult.Failure -> return result
                is AiCallResult.Success -> result.value
            }
            val decoded = decodeBody(response, EXPECTED_OK) { decodeCaptionPage(it, jobId, after) }
            val page = when (decoded) {
                is AiCallResult.Failure -> return decoded
                is AiCallResult.Success -> decoded.value
            }
            if (version != null && version != page.version) {
                return AiCallResult.Failure(AiFailure.InvalidResponse("字幕版本已更新，请重新加载"))
            }
            version = page.version
            for (cue in page.cues) {
                if (cue.startMs < (cues.lastOrNull()?.endMs ?: 0L) || cues.size >= 100_000) {
                    return AiCallResult.Failure(AiFailure.InvalidResponse("字幕时间重叠或条数超限"))
                }
                cues.add(cue)
            }
            after = page.nextAfter
            if (after == -1) return AiCallResult.Success(SpeechTrack(cues))
        }
        return AiCallResult.Failure(AiFailure.InvalidResponse("字幕页数超限"))
    }

    override suspend fun highlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiCloudReviewSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        val httpRequest = authenticated(
            server,
            accessToken,
            "analysis-jobs",
            jobId,
            "highlight-reviews",
        ).get().build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeHighlightReviews)
        }
    }

    override suspend fun updateHighlightReview(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        highlightId: String,
        idempotencyKey: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> {
        if (jobId.isBlank() || highlightId.isBlank()) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("任务或高光 ID 为空"))
        }
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val body = try {
            AiJsonCodec.encodeHighlightReviewUpdate(request)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "审核请求非法"))
        }
        val httpRequest = authenticated(
            server,
            accessToken,
            "analysis-jobs",
            jobId,
            "highlight-reviews",
            highlightId,
        )
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .header("Content-Type", "application/json")
            .put(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeHighlightReview)
        }
    }

    override suspend fun updateHighlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> {
        if (jobId.isBlank()) return AiCallResult.Failure(AiFailure.InvalidRequest("任务 ID 为空"))
        if (!AiJsonCodec.isValidIdempotencyKey(idempotencyKey)) {
            return AiCallResult.Failure(AiFailure.InvalidRequest("Idempotency-Key 非法"))
        }
        val body = try {
            AiJsonCodec.encodeHighlightReviewBatchUpdate(request)
        } catch (error: AiContractException) {
            return AiCallResult.Failure(AiFailure.InvalidRequest(error.message ?: "批量审核请求非法"))
        }
        val httpRequest = authenticated(
            server,
            accessToken,
            "analysis-jobs",
            jobId,
            "highlight-reviews",
        )
            .header(IDEMPOTENCY_KEY, idempotencyKey)
            .header("Content-Type", "application/json")
            .put(jsonBody(body))
            .build()
        return when (val response = execute(httpRequest)) {
            is AiCallResult.Failure -> response
            is AiCallResult.Success -> decodeBody(response.value, EXPECTED_OK, AiJsonCodec::decodeHighlightReviews)
        }
    }

    private fun url(server: AiServiceAddress, vararg segments: String): Request.Builder {
        val base = server.mobileApiBaseUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("服务地址无效")
        val builder = base.newBuilder()
        segments.forEach { builder.addPathSegment(it) }
        return Request.Builder().url(builder.build())
    }

    private fun authenticated(
        server: AiServiceAddress,
        accessToken: String,
        vararg segments: String,
    ): Request.Builder = url(server, *segments)
        .header("Authorization", "Bearer $accessToken")

    private suspend fun execute(request: Request): AiCallResult<AiHttpResponse> = try {
        AiCallResult.Success(transport.execute(request))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: SSLException) {
        // 证书校验失败与普通网络不可达区分；固定文案，不携带主机名、令牌等敏感内容。
        AiCallResult.Failure(AiFailure.Network("安全连接失败：无法验证服务器证书", error))
    } catch (error: IOException) {
        AiCallResult.Failure(AiFailure.Network("网络请求失败", error))
    }

    private fun <T> decodeBody(
        response: AiHttpResponse,
        expectedCode: Int,
        decode: (String) -> T,
    ): AiCallResult<T> = when {
        response.code != expectedCode -> errorResponse(response)
        response.body == null -> AiCallResult.Failure(AiFailure.InvalidResponse("响应为空", response.code))
        else -> try {
            AiCallResult.Success(decode(response.body))
        } catch (error: AiContractException) {
            AiCallResult.Failure(AiFailure.InvalidResponse(error.message ?: "响应解析失败", response.code))
        }
    }

    private fun expectNoContent(response: AiHttpResponse): AiCallResult<Unit> =
        if (response.code == EXPECTED_NO_CONTENT) {
            AiCallResult.Success(Unit)
        } else {
            errorResponse(response)
        }

    private fun errorResponse(response: AiHttpResponse): AiCallResult.Failure {
        val body = response.body
        if (!body.isNullOrEmpty()) {
            try {
                return AiCallResult.Failure(
                    AiFailure.Api(response.code, AiJsonCodec.decodeFailure(body)),
                )
            } catch (_: AiContractException) {
                // 错误体不符合 Failure 契约时保留 HTTP 状态返回，不伪造错误码。
            }
        }
        return AiCallResult.Failure(
            AiFailure.InvalidResponse("HTTP ${response.code} 错误响应无法解析", response.code),
        )
    }

    private fun jsonBody(body: String) = body.toByteArray(Charsets.UTF_8).toRequestBody(JSON_MEDIA_TYPE)

    private companion object {
        const val IDEMPOTENCY_KEY = "Idempotency-Key"
        const val EXPECTED_OK = 200
        const val EXPECTED_ACCEPTED = 202
        const val EXPECTED_NO_CONTENT = 204
        const val LOGIN_MAX_BYTES = 4096
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(null)
    }
}
