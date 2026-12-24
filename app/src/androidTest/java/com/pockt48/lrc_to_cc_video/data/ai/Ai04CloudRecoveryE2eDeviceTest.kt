package com.pockt48.lrc_to_cc_video.data.ai

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.audio.MediaExtractorAudioExtractor
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssPutOutcome
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.OkHttpAiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-04 真机 ↔ 本地隔离后端跨安装恢复 E2E。
 *
 * 使用生产 Android 存储路径 [android.content.Context.getNoBackupFilesDir]/ai、
 * 生产 DefaultAiRepository/HttpAiMobileApi/HttpAiOssClient/音频提取与摘要、真实本地
 * FastAPI API + 独立 SQLite + 独立 Worker，供应商为 MockTransport（零外部网络/零费用）。
 *
 * 宿主脚本通过 `adb uninstall` 与重新安装 APK 真实清除应用数据，再用 `ai04Phase` 分段驱动。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai04CloudRecoveryE2eDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()

    private val root: File
        get() = File(context.noBackupFilesDir, "ai")
    private val evidenceDir: File
        get() = File(context.getExternalFilesDir(null), "ai04-evidence").apply { mkdirs() }
    private val fixtureDir: File
        get() = File(context.getExternalFilesDir(null), "ai04-fixture")

    private fun arg(name: String): String? = args.getString(name)?.takeIf { it.isNotBlank() }

    private fun requireArg(name: String): String =
        requireNotNull(arg(name)) { "缺少 instrumentation 参数：$name" }

    private fun phase(expected: String) {
        Assume.assumeTrue("仅在 ai04Phase=$expected 时执行", arg("ai04Phase") == expected)
    }

    private fun pinnedClient(callTimeoutMs: Long = 20_000L): OkHttpClient {
        val ca = File(fixtureDir, arg("ai04CaName") ?: "ca.pem")
        assertTrue("缺少测试证书：${ca.absolutePath}", ca.isFile)
        val certificate = ca.inputStream().use { input ->
            CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
        }
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("ai04-test-cert", certificate)
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore) }
        val trustManager = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), null)
        }
        return OkHttpClient.Builder()
            .callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            .connectTimeout(minOf(callTimeoutMs, 5_000L), TimeUnit.MILLISECONDS)
            .readTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { host, _ -> host == "127.0.0.1" || host == "localhost" }
            .build()
    }

    private fun api(client: OkHttpClient = pinnedClient()): HttpAiMobileApi =
        HttpAiMobileApi(OkHttpAiHttpTransport(client, Dispatchers.IO))

    private fun repository(
        api: HttpAiMobileApi,
        clock: () -> Long = System::currentTimeMillis,
        dirName: String? = null,
    ): DefaultAiRepository {
        val base = dirName?.let { File(root, it) } ?: root
        return DefaultAiRepository(
            api = api,
            credentials = AiCredentialFileStore(File(base, "credentials.bin"), DeviceTestCipher, Dispatchers.IO),
            snapshots = FileAiSnapshotStore(File(base, "snapshots"), Dispatchers.IO),
            journal = FileAiOperationJournal(File(base, "operations"), Dispatchers.IO),
            clock = clock,
        )
    }

    private fun reviewStore(): FileAiHighlightReviewStore =
        FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)

    private fun bindingStore(): FileAiProjectBindingStore =
        FileAiProjectBindingStore(File(root, "project-bindings"), Dispatchers.IO)

    private fun server(): AiServiceAddress =
        requireNotNull(AiServiceAddress.parse(arg("ai04BaseUrl") ?: "https://127.0.0.1:18780"))

    private fun <T> AiCallResult<T>.requireSuccess(label: String): T = when (this) {
        is AiCallResult.Success -> value
        is AiCallResult.Failure -> throw AssertionError("$label 失败：$failure")
    }

    private suspend fun login(repo: DefaultAiRepository, user: String, password: String) {
        repo.restoreSession()
        val existing = repo.session.value as? com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active
        if (existing == null || existing.scope.account != user || existing.scope.server != server()) {
            repo.logout()
            repo.login(server(), user, password).requireSuccess("登录 $user")
        }
        val capabilities = repo.refreshCapabilities().requireSuccess("capabilities $user")
        assertTrue("上传应启用", capabilities.uploadEnabled)
        assertTrue("分析应启用", capabilities.analysisEnabled)
        assertTrue("高光应启用", capabilities.highlightsEnabled)
    }

    private fun videoAsset(path: String): VideoAsset = VideoAsset(
        id = "ai04-device-asset",
        fingerprint = "ai04-device-fp",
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
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = File(path).length(),
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private suspend fun uploadAndCreate(
        api: HttpAiMobileApi,
        repo: DefaultAiRepository,
        liveId: String,
    ): Pair<String, String> {
        val sourcePath = File(fixtureDir, arg("ai04SourceName") ?: "source.mp4").absolutePath
        assertTrue("缺少测试视频：$sourcePath", File(sourcePath).isFile)
        val extractor = MediaExtractorAudioExtractor(context, Dispatchers.IO)
        val digester = MessageDigestAiAudioDigester(Dispatchers.IO)
        val audioDir = File(root, "e2e-audio").apply { mkdirs() }
        val audioFile = File(audioDir, "extracted.m4a")
        val extracted = extractor.extract(videoAsset(sourcePath), audioFile) {}
        val digests = digester.digest(audioFile)
        assertEquals(audioFile.length(), digests.sizeBytes)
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
        val grant = repo.declareAudioUpload("ai04-upload-${UUID.randomUUID()}", declare)
            .requireSuccess("上传声明")
        val oss = HttpAiOssClient(OkHttpAiHttpTransport(pinnedClient(), Dispatchers.IO))
        assertEquals(AiOssPutOutcome.Uploaded, oss.put(grant, audioFile) {})
        val verified = repo.completeAudioUpload(grant.uploadId).requireSuccess("上传核验")
        assertEquals("verified", verified.status)
        val request = AiCreateJobRequest(
            schemaVersion = 1,
            uploadId = grant.uploadId,
            source = AiSource(
                sourceId = "ai04-local-source",
                sourceFingerprint = "ai04-local-fp",
                durationMs = extracted.durationMs,
                liveId = liveId,
            ),
            audio = AiAudio(digests.sha256, extracted.durationMs, 0L, "m4a"),
            danmaku = AiDanmaku.Inline(
                offsetMs = 0L,
                items = listOf(
                    AiDanmakuItem("d1", 2500L, "观众甲", "主播好"),
                    AiDanmakuItem("d2", 14000L, "观众乙", "求回答"),
                ),
            ),
            options = AiCreateOptions(language = "zh", highlights = true),
        )
        val created = repo.createJob("ai04-create-${UUID.randomUUID()}", request)
            .requireSuccess("创建分析任务")
        return created.jobId to grant.uploadId
    }

    private suspend fun waitTerminal(
        repo: DefaultAiRepository,
        jobId: String,
        timeoutMs: Long = 90_000L,
    ): AiJobSnapshot {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last: AiJobSnapshot? = null
        while (SystemClock.uptimeMillis() < deadline) {
            val synced = repo.syncJob(jobId)
            if (synced is AiCallResult.Success) {
                last = synced.value
                if (last.status.status.isTerminal) return last
            }
            delay(350)
        }
        throw AssertionError("任务未在超时内进入终态：$jobId, last=${last?.status?.status}")
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun canonical(value: Any?): String = when (value) {
        null -> "null"
        is JSONObject -> {
            val keys = value.keys().asSequence().toList().sorted()
            "{" + keys.joinToString(",") { JSONObject.quote(it) + ":" + canonical(value.opt(it)) } + "}"
        }
        is JSONArray -> "[" + (0 until value.length()).joinToString(",") { canonical(value.opt(it)) } + "]"
        is String -> JSONObject.quote(value)
        is Number, is Boolean -> value.toString()
        else -> JSONObject.quote(value.toString())
    }

    private fun resultHashes(snapshot: AiJobSnapshot): Triple<String, String, String> {
        val result = requireNotNull(snapshot.result) { "完成任务缺少结果" }
        val encoded = JSONObject(AiJsonCodec.encodeResult(result))
        return Triple(
            canonical(encoded),
            canonical(encoded.opt("summary")),
            canonical(encoded.opt("highlights")),
        ).let { (full, summary, highlights) ->
            Triple(sha256(full), sha256(summary), sha256(highlights))
        }
    }

    private fun evidence(name: String): JSONObject = JSONObject().apply {
        put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        put("sdk", android.os.Build.VERSION.SDK_INT)
        put("phase", arg("ai04Phase"))
    }

    private fun writeEvidence(name: String, data: JSONObject) {
        File(evidenceDir, name).writeText(data.toString(2), Charsets.UTF_8)
    }

    @Test
    fun phase1FirstAnalysisAndLocalReviewSaves(): Unit = runBlocking {
        phase("phase1")
        root.deleteRecursively()
        val liveId = requireArg("ai04LiveId")
        val user = arg("ai04User") ?: "alice"
        val password = requireArg("ai04Password")
        val api = api()
        val repo = repository(api)
        login(repo, user, password)
        val scope = requireNotNull(repo.session.value.scopeOrNull) { "缺少会话作用域" }
        val (jobId, uploadId) = uploadAndCreate(api, repo, liveId)
        val snapshot = waitTerminal(repo, jobId)
        assertEquals(AiJobState.Completed, snapshot.status.status)
        val result = requireNotNull(snapshot.result) { "完成任务缺少结果" }
        assertTrue(result.summary.overview.isNotBlank())
        assertTrue("应至少生成两条高光供人工审核", result.highlights.size >= 2)
        val highlight = result.highlights.firstOrNull { it.startMs == 1_000L && it.endMs == 5_000L }
            ?: result.highlights.first()
        val rejectedHighlight = result.highlights.first { it.id != highlight.id }
        val editedStart = 1_500L
        val editedEnd = 4_500L
        assertTrue(
            "测试高光范围不足以调整：${highlight.startMs}-${highlight.endMs}",
            highlight.startMs <= editedStart && editedEnd <= highlight.endMs,
        )
        val batchSaved = repo.updateHighlightReviews(
            jobId = jobId,
            requestId = "ai04-review-batch-${UUID.randomUUID()}",
            request = AiCloudReviewBatchUpdate(
                baseResultVersion = result.resultVersion,
                reviews = listOf(
                    AiCloudReviewBatchItem(
                        highlightId = highlight.id,
                        expectedReviewVersion = 0,
                        status = AiReviewStatus.Adopted,
                        edited = AiTimeRange(editedStart, editedEnd),
                    ),
                    AiCloudReviewBatchItem(
                        highlightId = rejectedHighlight.id,
                        expectedReviewVersion = 0,
                        status = AiReviewStatus.Rejected,
                        edited = null,
                    ),
                ),
            ),
        ).requireSuccess("批量保存云端审核")
        assertEquals(result.resultVersion, batchSaved.resultVersion)
        assertEquals(2, batchSaved.reviews.size)
        val cloudRecord = batchSaved.reviews.firstOrNull { it.highlightId == highlight.id }
        assertNotNull("云端应持久化已接受审核记录", cloudRecord)
        assertEquals(AiTimeRange(editedStart, editedEnd), cloudRecord!!.edited)
        assertEquals(AiReviewStatus.Adopted, cloudRecord.status)
        assertEquals(1L, cloudRecord.reviewVersion)
        val cloudRejected = batchSaved.reviews.firstOrNull { it.highlightId == rejectedHighlight.id }
        assertNotNull("云端应持久化已拒绝审核记录", cloudRejected)
        assertEquals(AiReviewStatus.Rejected, cloudRejected!!.status)
        assertNull(cloudRejected.edited)
        assertEquals(1L, cloudRejected.reviewVersion)

        val localReviews = listOf(
            AiHighlightReview(
                highlightId = highlight.id,
                original = AiTimeRange(highlight.startMs, highlight.endMs),
                edited = AiTimeRange(editedStart, editedEnd),
                status = AiReviewStatus.Adopted,
                sourceResultVersion = result.resultVersion,
                updatedAtMs = System.currentTimeMillis(),
                reviewVersion = cloudRecord.reviewVersion,
                baseResultVersion = result.resultVersion,
            ),
            AiHighlightReview(
                highlightId = rejectedHighlight.id,
                original = AiTimeRange(rejectedHighlight.startMs, rejectedHighlight.endMs),
                edited = null,
                status = AiReviewStatus.Rejected,
                sourceResultVersion = result.resultVersion,
                updatedAtMs = System.currentTimeMillis(),
                reviewVersion = cloudRejected.reviewVersion,
                baseResultVersion = result.resultVersion,
            ),
        )
        reviewStore().save(scope, jobId, AiSourceIdentity.from(result), localReviews)
        val loaded = reviewStore().load(scope, jobId)
        assertTrue(loaded is AiHighlightReviewLoad.Found)
        val loadedReviews = (loaded as AiHighlightReviewLoad.Found).reviews
        assertEquals(2, loadedReviews.size)
        assertEquals(
            AiTimeRange(editedStart, editedEnd),
            loadedReviews.first { it.highlightId == highlight.id }.edited,
        )
        assertEquals(
            AiReviewStatus.Rejected,
            loadedReviews.first { it.highlightId == rejectedHighlight.id }.status,
        )
        val cloudLoaded = repo.highlightReviews(jobId).requireSuccess("读取云端审核")
        assertEquals(result.resultVersion, cloudLoaded.resultVersion)
        assertEquals(2, cloudLoaded.reviews.size)
        val reloaded = requireNotNull(cloudLoaded.reviews.firstOrNull { it.highlightId == highlight.id })
        assertEquals(AiTimeRange(editedStart, editedEnd), reloaded.edited)
        assertEquals(AiReviewStatus.Adopted, reloaded.status)
        val reloadedRejected = requireNotNull(cloudLoaded.reviews.firstOrNull { it.highlightId == rejectedHighlight.id })
        assertEquals(AiReviewStatus.Rejected, reloadedRejected.status)
        assertNull(reloadedRejected.edited)
        bindingStore().save(
            scope,
            AiProjectBinding(
                operationId = "cloud:$liveId",
                projectId = "project-ai04",
                assetId = "ai04-device-asset",
                fingerprint = "ai04-device-fp",
                jobId = jobId,
                resultVersion = result.resultVersion,
                reviewRef = jobId,
                liveId = liveId,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        val (resultHash, summaryHash, highlightsHash) = resultHashes(snapshot)
        val data = evidence("phase1-evidence.json").apply {
            put("account", user)
            put("liveId", liveId)
            put("jobId", jobId)
            put("resultVersion", result.resultVersion)
            put("summaryHash", summaryHash)
            put("highlightsHash", highlightsHash)
            put("resultHash", resultHash)
            put("highlightId", highlight.id)
            put("originalStartMs", highlight.startMs)
            put("originalEndMs", highlight.endMs)
            put("editedStartMs", editedStart)
            put("editedEndMs", editedEnd)
            put("rejectedHighlightId", rejectedHighlight.id)
            put("rejectedOriginalStartMs", rejectedHighlight.startMs)
            put("rejectedOriginalEndMs", rejectedHighlight.endMs)
            put("rejectedStatus", cloudRejected.status.wire)
            put("rejectedCloudReviewVersion", cloudRejected.reviewVersion)
            put("rejectedEditedAbsent", cloudRejected.edited == null)
            put("reviewPersistedLocally", true)
            put("cloudReviewPersisted", true)
            put("reviewsPersistedLocally", loadedReviews.size)
            put("cloudReviewsPersisted", cloudLoaded.reviews.size)
            put("cloudReviewVersion", cloudRecord.reviewVersion)
            put("cloudReviewBaseVersion", cloudRecord.baseResultVersion)
            put("cloudReviewResultVersion", cloudLoaded.resultVersion)
            put("uploadId", uploadId)
            put("summaryOverview", result.summary.overview)
            put("chapters", result.summary.chapters.size)
            put("highlights", result.highlights.size)
        }
        writeEvidence("phase1-evidence.json", data)
        writeEvidence("result-v${result.resultVersion}.json", JSONObject(AiJsonCodec.encodeResult(result)))
        println("AI04_PHASE1_OK " + data.toString())
    }

    @Test
    fun phase2RecoveryAfterFullUninstallReinstall(): Unit = runBlocking {
        phase("phase2")
        val liveId = requireArg("ai04LiveId")
        val user = arg("ai04User") ?: "alice"
        val password = requireArg("ai04Password")
        val userB = arg("ai04UserB") ?: "bob"
        val passwordB = requireArg("ai04PasswordB")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val expectedVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedSummary = requireArg("ai04ExpectedSummaryHash")
        val expectedHighlights = requireArg("ai04ExpectedHighlightsHash")
        val expectedEditedStart = requireArg("ai04ExpectedEditedStartMs").toLong()
        val expectedEditedEnd = requireArg("ai04ExpectedEditedEndMs").toLong()
        val expectedHighlightId = arg("ai04ExpectedHighlightId")
        val expectedRejectedHighlightId = arg("ai04ExpectedRejectedHighlightId")

        val localDataCleared = !File(root, "credentials.bin").exists() &&
            !File(root, "snapshots").exists() &&
            !File(root, "reviews").exists() &&
            !File(root, "project-bindings").exists() &&
            !File(root, "operations").exists()
        assertTrue("真实卸载重装后本地数据库/凭据/缓存必须不存在", localDataCleared)

        val api = api()
        val repo = repository(api)
        login(repo, userB, passwordB)
        val bobLookup = repo.lookupByLive(liveId).requireSuccess("账号 B 云端历史查询")
        assertEquals(AiLiveLookupStatus.NotFound, bobLookup.status)
        assertNull(bobLookup.jobId)
        assertNull(bobLookup.result)
        assertNull(bobLookup.snapshot)
        assertFalse(bobLookup.toString().contains(expectedJobId))
        val bobSync = repo.syncJob(expectedJobId)
        assertTrue("账号 B 不应能同步账号 A 的任务", bobSync is AiCallResult.Failure)
        val bobReviews = repo.highlightReviews(expectedJobId)
        assertTrue("账号 B 不应能读取账号 A 的云端审核", bobReviews is AiCallResult.Failure)

        login(repo, user, password)
        val scope = requireNotNull(repo.session.value.scopeOrNull) { "缺少会话作用域" }
        val lookup = repo.lookupByLive(liveId).requireSuccess("账号 A 云端历史恢复")
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        assertEquals(expectedVersion, lookup.resultVersion)
        val snapshot = requireNotNull(lookup.snapshot) { "恢复缺少本地快照" }
        assertEquals(expectedJobId, snapshot.jobId)
        assertEquals(AiJobState.Completed, snapshot.status.status)
        assertEquals(expectedVersion, snapshot.resultVersion)
        val (_, summaryHash, highlightsHash) = resultHashes(snapshot)
        assertEquals("摘要内容应完整恢复", expectedSummary, summaryHash)
        assertEquals("高光内容应完整恢复", expectedHighlights, highlightsHash)
        val cached = repo.jobSnapshot(expectedJobId)
        assertNotNull("云端恢复后应写入本地快照", cached)
        assertEquals(expectedVersion, cached?.resultVersion)

        val cloudReviews = repo.highlightReviews(expectedJobId).requireSuccess("云端审核恢复")
        assertEquals(expectedVersion, cloudReviews.resultVersion)
        assertTrue("卸载重装后应恢复全部人工审核记录", cloudReviews.reviews.size >= 2)
        val resultForReview = requireNotNull(snapshot.result) { "恢复结果缺少高亮" }
        val resultHighlightIds = resultForReview.highlights.map { it.id }.toSet()
        val acceptedId = expectedHighlightId
            ?: requireNotNull(cloudReviews.reviews.firstOrNull { it.status == AiReviewStatus.Adopted }).highlightId
        val rejectedId = expectedRejectedHighlightId
            ?: requireNotNull(cloudReviews.reviews.firstOrNull { it.status == AiReviewStatus.Rejected }).highlightId
        assertTrue("恢复结果应包含已接受高光 $acceptedId", acceptedId in resultHighlightIds)
        assertTrue("恢复结果应包含已拒绝高光 $rejectedId", rejectedId in resultHighlightIds)
        val cloudRecord = cloudReviews.reviews.firstOrNull { it.highlightId == acceptedId }
        assertNotNull("卸载重装后云端应恢复已接受审核记录", cloudRecord)
        assertEquals(
            "审核时间范围必须与卸载前完全一致",
            AiTimeRange(expectedEditedStart, expectedEditedEnd),
            cloudRecord!!.edited,
        )
        assertEquals(AiReviewStatus.Adopted, cloudRecord.status)
        val rejectedRecord = cloudReviews.reviews.firstOrNull { it.highlightId == rejectedId }
        assertNotNull("卸载重装后云端应恢复已拒绝审核记录", rejectedRecord)
        assertEquals(AiReviewStatus.Rejected, rejectedRecord!!.status)
        assertNull("被拒绝高光不应带编辑时间范围", rejectedRecord.edited)
        val restoredReviews = AiHighlightReviewRules.mergeCloud(
            local = emptyList(),
            cloud = cloudReviews.reviews,
            result = resultForReview,
            nowMs = System.currentTimeMillis(),
        )
        val restoredReview = restoredReviews.firstOrNull { it.highlightId == acceptedId }
        assertEquals(AiTimeRange(expectedEditedStart, expectedEditedEnd), restoredReview?.edited)
        assertEquals(AiReviewStatus.Adopted, restoredReview?.status)
        val restoredRejected = restoredReviews.firstOrNull { it.highlightId == rejectedId }
        assertEquals(AiReviewStatus.Rejected, restoredRejected?.status)
        assertNull(restoredRejected?.edited)
        // 按生产恢复路径将云端权威审核写回本地缓存。
        reviewStore().save(scope, expectedJobId, AiSourceIdentity.from(resultForReview), restoredReviews)
        val reviewLoad = reviewStore().load(scope, expectedJobId)
        val localReviewRecovered = reviewLoad is AiHighlightReviewLoad.Found &&
            reviewLoad.reviews.any {
                it.highlightId == acceptedId &&
                    it.edited == AiTimeRange(expectedEditedStart, expectedEditedEnd) &&
                    it.status == AiReviewStatus.Adopted
            } &&
            reviewLoad.reviews.any {
                it.highlightId == rejectedId &&
                    it.edited == null &&
                    it.status == AiReviewStatus.Rejected
            }
        assertTrue("卸载重装后应恢复全部人工审核状态并写回本地缓存", localReviewRecovered)
        val restoredLocalCount = (reviewLoad as? AiHighlightReviewLoad.Found)?.reviews?.size
        val cacheBinding = bindingStore().loadByLive(scope, liveId)
        val data = evidence("phase2-evidence.json").apply {
            put("account", user)
            put("liveId", liveId)
            put("localDataCleared", localDataCleared)
            put("bobLookupStatus", bobLookup.status.wireValue)
            put("bobLeakedJobId", bobLookup.jobId != null || bobLookup.result != null)
            put("bobSyncRejected", bobSync is AiCallResult.Failure)
            put("bobReviewRejected", bobReviews is AiCallResult.Failure)
            put("aliceReloginRecovered", true)
            put("jobId", lookup.jobId)
            put("resultVersion", lookup.resultVersion)
            put("summaryHashMatched", expectedSummary == summaryHash)
            put("highlightsHashMatched", expectedHighlights == highlightsHash)
            put("localCacheBindingAbsent", cacheBinding == null)
            put("cloudReviewRecovered", true)
            put("localReviewRecovered", localReviewRecovered)
            put("cloudReviewCountRestored", cloudReviews.reviews.size)
            put("localReviewCountRestored", restoredLocalCount)
            put("highlightId", acceptedId)
            put("expectedEditedStartMs", expectedEditedStart)
            put("expectedEditedEndMs", expectedEditedEnd)
            put("restoredEditedStartMs", cloudRecord.edited?.startMs)
            put("restoredEditedEndMs", cloudRecord.edited?.endMs)
            put("cloudReviewVersion", cloudRecord.reviewVersion)
            put("cloudReviewStatus", cloudRecord.status.wire)
            put("reviewMatchesExactly", cloudRecord.edited == AiTimeRange(expectedEditedStart, expectedEditedEnd))
            put("rejectedHighlightId", rejectedId)
            put("rejectedStatus", rejectedRecord.status.wire)
            put("rejectedEditedAbsent", rejectedRecord.edited == null)
            put("rejectedReviewVersion", rejectedRecord.reviewVersion)
            put("rejectedMatchesExactly", rejectedRecord.status == AiReviewStatus.Rejected && rejectedRecord.edited == null)
            put("localReviewLoadType", reviewLoad::class.simpleName)
            put("resultHash", resultHashes(snapshot).first)
        }
        writeEvidence("phase2-evidence.json", data)
        println("AI04_PHASE2_OK " + data.toString())
    }

    @Test
    fun pendingPhaseCreateWithoutWorker(): Unit = runBlocking {
        phase("pending1")
        root.deleteRecursively()
        val liveId = requireArg("ai04PendingLiveId")
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        val (jobId, uploadId) = uploadAndCreate(api, repo, liveId)
        val status = repo.syncJob(jobId).requireSuccess("读取排队状态")
        assertFalse("Worker 未启动时任务不应已完成", status.status.status.isTerminal)
        val data = evidence("pending1-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", jobId)
            put("uploadId", uploadId)
            put("jobStatus", status.status.status.wireValue)
        }
        writeEvidence("pending1-evidence.json", data)
        println("AI04_PENDING1_OK " + data.toString())
    }

    @Test
    fun pendingPhaseRecoverAfterReinstall(): Unit = runBlocking {
        phase("pending2")
        val liveId = requireArg("ai04PendingLiveId")
        val expectedJobId = requireArg("ai04ExpectedPendingJobId")
        assertFalse("卸载后本地凭据不应存在", File(root, "credentials.bin").exists())
        assertFalse("卸载后本地快照不应存在", File(root, "snapshots").exists())
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        val lookup = repo.lookupByLive(liveId).requireSuccess("恢复 pending 任务")
        assertEquals(AiLiveLookupStatus.Pending, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        val jobStatus = requireNotNull(lookup.jobStatus) { "缺少最新任务阶段" }
        assertFalse("恢复的 pending 任务不应已终态", jobStatus.isTerminal)
        assertNull(lookup.result)
        assertNotNull("pending 也应写入本地快照", lookup.snapshot)
        val data = evidence("pending2-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("lookupStatus", lookup.status.wireValue)
            put("jobStatus", jobStatus.wireValue)
            put("resultVersion", lookup.resultVersion)
            put("localDataCleared", true)
        }
        writeEvidence("pending2-evidence.json", data)
        println("AI04_PENDING2_OK " + data.toString())
    }

    @Test
    fun pendingPhaseCompletesOriginalJob(): Unit = runBlocking {
        phase("pending3")
        val liveId = requireArg("ai04PendingLiveId")
        val expectedJobId = requireArg("ai04ExpectedPendingJobId")
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        val completed = waitTerminal(repo, expectedJobId, timeoutMs = 120_000L)
        assertEquals(AiJobState.Completed, completed.status.status)
        val lookup = repo.lookupByLive(liveId).requireSuccess("完成后的云端历史查询")
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        val result = requireNotNull(lookup.result) { "完成任务缺少结果" }
        assertTrue(result.summary.overview.isNotBlank())
        assertTrue(result.highlights.isNotEmpty())
        val (_, summaryHash, highlightsHash) = resultHashes(requireNotNull(lookup.snapshot))
        val data = evidence("pending3-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("lookupStatus", lookup.status.wireValue)
            put("status", completed.status.status.wireValue)
            put("resultVersion", lookup.resultVersion)
            put("summaryHash", summaryHash)
            put("highlightsHash", highlightsHash)
        }
        writeEvidence("pending3-evidence.json", data)
        println("AI04_PENDING3_OK " + data.toString())
    }

    @Test
    fun networkFaultsDoNotBecomeNotFoundAndRetryRecovers(): Unit = runBlocking {
        phase("faults")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val expectedVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedSummary = requireArg("ai04ExpectedSummaryHash")
        val expectedHighlights = requireArg("ai04ExpectedHighlightsHash")

        val user = arg("ai04User") ?: "alice"
        val password = requireArg("ai04Password")
        val normal = api(pinnedClient(20_000L))
        val repo = repository(normal)
        login(repo, user, password)

        // 宿主预置两项一次性代理故障：1) drop_response（服务端已处理但客户端无响应），2) delay（客户端超时）。
        val shortRepo = repository(api(pinnedClient(700L)))
        // shortRepo 使用同一凭据文件，需要先恢复会话
        shortRepo.restoreSession()
        assertTrue("短超时客户端应恢复会话", shortRepo.session.value.scopeOrNull != null)
        val dropped = shortRepo.lookupByLive(liveId)
        assertTrue("响应丢失不能被判定为 not_found：$dropped", dropped is AiCallResult.Failure)
        val timedOut = shortRepo.lookupByLive(liveId)
        assertTrue("查询超时不能被判定为 not_found：$timedOut", timedOut is AiCallResult.Failure)
        val failureTypes = listOf(dropped, timedOut).map {
            (it as AiCallResult.Failure).failure::class.simpleName
        }
        val retry = repo.lookupByLive(liveId).requireSuccess("故障恢复后重新查询")
        assertEquals(AiLiveLookupStatus.Completed, retry.status)
        assertEquals(expectedJobId, retry.jobId)
        assertEquals(expectedVersion, retry.resultVersion)
        val (_, summaryHash, highlightsHash) = resultHashes(requireNotNull(retry.snapshot))
        assertEquals(expectedSummary, summaryHash)
        assertEquals(expectedHighlights, highlightsHash)
        assertTrue("故障不算 not_found", retry.status != AiLiveLookupStatus.NotFound)

        val data = evidence("faults-evidence.json").apply {
            put("liveId", liveId)
            put("droppedFailure", dropped !is AiCallResult.Success)
            put("timedOutFailure", timedOut !is AiCallResult.Success)
            put("failureTypes", JSONArray(failureTypes))
            put("retryStatus", retry.status.wireValue)
            put("retryJobId", retry.jobId)
            put("retryResultVersion", retry.resultVersion)
            put("summaryHashMatched", expectedSummary == summaryHash)
            put("highlightsHashMatched", expectedHighlights == highlightsHash)
        }
        writeEvidence("faults-evidence.json", data)
        println("AI04_FAULTS_OK " + data.toString())
    }

    @Test
    fun restartRecoveryStillQueriesCloud(): Unit = runBlocking {
        phase("restart")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val expectedVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedSummary = requireArg("ai04ExpectedSummaryHash")
        val expectedEditedStart = requireArg("ai04ExpectedEditedStartMs").toLong()
        val expectedEditedEnd = requireArg("ai04ExpectedEditedEndMs").toLong()
        val expectedHighlightId = arg("ai04ExpectedHighlightId")
        val expectedRejectedHighlightId = arg("ai04ExpectedRejectedHighlightId")
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        val lookup = repo.lookupByLive(liveId).requireSuccess("API/Worker 重启后恢复")
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        assertEquals(expectedVersion, lookup.resultVersion)
        val (_, summaryHash, _) = resultHashes(requireNotNull(lookup.snapshot))
        assertEquals(expectedSummary, summaryHash)
        val cloudReviews = repo.highlightReviews(expectedJobId).requireSuccess("重启后读取云端审核")
        assertEquals(2, cloudReviews.reviews.size)
        val restored = cloudReviews.reviews.firstOrNull {
            if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
        }
        assertNotNull("API/Worker 重启后应保留云端审核记录", restored)
        assertEquals(AiTimeRange(expectedEditedStart, expectedEditedEnd), restored!!.edited)
        assertEquals(AiReviewStatus.Adopted, restored.status)
        val rejected = cloudReviews.reviews.firstOrNull {
            if (expectedRejectedHighlightId != null) it.highlightId == expectedRejectedHighlightId else it.status == AiReviewStatus.Rejected
        }
        assertNotNull("API/Worker 重启后应保留被拒绝审核记录", rejected)
        assertEquals(AiReviewStatus.Rejected, rejected!!.status)
        assertNull(rejected.edited)
        val data = evidence("restart-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("resultVersion", lookup.resultVersion)
            put("summaryHashMatched", true)
            put("cloudReviewRecovered", true)
            put("cloudReviewCount", cloudReviews.reviews.size)
            put("highlightId", restored.highlightId)
            put("reviewEditedStartMs", restored.edited?.startMs)
            put("reviewEditedEndMs", restored.edited?.endMs)
            put("reviewStatus", restored.status.wire)
            put("reviewVersion", restored.reviewVersion)
            put("rejectedHighlightId", rejected.highlightId)
            put("rejectedStatus", rejected.status.wire)
            put("rejectedEditedAbsent", rejected.edited == null)
            put("rejectedReviewVersion", rejected.reviewVersion)
        }
        writeEvidence("restart-evidence.json", data)
        println("AI04_RESTART_OK " + data.toString())
    }

    @Test
    fun legacyGateExplicitReanalysisBlockedByAuthorizationScope(): Unit = runBlocking {
        phase("legacy-gate")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val baseVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedEditedStart = arg("ai04ExpectedEditedStartMs")?.toLong()
        val expectedEditedEnd = arg("ai04ExpectedEditedEndMs")?.toLong()
        val user = arg("ai04User") ?: "alice"
        val password = requireArg("ai04Password")
        val api = api()
        val repo = repository(api)
        login(repo, user, password)
        val capabilities = repo.refreshCapabilities().requireSuccess("刷新能力")
        val capabilityReanalysis = repo.capabilities.value.gate.canReanalyzeHighlights
        assertFalse("Legacy 策略不得宣告 highlight_reanalysis 能力", capabilityReanalysis)
        assertTrue("Legacy 策略仍应保留高光能力", capabilities.features.contains("highlights"))
        val before = repo.lookupByLive(liveId).requireSuccess("重新分析前查询")
        assertEquals(AiLiveLookupStatus.Completed, before.status)
        assertEquals(baseVersion, before.resultVersion)
        // Android 门禁必须本地拒绝，不发送请求、不进入等待或排队。
        val repoResponse = repo.reanalyzeHighlights(
            jobId = expectedJobId,
            operationId = "ai04-legacy-repo-${UUID.randomUUID()}",
            request = AiReanalysisRequest(
                baseResultVersion = baseVersion,
                preferences = AiPreferences(reviewBudget = AiReviewBudget.Standard),
                danmaku = AiDanmaku.None,
                allowPaidScan = false,
            ),
        )
        val repoFailure = repoResponse as? AiCallResult.Failure
        assertNotNull("Legacy 能力缺失时 Android 应本地拒绝", repoFailure)
        assertTrue(
            "应为能力门禁拒绝：${repoFailure!!.failure}",
            repoFailure.failure is AiFailure.CapabilityDisabled,
        )
        // 直接调用 API 验证后端入队前同样返回稳定的 403 业务错误。
        val rawApi = api()
        val token = rawApi.login(server(), AiLoginRequest(user, password))
            .requireSuccess("原始登录").accessToken
        val response = rawApi.reanalyzeHighlights(
            server = server(),
            accessToken = token,
            jobId = expectedJobId,
            idempotencyKey = "ai04-legacy-raw-${UUID.randomUUID()}",
            request = AiReanalysisRequest(
                baseResultVersion = baseVersion,
                preferences = AiPreferences(reviewBudget = AiReviewBudget.Standard),
                danmaku = AiDanmaku.None,
                allowPaidScan = false,
            ),
        )
        val failure = response as? AiCallResult.Failure
        assertNotNull("legacy v1 重新分析必须在 API 入队前被拒绝", failure)
        val apiFailure = (failure!!.failure as? AiFailure.Api)
        assertNotNull("应为明确 API 拒绝而非网络失败：${failure.failure}", apiFailure)
        assertEquals(403, apiFailure!!.status)
        assertEquals("authorization_scope_mismatch", apiFailure.error.code)
        delay(500)
        val synced = repo.syncJob(expectedJobId)
        assertTrue("重启/同步后任务仍应可读取", synced is AiCallResult.Success)
        val syncedValue = (synced as AiCallResult.Success).value
        assertEquals(AiJobState.Completed, syncedValue.status.status)
        assertEquals(baseVersion, syncedValue.latestResultVersion)
        val after = repo.lookupByLive(liveId)
        assertTrue("by-live 查询应保持可读取", after is AiCallResult.Success)
        val afterValue = (after as AiCallResult.Success).value
        assertEquals(AiLiveLookupStatus.Completed, afterValue.status)
        assertEquals(AiJobState.Completed, afterValue.jobStatus)
        assertEquals(baseVersion, afterValue.resultVersion)
        assertNotNull("原有 completed 结果必须保留", afterValue.result)
        if (expectedEditedStart != null && expectedEditedEnd != null) {
            val reviews = repo.highlightReviews(expectedJobId).requireSuccess("Legacy 拒绝后读取审核")
            assertEquals(2, reviews.reviews.size)
            val expectedHighlightId = arg("ai04ExpectedHighlightId")
            val restored = reviews.reviews.firstOrNull {
                if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
            }
            assertEquals(AiTimeRange(expectedEditedStart, expectedEditedEnd), restored?.edited)
            assertEquals(AiReviewStatus.Adopted, restored?.status)
            val rejected = reviews.reviews.firstOrNull { it.status == AiReviewStatus.Rejected }
            assertNotNull("Legacy 拒绝后应保留被拒绝审核记录", rejected)
            assertEquals(AiReviewStatus.Rejected, rejected!!.status)
            assertNull(rejected.edited)
        }
        val data = evidence("legacy-gate-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", expectedJobId)
            put("baseResultVersion", baseVersion)
            put("canReanalyzeHighlights", capabilityReanalysis)
            put("repositoryRejected", true)
            put("repositoryRejectedCode", "CapabilityDisabled")
            put("reanalyzeRejected", true)
            put("reanalyzeHttpStatus", apiFailure.status)
            put("reanalyzeErrorCode", apiFailure.error.code)
            put("reanalyzeResponse", "failure:${failure.failure::class.simpleName}:${apiFailure.error.code}")
            put("syncResponse", "success:${syncedValue.status.status.wireValue}")
            put("lookupAfter", "${afterValue.status.wireValue}:${afterValue.jobStatus?.wireValue}:v${afterValue.resultVersion}")
            put("lookupAfterStatus", afterValue.status.wireValue)
            put("lookupAfterJobStatus", afterValue.jobStatus?.wireValue)
            put("lookupAfterVersion", afterValue.resultVersion)
        }
        writeEvidence("legacy-gate-evidence.json", data)
        println("AI04_LEGACY_GATE_OK " + data.toString())
    }

    @Test
    fun legacyGateAfterRestartStillCompleted(): Unit = runBlocking {
        phase("legacy-gate-restart")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val expectedVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedSummary = arg("ai04ExpectedSummaryHash")
        val expectedEditedStart = arg("ai04ExpectedEditedStartMs")?.toLong()
        val expectedEditedEnd = arg("ai04ExpectedEditedEndMs")?.toLong()
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        repo.refreshCapabilities().requireSuccess("重启后刷新能力")
        val capabilityReanalysis = repo.capabilities.value.gate.canReanalyzeHighlights
        assertFalse("Legacy 重启后仍不得宣告重分析能力", capabilityReanalysis)
        val lookup = repo.lookupByLive(liveId).requireSuccess("Legacy 重启后按直播 ID 查询")
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        assertEquals(expectedVersion, lookup.resultVersion)
        val snapshot = requireNotNull(lookup.snapshot) { "重启后缺少快照" }
        assertEquals(AiJobState.Completed, snapshot.status.status)
        assertTrue("原有高光结果必须保留", (lookup.result?.highlights ?: emptyList()).isNotEmpty())
        if (expectedSummary != null) {
            val (_, summaryHash, _) = resultHashes(snapshot)
            assertEquals(expectedSummary, summaryHash)
        }
        val synced = repo.syncJob(expectedJobId).requireSuccess("Legacy 重启后同步任务")
        assertEquals(AiJobState.Completed, synced.status.status)
        assertEquals(expectedVersion, synced.latestResultVersion)
        if (expectedEditedStart != null && expectedEditedEnd != null) {
            val reviews = repo.highlightReviews(expectedJobId).requireSuccess("Legacy 重启后读取审核")
            assertEquals(2, reviews.reviews.size)
            val expectedHighlightId = arg("ai04ExpectedHighlightId")
            val restored = reviews.reviews.firstOrNull {
                if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
            }
            assertNotNull("原有审核记录必须保留", restored)
            assertEquals(AiTimeRange(expectedEditedStart, expectedEditedEnd), restored!!.edited)
            assertEquals(AiReviewStatus.Adopted, restored.status)
            val rejected = reviews.reviews.firstOrNull { it.status == AiReviewStatus.Rejected }
            assertNotNull("原有被拒绝审核记录必须保留", rejected)
            assertEquals(AiReviewStatus.Rejected, rejected!!.status)
            assertNull(rejected.edited)
        }
        val data = evidence("legacy-gate-restart-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("resultVersion", lookup.resultVersion)
            put("canReanalyzeHighlights", capabilityReanalysis)
            put("lookupStatus", lookup.status.wireValue)
            put("jobStatus", lookup.jobStatus?.wireValue)
            put("syncStatus", synced.status.status.wireValue)
            put("highlightsPreserved", true)
        }
        writeEvidence("legacy-gate-restart-evidence.json", data)
        println("AI04_LEGACY_GATE_RESTART_OK " + data.toString())
    }

    @Test
    fun explicitReanalysisGeneratesNewVersionAndKeepsOld(): Unit = runBlocking {
        phase("reanalysis")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val baseVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val expectedEditedStart = requireArg("ai04ExpectedEditedStartMs").toLong()
        val expectedEditedEnd = requireArg("ai04ExpectedEditedEndMs").toLong()
        val expectedHighlightId = arg("ai04ExpectedHighlightId")
        val expectedRejectedHighlightId = arg("ai04ExpectedRejectedHighlightId")
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        repo.refreshCapabilities().requireSuccess("刷新 Grant 能力")
        val capabilityReanalysis = repo.capabilities.value.gate.canReanalyzeHighlights
        assertTrue("Grant 策略应开放 highlight_reanalysis 能力", capabilityReanalysis)
        // 默认恢复不触发重新分析
        val before = repo.lookupByLive(liveId).requireSuccess("重新分析前查询")
        assertEquals(AiLiveLookupStatus.Completed, before.status)
        assertEquals(baseVersion, before.resultVersion)
        val status = repo.reanalyzeHighlights(
            jobId = expectedJobId,
            operationId = "ai04-reanalyze-${UUID.randomUUID()}",
            request = AiReanalysisRequest(
                baseResultVersion = baseVersion,
                preferences = AiPreferences(reviewBudget = AiReviewBudget.Standard),
                danmaku = AiDanmaku.None,
                allowPaidScan = false,
            ),
        ).requireSuccess("主动重新分析授权")
        assertFalse("重新分析应进入非终态", status.status.isTerminal)
        val after = waitTerminal(repo, expectedJobId, timeoutMs = 45_000L)
        assertEquals(AiJobState.Completed, after.status.status)
        assertTrue("应产生新结果版本", after.latestResultVersion > baseVersion)
        val lookup = repo.lookupByLive(liveId).requireSuccess("重新分析后查询")
        assertEquals(expectedJobId, lookup.jobId)
        assertEquals(after.latestResultVersion, lookup.resultVersion)
        val cloudReviews = repo.highlightReviews(expectedJobId).requireSuccess("重新分析后读取云端审核")
        assertEquals(after.latestResultVersion, cloudReviews.resultVersion)
        assertEquals(2, cloudReviews.reviews.size)
        val migrated = cloudReviews.reviews.firstOrNull {
            if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
        }
        assertNotNull("结果版本变化后人工审核记录应保留", migrated)
        assertEquals(
            "结果版本变化后人工修改的时间范围不得丢失",
            AiTimeRange(expectedEditedStart, expectedEditedEnd),
            migrated!!.edited,
        )
        assertEquals(AiReviewStatus.Adopted, migrated.status)
        assertEquals(after.latestResultVersion, migrated.resultVersion)
        assertEquals(baseVersion, migrated.baseResultVersion)
        assertTrue("审核迁移应推进审核版本", migrated.reviewVersion >= 2L)
        val migratedRejected = cloudReviews.reviews.firstOrNull {
            if (expectedRejectedHighlightId != null) it.highlightId == expectedRejectedHighlightId else it.status == AiReviewStatus.Rejected
        }
        assertNotNull("结果版本变化后被拒绝审核记录应保留", migratedRejected)
        assertEquals(AiReviewStatus.Rejected, migratedRejected!!.status)
        assertNull("被拒绝高光不应被重新赋予时间范围", migratedRejected.edited)
        assertEquals(after.latestResultVersion, migratedRejected.resultVersion)
        assertEquals(baseVersion, migratedRejected.baseResultVersion)
        assertTrue("被拒绝审核迁移应推进审核版本", migratedRejected.reviewVersion >= 2L)
        val data = evidence("reanalysis-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("baseResultVersion", baseVersion)
            put("newResultVersion", lookup.resultVersion)
            put("canReanalyzeHighlights", capabilityReanalysis)
            put("reanalysisStatus", status.status.wireValue)
            put("finalStatus", after.status.status.wireValue)
            put("reviewMigrated", true)
            put("reviewCount", cloudReviews.reviews.size)
            put("highlightId", migrated.highlightId)
            put("reviewResultVersion", migrated.resultVersion)
            put("reviewBaseVersion", migrated.baseResultVersion)
            put("reviewVersion", migrated.reviewVersion)
            put("reviewEditedStartMs", migrated.edited?.startMs)
            put("reviewEditedEndMs", migrated.edited?.endMs)
            put("reviewStatus", migrated.status.wire)
            put("rejectedMigrated", true)
            put("rejectedHighlightId", migratedRejected.highlightId)
            put("rejectedResultVersion", migratedRejected.resultVersion)
            put("rejectedBaseVersion", migratedRejected.baseResultVersion)
            put("rejectedReviewVersion", migratedRejected.reviewVersion)
            put("rejectedStatus", migratedRejected.status.wire)
            put("rejectedEditedAbsent", migratedRejected.edited == null)
        }
        writeEvidence("reanalysis-evidence.json", data)
        println("AI04_REANALYSIS_OK " + data.toString())
    }

    @Test
    fun reanalysisAfterRestartKeepsNewVersionAndHistory(): Unit = runBlocking {
        phase("reanalysis-restart")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val baseVersion = requireArg("ai04ExpectedBaseResultVersion").toLong()
        val expectedNewVersion = requireArg("ai04ExpectedNewResultVersion").toLong()
        val expectedEditedStart = requireArg("ai04ExpectedEditedStartMs").toLong()
        val expectedEditedEnd = requireArg("ai04ExpectedEditedEndMs").toLong()
        val expectedHighlightId = arg("ai04ExpectedHighlightId")
        val expectedRejectedHighlightId = arg("ai04ExpectedRejectedHighlightId")
        val api = api()
        val repo = repository(api)
        login(repo, arg("ai04User") ?: "alice", requireArg("ai04Password"))
        repo.refreshCapabilities().requireSuccess("重启后刷新 Grant 能力")
        val capabilityReanalysis = repo.capabilities.value.gate.canReanalyzeHighlights
        assertTrue("Grant 策略重启后仍应开放重分析能力", capabilityReanalysis)
        val lookup = repo.lookupByLive(liveId).requireSuccess("Grant 重启后按直播 ID 查询")
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals(expectedJobId, lookup.jobId)
        assertEquals(expectedNewVersion, lookup.resultVersion)
        val snapshot = requireNotNull(lookup.snapshot) { "重启后缺少快照" }
        assertEquals(AiJobState.Completed, snapshot.status.status)
        assertEquals(expectedNewVersion, snapshot.status.resultVersion)
        assertTrue("新版本高光结果必须存在", (lookup.result?.highlights ?: emptyList()).isNotEmpty())
        val cloudReviews = repo.highlightReviews(expectedJobId).requireSuccess("Grant 重启后读取云端审核")
        assertEquals(expectedNewVersion, cloudReviews.resultVersion)
        assertEquals(2, cloudReviews.reviews.size)
        val migrated = cloudReviews.reviews.firstOrNull {
            if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
        }
        assertNotNull("重启后迁移后的审核记录必须保留", migrated)
        assertEquals(AiTimeRange(expectedEditedStart, expectedEditedEnd), migrated!!.edited)
        assertEquals(AiReviewStatus.Adopted, migrated.status)
        assertEquals(expectedNewVersion, migrated.resultVersion)
        assertEquals(baseVersion, migrated.baseResultVersion)
        assertTrue("重启后审核版本不得回退", migrated.reviewVersion >= 2L)
        val migratedRejected = cloudReviews.reviews.firstOrNull {
            if (expectedRejectedHighlightId != null) it.highlightId == expectedRejectedHighlightId else it.status == AiReviewStatus.Rejected
        }
        assertNotNull("重启后被拒绝审核记录必须保留", migratedRejected)
        assertEquals(AiReviewStatus.Rejected, migratedRejected!!.status)
        assertNull(migratedRejected.edited)
        assertEquals(expectedNewVersion, migratedRejected.resultVersion)
        assertEquals(baseVersion, migratedRejected.baseResultVersion)
        assertTrue("重启后被拒绝审核版本不得回退", migratedRejected.reviewVersion >= 2L)
        val synced = repo.syncJob(expectedJobId).requireSuccess("Grant 重启后同步任务")
        assertEquals(AiJobState.Completed, synced.status.status)
        assertEquals(expectedNewVersion, synced.latestResultVersion)
        val data = evidence("reanalysis-restart-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", lookup.jobId)
            put("baseResultVersion", baseVersion)
            put("resultVersion", lookup.resultVersion)
            put("canReanalyzeHighlights", capabilityReanalysis)
            put("lookupStatus", lookup.status.wireValue)
            put("jobStatus", lookup.jobStatus?.wireValue)
            put("syncStatus", synced.status.status.wireValue)
            put("reviewCount", cloudReviews.reviews.size)
            put("highlightId", migrated.highlightId)
            put("reviewResultVersion", migrated.resultVersion)
            put("reviewBaseVersion", migrated.baseResultVersion)
            put("reviewVersion", migrated.reviewVersion)
            put("reviewEditedStartMs", migrated.edited?.startMs)
            put("reviewEditedEndMs", migrated.edited?.endMs)
            put("reviewStatus", migrated.status.wire)
            put("rejectedHighlightId", migratedRejected.highlightId)
            put("rejectedResultVersion", migratedRejected.resultVersion)
            put("rejectedBaseVersion", migratedRejected.baseResultVersion)
            put("rejectedReviewVersion", migratedRejected.reviewVersion)
            put("rejectedStatus", migratedRejected.status.wire)
            put("rejectedEditedAbsent", migratedRejected.edited == null)
        }
        writeEvidence("reanalysis-restart-evidence.json", data)
        println("AI04_REANALYSIS_RESTART_OK " + data.toString())
    }

    @Test
    fun reviewConflictBetweenTwoDevicesKeepsNewerVersion(): Unit = runBlocking {
        phase("review-conflict")
        val liveId = requireArg("ai04LiveId")
        val expectedJobId = requireArg("ai04ExpectedJobId")
        val baseVersion = requireArg("ai04ExpectedResultVersion").toLong()
        val user = arg("ai04User") ?: "alice"
        val password = requireArg("ai04Password")
        val repoA = repository(api())
        login(repoA, user, password)
        val repoB = repository(api(), dirName = "device-b")
        login(repoB, user, password)

        val initial = repoA.highlightReviews(expectedJobId).requireSuccess("设备A读取初始云端审核")
        assertEquals(2, initial.reviews.size)
        val expectedHighlightId = arg("ai04ExpectedHighlightId")
        val current = initial.reviews.firstOrNull {
            if (expectedHighlightId != null) it.highlightId == expectedHighlightId else it.status == AiReviewStatus.Adopted
        }
        assertNotNull("云端应已有首次人工审核记录", current)
        val rejectedBefore = initial.reviews.firstOrNull { it.status == AiReviewStatus.Rejected }
        assertNotNull("云端应已有人工拒绝审核记录", rejectedBefore)
        val highlightId = current!!.highlightId
        val rangeA = AiTimeRange(1600L, 4400L)
        val rangeB = AiTimeRange(1700L, 4300L)
        val updatedA = repoA.updateHighlightReview(
            jobId = expectedJobId,
            highlightId = highlightId,
            requestId = "ai04-device-a-${UUID.randomUUID()}",
            request = AiCloudReviewUpdate(
                expectedReviewVersion = current.reviewVersion,
                baseResultVersion = baseVersion,
                status = AiReviewStatus.Adopted,
                edited = rangeA,
            ),
        ).requireSuccess("设备A更新审核")
        assertEquals(current.reviewVersion + 1, updatedA.reviewVersion)
        assertEquals(rangeA, updatedA.edited)

        val staleB = repoB.updateHighlightReview(
            jobId = expectedJobId,
            highlightId = highlightId,
            requestId = "ai04-device-b-stale-${UUID.randomUUID()}",
            request = AiCloudReviewUpdate(
                expectedReviewVersion = current.reviewVersion,
                baseResultVersion = baseVersion,
                status = AiReviewStatus.Adopted,
                edited = rangeB,
            ),
        )
        val staleFailure = staleB as? AiCallResult.Failure
        assertNotNull("设备B旧版本写入应被乐观并发拒绝", staleFailure)
        val staleApi = (staleFailure!!.failure as? AiFailure.Api)
        assertNotNull(staleFailure.failure.toString(), staleApi)
        assertEquals(409, staleApi!!.status)
        assertEquals("review_conflict", staleApi.error.code)

        val refreshedB = repoB.highlightReviews(expectedJobId).requireSuccess("设备B刷新云端审核")
        val refreshedRecord = refreshedB.reviews.first { it.highlightId == highlightId }
        assertEquals(rangeA, refreshedRecord.edited)
        assertEquals(current.reviewVersion + 1, refreshedRecord.reviewVersion)

        val retryB = repoB.updateHighlightReview(
            jobId = expectedJobId,
            highlightId = highlightId,
            requestId = "ai04-device-b-${UUID.randomUUID()}",
            request = AiCloudReviewUpdate(
                expectedReviewVersion = refreshedRecord.reviewVersion,
                baseResultVersion = baseVersion,
                status = AiReviewStatus.Adopted,
                edited = rangeB,
            ),
        ).requireSuccess("设备B刷新后更新审核")
        assertEquals(current.reviewVersion + 2, retryB.reviewVersion)
        assertEquals(rangeB, retryB.edited)

        val lateA = repoA.updateHighlightReview(
            jobId = expectedJobId,
            highlightId = highlightId,
            requestId = "ai04-device-a-late-${UUID.randomUUID()}",
            request = AiCloudReviewUpdate(
                expectedReviewVersion = updatedA.reviewVersion,
                baseResultVersion = baseVersion,
                status = AiReviewStatus.Adopted,
                edited = AiTimeRange(1800L, 4200L),
            ),
        )
        val lateFailure = lateA as? AiCallResult.Failure
        assertNotNull("设备A旧版本回写不得覆盖设备B较新审核", lateFailure)
        val lateApi = lateFailure!!.failure as? AiFailure.Api
        assertNotNull(lateFailure.failure.toString(), lateApi)
        assertEquals(409, lateApi!!.status)
        assertEquals("review_conflict", lateApi.error.code)

        val final = repoA.highlightReviews(expectedJobId).requireSuccess("读取最终云端审核")
        assertEquals(2, final.reviews.size)
        val finalRecord = final.reviews.first { it.highlightId == highlightId }
        assertEquals(rangeB, finalRecord.edited)
        assertEquals(current.reviewVersion + 2, finalRecord.reviewVersion)
        assertEquals(AiReviewStatus.Adopted, finalRecord.status)
        val rejectedAfter = final.reviews.firstOrNull { it.highlightId == rejectedBefore!!.highlightId }
        assertNotNull("并发冲突更新不得删除被拒绝审核记录", rejectedAfter)
        assertEquals(AiReviewStatus.Rejected, rejectedAfter!!.status)
        assertNull(rejectedAfter.edited)
        assertEquals(rejectedBefore!!.reviewVersion, rejectedAfter.reviewVersion)

        val data = evidence("review-conflict-evidence.json").apply {
            put("liveId", liveId)
            put("jobId", expectedJobId)
            put("highlightId", highlightId)
            put("initialReviewVersion", current.reviewVersion)
            put("deviceAUpdateVersion", updatedA.reviewVersion)
            put("deviceBStaleConflictStatus", staleApi.status)
            put("deviceBStaleConflictCode", staleApi.error.code)
            put("deviceBRetryVersion", retryB.reviewVersion)
            put("deviceALateConflictStatus", lateApi.status)
            put("deviceALateConflictCode", lateApi.error.code)
            put("finalReviewVersion", finalRecord.reviewVersion)
            put("finalEditedStartMs", finalRecord.edited?.startMs)
            put("finalEditedEndMs", finalRecord.edited?.endMs)
            put("finalStatus", finalRecord.status.wire)
            put("newerVersionPreserved", finalRecord.edited == rangeB)
            put("rejectedHighlightId", rejectedAfter.highlightId)
            put("rejectedStatus", rejectedAfter.status.wire)
            put("rejectedEditedAbsent", rejectedAfter.edited == null)
            put("rejectedReviewVersion", rejectedAfter.reviewVersion)
            put("rejectedPreserved", true)
        }
        writeEvidence("review-conflict-evidence.json", data)
        println("AI04_REVIEW_CONFLICT_OK " + data.toString())
    }
}
