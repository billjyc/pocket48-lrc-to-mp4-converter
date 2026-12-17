package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpResponse
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiExtractedAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 使用真实 HttpAiMobileApi/HttpAiOssClient + 本地模拟传输层验证完整 AI-01-B 链路。 */
class AiAudioUploadHttpChainTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val rawExamples = JSONObject(AiTestFixtures.examplesJson())
    private val now = AiTestFixtures.BASE_TIME_MS
    private val server = AiTestFixtures.server

    @Test
    fun fullChainUsesRealHttpRequestBuildersParsingAndOssBytes() = runTest {
        val apiTransport = ScriptedTransport()
        val ossTransport = ScriptedTransport()
        val uploadedBodies = mutableListOf<ByteArray>()
        apiTransport.responder = { request ->
            when {
                request.url.encodedPath.endsWith("/auth/login") ->
                    AiHttpResponse(200, """{"access_token":"token-demo","token_type":"Bearer","expires_at_ms":${now + 86_400_000L}}""")
                request.url.encodedPath.endsWith("/capabilities") ->
                    AiHttpResponse(200, rawExamples.getJSONObject("Capabilities").toString())
                request.url.encodedPath.endsWith("/uploads/audio") -> {
                    val grant = JSONObject(rawExamples.getJSONObject("Grant").toString()).apply {
                        put("upload_id", "up_demo")
                        put("size_bytes", AUDIO_BYTES.size)
                        put("expires_at_ms", now + 60_000L)
                    }
                    AiHttpResponse(200, grant.toString())
                }
                request.url.encodedPath.endsWith("/uploads/audio/up_demo/complete") ->
                    AiHttpResponse(200, verificationJson("up_demo"))
                request.url.encodedPath.endsWith("/analysis-jobs") ->
                    AiHttpResponse(202, rawExamples.getJSONObject("Status").toString())
                request.url.encodedPath.endsWith("/auth/logout") -> AiHttpResponse(204, null)
                else -> error("unexpected API request: ${request.method} ${request.url}")
            }
        }
        ossTransport.responder = { request ->
            assertEquals("PUT", request.method)
            assertEquals("https://oss.example.invalid/mobile/v1/audio/20261212/demo", request.url.toString())
            assertEquals(null, request.header("Authorization"))
            assertEquals("audio/mp4", request.header("Content-Type"))
            assertEquals(AUDIO_BYTES.size.toString(), request.header("Content-Length"))
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            uploadedBodies += buffer.readByteArray()
            AiHttpResponse(200, null)
        }

        var keySeq = 1
        val repository = DefaultAiRepository(
            api = HttpAiMobileApi(apiTransport),
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = InMemoryAiOperationJournal(),
            clock = { now },
            keyGenerator = { "key-${keySeq++}" },
        )
        val asset = testAsset()
        val assets = object : VideoAssets {
            override suspend fun lease(id: String): VideoLease? =
                if (id == asset.id) VideoLease(asset) {} else null

            override suspend fun verify(id: String): VideoAsset? = if (id == asset.id) asset else null
            override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
                error("unused")

            override suspend fun reauthorize(
                id: String,
                uri: String,
                onProgress: (ImportVideoProgress) -> Unit,
            ): VideoAsset = error("unused")

            override suspend fun remove(id: String) = Unit
            override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset =
                error("unused")

            override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        }
        val extractor = object : AiAudioExtractor {
            override suspend fun extract(
                asset: VideoAsset,
                targetFile: File,
                onProgress: (AiAudioExtractionProgress) -> Unit,
            ): AiExtractedAudio {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(AUDIO_BYTES)
                onProgress(AiAudioExtractionProgress(AUDIO_BYTES.size.toLong(), AUDIO_BYTES.size.toLong()))
                return AiExtractedAudio(
                    outputPath = targetFile.absolutePath,
                    sampleRateHz = 44100,
                    channelCount = 2,
                    durationMs = 900_000L,
                    audioOffsetMs = 1000L,
                    outputBytes = AUDIO_BYTES.size.toLong(),
                    sampleCount = 1L,
                )
            }
        }
        val taskStore = InMemoryAiUploadTaskStore()
        val files = AiUploadFiles(File(tempFolder.newFolder(), "uploads"), Dispatchers.Unconfined)
        val coordinator = AiAudioUploadCoordinator(
            assets = assets,
            extractor = extractor,
            digester = MessageDigestAiAudioDigester(Dispatchers.Unconfined),
            repository = repository,
            ossClient = HttpAiOssClient(ossTransport),
            taskStore = taskStore,
            files = files,
            taskScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
            clock = { now },
            taskIdGenerator = { "task-chain" },
        )
        assertTrue(repository.login(server, "demo", "pw") is AiCallResult.Success)
        val started = coordinator.submit(
            AiAudioUploadRequest(
                assetId = asset.id,
                options = AiCreateOptions("zh", highlights = true),
            ),
        )
        assertTrue(started is AiUploadTaskStart.Started)
        testScheduler.advanceUntilIdle()
        assertEquals(
            AiUploadTaskState.Completed("task-chain", "job_demo"),
            coordinator.observe("task-chain").value,
        )

        val apiPaths = apiTransport.requests.map { "${it.method} ${it.url.encodedPath}" }
        assertEquals(
            listOf(
                "POST /api/mobile/v1/auth/login",
                "GET /api/mobile/v1/capabilities",
                "POST /api/mobile/v1/uploads/audio",
                "POST /api/mobile/v1/uploads/audio/up_demo/complete",
                "POST /api/mobile/v1/analysis-jobs",
            ),
            apiPaths,
        )
        assertFalse(apiPaths.any { it.contains("/analysis-jobs/job_demo") })
        val declareRequest = apiTransport.requests[2]
        val createRequest = apiTransport.requests[4]
        assertEquals("key-1", declareRequest.header("Idempotency-Key"))
        assertEquals("key-2", createRequest.header("Idempotency-Key"))
        assertEquals("Bearer token-demo", createRequest.header("Authorization"))
        assertEquals("", completeBody(apiTransport.requests[3]))
        val declareBody = JSONObject(requestBody(apiTransport.requests[2]))
        assertEquals("m4a", declareBody.getString("format"))
        assertEquals("audio/mp4", declareBody.getString("mime"))
        assertEquals("aac", declareBody.getString("codec"))
        assertEquals(44100, declareBody.getInt("sample_rate_hz"))
        assertEquals(2, declareBody.getInt("channels"))
        assertEquals(AUDIO_BYTES.size, declareBody.getInt("size_bytes"))
        assertEquals(900000, declareBody.getInt("duration_ms"))
        assertEquals(sha256Hex(AUDIO_BYTES), declareBody.getString("audio_sha256"))
        assertEquals(md5Base64(AUDIO_BYTES), declareBody.getString("content_md5"))
        val createBody = JSONObject(requestBody(createRequest))
        assertEquals(1, createBody.getInt("schema_version"))
        assertEquals("up_demo", createBody.getString("upload_id"))
        assertEquals("local_demo", createBody.getJSONObject("source").getString("source_id"))
        assertEquals("demo-fingerprint", createBody.getJSONObject("source").getString("source_fingerprint"))
        assertEquals(901000, createBody.getJSONObject("source").getInt("duration_ms"))
        assertEquals(1000, createBody.getJSONObject("audio").getInt("audio_offset_ms"))
        assertEquals(900000, createBody.getJSONObject("audio").getInt("duration_ms"))
        assertEquals("none", createBody.getJSONObject("danmaku").getString("mode"))
        assertTrue(createBody.getJSONObject("options").getBoolean("highlights"))
        assertTrue(createBody.has("options"))
        // OSS 发送的是完整音频文件原始字节，未经过业务 API。
        assertEquals(1, ossTransport.requests.size)
        assertArrayEquals(AUDIO_BYTES, uploadedBodies.single())
        assertFalse(ossTransport.requests.single().url.toString().contains("api/mobile/v1"))
        val chainRecord = (taskStore.load(
            com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope.of(server, "demo"),
            "task-chain",
        ) as AiUploadTaskLoadResult.Found).record
        assertEquals(AiUploadTaskPhase.Completed, chainRecord.phase)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun md5Base64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(bytes))

    private fun verificationJson(uploadId: String): String =
        JSONObject(rawExamples.getJSONObject("Verified").toString()).apply {
            put("upload_id", uploadId)
            put("size_bytes", AUDIO_BYTES.size)
            put("bind_until_ms", now + 120_000L)
        }.toString()

    private fun requestBody(request: Request): String {
        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun completeBody(request: Request): String {
        val body = request.body ?: return ""
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun testAsset() = VideoAsset(
        id = "local_demo",
        fingerprint = "demo-fingerprint",
        access = VideoAssetAccess.File("/tmp/not-modified-source.mp4"),
        metadata = VideoMetadata(
            displayName = "source.mp4",
            durationUs = 901_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = 1_000_000L,
            hdr = false,
            seekable = true,
            modifiedMs = 1L,
        ),
    )

    private class ScriptedTransport : AiHttpTransport {
        val requests = mutableListOf<Request>()
        var responder: (Request) -> AiHttpResponse = { error("transport not configured") }

        override suspend fun execute(request: Request): AiHttpResponse {
            requests += request
            return responder(request)
        }
    }

    private companion object {
        val AUDIO_BYTES = ByteArray(64) { index -> (index * 3 + 1).toByte() }
    }
}
