package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiRemoteIsolationTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()

    @Test
    fun ossPutUsesGrantHeadersExactBytesAndNoBusinessAuthorization() = runTest {
        val file = tempFolder.newFile("audio.m4a").apply { writeBytes("audio-bytes".toByteArray()) }
        val grant = examples.grant.copy(sizeBytes = file.length())
        val transport = OssRecordingTransport(AiHttpResponse(200, null))
        val progress = mutableListOf<Long>()
        val outcome = HttpAiOssClient(transport).put(grant, file) { progress += it }

        assertEquals(AiOssPutOutcome.Uploaded, outcome)
        val request = transport.requests.single()
        assertEquals("PUT", request.method)
        assertEquals(grant.url, request.url.toString())
        assertNull(request.header("Authorization"))
        assertEquals(grant.headers["Content-Type"], request.header("Content-Type"))
        assertEquals(grant.headers["Content-MD5"], request.header("Content-MD5"))
        assertEquals(grant.headers["x-oss-forbid-overwrite"], request.header("x-oss-forbid-overwrite"))
        assertEquals(grant.headers["x-oss-meta-upload-id"], request.header("x-oss-meta-upload-id"))
        assertEquals(grant.headers["x-oss-meta-sha256"], request.header("x-oss-meta-sha256"))
        assertEquals(file.length().toString(), request.header("Content-Length"))
        val buffer = Buffer()
        request.body?.writeTo(buffer)
        assertEquals("audio-bytes", buffer.readUtf8())
        assertEquals(listOf(file.length()), progress)
    }

    @Test
    fun ossOutcomesAreExplicitForConflictRedirectServerErrorAndNetwork() = runTest {
        val file = tempFolder.newFile("audio.m4a").apply { writeBytes(ByteArray(4) { 1 }) }
        val grant = examples.grant.copy(sizeBytes = file.length())

        assertEquals(AiOssPutOutcome.ObjectExists, HttpAiOssClient(OssRecordingTransport(AiHttpResponse(409, null))).put(grant, file))
        val redirect = HttpAiOssClient(OssRecordingTransport(AiHttpResponse(302, null))).put(grant, file) as AiOssPutOutcome.Failed
        assertEquals(302, redirect.httpStatus)
        assertFalse(redirect.retryable)
        val serverError = HttpAiOssClient(OssRecordingTransport(AiHttpResponse(503, null))).put(grant, file) as AiOssPutOutcome.Failed
        assertEquals(503, serverError.httpStatus)
        assertTrue(serverError.retryable)
        val network = HttpAiOssClient(OssRecordingTransport(error = IOException("reset"))).put(grant, file) as AiOssPutOutcome.Failed
        assertNull(network.httpStatus)
        assertTrue(network.retryable)
    }

    @Test
    fun ossRejectsInvalidGrantsAndSizeMismatchBeforeSending() = runTest {
        val file = tempFolder.newFile("audio.m4a").apply { writeBytes(ByteArray(8)) }
        val matching = examples.grant.copy(sizeBytes = file.length())
        val transport = OssRecordingTransport(AiHttpResponse(200, null))
        val client = HttpAiOssClient(transport)

        val wrongSize = matching.copy(sizeBytes = file.length() + 1)
        assertTrue((client.put(wrongSize, file) as AiOssPutOutcome.Failed).retryable.not())

        val httpUrl = matching.copy(url = "http://oss.example.invalid/key")
        assertFalse((client.put(httpUrl, file) as AiOssPutOutcome.Failed).retryable)

        val wrongMethod = matching.copy(method = "POST")
        assertFalse((client.put(wrongMethod, file) as AiOssPutOutcome.Failed).retryable)

        val withBusinessAuth = matching.copy(headers = matching.headers + ("Authorization" to "Bearer secret"))
        assertFalse((client.put(withBusinessAuth, file) as AiOssPutOutcome.Failed).retryable)

        val missing = File(tempFolder.root, "missing.m4a")
        assertFalse((client.put(matching, missing) as AiOssPutOutcome.Failed).retryable)

        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun businessAndOssClientsAreIndependentWithoutRedirects() {
        val business = AiHttpClients.business()
        val oss = AiHttpClients.oss()
        assertNotSame(business, oss)
        assertFalse(business.followRedirects)
        assertFalse(business.followSslRedirects)
        assertFalse(oss.followRedirects)
        assertFalse(oss.followSslRedirects)
        assertFalse(business.retryOnConnectionFailure)
        assertFalse(oss.retryOnConnectionFailure)
        assertEquals(30_000, business.callTimeoutMillis)
        assertEquals(0, oss.callTimeoutMillis)
        assertTrue(business.interceptors.isEmpty())
        assertTrue(oss.interceptors.isEmpty())
    }

    @Test
    fun grantRequiresHttpsUrlAndPutMethod() = runTest {
        val file = tempFolder.newFile("g.m4a")
        val client = HttpAiOssClient(OssRecordingTransport(AiHttpResponse(200, null)))
        val badUrl: AiUploadGrant = examples.grant.copy(url = "http://example.com/x")
        assertTrue(client.put(badUrl, file) is AiOssPutOutcome.Failed)
    }

    private class OssRecordingTransport(
        private val response: AiHttpResponse = AiHttpResponse(200, null),
        private val error: IOException? = null,
    ) : AiHttpTransport {
        val requests = mutableListOf<Request>()

        override suspend fun execute(request: Request): AiHttpResponse {
            requests += request
            error?.let { throw it }
            return response
        }
    }
}
