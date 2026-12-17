package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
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
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
    ) = AiAudioUploadRequest(
        assetId = "local_demo",
        danmaku = danmaku,
        options = AiCreateOptions("zh", highlights),
    )

    private suspend fun TestScope.startAndWait(h: Harness, request: AiAudioUploadRequest = uploadRequest()): String {
        val result = h.coordinator.submit(request)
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

        val record = h.taskStore.load(demoScope, taskId)!!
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
        val corruptTask = startAndWait(h)
        assertEquals(
            "corrupt_source",
            (h.coordinator.observe(corruptTask).value as AiUploadTaskState.Failed).error.code,
        )

        h.extractor.behavior = { _, _, _ ->
            throw AiAudioExtractionException(AiAudioExtractionErrorCode.InsufficientStorage, "存储不足")
        }
        val storageTask = startAndWait(h)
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
        assertTrue(h.taskStore.list(demoScope).isEmpty())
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
        val record = h.taskStore.load(demoScope, taskId)!!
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
        val record = h.taskStore.load(demoScope, taskId)!!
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
        val record = h.taskStore.load(demoScope, taskId)!!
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
        assertEquals(AiUploadTaskPhase.Cancelled, h.taskStore.load(demoScope, taskId)?.phase)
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
        assertEquals(AiUploadTaskPhase.Interrupted, h.taskStore.load(demoScope, taskId)?.phase)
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
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals(AiErrorCodes.TerminalState, failed.error.code)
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
        val failed = h.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals("session_changed", failed.error.code)
        assertTrue(failed.retryable)
        assertTrue(h.api.completeCalls.isEmpty())
        assertTrue(h.api.createCalls.isEmpty())
        assertNull(h.taskStore.load(bobScope, taskId))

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
        val storedBefore = fileStore.load(demoScope, taskId)!!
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
        val failed = h2.coordinator.observe(taskId).value as AiUploadTaskState.Failed
        assertEquals(AiErrorCodes.TerminalState, failed.error.code)
        assertFalse(failed.retryable)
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
        assertEquals(AiUploadTaskPhase.Failed, fileStore.load(demoScope, taskId)?.phase)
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
}
