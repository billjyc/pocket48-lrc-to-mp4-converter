package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatedAiMobileApiTest {
    private val examples = AiTestFixtures.examples()

    @Test
    fun disabledGateBlocksEveryRemoteCallBeforeDelegate() = runTest {
        val delegate = CountingMobileApi()
        val api = GatedAiMobileApi(delegate, allowed = false)
        val server = AiTestFixtures.server
        val results = listOf(
            api.login(server, AiLoginRequest("demo", "example")),
            api.logout(server, "token"),
            api.capabilities(server, "token"),
            api.declareAudioUpload(server, "token", "key", examples.declare),
            api.completeAudioUpload(server, "token", "up_demo"),
            api.discardAudioUpload(server, "token", "up_demo"),
            api.createAnalysisJob(server, "token", "key", examples.create),
            api.jobStatus(server, "token", "job_demo"),
            api.jobResult(server, "token", "job_demo"),
            api.retryJob(server, "token", "job_demo", "key"),
            api.cancelJob(server, "token", "job_demo", "key"),
            api.reanalyzeHighlights(server, "token", "job_demo", "key", examples.reanalysis),
        )
        for (result in results) {
            val failure = (result as AiCallResult.Failure).failure
            assertEquals(AiFailure.CapabilityDisabled("ai_service_disabled"), failure)
        }
        assertEquals(0, delegate.calls)
    }

    @Test
    fun enabledGateDelegatesToRealImplementation() = runTest {
        val delegate = CountingMobileApi()
        val api = GatedAiMobileApi(delegate, allowed = true)
        val result = api.login(AiTestFixtures.server, AiLoginRequest("demo", "example"))
        assertTrue(result is AiCallResult.Failure)
        assertTrue((result as AiCallResult.Failure).failure is AiFailure.Network)
        assertEquals(1, delegate.calls)
    }

    @Test
    fun allowedHostLocksEveryCallToTheIntegrationHost() = runTest {
        val delegate = CountingMobileApi()
        val api = GatedAiMobileApi(delegate, allowed = true, allowedHost = "ai-int.example.com")
        val inside = requireNotNull(AiServiceAddress.parse("https://AI-INT.example.com"))
        val outside = requireNotNull(AiServiceAddress.parse("https://prod.example.com"))
        val lookalike = requireNotNull(AiServiceAddress.parse("https://ai-int.example.com.evil.test"))
        api.login(inside, AiLoginRequest("demo", "example"))
        assertEquals(1, delegate.calls)
        for (server in listOf(outside, lookalike)) {
            val results = listOf(
                api.login(server, AiLoginRequest("demo", "example")),
                api.capabilities(server, "token"),
                api.createAnalysisJob(server, "token", "key", examples.create),
                api.reanalyzeHighlights(server, "token", "job_demo", "key", examples.reanalysis),
            )
            for (result in results) {
                assertEquals(
                    AiFailure.CapabilityDisabled("ai_service_disabled"),
                    (result as AiCallResult.Failure).failure,
                )
            }
        }
        assertEquals(1, delegate.calls)
    }

    private class CountingMobileApi : AiMobileApi {
        var calls = 0

        private fun count(): AiCallResult.Failure {
            calls += 1
            return AiCallResult.Failure(AiFailure.Network("delegate-call"))
        }

        override suspend fun login(server: AiServiceAddress, request: AiLoginRequest): AiCallResult<AiAccessToken> = count()
        override suspend fun logout(server: AiServiceAddress, accessToken: String): AiCallResult<Unit> = count()
        override suspend fun capabilities(server: AiServiceAddress, accessToken: String): AiCallResult<AiCapabilities> = count()
        override suspend fun declareAudioUpload(
            server: AiServiceAddress,
            accessToken: String,
            idempotencyKey: String,
            declare: AiAudioDeclare,
        ): AiCallResult<AiUploadGrant> = count()
        override suspend fun completeAudioUpload(
            server: AiServiceAddress,
            accessToken: String,
            uploadId: String,
        ): AiCallResult<AiVerifiedUpload> = count()
        override suspend fun discardAudioUpload(
            server: AiServiceAddress,
            accessToken: String,
            uploadId: String,
        ): AiCallResult<Unit> = count()
        override suspend fun createAnalysisJob(
            server: AiServiceAddress,
            accessToken: String,
            idempotencyKey: String,
            request: AiCreateJobRequest,
        ): AiCallResult<AiJobStatus> = count()
        override suspend fun jobStatus(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
        ): AiCallResult<AiJobStatus> = count()
        override suspend fun jobResult(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
        ): AiCallResult<AiAnalysisResult> = count()
        override suspend fun lookupAnalysisByLive(
            server: AiServiceAddress,
            accessToken: String,
            liveId: String,
        ): AiCallResult<AiLiveLookup> = count()
        override suspend fun retryJob(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
            idempotencyKey: String,
        ): AiCallResult<AiJobStatus> = count()
        override suspend fun cancelJob(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
            idempotencyKey: String,
        ): AiCallResult<AiJobStatus> = count()
        override suspend fun reanalyzeHighlights(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
            idempotencyKey: String,
            request: AiReanalysisRequest,
        ): AiCallResult<AiJobStatus> = count()

        override suspend fun highlightReviews(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
        ): AiCallResult<AiCloudReviewSnapshot> = count()

        override suspend fun updateHighlightReview(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
            highlightId: String,
            idempotencyKey: String,
            request: AiCloudReviewUpdate,
        ): AiCallResult<AiCloudHighlightReview> = count()

        override suspend fun updateHighlightReviews(
            server: AiServiceAddress,
            accessToken: String,
            jobId: String,
            idempotencyKey: String,
            request: AiCloudReviewBatchUpdate,
        ): AiCallResult<AiCloudReviewSnapshot> = count()
    }
}
