package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.ScriptedAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigests
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssPutOutcome
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiExtractedAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject

@OptIn(ExperimentalCoroutinesApi::class)
class AiAudioUploadCoordinatorTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val server = AiTestFixtures.server
    private val demoScope = AiAccountScope.of(server, "demo")
    private val bobScope = AiAccountScope.of(server, "bob")

    private class Harness(
        val repository: DefaultAiRepository,
        val api: ScriptedAiMobileApi,
        val assets: FakeVideoAssets,
        val extractor: FakeAiAudioExtractor,
        val oss: FakeAiOssClient,
        val taskStore: AiUploadTaskStore,
        val files: AiUploadFiles,
        val coordinator: AiAudioUploadCoordinator,
        val journal: AiOperationJournal,
        val digester: AiAudioDigester,
        val now: Long,
        val declaredSizeRef: LongArray,
    ) {
        val declaredSize: Long get() = declaredSizeRef[0]

        suspend fun record(scope: AiAccountScope, taskId: String): AiUploadTaskRecord? = when (val loaded = taskStore.load(scope, taskId)) {
            is AiUploadTaskLoadResult.Found -> loaded.record
            else -> null
        }

        suspend fun records(scope: AiAccountScope): List<AiUploadTaskRecord> = when (val loaded = taskStore.list(scope)) {
            is AiUploadTaskListResult.Loaded -> loaded.records
            else -> emptyList()
        }

        fun audioFile(scope: AiAccountScope, taskId: String): File {
            val asset = assets.asset!!
            return files.audioFile(scope, taskId, asset.fingerprint)
        }
    }

    private fun TestScope.newHarness(
        journal: AiOperationJournal = InMemoryAiOperationJournal(),
        taskStore: AiUploadTaskStore = InMemoryAiUploadTaskStore(),
        credentialStore: InMemoryAiCredentialStore = InMemoryAiCredentialStore(),
        snapshots: InMemoryAiSnapshotStore = InMemoryAiSnapshotStore(),
        api: ScriptedAiMobileApi = ScriptedAiMobileApi(),
        root: File = tempFolder.newFolder(),
        taskScope: CoroutineScope? = null,
        keyPrefix: String = "key",
    ): Harness {
        val now = AiTestFixtures.BASE_TIME_MS
        var keySeq = 0
        var taskSeq = 0
        val repository = DefaultAiRepository(
            api = api,
            credentials = credentialStore,
            snapshots = snapshots,
            journal = journal,
            clock = { now },
            keyGenerator = { "$keyPrefix-${++keySeq}" },
        )
        val asset = videoAsset()
        val assets = FakeVideoAssets(asset)
        val extractor = FakeAiAudioExtractor()
        val oss = FakeAiOssClient()
        val digester = MessageDigestAiAudioDigester(Dispatchers.Unconfined)
        val files = AiUploadFiles(File(root, "uploads"), Dispatchers.Unconfined)
        val declaredSizeRef = longArrayOf(0L)
        api.onLogin = { _, request ->
            AiCallResult.Success(
                AiAccessToken("token-${request.username}", "Bearer", now + AiTestFixtures.DAY_MS),
            )
        }
        api.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api.onLogout = { _, _ -> AiCallResult.Success(Unit) }
        api.onDeclare = { _, _, _, declare ->
            declaredSizeRef[0] = declare.sizeBytes
            AiCallResult.Success(
                examples.grant.copy(
                    uploadId = "up_demo",
                    sizeBytes = declare.sizeBytes,
                    expiresAtMs = now + 60_000L,
                ),
            )
        }
        api.onComplete = { _, _, uploadId ->
            AiCallResult.Success(
                examples.verified.copy(
                    uploadId = uploadId,
                    sizeBytes = declaredSizeRef[0],
                    bindUntilMs = now + 120_000L,
                ),
            )
        }
        api.onDiscard = { _, _, _ -> AiCallResult.Success(Unit) }
        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status.copy(jobId = "job_demo")) }
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.status) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.result) }
        val resolvedTaskScope = taskScope
            ?: CoroutineScope(SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler))
        val coordinator = AiAudioUploadCoordinator(
            assets = assets,
            extractor = extractor,
            digester = digester,
            repository = repository,
            ossClient = oss,
            taskStore = taskStore,
            files = files,
            taskScope = resolvedTaskScope,
            clock = { now },
            taskIdGenerator = { "task-${++taskSeq}" },
        )
        return Harness(
            repository = repository,
            api = api,
            assets = assets,
            extractor = extractor,
            oss = oss,
            taskStore = taskStore,
            files = files,
            coordinator = coordinator,
            journal = journal,
            digester = digester,
            now = now,
            declaredSizeRef = declaredSizeRef,
        )
    }

    private suspend fun login(h: Harness, username: String = "demo") {
        val result = h.repository.login(server, username, "pw")
        assertTrue(result is AiCallResult.Success)
    }

    private fun uploadRequest(
        danmaku: AiDanmaku = AiDanmaku.None,
        highlights: Boolean = true,
        liveId: String? = null,
    ) = AiAudioUploadRequest(
        assetId = "local_demo",
        danmaku = danmaku,
        options = AiCreateOptions("zh", highlights),
        liveId = liveId,
    )

    private suspend fun TestScope.startAndWait(
        h: Harness,
        request: AiAudioUploadRequest = uploadRequest(),
        forceNew: Boolean = false,
    ): String {
        val result = h.coordinator.submit(request, forceNew)
        assertTrue("submit rejected: $result", result is AiUploadTaskStart.Started)
        val taskId = (result as AiUploadTaskStart.Started).taskId
        testScheduler.advanceUntilIdle()
        return taskId
    }

    private suspend fun TestScope.cancelAndSettle(h: Harness, taskId: String) {
        val cancelJob = async { h.coordinator.cancel(taskId) }
        testScheduler.advanceUntilIdle()
        cancelJob.await()
    }

    @Test
    fun fullFlowExtractsHashesUploadsVerifiesAndCreatesJobWithProgress() = runTest {
        val h = newHarness()
        login(h)
        val observed = mutableListOf<AiUploadTaskState>()
        val collectorScope = CoroutineScope(
            SupervisorJob() + kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler),
        )
        val collector = collectorScope.launch {
            h.coordinator.observe("task-1").filterNotNull().collect { observed += it }
        }
        testScheduler.runCurrent()
        val taskId = startAndWait(h, uploadRequest(danmaku = examples.create.danmaku))
        assertEquals("task-1", taskId)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)

        assertEquals(1, h.extractor.calls.size)
        val audioFile = h.audioFile(demoScope, taskId)
        assertFalse(audioFile.exists())
        assertEquals(1, h.oss.calls.size)
        assertTrue(h.oss.calls.single().second == audioFile || !h.oss.calls.single().second.exists())
        assertEquals(TEST_AUDIO_BYTES.size.toLong(), h.oss.progress.last())

        val declareCall = h.api.declareCalls.single()
        assertEquals(TEST_AUDIO_BYTES.size.toLong(), declareCall.declare.sizeBytes)
        assertEquals(44100, declareCall.declare.sampleRateHz)
        assertEquals(2, declareCall.declare.channels)
        assertEquals(900_000L, declareCall.declare.durationMs)
        assertEquals(sha256HexBytes(TEST_AUDIO_BYTES), declareCall.declare.audioSha256)
        assertEquals(md5Base64(TEST_AUDIO_BYTES), declareCall.declare.contentMd5)
        assertEquals("m4a", declareCall.declare.format)
        assertEquals("audio/mp4", declareCall.declare.mime)
        assertEquals("aac", declareCall.declare.codec)

        assertEquals(1, h.api.completeCalls.size)
        assertEquals("up_demo", h.api.completeCalls.single().second)
        val createCall = h.api.createCalls.single()
        assertTrue(createCall.idempotencyKey != declareCall.idempotencyKey)
        assertEquals("up_demo", createCall.request.uploadId)
        assertEquals("local_demo", createCall.request.source.sourceId)
        assertEquals("demo-fingerprint", createCall.request.source.sourceFingerprint)
        assertEquals(901_000L, createCall.request.source.durationMs)
        assertEquals(1000L, createCall.request.audio.audioOffsetMs)
        assertEquals(900_000L, createCall.request.audio.durationMs)
        assertEquals(sha256HexBytes(TEST_AUDIO_BYTES), createCall.request.audio.audioSha256)
        assertEquals(examples.create.danmaku, createCall.request.danmaku)
        assertEquals(AiCreateOptions("zh", true), createCall.request.options)

        val record = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.Completed, record.phase)
        assertEquals("job_demo", record.jobId)
        assertEquals("up_demo", record.uploadId)
        assertTrue(record.verified)
        assertEquals("local_demo", record.assetId)
        assertEquals("content://media/video/local_demo", record.sourceUri)
        assertNotNull(h.repository.jobSnapshot("job_demo"))
        assertTrue(
            observed.any { state ->
                state is AiUploadTaskState.Working &&
                    state.stage == AiAudioUploadStage.Uploading &&
                    state.processedBytes == TEST_AUDIO_BYTES.size.toLong() &&
                    state.totalBytes == TEST_AUDIO_BYTES.size.toLong()
            },
        )
        collector.cancel()
        collectorScope.cancel()
    }

    @Test
    fun createJobAndPersistedTaskCarryOptionalLiveId() = runTest {
        val liveId = "1341159893559480320"
        val h = newHarness()
        login(h)
        val taskId = startAndWait(h, uploadRequest(liveId = liveId))
        val createCall = h.api.createCalls.single()
        assertEquals(liveId, createCall.request.source.liveId)
        assertEquals(liveId, h.record(demoScope, taskId)?.request?.liveId)

        // 未提供直播 ID 时保持旧请求结构，不向旧服务端发送未知字段。
        val legacy = JSONObject(AiJsonCodec.encodeCreateJob(examples.create))
        assertFalse(legacy.getJSONObject("source").has("live_id"))
    }

    @Test
    fun unsupportedAudioProfileFailsBeforeDeclareAndCleansTemp() = runTest {
        val h = newHarness()
        login(h)
        h.extractor.behavior = { _, file, progress ->
            writeAudio(file, sampleRate = 48000, channels = 2, progress = progress)
        }
        val taskId = startAndWait(h)
        val state = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("unsupported_audio_profile", state.error.code)
        assertFalse(state.retryable)
        assertTrue(h.api.declareCalls.isEmpty())
        assertTrue(h.oss.calls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
        assertFalse(h.audioFile(demoScope, taskId).exists())
    }

    @Test
    fun noAudioCorruptAndStorageFailuresDoNotCallRemote() = runTest {
        val h = newHarness()
        login(h)
        h.extractor.behavior = { _, _, _ ->
            throw AiAudioExtractionException(AiAudioExtractionErrorCode.NoAudioTrack, "没有音轨")
        }
        val noAudioTask = startAndWait(h)
        val noAudio = h.coordinator.observe(noAudioTask).value as AiUploadTaskState.Failed
        assertEquals("no_audio_track", noAudio.error.code)
        assertFalse(noAudio.retryable)

        h.extractor.behavior = { _, _, _ ->
            throw AiAudioExtractionException(AiAudioExtractionErrorCode.CorruptSource, "文件损坏")
        }
        val corruptTask = startAndWait(h, forceNew = true)
        assertEquals(
            "corrupt_source",
            (h.coordinator.observe(corruptTask).value as AiUploadTaskState.Failed).error.code,
        )

        h.extractor.behavior = { _, _, _ ->
            throw AiAudioExtractionException(AiAudioExtractionErrorCode.InsufficientStorage, "存储不足")
        }
        val storageTask = startAndWait(h, forceNew = true)
        val storage = h.coordinator.observe(storageTask).value as AiUploadTaskState.Failed
        assertEquals("insufficient_storage", storage.error.code)
        assertTrue(storage.retryable)
        assertTrue(h.api.declareCalls.isEmpty())
        assertTrue(h.oss.calls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
    }

    @Test
    fun unavailableSourceIsRejectedAndOtherRequestsIsolate() = runTest {
        val h = newHarness()
        login(h)
        h.assets.asset = null
        val rejected = h.coordinator.submit(uploadRequest())
        assertTrue(rejected is AiUploadTaskStart.Rejected)
        assertEquals("source_unavailable", (rejected as AiUploadTaskStart.Rejected).error.code)
        assertTrue(h.records(demoScope).isEmpty())
        assertTrue(h.extractor.calls.isEmpty())
    }

    @Test
    fun lostOssResponseRecoversByCompleteWithoutSecondPut() = runTest {
        val h = newHarness()
        login(h)
        h.oss.behavior = { _, file, onProgress ->
            onProgress(file.length())
            AiOssPutOutcome.Failed(null, retryable = true, message = "超时")
        }
        val taskId = startAndWait(h)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.completeCalls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun missingObjectAfterTimeoutRetriesPutThenVerifiesAndCreates() = runTest {
        val h = newHarness()
        login(h)
        var puts = 0
        h.oss.behavior = { _, file, onProgress ->
            puts++
            onProgress(file.length())
            if (puts == 1) AiOssPutOutcome.Failed(null, retryable = true, message = "超时") else AiOssPutOutcome.Uploaded
        }
        var completes = 0
        h.api.onComplete = { _, _, uploadId ->
            completes++
            if (completes == 1) {
                AiCallResult.Failure(
                    AiFailure.Api(409, AiErrorInfo("upload_missing", "未找到上传对象", true, "req_missing")),
                )
            } else {
                AiCallResult.Success(
                    examples.verified.copy(
                        uploadId = uploadId,
                        sizeBytes = h.declaredSize,
                        bindUntilMs = h.now + 120_000L,
                    ),
                )
            }
        }
        val taskId = startAndWait(h)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.oss.calls.size)
        assertEquals(2, h.api.completeCalls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun objectExistsOnlyVerifiesWithoutOverwriting() = runTest {
        val h = newHarness()
        login(h)
        h.oss.behavior = { _, _, _ -> AiOssPutOutcome.ObjectExists }
        val taskId = startAndWait(h)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.completeCalls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun expiredGrantFailsWithoutPutAndResumeRequestsNewDeclarationKey() = runTest {
        val h = newHarness()
        login(h)
        var declares = 0
        h.api.onDeclare = { _, _, _, declare ->
            declares++
            h.declaredSizeRef[0] = declare.sizeBytes
            val expires = if (declares == 1) h.now - 1 else h.now + 60_000L
            AiCallResult.Success(
                examples.grant.copy(uploadId = "up_demo", sizeBytes = declare.sizeBytes, expiresAtMs = expires),
            )
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("upload_expired", failed.error.code)
        assertTrue(failed.retryable)
        assertTrue(h.oss.calls.isEmpty())
        assertEquals(1, h.api.declareCalls.size)
        val record = h.record(demoScope, taskId)!!
        assertEquals(2, record.declareAttempt)
        assertNull(record.uploadId)
        assertTrue(h.audioFile(demoScope, taskId).exists())

        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.api.declareCalls.size)
        assertTrue(h.api.declareCalls[0].idempotencyKey != h.api.declareCalls[1].idempotencyKey)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun expiredBindAfterVerifyFailsWithoutCreateAndResumeReuploads() = runTest {
        val h = newHarness()
        login(h)
        h.api.onComplete = { _, _, uploadId ->
            AiCallResult.Success(
                examples.verified.copy(
                    uploadId = uploadId,
                    sizeBytes = h.declaredSize,
                    bindUntilMs = h.now - 1L,
                ),
            )
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("upload_bind_expired", failed.error.code)
        assertTrue(failed.retryable)
        assertTrue(h.api.createCalls.isEmpty())
        val record = h.record(demoScope, taskId)!!
        assertEquals(2, record.declareAttempt)
        assertFalse(record.verified)
        assertTrue(h.audioFile(demoScope, taskId).exists())

        h.api.onComplete = { _, _, uploadId ->
            AiCallResult.Success(
                examples.verified.copy(
                    uploadId = uploadId,
                    sizeBytes = h.declaredSize,
                    bindUntilMs = h.now + 120_000L,
                ),
            )
        }
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.api.declareCalls.size)
        assertEquals(2, h.oss.calls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun retryableDeclareFailureRetainsAudioAndResumesWithSameKey() = runTest {
        val h = newHarness()
        login(h)
        var declares = 0
        val defaultDeclare = h.api.onDeclare
        h.api.onDeclare = { s, t, k, declare ->
            declares++
            if (declares == 1) {
                AiCallResult.Failure(AiFailure.Network("offline"))
            } else {
                defaultDeclare(s, t, k, declare)
            }
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("network", failed.error.code)
        assertTrue(failed.retryable)
        assertTrue(h.audioFile(demoScope, taskId).exists())
        assertEquals(1, h.api.declareCalls.size)

        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.api.declareCalls.size)
        assertEquals(
            h.api.declareCalls[0].idempotencyKey,
            h.api.declareCalls[1].idempotencyKey,
        )
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun nonRetryableOssFailureCleansTempAndDisallowsResume() = runTest {
        val h = newHarness()
        login(h)
        h.oss.behavior = { _, _, _ ->
            AiOssPutOutcome.Failed(302, retryable = false, message = "OSS 禁止重定向")
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("oss_upload_failed", failed.error.code)
        assertFalse(failed.retryable)
        assertTrue(h.api.completeCalls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
        assertFalse(h.audioFile(demoScope, taskId).exists())
        assertFalse(h.coordinator.resume(taskId))
        val record = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.Failed, record.phase)
        assertFalse(record.errorRetryable)
    }

    @Test
    fun duplicateSubmitReusesActiveAndCompletedTaskWithoutDuplicateJob() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<Unit>()
        val defaultBehavior = h.extractor.behavior
        h.extractor.behavior = { asset, file, progress ->
            gate.await()
            defaultBehavior(asset, file, progress)
        }
        val first = h.coordinator.submit(uploadRequest())
        assertTrue(first is AiUploadTaskStart.Started)
        val taskId = (first as AiUploadTaskStart.Started).taskId
        testScheduler.runCurrent()
        val second = h.coordinator.submit(uploadRequest())
        assertTrue(second is AiUploadTaskStart.Started)
        assertEquals(taskId, (second as AiUploadTaskStart.Started).taskId)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.api.declareCalls.size)
        assertEquals(1, h.api.completeCalls.size)
        assertEquals(1, h.api.createCalls.size)

        val third = h.coordinator.submit(uploadRequest())
        assertTrue(third is AiUploadTaskStart.Started)
        assertEquals(taskId, (third as AiUploadTaskStart.Started).taskId)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), (third as AiUploadTaskStart.Started).state)
        assertTrue(h.extractor.calls.size == 1)
        assertTrue(h.api.createCalls.size == 1)
    }

    @Test
    fun cancelDuringUploadCleansTempAndLeavesSourceUntouched() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<Unit>()
        h.oss.behavior = { _, _, _ ->
            gate.await()
            AiOssPutOutcome.Uploaded
        }
        val started = h.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (h.oss.calls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        val audioFile = h.audioFile(demoScope, taskId)
        assertTrue(audioFile.exists())
        cancelAndSettle(h, taskId)
        assertEquals(AiUploadTaskState.Cancelled(taskId), h.coordinator.observe(taskId).value)
        assertFalse(audioFile.exists())
        assertTrue(h.assets.asset?.available == true)
        assertTrue(h.api.createCalls.isEmpty())
        assertEquals(AiUploadTaskPhase.Cancelled, h.record(demoScope, taskId)?.phase)
    }

    @Test
    fun definitiveOneJobGateRejectionOnFirstCreateFailsWithServerMessageInsteadOfUnknown() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(
                        AiErrorCodes.OneJobLimitReached,
                        "本次授权仅允许一个分析任务",
                        false,
                        "req_gate",
                    ),
                ),
            )
        }
        val taskId = startAndWait(h)
        val state = h.coordinator.observe(taskId).value
        assertTrue("expected Failed but was $state", state is AiUploadTaskState.Failed)
        state as AiUploadTaskState.Failed
        assertEquals(AiAudioUploadStage.CreatingJob, state.stage)
        assertEquals(AiErrorCodes.OneJobLimitReached, state.error.code)
        assertEquals("本次授权仅允许一个分析任务", state.error.message)
        assertFalse(state.retryable)
        assertFalse(state.needsVerification)
        val record = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.Failed, record.phase)
        assertFalse(record.createOutcomeUnknown)
        assertEquals(AiErrorCodes.OneJobLimitReached, record.errorCode)
        assertNull(record.jobId)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun ambiguousConflict409OnFirstCreateStillRequiresVerification() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(
                        AiErrorCodes.IdempotencyConflict,
                        "请求内容已改变",
                        false,
                        "req_conflict",
                    ),
                ),
            )
        }
        val taskId = startAndWait(h)
        val state = h.coordinator.observe(taskId).value
        assertTrue(state is AiUploadTaskState.Interrupted)
        assertTrue((state as AiUploadTaskState.Interrupted).needsVerification)
        val record = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.NeedsVerification, record.phase)
        assertTrue(record.createOutcomeUnknown)
        assertEquals(AiErrorCodes.IdempotencyConflict, record.errorCode)
    }

    @Test
    fun cancelDuringCreateKeepsInterruptedAndSameKeyOnResume() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        h.api.onCreate = { _, _, _, _ -> gate.await() }
        val started = h.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (h.api.createCalls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        val createKey = h.api.createCalls.single().idempotencyKey
        cancelAndSettle(h, taskId)
        val interrupted = h.coordinator.observe(taskId).value
        assertTrue(interrupted is AiUploadTaskState.Interrupted)
        assertEquals(AiAudioUploadStage.CreatingJob, (interrupted as AiUploadTaskState.Interrupted).stage)
        assertTrue(interrupted.recoverable)
        assertEquals(AiUploadTaskPhase.Interrupted, h.record(demoScope, taskId)?.phase)
        val journalAfterCancel = h.journal
        assertTrue(journalAfterCancel is InMemoryAiOperationJournal)
        assertTrue((journalAfterCancel as InMemoryAiOperationJournal).recordsFor(demoScope).isNotEmpty())

        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(409, AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal")),
            )
        }
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        val pendingVerification = h.coordinator.observe(taskId).value
        assertTrue(pendingVerification is AiUploadTaskState.Interrupted)
        assertEquals(AiUploadTaskPhase.NeedsVerification, h.record(demoScope, taskId)?.phase)
        assertTrue(h.record(demoScope, taskId)?.createOutcomeUnknown == true)
        assertEquals(2, h.api.createCalls.size)
        assertEquals(createKey, h.api.createCalls.last().idempotencyKey)
        val records = (journalAfterCancel as InMemoryAiOperationJournal).recordsFor(demoScope)
        val createRecord = records.single { it.operationId == "create-job:$taskId" }
        assertEquals(createKey, createRecord.idempotencyKey)
        assertEquals(AiOperationState.Pending, createRecord.state)
        assertTrue(createRecord.uncertain)
    }

    @Test
    fun accountSwitchDuringUploadPreventsNewAccountRequestsAndResumeWorksAfterReturn() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<Unit>()
        h.oss.behavior = { _, _, _ ->
            gate.await()
            AiOssPutOutcome.Uploaded
        }
        val started = h.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (h.oss.calls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        login(h, "bob")
        assertEquals(bobScope, (h.repository.session.value as AiSessionState.Active).scope)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        // 旧账号迟到结果只写入原账号持久记录，不发布到新账号公开状态。
        assertNull(h.coordinator.observe(taskId).value)
        assertTrue(h.coordinator.states.value.isEmpty())
        val failedRecord = h.record(demoScope, taskId)!!
        assertEquals("session_changed", failedRecord.errorCode)
        assertTrue(failedRecord.errorRetryable)
        assertTrue(h.api.completeCalls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
        assertNull(h.record(bobScope, taskId))

        login(h, "demo")
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.completeCalls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun processRestartRestoresTaskAndResumesWithPersistedIdempotencyKey() = runTest {
        val root = tempFolder.newFolder("restart")
        val fileJournal = FileAiOperationJournal(File(root, "journal"), Dispatchers.Unconfined)
        val fileStore = FileAiUploadTaskStore(File(root, "tasks"), Dispatchers.Unconfined)
        val sharedCredentials = InMemoryAiCredentialStore()
        val sharedSnapshots = InMemoryAiSnapshotStore()

        val api1 = ScriptedAiMobileApi()
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        val process1Scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler))
        val h1 = newHarness(
            journal = fileJournal,
            taskStore = fileStore,
            credentialStore = sharedCredentials,
            snapshots = sharedSnapshots,
            api = api1,
            root = root,
            taskScope = process1Scope,
            keyPrefix = "key1",
        )
        api1.onCreate = { _, _, _, _ -> gate.await() }
        login(h1)
        val started = h1.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (api1.createCalls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        val persistedKey = api1.createCalls.single().idempotencyKey
        // 模拟进程在远端创建响应前退出：任务作用域终止而非用户取消。
        process1Scope.cancel()
        testScheduler.advanceUntilIdle()
        val storedBefore = ((fileStore.load(demoScope, taskId) as AiUploadTaskLoadResult.Found).record)
        assertEquals(AiUploadTaskPhase.CreatingJob, storedBefore.phase)
        assertNull(storedBefore.jobId)

        val api2 = ScriptedAiMobileApi()
        val h2 = newHarness(
            journal = fileJournal,
            taskStore = fileStore,
            credentialStore = sharedCredentials,
            snapshots = sharedSnapshots,
            api = api2,
            root = root,
            keyPrefix = "key2",
        )
        api2.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(409, AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal")),
            )
        }
        login(h2)
        val restored = h2.coordinator.restore()
        assertTrue(restored.any { it is AiUploadTaskState.Interrupted && it.taskId == taskId })
        assertTrue(h2.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        val pendingVerification = h2.coordinator.observe(taskId).value
        assertTrue(pendingVerification is AiUploadTaskState.Interrupted)
        assertEquals(1, api2.createCalls.size)
        assertEquals(persistedKey, api2.createCalls.single().idempotencyKey)
        val persistedAfter = fileJournal.load(
            demoScope,
            "CreateJob:create-job:$taskId",
        )
        assertTrue(persistedAfter is com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult.Found)
        val record = (persistedAfter as com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult.Found).record
        assertEquals(persistedKey, record.idempotencyKey)
        assertEquals(AiOperationState.Pending, record.state)
        assertTrue(record.uncertain)
        val taskAfter = (fileStore.load(demoScope, taskId) as AiUploadTaskLoadResult.Found).record
        assertEquals(AiUploadTaskPhase.NeedsVerification, taskAfter.phase)
        assertTrue(taskAfter.createOutcomeUnknown)

        // 即使显式要求新分析，也不得绕过待核验任务生成新任务/新幂等键。
        val resubmit = h2.coordinator.submit(uploadRequest(), forceNew = true)
        assertTrue(resubmit is AiUploadTaskStart.Started)
        assertEquals(taskId, (resubmit as AiUploadTaskStart.Started).taskId)
        assertEquals(1, api2.createCalls.size)

        // 再次恢复仍复用同一幂等操作与原键。
        assertTrue(h2.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(2, api2.createCalls.size)
        assertEquals(persistedKey, api2.createCalls.last().idempotencyKey)
        assertTrue(h2.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)
    }


    @Test
    fun callerScopeCancellationDoesNotCancelBackgroundUploadTask() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<Unit>()
        val defaultBehavior = h.extractor.behavior
        h.extractor.behavior = { asset, file, progress ->
            gate.await()
            defaultBehavior(asset, file, progress)
        }
        var taskId: String? = null
        val callerScope = CoroutineScope(
            SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler),
        )
        val callerJob = callerScope.launch {
            val started = h.coordinator.submit(uploadRequest())
            taskId = (started as AiUploadTaskStart.Started).taskId
        }
        testScheduler.runCurrent()
        val id = requireNotNull(taskId)
        callerJob.cancel()
        callerScope.cancel()
        testScheduler.runCurrent()
        assertTrue(h.coordinator.observe(id).value is AiUploadTaskState.Working)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(id, "job_demo"), h.coordinator.observe(id).value)
        assertEquals(1, h.api.createCalls.size)
    }


    @Test
    fun concurrentSameRequestSubmitGatedOnStoreListCreatesOnlyOneTask() = runTest {
        val gated = GatedUploadTaskStore(InMemoryAiUploadTaskStore())
        val h = newHarness(taskStore = gated)
        login(h)
        val listGate = CompletableDeferred<Unit>()
        gated.listGate = listGate
        val first = async { h.coordinator.submit(uploadRequest()) }
        withTimeout(2000) { gated.listEntered.await() }
        val second = async { h.coordinator.submit(uploadRequest()) }
        testScheduler.runCurrent()
        listGate.complete(Unit)
        testScheduler.advanceUntilIdle()
        val firstStart = first.await() as AiUploadTaskStart.Started
        val secondStart = second.await() as AiUploadTaskStart.Started
        assertEquals(firstStart.taskId, secondStart.taskId)
        assertEquals(1, h.records(demoScope).size)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.api.declareCalls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun concurrentSameRequestSubmitGatedOnStoreSaveCreatesOnlyOneTask() = runTest {
        val gated = GatedUploadTaskStore(InMemoryAiUploadTaskStore())
        val h = newHarness(taskStore = gated)
        login(h)
        val saveGate = CompletableDeferred<Unit>()
        gated.saveGate = saveGate
        gated.saveEntered = CompletableDeferred()
        val first = async { h.coordinator.submit(uploadRequest()) }
        withTimeout(2000) { gated.saveEntered!!.await() }
        val second = async { h.coordinator.submit(uploadRequest()) }
        testScheduler.runCurrent()
        saveGate.complete(Unit)
        testScheduler.advanceUntilIdle()
        val firstStart = first.await() as AiUploadTaskStart.Started
        val secondStart = second.await() as AiUploadTaskStart.Started
        assertEquals(firstStart.taskId, secondStart.taskId)
        assertEquals(1, h.records(demoScope).size)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun concurrentResumeStartsSingleWorker() = runTest {
        val gated = GatedUploadTaskStore(InMemoryAiUploadTaskStore())
        val h = newHarness(taskStore = gated)
        login(h)
        var declareAttempts = 0
        val declareGate = CompletableDeferred<Unit>()
        val defaultDeclare = h.api.onDeclare
        h.api.onDeclare = { s, t, k, declare ->
            declareAttempts++
            if (declareAttempts == 1) {
                AiCallResult.Failure(AiFailure.Network("offline"))
            } else {
                declareGate.await()
                defaultDeclare(s, t, k, declare)
            }
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertTrue(failed.retryable)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.api.declareCalls.size)

        val saveGate = CompletableDeferred<Unit>()
        gated.saveGate = saveGate
        gated.saveEntered = CompletableDeferred()
        val first = async { h.coordinator.resume(taskId) }
        withTimeout(2000) { gated.saveEntered!!.await() }
        val second = async { h.coordinator.resume(taskId) }
        testScheduler.runCurrent()
        saveGate.complete(Unit)
        testScheduler.runCurrent()
        assertTrue(first.await())
        assertTrue(second.await())
        declareGate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(2, h.api.declareCalls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.createCalls.size)
    }

    @Test
    fun differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately() = runTest {
        val h = newHarness()
        login(h, "demo")
        val taskId = startAndWait(h)
        assertTrue(h.coordinator.states.value.containsKey(taskId))
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Completed)

        login(h, "bob")
        assertTrue(h.coordinator.states.value.isEmpty())
        assertNull(h.coordinator.observe(taskId).value)
        assertTrue(h.coordinator.restore().isEmpty())
        assertFalse(h.coordinator.resume(taskId))
        h.coordinator.cancel(taskId)
        assertEquals(
            AiUploadTaskState.Completed(taskId, "job_demo"),
            h.record(demoScope, taskId)?.let { AiUploadTaskState.Completed(taskId, it.jobId!!) },
        )

        login(h, "demo")
        val restored = h.coordinator.restore()
        assertEquals(listOf<AiUploadTaskState>(AiUploadTaskState.Completed(taskId, "job_demo")), restored)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)

        assertTrue(h.repository.logout() is AiCallResult.Success)
        assertTrue(h.coordinator.states.value.isEmpty())
        assertNull(h.coordinator.observe(taskId).value)
    }

    @Test
    fun newAccountCannotCancelOldAccountActiveTask() = runTest {
        val h = newHarness()
        login(h, "demo")
        val gate = CompletableDeferred<Unit>()
        h.oss.behavior = { _, _, _ ->
            gate.await()
            AiOssPutOutcome.Uploaded
        }
        val started = h.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (h.oss.calls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        login(h, "bob")
        h.coordinator.cancel(taskId)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        val oldRecord = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.Failed, oldRecord.phase)
        assertEquals("session_changed", oldRecord.errorCode)
        assertTrue(h.coordinator.states.value.isEmpty())
        assertNull(h.record(bobScope, taskId))
        assertTrue(h.api.createCalls.isEmpty())
    }

    @Test
    fun cancelAfterCreateSentRecoversWithoutSourceOrAudio() = runTest {
        val h = newHarness()
        login(h)
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        h.api.onCreate = { _, _, _, _ -> gate.await() }
        val started = h.coordinator.submit(uploadRequest())
        val taskId = (started as AiUploadTaskStart.Started).taskId
        withTimeout(2000) {
            while (h.api.createCalls.isEmpty()) {
                testScheduler.runCurrent()
                yield()
            }
        }
        val createKey = h.api.createCalls.single().idempotencyKey
        val originalRequest = h.api.createCalls.single().request
        cancelAndSettle(h, taskId)
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)
        val cancelledRecord = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.Interrupted, cancelledRecord.phase)
        assertTrue(cancelledRecord.createOutcomeUnknown)
        assertTrue(cancelledRecord.createAttempted)
        assertNotNull(cancelledRecord.createRequestSnapshot)

        // 原片与本地音频均不可用，仍应使用持久化的创建请求和原幂等键恢复。
        val audioFile = h.audioFile(demoScope, taskId)
        h.assets.asset = null
        h.files.deleteTaskFiles(demoScope, taskId)
        assertFalse(audioFile.exists())
        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Success(examples.status.copy(jobId = "job_demo"))
        }
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.completeCalls.size)
        assertEquals(2, h.api.createCalls.size)
        assertEquals(createKey, h.api.createCalls.last().idempotencyKey)
        assertEquals(originalRequest, h.api.createCalls.last().request)
        assertEquals(AiJsonCodec.encodeCreateJob(originalRequest), h.record(demoScope, taskId)?.createRequestSnapshot)
    }

    @Test
    fun knownJobIdRestoresWithoutExtractingOrCreating() = runTest {
        val h = newHarness()
        login(h)
        val request = uploadRequest()
        val record = AiUploadTaskRecord(
            taskId = "task-known",
            assetId = "local_demo",
            sourceId = "local_demo",
            sourceFingerprint = "demo-fingerprint",
            sourceDurationMs = 901000L,
            sourceUri = null,
            request = request,
            phase = AiUploadTaskPhase.CreatingJob,
            audio = AiUploadTaskAudio(examples.declare, audioOffsetMs = 1000L),
            uploadId = "up_demo",
            uploadAttempted = true,
            verified = true,
            createAttempted = true,
            createOutcomeUnknown = true,
            jobId = "job_known",
            updatedAtMs = 1L,
        )
        h.taskStore.save(demoScope, record)
        h.assets.asset = null
        h.files.deleteTaskFiles(demoScope, "task-known")

        val restored = h.coordinator.restore()
        assertEquals(listOf<AiUploadTaskState>(AiUploadTaskState.Completed("task-known", "job_known")), restored)
        assertEquals(AiUploadTaskPhase.Completed, h.record(demoScope, "task-known")?.phase)
        assertEquals(AiUploadTaskState.Completed("task-known", "job_known"), h.coordinator.observe("task-known").value)
        assertTrue(h.extractor.calls.isEmpty())
        assertTrue(h.api.declareCalls.isEmpty())
        assertTrue(h.api.completeCalls.isEmpty())
        assertTrue(h.oss.calls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())

        // 原片仍不可用时，重复提交也只能恢复已有 jobId，不得新建任务。
        val resubmit = h.coordinator.submit(request) as AiUploadTaskStart.Started
        assertEquals("task-known", resubmit.taskId)
        assertEquals(AiUploadTaskState.Completed("task-known", "job_known"), resubmit.state)
        assertTrue(h.api.createCalls.isEmpty())

        h.taskStore.save(demoScope, record.copy(taskId = "task-known-resume", jobId = "job_known_2"))
        assertTrue(h.coordinator.resume("task-known-resume"))
        assertEquals(
            AiUploadTaskState.Completed("task-known-resume", "job_known_2"),
            h.coordinator.observe("task-known-resume").value,
        )
        assertTrue(h.extractor.calls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
    }

    @Test
    fun corruptTaskRecordBlocksDuplicateCreationAndRecovery() = runTest {
        val root = tempFolder.newFolder("corrupt-coordinator")
        val fileStore = FileAiUploadTaskStore(File(root, "tasks"), Dispatchers.Unconfined)
        val h = newHarness(taskStore = fileStore, root = root)
        login(h)
        val taskId = startAndWait(h)
        assertEquals(1, h.api.createCalls.size)
        val recordFile = File(root, "tasks").walkTopDown().first { it.isFile }
        recordFile.writeText("{corrupt")
        val extractorCalls = h.extractor.calls.size
        val declareCalls = h.api.declareCalls.size
        val createCalls = h.api.createCalls.size

        val rejected = h.coordinator.submit(uploadRequest(), forceNew = true)
        assertTrue(rejected is AiUploadTaskStart.Rejected)
        assertEquals("local_io", (rejected as AiUploadTaskStart.Rejected).error.code)
        assertFalse(h.coordinator.resume(taskId))
        assertTrue(h.coordinator.restore().isEmpty())
        assertEquals(extractorCalls, h.extractor.calls.size)
        assertEquals(declareCalls, h.api.declareCalls.size)
        assertEquals(createCalls, h.api.createCalls.size)
        assertEquals("{corrupt", recordFile.readText())
    }

    @Test
    fun explicitNewAnalysisRequiresForceNewAndCreatesNewOperation() = runTest {
        val h = newHarness()
        login(h)
        val firstTask = startAndWait(h)
        assertEquals(1, h.api.createCalls.size)
        val firstKey = h.api.createCalls.single().idempotencyKey

        val duplicate = h.coordinator.submit(uploadRequest()) as AiUploadTaskStart.Started
        assertEquals(firstTask, duplicate.taskId)
        assertEquals(AiUploadTaskState.Completed(firstTask, "job_demo"), duplicate.state)
        assertEquals(1, h.api.createCalls.size)

        val explicit = h.coordinator.submit(uploadRequest(), forceNew = true) as AiUploadTaskStart.Started
        assertNotEquals(firstTask, explicit.taskId)
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(explicit.taskId, "job_demo"), h.coordinator.observe(explicit.taskId).value)
        assertEquals(2, h.extractor.calls.size)
        assertEquals(2, h.api.declareCalls.size)
        assertEquals(2, h.api.createCalls.size)
        assertTrue(firstKey != h.api.createCalls.last().idempotencyKey)
        assertEquals(2, h.records(demoScope).size)
    }

    @Test
    fun definiteCreateFailureDefaultsToExistingTaskAndForceNewCreatesNewAnalysis() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(422, AiErrorInfo("unsupported_feature", "不支持该功能", false, "req_422")),
            )
        }
        val firstTask = startAndWait(h)
        val failed = h.coordinator.observe(firstTask).value as AiUploadTaskState.Failed
        assertEquals("unsupported_feature", failed.error.code)
        assertFalse(failed.retryable)
        val record = h.record(demoScope, firstTask)!!
        assertEquals(AiUploadTaskPhase.Failed, record.phase)
        assertFalse(record.createOutcomeUnknown)
        assertEquals(1, h.api.createCalls.size)

        val resubmit = h.coordinator.submit(uploadRequest()) as AiUploadTaskStart.Started
        assertEquals(firstTask, resubmit.taskId)
        assertEquals(1, h.api.createCalls.size)

        val explicit = h.coordinator.submit(uploadRequest(), forceNew = true) as AiUploadTaskStart.Started
        assertNotEquals(firstTask, explicit.taskId)
        testScheduler.advanceUntilIdle()
        assertEquals(2, h.api.createCalls.size)
        assertTrue(h.api.createCalls[0].idempotencyKey != h.api.createCalls[1].idempotencyKey)
    }

    @Test
    fun unknownCreateOutcomeBlocksResubmitAndResumesWithSameKey() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ -> AiCallResult.Failure(AiFailure.Network("timeout")) }
        val taskId = startAndWait(h)
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)
        val record = h.record(demoScope, taskId)!!
        assertEquals(AiUploadTaskPhase.NeedsVerification, record.phase)
        assertTrue(record.createOutcomeUnknown)
        assertEquals(1, h.api.createCalls.size)
        val createKey = h.api.createCalls.single().idempotencyKey

        val resubmit = h.coordinator.submit(uploadRequest(), forceNew = true) as AiUploadTaskStart.Started
        assertEquals(taskId, resubmit.taskId)
        assertEquals(1, h.api.createCalls.size)

        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Success(examples.status.copy(jobId = "job_demo"))
        }
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.api.createCalls.size)
        assertEquals(createKey, h.api.createCalls.last().idempotencyKey)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.oss.calls.size)
    }

    @Test
    fun unknownCreateThenDefinite422OnSameKeyKeepsProtectionAndForceNewCannotBypass() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ -> AiCallResult.Failure(AiFailure.Network("timeout")) }
        val taskId = startAndWait(h)
        assertTrue(h.record(demoScope, taskId)!!.createOutcomeUnknown)
        val createKey = h.api.createCalls.single().idempotencyKey

        h.api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(422, AiErrorInfo("unsupported_feature", "不支持该功能", false, "req_422")),
            )
        }
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(2, h.api.createCalls.size)
        assertEquals(createKey, h.api.createCalls.last().idempotencyKey)

        val record = h.record(demoScope, taskId)!!
        assertTrue("422 after unknown must not clear the unknown outcome", record.createOutcomeUnknown)
        assertEquals(AiUploadTaskPhase.NeedsVerification, record.phase)
        assertTrue(record.errorRetryable)
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)

        val plain = h.coordinator.submit(uploadRequest()) as AiUploadTaskStart.Started
        assertEquals(taskId, plain.taskId)
        val forced = h.coordinator.submit(uploadRequest(), forceNew = true) as AiUploadTaskStart.Started
        assertEquals(taskId, forced.taskId)
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.records(demoScope).size)
        assertEquals(2, h.api.createCalls.size)
        assertEquals(1, h.extractor.calls.size)
    }

    @Test
    fun repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest() = runTest {
        val h = newHarness()
        login(h)
        var attempts = 0
        h.api.onCreate = { _, _, _, _ ->
            attempts += 1
            AiCallResult.Failure(AiFailure.Network("timeout"))
        }
        val taskId = startAndWait(h, uploadRequest(highlights = true))
        val originalCall = h.api.createCalls.single()
        val originalKey = originalCall.idempotencyKey
        assertTrue(h.record(demoScope, taskId)!!.createOutcomeUnknown)

        // 上传完成后用户又改了选项再进入：不能借新参数重新创建，仍受待核验保护。
        val changed = h.coordinator.submit(uploadRequest(highlights = false), forceNew = true)
        assertTrue(changed is AiUploadTaskStart.Rejected)
        assertEquals("create_pending_verification", (changed as AiUploadTaskStart.Rejected).error.code)
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.api.createCalls.size)

        // D14：核验请求连续两次超时，均保持 unknown，复用同一键与冻结参数，不重复上传/提取。
        repeat(2) {
            assertTrue(h.coordinator.resume(taskId))
            testScheduler.advanceUntilIdle()
        }
        assertEquals(3, attempts)
        assertEquals(3, h.api.createCalls.size)
        assertEquals("同一任务只能复用原幂等键", setOf(originalKey), h.api.createCalls.map { it.idempotencyKey }.toSet())
        assertTrue(
            "核验必须复用冻结的原始请求参数",
            h.api.createCalls.all { it.request == originalCall.request },
        )
        val record = h.record(demoScope, taskId)!!
        assertTrue(record.createOutcomeUnknown)
        assertEquals(AiUploadTaskPhase.NeedsVerification, record.phase)
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.records(demoScope).size)
    }

    @Test
    fun completeObjectMismatchFailsWithoutCreatingJobAndReplayDoesNotRePut() = runTest {
        val h = newHarness()
        login(h)
        h.api.onComplete = { _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(422, AiErrorInfo("object_mismatch", "对象与声明不一致", false, "req_mismatch")),
            )
        }
        val taskId = startAndWait(h)
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("object_mismatch", failed.error.code)
        assertTrue(h.api.createCalls.isEmpty())
        assertFalse(h.audioFile(demoScope, taskId).exists())
        val putsBefore = h.oss.calls.size
        // 双击或重放提交只复用原任务，不会再次 PUT 或创建分析任务。
        val replay = h.coordinator.submit(uploadRequest()) as AiUploadTaskStart.Started
        assertEquals(taskId, replay.taskId)
        testScheduler.advanceUntilIdle()
        assertEquals(putsBefore, h.oss.calls.size)
        assertTrue(h.api.createCalls.isEmpty())
    }

    @Test
    fun multipleConcurrentSameRequestSubmitsCreateOnlyOneTaskAndOperation() = runTest {
        val gated = GatedUploadTaskStore(InMemoryAiUploadTaskStore())
        val h = newHarness(taskStore = gated)
        login(h)
        val listGate = CompletableDeferred<Unit>()
        gated.listGate = listGate
        val submits = List(5) { async { h.coordinator.submit(uploadRequest()) } }
        withTimeout(2000) { gated.listEntered.await() }
        listGate.complete(Unit)
        testScheduler.advanceUntilIdle()
        val starts = submits.map { it.await() as AiUploadTaskStart.Started }
        assertEquals(1, starts.map { it.taskId }.distinct().size)
        val taskId = starts.first().taskId
        assertEquals(1, h.records(demoScope).size)
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.api.declareCalls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(1, h.api.createCalls.size)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
    }

    @Test
    fun sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey() = runTest {
        val h = newHarness()
        login(h, "demo")
        val demoTask = startAndWait(h)
        val demoRecord = h.record(demoScope, demoTask)!!
        val demoKey = h.api.createCalls.single().idempotencyKey

        login(h, "bob")
        assertNull(h.coordinator.observe(demoTask).value)
        assertTrue(h.coordinator.states.value.isEmpty())
        assertTrue(h.coordinator.restore().isEmpty())

        val bobTask = (h.coordinator.submit(uploadRequest()) as AiUploadTaskStart.Started).taskId
        testScheduler.advanceUntilIdle()
        assertNotEquals(demoTask, bobTask)
        assertEquals(AiUploadTaskState.Completed(bobTask, "job_demo"), h.coordinator.observe(bobTask).value)
        assertEquals(listOf(demoTask), h.records(demoScope).map { it.taskId })
        assertEquals(listOf(bobTask), h.records(bobScope).map { it.taskId })
        assertEquals(demoRecord, h.record(demoScope, demoTask))
        assertEquals(2, h.api.createCalls.size)
        assertEquals("token-demo", h.api.createCalls[0].token)
        assertEquals("token-bob", h.api.createCalls[1].token)
        assertNotEquals(demoKey, h.api.createCalls[1].idempotencyKey)
        assertEquals(2, h.extractor.calls.size)
        assertEquals(2, h.oss.calls.size)
        assertFalse(h.coordinator.resume(demoTask))
        h.coordinator.cancel(demoTask)
        assertEquals(demoRecord, h.record(demoScope, demoTask))
        assertEquals(2, h.api.createCalls.size)
    }

    @Test
    fun serverCreatedJobWithLostResponseRecoversSameJobUsingSameKey() = runTest {
        val h = newHarness()
        login(h)
        val serverJobs = LinkedHashMap<String, String>()
        h.api.onCreate = { _, _, key, _ ->
            val existing = serverJobs[key]
            if (existing != null) {
                AiCallResult.Success(examples.status.copy(jobId = existing))
            } else {
                serverJobs[key] = "job_server_1"
                AiCallResult.Failure(AiFailure.Network("response lost after server accepted"))
            }
        }
        val taskId = startAndWait(h)
        assertEquals(1, serverJobs.size)
        assertEquals(AiUploadTaskPhase.NeedsVerification, h.record(demoScope, taskId)?.phase)
        assertTrue(h.record(demoScope, taskId)?.createOutcomeUnknown == true)
        assertTrue(h.coordinator.observe(taskId).value is AiUploadTaskState.Interrupted)
        val key = h.api.createCalls.single().idempotencyKey
        val originalRequest = h.api.createCalls.single().request

        assertTrue(h.coordinator.resume(taskId))
        testScheduler.advanceUntilIdle()
        assertEquals(1, serverJobs.size)
        assertEquals("job_server_1", serverJobs[key])
        assertEquals(2, h.api.createCalls.size)
        assertTrue(h.api.createCalls.all { it.idempotencyKey == key })
        assertTrue(h.api.createCalls.all { it.request == originalRequest })
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.oss.calls.size)
        assertEquals(AiUploadTaskState.Completed(taskId, "job_server_1"), h.coordinator.observe(taskId).value)
        assertEquals(AiUploadTaskPhase.Completed, h.record(demoScope, taskId)?.phase)
    }

    @Test
    fun submitWhileResumeInFlightReusesSameTaskAndOperationKey() = runTest {
        val h = newHarness()
        login(h)
        h.api.onCreate = { _, _, _, _ -> AiCallResult.Failure(AiFailure.Network("timeout")) }
        val taskId = startAndWait(h)
        val createKey = h.api.createCalls.single().idempotencyKey
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        h.api.onCreate = { _, _, _, _ -> gate.await() }

        assertTrue(h.coordinator.resume(taskId))
        withTimeout(2000) {
            while (h.api.createCalls.size < 2) {
                testScheduler.runCurrent()
                yield()
            }
        }
        val started = h.coordinator.submit(uploadRequest(), forceNew = true) as AiUploadTaskStart.Started
        assertEquals(taskId, started.taskId)
        assertTrue(h.coordinator.resume(taskId))
        testScheduler.runCurrent()
        assertEquals(1, h.records(demoScope).size)
        assertEquals(2, h.api.createCalls.size)

        gate.complete(AiCallResult.Success(examples.status.copy(jobId = "job_demo")))
        testScheduler.advanceUntilIdle()
        assertEquals(AiUploadTaskState.Completed(taskId, "job_demo"), h.coordinator.observe(taskId).value)
        assertEquals(2, h.api.createCalls.size)
        assertTrue(h.api.createCalls.all { it.idempotencyKey == createKey })
        assertEquals(1, h.extractor.calls.size)
        assertEquals(1, h.oss.calls.size)
    }

    private suspend fun writeAudio(
        file: File,
        bytes: ByteArray = TEST_AUDIO_BYTES,
        sampleRate: Int = 44100,
        channels: Int = 2,
        durationMs: Long = 900_000L,
        offsetMs: Long = 1000L,
        progress: (AiAudioExtractionProgress) -> Unit,
    ): AiExtractedAudio {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        progress(AiAudioExtractionProgress(bytes.size.toLong(), bytes.size.toLong()))
        return AiExtractedAudio(
            outputPath = file.absolutePath,
            sampleRateHz = sampleRate,
            channelCount = channels,
            durationMs = durationMs,
            audioOffsetMs = offsetMs,
            outputBytes = bytes.size.toLong(),
            sampleCount = 1L,
        )
    }

    private fun sha256HexBytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun md5Base64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(bytes))

    private fun videoAsset() = VideoAsset(
        id = "local_demo",
        fingerprint = "demo-fingerprint",
        access = VideoAssetAccess.Uri("content://media/video/local_demo"),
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

    private class FakeVideoAssets(var asset: VideoAsset?) : VideoAssets {
        override suspend fun lease(id: String): VideoLease? {
            val current = asset?.takeIf { it.id == id } ?: return null
            return VideoLease(current) {}
        }

        override suspend fun verify(id: String): VideoAsset? = asset?.takeIf { it.id == id }

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("not used")

        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (ImportVideoProgress) -> Unit,
        ): VideoAsset = error("not used")

        override suspend fun remove(id: String) = Unit

        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset =
            error("not used")

        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
    }

    private class FakeAiAudioExtractor : AiAudioExtractor {
        val calls = mutableListOf<Pair<VideoAsset, File>>()
        var behavior: suspend (
            VideoAsset,
            File,
            (AiAudioExtractionProgress) -> Unit,
        ) -> AiExtractedAudio = { _, file, progress ->
            file.parentFile?.mkdirs()
            file.writeBytes(TEST_AUDIO_BYTES)
            progress(AiAudioExtractionProgress(TEST_AUDIO_BYTES.size.toLong(), TEST_AUDIO_BYTES.size.toLong()))
            AiExtractedAudio(
                outputPath = file.absolutePath,
                sampleRateHz = 44100,
                channelCount = 2,
                durationMs = 900_000L,
                audioOffsetMs = 1000L,
                outputBytes = TEST_AUDIO_BYTES.size.toLong(),
                sampleCount = 1L,
            )
        }

        override suspend fun extract(
            asset: VideoAsset,
            targetFile: File,
            onProgress: (AiAudioExtractionProgress) -> Unit,
        ): AiExtractedAudio {
            calls += asset to targetFile
            return behavior(asset, targetFile, onProgress)
        }
    }

    private class FakeAiOssClient : AiOssClient {
        val calls = mutableListOf<Pair<AiUploadGrant, File>>()
        val progress = mutableListOf<Long>()
        var behavior: suspend (AiUploadGrant, File, (Long) -> Unit) -> AiOssPutOutcome = { _, file, onProgress ->
            onProgress(file.length())
            AiOssPutOutcome.Uploaded
        }

        override suspend fun put(
            grant: AiUploadGrant,
            file: File,
            onProgress: (Long) -> Unit,
        ): AiOssPutOutcome {
            calls += grant to file
            return behavior(grant, file) { bytes ->
                progress += bytes
                onProgress(bytes)
            }
        }
    }

    private companion object {
        val TEST_AUDIO_BYTES = ByteArray(64) { index -> (index + 1).toByte() }
    }
    private class GatedUploadTaskStore(private val delegate: AiUploadTaskStore) : AiUploadTaskStore {
        var listGate: CompletableDeferred<Unit>? = null
        var saveGate: CompletableDeferred<Unit>? = null
        val listEntered = CompletableDeferred<Unit>()
        var saveEntered: CompletableDeferred<Unit>? = null

        override suspend fun save(scope: AiAccountScope, record: AiUploadTaskRecord) {
            val gate = saveGate
            if (gate != null) {
                saveEntered?.complete(Unit)
                gate.await()
            }
            delegate.save(scope, record)
        }

        override suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskLoadResult =
            delegate.load(scope, taskId)

        override suspend fun list(scope: AiAccountScope): AiUploadTaskListResult {
            val gate = listGate
            if (gate != null) {
                listEntered.complete(Unit)
                gate.await()
            }
            return delegate.list(scope)
        }

        override suspend fun delete(scope: AiAccountScope, taskId: String) {
            delegate.delete(scope, taskId)
        }
    }

}
