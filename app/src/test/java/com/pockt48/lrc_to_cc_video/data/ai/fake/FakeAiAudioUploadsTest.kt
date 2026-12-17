package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FakeAiAudioUploadsTest {
    private val examples = AiTestFixtures.examples()
    private val request = AiAudioUploadRequest(
        assetId = "asset-1",
        danmaku = AiDanmaku.None,
        options = AiCreateOptions(language = "zh", highlights = true),
    )

    @Test
    fun unauthenticatedSubmitIsRejected() = runTest {
        val repository = repository()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1", "task-2"),
        )
        val result = uploads.submit(request)
        val rejected = result as AiUploadTaskStart.Rejected
        assertEquals(FakeAiAudioUploads.ERROR_NOT_AUTHENTICATED, rejected.error.code)
        assertFalse(rejected.error.retryable)
        assertTrue(uploads.states.value.isEmpty())
    }

    @Test
    fun defaultSubmitDeduplicatesAndExplicitForceNewCreatesNewTask() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1", "task-2", "task-3"),
        )
        val first = uploads.submit(request) as AiUploadTaskStart.Started
        val duplicate = uploads.submit(request) as AiUploadTaskStart.Started
        assertEquals(first.taskId, duplicate.taskId)
        val explicit = uploads.submit(request, forceNew = true) as AiUploadTaskStart.Started
        assertNotEquals(first.taskId, explicit.taskId)
        runCurrent()
        assertEquals(setOf(first.taskId, explicit.taskId), uploads.states.value.keys)
    }

    @Test
    fun uploadProgressesThroughStagesToCompletedJob() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1"),
        )
        val started = uploads.submit(request) as AiUploadTaskStart.Started
        assertEquals(AiAudioUploadStage.Extracting, (started.state as AiUploadTaskState.Working).stage)
        assertEquals(AiAudioUploadStage.Extracting, (uploads.states.value["task-1"] as AiUploadTaskState.Working).stage)

        advanceTimeBy(11L)
        runCurrent()
        assertEquals(AiAudioUploadStage.Hashing, (uploads.states.value["task-1"] as AiUploadTaskState.Working).stage)

        var sawUploading = false
        for (step in 0 until 20) {
            advanceTimeBy(10L)
            runCurrent()
            val state = uploads.states.value["task-1"]
            if (state is AiUploadTaskState.Working && state.stage == AiAudioUploadStage.Uploading) {
                sawUploading = true
                assertTrue(state.processedBytes <= (state.totalBytes ?: Long.MAX_VALUE))
            }
            if (state is AiUploadTaskState.Completed) break
        }
        assertTrue(sawUploading)
        val completed = uploads.states.value["task-1"] as AiUploadTaskState.Completed
        assertEquals("job_demo", completed.jobId)
        assertEquals(completed, uploads.observe("task-1").value)
    }

    @Test
    fun cancelStopsLocalTaskAndPreventsCompletion() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1"),
        )
        uploads.submit(request) as AiUploadTaskStart.Started
        advanceTimeBy(11L)
        runCurrent()
        uploads.cancel("task-1")
        runCurrent()
        assertTrue(uploads.states.value["task-1"] is AiUploadTaskState.Cancelled)
        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(uploads.states.value["task-1"] is AiUploadTaskState.Cancelled)
    }

    @Test
    fun logoutHidesOldAccountTasksAndAccountSwitchIsolatesVisibility() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1", "task-2"),
        )
        val started = uploads.submit(request) as AiUploadTaskStart.Started
        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(uploads.states.value[started.taskId] is AiUploadTaskState.Completed)

        repository.logout().requireSuccess()
        runCurrent()
        assertTrue(uploads.states.value.isEmpty())
        assertNull(uploads.observe(started.taskId).value)
        uploads.cancel(started.taskId)
        runCurrent()
        assertTrue(uploads.states.value.isEmpty())

        repository.login(AiTestFixtures.server, "other", "secret").requireSuccess()
        runCurrent()
        assertTrue(uploads.states.value.isEmpty())
        assertNull(uploads.observe(started.taskId).value)
        val otherTask = uploads.submit(request) as AiUploadTaskStart.Started
        assertNotEquals(started.taskId, otherTask.taskId)

        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        runCurrent()
        assertEquals(AiUploadTaskState.Completed(started.taskId, "job_demo"), uploads.states.value[started.taskId])
        assertFalse(uploads.states.value.containsKey(otherTask.taskId))
    }

    @Test
    fun switchingAccountCancelsInFlightTaskOfPreviousAccount() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1"),
        )
        uploads.submit(request) as AiUploadTaskStart.Started
        advanceTimeBy(11L)
        runCurrent()
        repository.login(AiTestFixtures.server, "other", "secret").requireSuccess()
        runCurrent()
        assertTrue(uploads.states.value.isEmpty())
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        runCurrent()
        assertTrue(uploads.states.value["task-1"] is AiUploadTaskState.Cancelled)
    }

    @Test
    fun restoreAndResumeOnlyWorkForCurrentAccount() = runTest {
        val repository = repository()
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val uploads = FakeAiAudioUploads(
            repository = repository,
            scope = backgroundScope,
            stepDelayMs = 10L,
            keyGenerator = sequenceIds("task-1"),
        )
        uploads.submit(request)
        runCurrent()
        val restored = uploads.restore()
        assertEquals(1, restored.size)
        assertTrue(restored.single() is AiUploadTaskState.Working)
        assertFalse(uploads.resume("task-1"))
        repository.logout().requireSuccess()
        runCurrent()
        assertTrue(uploads.restore().isEmpty())
        assertFalse(uploads.resume("task-1"))
    }

    private fun repository(): FakeAiRepository = FakeAiRepository(
        examples = examples,
        credentials = mapOf("demo" to "example", "other" to "secret"),
        initialCapabilities = examples.capabilities,
        clock = { AiTestFixtures.BASE_TIME_MS },
        keyGenerator = { "key" },
    )

    private fun sequenceIds(vararg ids: String): () -> String {
        val iterator = ids.iterator()
        return { if (iterator.hasNext()) iterator.next() else "task-extra" }
    }

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value
}
