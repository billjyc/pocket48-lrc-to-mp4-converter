package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpAiMobileApiTest {
    private val examples = AiTestFixtures.examples()
    private val rawExamples = JSONObject(AiTestFixtures.examplesJson())
    private val transport = RecordingTransport()
    private val api = HttpAiMobileApi(transport)
    private val server: AiServiceAddress = AiTestFixtures.server

    @Test
    fun captionsUseAuthenticatedCursorAndHalfOpenSourceTime() = runTest {
        transport.responder = { request ->
            assertEquals("GET", request.method)
            assertEquals("Bearer token", request.header("Authorization"))
            assertEquals("/api/mobile/v1/analysis-jobs/demo/captions", request.url.encodedPath)
            val first = request.url.queryParameter("after") == "-1"
            val start = if (first) 100 else 1100
            AiHttpResponse(
                200,
                """{"job_id":"demo","version":3,"next_after":${if (first) 127 else -1},"cues":[{"start_ms":$start,"end_ms":${start+1000},"text":"文字$start"}]}""",
            )
        }
        val track = api.captions(server, "token", "demo").requireSuccess()
        assertEquals(listOf("-1", "127"), transport.requests.map { it.url.queryParameter("after") })
        assertNull(track.at(99_999))
        assertEquals("文字100", track.at(100_000)?.text)
        assertEquals("文字100", track.at(1_099_999)?.text)
        assertEquals("文字1100", track.at(1_100_000)?.text)
        assertNull(track.at(2_100_000))
    }

    @Test
    fun captionsRejectOtherJobAndChangingVersions() = runTest {
        val cue = """{"start_ms":0,"end_ms":1000,"text":"你好"}"""
        transport.responder = {
            AiHttpResponse(200, """{"job_id":"other","version":1,"next_after":-1,"cues":[$cue]}""")
        }
        assertTrue(api.captions(server, "t", "demo").requireFailure() is AiFailure.InvalidResponse)
        transport.responder = { req ->
            val first = req.url.queryParameter("after") == "-1"
            val secondCue = """{"start_ms":1000,"end_ms":2000,"text":"再见"}"""
            AiHttpResponse(200, """{"job_id":"demo","version":${if (first) 1 else 2},"next_after":${if (first) 127 else -1},"cues":[${if (first) cue else secondCue}]}""")
        }
        assertTrue(api.captions(server, "t", "demo").requireFailure() is AiFailure.InvalidResponse)
    }

    @Test
    fun highlightReviewEndpointsUseExactPathsAuthAndIdempotency() = runTest {
        transport.responder = { request ->
            if (request.method == "GET") {
                AiHttpResponse(
                    200,
                    """{"schema_version":1,"job_id":"job_demo","result_version":2,"reviews":[{"highlight_id":"h1","status":"adopted","edited_start_ms":12000,"edited_end_ms":30000,"base_result_version":2,"result_version":2,"review_version":1,"updated_at_ms":99}]}""",
                )
            } else {
                AiHttpResponse(
                    200,
                    """{"highlight_id":"h1","status":"adopted","edited_start_ms":12000,"edited_end_ms":30000,"base_result_version":2,"result_version":2,"review_version":2,"updated_at_ms":100}""",
                )
            }
        }
        val snapshot = api.highlightReviews(server, "token-1", "job_demo").requireSuccess()
        assertEquals("job_demo", snapshot.jobId)
        assertEquals(2L, snapshot.resultVersion)
        assertEquals(12_000L, snapshot.reviews.single().edited?.startMs)
        val getRequest = transport.requests[0]
        assertEquals("GET", getRequest.method)
        assertEquals(
            "https://api.example.com/api/mobile/v1/analysis-jobs/job_demo/highlight-reviews",
            getRequest.url.toString(),
        )
        assertEquals("Bearer token-1", getRequest.header("Authorization"))
        assertNull(getRequest.body)

        val update = AiCloudReviewUpdate(
            expectedReviewVersion = 1,
            baseResultVersion = 2,
            status = AiReviewStatus.Adopted,
            edited = AiTimeRange(12_000, 30_000),
        )
        val updated = api.updateHighlightReview(
            server,
            "token-1",
            "job_demo",
            "h1",
            "review-key-1",
            update,
        ).requireSuccess()
        assertEquals(2L, updated.reviewVersion)
        assertEquals(30_000L, updated.edited?.endMs)
        val putRequest = transport.requests[1]
        assertEquals("PUT", putRequest.method)
        assertEquals(
            "https://api.example.com/api/mobile/v1/analysis-jobs/job_demo/highlight-reviews/h1",
            putRequest.url.toString(),
        )
        assertEquals("Bearer token-1", putRequest.header("Authorization"))
        assertEquals("review-key-1", putRequest.header("Idempotency-Key"))
        assertTrue(putRequest.header("Content-Type").orEmpty().startsWith("application/json"))
        assertEquals(AiJsonCodec.encodeHighlightReviewUpdate(update), putRequest.bodyText())

        val invalidKey = api.updateHighlightReview(
            server,
            "token-1",
            "job_demo",
            "h1",
            "bad key",
            update,
        )
        assertEquals(AiFailure.InvalidRequest("Idempotency-Key 非法"), invalidKey.requireFailure())
        assertEquals(2, transport.requests.size)

        transport.responder = {
            AiHttpResponse(
                409,
                """{"error":{"code":"review_conflict","message":"审核记录已在其他设备更新","retryable":false,"request_id":"req_9"}}""",
            )
        }
        val conflict = api.updateHighlightReview(
            server,
            "token-1",
            "job_demo",
            "h1",
            "review-key-2",
            update,
        ).requireFailure()
        assertTrue(conflict is AiFailure.Api && conflict.status == 409)
        assertEquals("review_conflict", (conflict as AiFailure.Api).error.code)
    }

    @Test
    fun batchHighlightReviewEndpointUsesExactPathAuthIdempotencyAndBody() = runTest {
        val request = AiCloudReviewBatchUpdate(
            baseResultVersion = 2,
            reviews = listOf(
                AiCloudReviewBatchItem(
                    highlightId = "h1",
                    expectedReviewVersion = 1,
                    status = AiReviewStatus.Adopted,
                    edited = AiTimeRange(1_500, 4_500),
                ),
                AiCloudReviewBatchItem(
                    highlightId = "h2",
                    expectedReviewVersion = 0,
                    status = AiReviewStatus.Rejected,
                    edited = null,
                ),
            ),
        )
        transport.responder = {
            AiHttpResponse(
                200,
                """{"schema_version":1,"job_id":"job_demo","result_version":2,"reviews":[{"highlight_id":"h1","status":"adopted","edited_start_ms":1500,"edited_end_ms":4500,"base_result_version":2,"result_version":2,"review_version":2,"updated_at_ms":100},{"highlight_id":"h2","status":"rejected","base_result_version":2,"result_version":2,"review_version":1,"updated_at_ms":100}]}""",
            )
        }
        val snapshot = api.updateHighlightReviews(
            server,
            "token-1",
            "job_demo",
            "batch-key-1",
            request,
        ).requireSuccess()
        assertEquals(2, snapshot.reviews.size)
        assertEquals(AiTimeRange(1_500, 4_500), snapshot.reviews[0].edited)
        assertEquals(AiReviewStatus.Rejected, snapshot.reviews[1].status)
        val putRequest = transport.requests.single()
        assertEquals("PUT", putRequest.method)
        assertEquals(
            "https://api.example.com/api/mobile/v1/analysis-jobs/job_demo/highlight-reviews",
            putRequest.url.toString(),
        )
        assertEquals("Bearer token-1", putRequest.header("Authorization"))
        assertEquals("batch-key-1", putRequest.header("Idempotency-Key"))
        assertTrue(putRequest.header("Content-Type").orEmpty().startsWith("application/json"))
        assertEquals(AiJsonCodec.encodeHighlightReviewBatchUpdate(request), putRequest.bodyText())

        val invalidKey = api.updateHighlightReviews(server, "token-1", "job_demo", "bad key", request)
        assertEquals(AiFailure.InvalidRequest("Idempotency-Key 非法"), invalidKey.requireFailure())
        val invalidBody = api.updateHighlightReviews(
            server,
            "token-1",
            "job_demo",
            "batch-key-2",
            request.copy(reviews = emptyList()),
        )
        assertTrue(invalidBody.requireFailure() is AiFailure.InvalidRequest)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun buildsLoginRequestWithExactJsonAndNoAuth() = runTest {
        transport.responder = { AiHttpResponse(200, """{"access_token":"t-1","token_type":"Bearer","expires_at_ms":1234}""") }
        val result = api.login(server, AiLoginRequest("demo", "example"))
        assertEquals("t-1", result.requireSuccess().accessToken)
        assertEquals(1234L, result.requireSuccess().expiresAtMs)

        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("https://api.example.com/api/mobile/v1/auth/login", request.url.toString())
        assertNull(request.header("Authorization"))
        assertNull(request.header("Idempotency-Key"))
        assertTrue(request.header("Content-Type").orEmpty().startsWith("application/json"))
        val body = request.bodyText()
        assertEquals(AiJsonCodec.encodeLogin(AiLoginRequest("demo", "example")), body)
        assertEquals(setOf("username", "password"), JSONObject(body).keys().asSequence().toSet())
        assertEquals("demo", JSONObject(body).getString("username"))
        assertEquals("example", JSONObject(body).getString("password"))
    }

    @Test
    fun lookupByLiveUsesAuthenticatedGetAndDecodesNotFound() = runTest {
        val liveId = "1341159893559480320"
        transport.responder = {
            AiHttpResponse(200, """{"schema_version":1,"live_id":"$liveId","status":"not_found"}""")
        }
        val lookup = api.lookupAnalysisByLive(server, "token-1", liveId).requireSuccess()
        assertEquals(liveId, lookup.liveId)
        assertEquals("not_found", lookup.status.wireValue)
        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://api.example.com/api/mobile/v1/analysis-jobs/by-live/$liveId", request.url.toString())
        assertEquals("Bearer token-1", request.header("Authorization"))
        assertNull(request.body)

        val invalid = api.lookupAnalysisByLive(server, "token-1", "bad.live")
        assertEquals(AiFailure.InvalidRequest("直播 ID 非法"), invalid.requireFailure())
        assertEquals(1, transport.requests.size)

        transport.responder = { AiHttpResponse(404, """{"detail":"Not Found"}""") }
        val oldServer = api.lookupAnalysisByLive(server, "token-1", liveId).requireFailure()
        assertTrue(oldServer is AiFailure.InvalidResponse && oldServer.httpStatus == 404)
    }

    @Test
    fun capabilitiesUsesBearerAndGetWithoutBody() = runTest {
        transport.responder = { AiHttpResponse(200, rawExamples.getJSONObject("Capabilities").toString()) }
        val caps = api.capabilities(server, "token-1").requireSuccess()
        assertTrue(caps.analysisEnabled)
        assertEquals(4, caps.features.size)
        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://api.example.com/api/mobile/v1/capabilities", request.url.toString())
        assertEquals("Bearer token-1", request.header("Authorization"))
        assertNull(request.body)
    }

    @Test
    fun declareUploadSendsIdempotencyHeaderAndExactDeclareBody() = runTest {
        transport.responder = { AiHttpResponse(200, rawExamples.getJSONObject("Grant").toString()) }
        val grant = api.declareAudioUpload(server, "token-1", "key-1", examples.declare).requireSuccess()
        assertEquals("up_demo", grant.uploadId)
        assertEquals("PUT", grant.method)
        val request = transport.requests.single()
        assertEquals("POST", request.method)
        assertEquals("https://api.example.com/api/mobile/v1/uploads/audio", request.url.toString())
        assertEquals("Bearer token-1", request.header("Authorization"))
        assertEquals("key-1", request.header("Idempotency-Key"))
        assertEquals(AiJsonCodec.encodeDeclare(examples.declare), request.bodyText())
        assertEquals(
            setOf("format", "mime", "codec", "sample_rate_hz", "channels", "size_bytes", "duration_ms", "audio_sha256", "content_md5"),
            JSONObject(request.bodyText()).keys().asSequence().toSet(),
        )

        val invalid = api.declareAudioUpload(server, "token-1", "bad key", examples.declare)
        assertEquals(AiFailure.InvalidRequest("Idempotency-Key 非法"), invalid.requireFailure())
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun createJobAndNoBodyEndpointsFollowContract() = runTest {
        transport.responder = { request ->
            when {
                request.url.encodedPath.endsWith("/analysis-jobs") ->
                    AiHttpResponse(202, rawExamples.getJSONObject("Status").toString())
                request.url.encodedPath.endsWith("/analysis-jobs/job_demo/retry") ->
                    AiHttpResponse(202, rawExamples.getJSONObject("StatusV2").toString())
                request.url.encodedPath.endsWith("/analysis-jobs/job_demo/cancel") ->
                    AiHttpResponse(202, rawExamples.getJSONObject("StatusV2").toString())
                request.url.encodedPath.endsWith("/analysis-jobs/job_demo/result") ->
                    AiHttpResponse(200, rawExamples.getJSONObject("ResultV2").toString())
                request.url.encodedPath.endsWith("/analysis-jobs/job_demo") ->
                    AiHttpResponse(200, rawExamples.getJSONObject("Status").toString())
                request.url.encodedPath.endsWith("/complete") ->
                    AiHttpResponse(200, rawExamples.getJSONObject("Verified").toString())
                request.url.encodedPath.endsWith("/auth/logout") ->
                    AiHttpResponse(204, "ignored body")
                request.url.encodedPath.endsWith("/uploads/audio/up_demo") ->
                    AiHttpResponse(204, null)
                else -> error("unexpected ${request.url}")
            }
        }

        val create = api.createAnalysisJob(server, "token-1", "key-create", examples.create).requireSuccess()
        assertEquals("job_demo", create.jobId)
        val createRequest = transport.requests[0]
        assertEquals("POST", createRequest.method)
        assertEquals("key-create", createRequest.header("Idempotency-Key"))
        assertEquals(AiJsonCodec.encodeCreateJob(examples.create), createRequest.bodyText())
        assertEquals(
            setOf("schema_version", "upload_id", "source", "audio", "danmaku", "options"),
            JSONObject(createRequest.bodyText()).keys().asSequence().toSet(),
        )

        assertEquals("job_demo", api.jobStatus(server, "token-1", "job_demo").requireSuccess().jobId)
        val statusRequest = transport.requests[1]
        assertEquals("GET", statusRequest.method)
        assertEquals("Bearer token-1", statusRequest.header("Authorization"))
        assertNull(statusRequest.body)

        assertEquals(2L, api.jobResult(server, "token-1", "job_demo").requireSuccess().resultVersion)
        val resultRequest = transport.requests[2]
        assertEquals("GET", resultRequest.method)
        assertEquals("https://api.example.com/api/mobile/v1/analysis-jobs/job_demo/result", resultRequest.url.toString())

        val retried = api.retryJob(server, "token-1", "job_demo", "key-retry").requireSuccess()
        assertEquals(12L, retried.revision)
        val retryRequest = transport.requests[3]
        assertEquals("POST", retryRequest.method)
        assertEquals("key-retry", retryRequest.header("Idempotency-Key"))
        assertEquals("", retryRequest.bodyText())
        assertEquals(0L, retryRequest.body?.contentLength())

        assertEquals(12L, api.cancelJob(server, "token-1", "job_demo", "key-cancel").requireSuccess().revision)
        assertEquals("key-cancel", transport.requests[4].header("Idempotency-Key"))
        assertEquals("", transport.requests[4].bodyText())

        assertEquals("verified", api.completeAudioUpload(server, "token-1", "up_demo").requireSuccess().status)
        val completeRequest = transport.requests[5]
        assertEquals("POST", completeRequest.method)
        assertEquals("https://api.example.com/api/mobile/v1/uploads/audio/up_demo/complete", completeRequest.url.toString())
        assertEquals("", completeRequest.bodyText())
        assertNull(completeRequest.header("Idempotency-Key"))

        assertTrue(api.discardAudioUpload(server, "token-1", "up_demo") is AiCallResult.Success)
        val discardRequest = transport.requests[6]
        assertEquals("DELETE", discardRequest.method)
        assertEquals("https://api.example.com/api/mobile/v1/uploads/audio/up_demo", discardRequest.url.toString())

        assertTrue(api.logout(server, "token-1") is AiCallResult.Success)
        val logoutRequest = transport.requests[7]
        assertEquals("POST", logoutRequest.method)
        assertEquals("https://api.example.com/api/mobile/v1/auth/logout", logoutRequest.url.toString())
        assertEquals("", logoutRequest.bodyText())
    }

    @Test
    fun reanalyzeAcceptsBoth200And202Status() = runTest {
        transport.responder = { AiHttpResponse(200, rawExamples.getJSONObject("StatusV2").toString()) }
        assertEquals(2L, api.reanalyzeHighlights(server, "token", "job_demo", "key-1", examples.reanalysis).requireSuccess().resultVersion)
        transport.responder = { AiHttpResponse(202, rawExamples.getJSONObject("StatusV2").toString()) }
        assertEquals(2L, api.reanalyzeHighlights(server, "token", "job_demo", "key-2", examples.reanalysis).requireSuccess().resultVersion)
        val request = transport.requests.first()
        assertEquals("POST", request.method)
        assertEquals("https://api.example.com/api/mobile/v1/analysis-jobs/job_demo/highlight-runs", request.url.toString())
        assertEquals("key-1", request.header("Idempotency-Key"))
        assertEquals(AiJsonCodec.encodeReanalysis(examples.reanalysis), request.bodyText())
    }

    @Test
    fun mapsErrorResponsesAndInvalidBodiesStrictly() = runTest {
        transport.responder = { AiHttpResponse(409, rawExamples.getJSONObject("Failure").toString()) }
        val conflict = api.retryJob(server, "token", "job_demo", "key-1").requireFailure() as AiFailure.Api
        assertEquals(409, conflict.status)
        assertEquals(AiErrorCodes.IdempotencyConflict, conflict.error.code)
        assertEquals("请求内容已改变", conflict.error.message)
        assertFalse(conflict.error.retryable)
        assertEquals("req_2", conflict.error.requestId)

        transport.responder = { AiHttpResponse(500, "not json") }
        val invalidError = api.capabilities(server, "token").requireFailure() as AiFailure.InvalidResponse
        assertEquals(500, invalidError.httpStatus)
        assertTrue(invalidError.message.contains("500"))

        transport.responder = { AiHttpResponse(200, "not json") }
        assertTrue(api.capabilities(server, "token").requireFailure() is AiFailure.InvalidResponse)

        transport.responder = { AiHttpResponse(201, rawExamples.getJSONObject("Status").toString()) }
        val unexpected = api.createAnalysisJob(server, "token", "key", examples.create).requireFailure()
        assertTrue(unexpected is AiFailure.InvalidResponse)

        transport.responder = { throw IOException("connection reset") }
        val network = api.jobStatus(server, "token", "job_demo").requireFailure() as AiFailure.Network
        assertEquals("网络请求失败", network.message)
        assertFalse(network.message.contains("token"))

        // Issue #48：TLS 证书校验失败与普通网络异常区分，且不泄露主机名/令牌。
        transport.responder = { throw SSLHandshakeException("Certificate verification failed for api.example.com") }
        val certificate = api.login(server, AiLoginRequest("demo", "example"))
            .requireFailure() as AiFailure.Network
        assertEquals("安全连接失败：无法验证服务器证书", certificate.message)
        assertFalse(certificate.message.contains("example.com"))
        assertFalse(certificate.message.contains("token"))

        transport.responder = { AiHttpResponse(200, """{"access_token":"t","token_type":"Bearer","expires_at_ms":1,"extra":1}""") }
        assertTrue(api.login(server, AiLoginRequest("demo", "example")).requireFailure() is AiFailure.InvalidResponse)
    }

    @Test
    fun serverAddressWithPrefixIsJoinedOnlyOnce() = runTest {
        val prefixed = requireNotNull(AiServiceAddress.parse("https://api.example.com/api/mobile/v1/"))
        transport.responder = { AiHttpResponse(200, rawExamples.getJSONObject("Capabilities").toString()) }
        api.capabilities(prefixed, "token").requireSuccess()
        assertEquals(
            "https://api.example.com/api/mobile/v1/capabilities",
            transport.requests.single().url.toString(),
        )
    }

    private fun Request.bodyText(): String {
        val body = body ?: return ""
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value

    private fun <T> AiCallResult<T>.requireFailure(): AiFailure = (this as AiCallResult.Failure).failure
}

private class RecordingTransport : AiHttpTransport {
    val requests = mutableListOf<Request>()
    var responder: (Request) -> AiHttpResponse = { error("responder not configured") }

    override suspend fun execute(request: Request): AiHttpResponse {
        requests += request
        return responder(request)
    }
}
