package com.pockt48.lrc_to_cc_video.data.ai

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.audio.MediaExtractorAudioExtractor
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssPutOutcome
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.OkHttpAiHttpTransport
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * RELEASE-05：Android 设备 ↔ 本地隔离后端真实跨进程（HTTPS + adb reverse + TLS 代理）端到端验收。
 *
 * 仅用于零付费隔离联调：
 * - 连接由宿主脚本启动的真实 FastAPI API 进程（独立 SQLite），Worker 为独立进程；
 * - 供应商为 Mock 传输层（真实 MobileAnalysis 协议/预算/校验逻辑，零外部网络与费用）；
 * - 测试使用专用测试证书做精确信任锚（证书 pinning），不全局关闭 TLS 校验，不修改生产网络安全策略。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Release05BackendE2eDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()

    private fun pinnedClient(ca: File): OkHttpClient {
        val certificate = ca.inputStream().use { input ->
            CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
        }
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("r05-test-cert", certificate)
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore) }
        val trustManager = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), null)
        }
        return OkHttpClient.Builder()
            .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { host, _ -> host == "127.0.0.1" || host == "localhost" }
            .build()
    }

    private fun <T> requireSuccess(result: AiCallResult<T>, label: String): T = when (result) {
        is AiCallResult.Success -> result.value
        is AiCallResult.Failure -> throw AssertionError("$label 失败：${result.failure}")
    }

    private fun videoAsset(path: String, hasAudio: Boolean): VideoAsset = VideoAsset(
        id = "r05-asset-${if (hasAudio) "audio" else "silent"}",
        fingerprint = "r05-fp-${if (hasAudio) "audio" else "silent"}",
        access = VideoAssetAccess.File(path),
        metadata = VideoMetadata(
            displayName = File(path).name,
            durationUs = 30_000_000L,
            rotationDegrees = 0,
            displayWidth = 640,
            displayHeight = 360,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = if (hasAudio) VideoMetadata.MIME_AUDIO_AAC else null,
            hasAudio = hasAudio,
            sizeBytes = File(path).length(),
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    @Test
    fun realBackendEndToEndOnDevice(): Unit = runBlocking {
        val baseUrl = args.getString("r05BaseUrl") ?: "https://127.0.0.1:18780"
        val server = requireNotNull(AiServiceAddress.parse(baseUrl)) { "服务地址非法" }
        val fixtureDir = File(
            requireNotNull(context.getExternalFilesDir(null)) { "缺少外部文件目录" },
            "r05",
        )
        val caFile = File(fixtureDir, args.getString("r05CaName") ?: "ca.pem")
        assertTrue("缺少测试证书：${caFile.absolutePath}", caFile.isFile)
        val sourcePath = File(fixtureDir, args.getString("r05SourceName") ?: "source.mp4").absolutePath
        assertTrue("缺少测试视频：$sourcePath", File(sourcePath).isFile)
        val noAudioPath = args.getString("r05NoAudioName")
            ?.let { File(fixtureDir, it).absolutePath }
            ?.takeIf { File(it).isFile }
        val user = args.getString("r05User") ?: "alice"
        val password = requireNotNull(args.getString("r05Password"))
        val userB = args.getString("r05UserB") ?: "bob"
        val passwordB = requireNotNull(args.getString("r05PasswordB"))

        val files = Ai02RepositoryFiles.create(
            File(context.cacheDir, "r05-e2e-${UUID.randomUUID()}"),
        )
        val api = HttpAiMobileApi(OkHttpAiHttpTransport(pinnedClient(caFile), Dispatchers.IO))
        val ossClient = HttpAiOssClient(OkHttpAiHttpTransport(pinnedClient(caFile), Dispatchers.IO))
        val repository = files.repository(api)
        val extractor = MediaExtractorAudioExtractor(context, Dispatchers.IO)
        val digester = MessageDigestAiAudioDigester(Dispatchers.IO)
        val evidence = JSONObject()

        // 1. 登录与能力门禁（真实 API /auth/login + /capabilities）
        val active = requireSuccess(repository.login(server, user, password), "登录")
        assertTrue(active.scope.account == user)
        val capabilities = requireSuccess(repository.refreshCapabilities(), "capabilities")
        assertTrue("上传应启用", capabilities.uploadEnabled)
        assertTrue("分析应启用", capabilities.analysisEnabled)
        assertTrue("高光应启用", capabilities.highlightsEnabled)
        evidence.put(
            "capabilities",
            JSONObject()
                .put("uploadEnabled", capabilities.uploadEnabled)
                .put("analysisEnabled", capabilities.analysisEnabled)
                .put("highlightsEnabled", capabilities.highlightsEnabled)
                .put("profiles", capabilities.profiles.size)
                .put("features", capabilities.features.joinToString(",")),
        )

        // 2. 真实音轨提取与摘要（生产 MediaExtractorAudioExtractor / Digester）
        val audioFile = File(files.root, "extracted.m4a")
        val extracted = extractor.extract(videoAsset(sourcePath, hasAudio = true), audioFile) {}
        assertEquals("m4a", extracted.format)
        assertTrue("采样率应在后端契约内：${extracted.sampleRateHz}", extracted.sampleRateHz in listOf(44100, 48000))
        assertTrue("声道数应在后端契约内：${extracted.channelCount}", extracted.channelCount in listOf(1, 2))
        assertTrue("时长应约 30s：${extracted.durationMs}", extracted.durationMs in 29_000L..31_000L)
        assertEquals(extracted.outputBytes, audioFile.length())
        val digests = digester.digest(audioFile)
        assertEquals(audioFile.length(), digests.sizeBytes)
        evidence.put(
            "audio",
            JSONObject()
                .put("format", extracted.format)
                .put("sampleRateHz", extracted.sampleRateHz)
                .put("channels", extracted.channelCount)
                .put("durationMs", extracted.durationMs)
                .put("bytes", digests.sizeBytes)
                .put("sha256", digests.sha256),
        )

        // 3. 无音轨输入给出明确错误
        if (!noAudioPath.isNullOrBlank()) {
            val silentFile = File(files.root, "silent.m4a")
            val failure = runCatching {
                extractor.extract(videoAsset(noAudioPath, hasAudio = false), silentFile) {}
            }.exceptionOrNull()
            assertTrue("应为无音轨明确的提取异常：$failure", failure is AiAudioExtractionException)
            assertEquals(AiAudioExtractionErrorCode.NoAudioTrack, (failure as AiAudioExtractionException).code)
            assertTrue("失败后不应留下输出文件", !silentFile.exists())
            evidence.put("noAudioError", failure.code.wireCode)
        }

        // 4. 真实上传授权 → OSS 直传（HTTPS）→ complete 核验；同 operationId 重放复用同一上传
        val declare = AiAudioDeclare(
            format = "m4a",
            mime = "audio/mp4",
            codec = "aac",
            sampleRateHz = extracted.sampleRateHz,
            channels = extracted.channelCount,
            sizeBytes = digests.sizeBytes,
            durationMs = extracted.durationMs,
            audioSha256 = digests.sha256,
            contentMd5 = digests.contentMd5,
        )
        val uploadOp = "r05-upload-${UUID.randomUUID()}"
        val grant = requireSuccess(repository.declareAudioUpload(uploadOp, declare), "上传声明")
        val putOutcome = ossClient.put(grant, audioFile)
        assertEquals("OSS 上传失败：$putOutcome", AiOssPutOutcome.Uploaded, putOutcome)
        val verified = requireSuccess(repository.completeAudioUpload(grant.uploadId), "上传核验")
        assertEquals("verified", verified.status)
        assertEquals(digests.sizeBytes, verified.sizeBytes)
        // 已核验后同 operationId 重放声明：服务端安全拒绝且不产生新上传（已核验不得重复声明）
        val replayFailure = repository.declareAudioUpload(uploadOp, declare)
        assertTrue("已核验重放应被安全拒绝：$replayFailure", replayFailure is AiCallResult.Failure)
        val replayApi = (replayFailure as AiCallResult.Failure).failure
        assertTrue("应为 API 错误：$replayApi", replayApi is com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.Api)
        val replayError = (replayApi as com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.Api).error
        assertEquals(409, replayApi.status)
        assertEquals("already_verified", replayError.code)
        evidence.put(
            "upload",
            JSONObject()
                .put("uploadId", grant.uploadId)
                .put("verifiedStatus", verified.status)
                .put("replayRejectedCode", replayError.code)
                .put("replayRejectedNoDuplicate", true),
        )

        // 5. 创建真实分析任务（幂等键由 Repository 管理）；重复提交返回同一 jobId
        val durationMs = extracted.durationMs
        val request = AiCreateJobRequest(
            schemaVersion = 1,
            uploadId = grant.uploadId,
            source = AiSource("local_r05_device", "fp-r05-device", durationMs),
            audio = AiAudio(digests.sha256, durationMs, 0L, "m4a"),
            danmaku = AiDanmaku.Inline(
                offsetMs = 0L,
                items = listOf(
                    AiDanmakuItem("d1", 2500L, "观众甲", "主播好"),
                    AiDanmakuItem("d2", 14000L, "观众乙", "求回答"),
                ),
            ),
            options = AiCreateOptions(language = "zh", highlights = true),
        )
        val createOp = "r05-create-${UUID.randomUUID()}"
        val created = requireSuccess(repository.createJob(createOp, request), "创建分析任务")
        val jobId = created.jobId
        val createReplay = requireSuccess(repository.createJob(createOp, request), "创建重放")
        assertEquals(jobId, createReplay.jobId)

        // 6. 轮询真实 Worker 处理结果并合并到本地快照（真实同步/落盘）
        var snapshot: AiJobSnapshot? = null
        val deadline = SystemClock.uptimeMillis() + 90_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val synced = repository.syncJob(jobId)
            if (synced is AiCallResult.Success) {
                snapshot = synced.value
                if (snapshot.status.status.isTerminal) break
            }
            delay(400)
        }
        assertNotNull("任务未在超时内进入终态", snapshot)
        snapshot = requireNotNull(snapshot)
        assertEquals(AiJobState.Completed, snapshot.status.status)
        val result = requireNotNull(snapshot.result) { "完成任务缺少分析结果" }
        assertTrue("摘要不得为空", result.summary.overview.isNotBlank())
        assertTrue("章节不得为空", result.summary.chapters.isNotEmpty())
        assertTrue("高光不得为空", result.highlights.isNotEmpty())
        val highlight = result.highlights.first()
        assertTrue("高光时间范围应有效", highlight.startMs in 0L until highlight.endMs && highlight.endMs <= result.durationMs)
        assertTrue("高光应带证据分段", highlight.evidenceSegmentIds.isNotEmpty())
        evidence.put(
            "analysis",
            JSONObject()
                .put("jobId", jobId)
                .put("status", snapshot.status.status.wireValue)
                .put("resultVersion", result.resultVersion)
                .put("overview", result.summary.overview)
                .put("chapters", result.summary.chapters.size)
                .put("highlights", result.highlights.size)
                .put("firstHighlightStartMs", highlight.startMs)
                .put("firstHighlightEndMs", highlight.endMs)
                .put("firstHighlightCategory", highlight.category)
                .put("evidenceSegmentIds", highlight.evidenceSegmentIds.joinToString(",")),
        )

        // 7. 重建 Repository（模拟重开应用）：会话与结果从持久化存储恢复，不产生新分析
        delay(500)
        val reopened = files.repository(api)
        reopened.restoreSession()
        assertTrue("重建后应恢复登录会话", reopened.session.value is AiSessionState.Active)
        val reopenedCaps = requireNotNull(reopened.capabilities.value.capabilities) { "恢复后应刷新能力" }
        assertTrue(reopenedCaps.analysisEnabled)
        val cached = requireNotNull(reopened.jobSnapshot(jobId)) { "应恢复本地结果快照" }
        assertEquals(result.resultVersion, cached.result?.resultVersion)
        assertEquals(AiJobState.Completed, cached.status.status)

        // 8. 账号隔离：切换到另一账号看不到原账号任务与结果；切回后恢复
        reopened.logout()
        requireSuccess(reopened.login(server, userB, passwordB), "账号 B 登录")
        val foreign = reopened.syncJob(jobId)
        assertTrue("账号 B 不应能同步账号 A 的任务：$foreign", foreign is AiCallResult.Failure)
        assertNull("账号 B 不应看到账号 A 的本地快照", reopened.jobSnapshot(jobId))
        reopened.logout()
        requireSuccess(reopened.login(server, user, password), "账号 A 重新登录")
        val restored = requireNotNull(reopened.jobSnapshot(jobId)) { "切回账号后应恢复本账号结果" }
        assertEquals(result.resultVersion, restored.result?.resultVersion)
        evidence.put("accountIsolation", true)
        evidence.put("reopenedWithoutReanalysis", true)

        val output = File(context.getExternalFilesDir(null), "r05-device-evidence.json")
        output.writeText(evidence.toString(2), Charsets.UTF_8)
        Log.i("R05_E2E", "RELEASE05_DEVICE_E2E_OK " + evidence.toString())
    }
}
