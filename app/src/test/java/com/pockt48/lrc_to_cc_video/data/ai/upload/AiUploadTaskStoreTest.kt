package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiUploadTaskStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val demoScope = AiAccountScope.of(AiTestFixtures.server, "demo")
    private val otherScope = AiAccountScope.of(AiTestFixtures.server, "other")

    private fun record(taskId: String = "task-1", phase: AiUploadTaskPhase = AiUploadTaskPhase.Verified) =
        AiUploadTaskRecord(
            taskId = taskId,
            assetId = "local_demo",
            sourceId = "local_demo",
            sourceFingerprint = "demo-fingerprint",
            sourceDurationMs = 901000L,
            sourceUri = "content://media/external/video/1",
            request = AiAudioUploadRequest(
                assetId = "local_demo",
                danmaku = examples.create.danmaku,
                options = AiCreateOptions("zh", highlights = true),
            ),
            phase = phase,
            audio = AiUploadTaskAudio(examples.declare, audioOffsetMs = 1000L),
            uploadId = "up_demo",
            declareAttempt = 2,
            uploadAttempted = true,
            verified = true,
            bindUntilMs = 1800085500000L,
            jobId = null,
            errorCode = null,
            errorMessage = null,
            errorRetryable = false,
            errorRequestId = null,
            updatedAtMs = 1234L,
        )

    @Test
    fun codecRoundTripsEveryRecoveryFieldWithoutSecrets() {
        val verified = record()
        val encoded = AiUploadTaskCodec.encode(verified)
        assertEquals(verified, AiUploadTaskCodec.decode(encoded))
        assertFalse(encoded.contains("https://"))
        assertFalse(encoded.contains("Authorization"))
        assertFalse(encoded.contains("access_token"))

        val failed = record("task-2", AiUploadTaskPhase.Failed).copy(
            verified = false,
            bindUntilMs = null,
            errorCode = "upload_expired",
            errorMessage = "上传授权已过期",
            errorRetryable = true,
            errorRequestId = "req_1",
        )
        assertEquals(failed, AiUploadTaskCodec.decode(AiUploadTaskCodec.encode(failed)))

        val noDanmaku = record("task-3").copy(
            request = AiAudioUploadRequest("local_demo", options = AiCreateOptions("zh", highlights = false)),
            audio = null,
            uploadId = null,
            verified = false,
            uploadAttempted = false,
            bindUntilMs = null,
            sourceUri = null,
        )
        assertEquals(noDanmaku, AiUploadTaskCodec.decode(AiUploadTaskCodec.encode(noDanmaku)))
    }

    @Test
    fun fileStoreIsolatesAccountsPersistsListsAndSkipsCorruptRecords() = runTest {
        val root = tempFolder.newFolder("upload-tasks")
        val store = FileAiUploadTaskStore(root, Dispatchers.Unconfined)
        assertTrue(store.list(demoScope).isEmpty())
        assertNull(store.load(demoScope, "task-1"))

        store.save(demoScope, record())
        store.save(demoScope, record("task-2", AiUploadTaskPhase.CreatingJob))
        assertEquals(record(), store.load(demoScope, "task-1"))
        assertNull(store.load(otherScope, "task-1"))
        assertEquals(2, store.list(demoScope).size)
        assertTrue(store.list(otherScope).isEmpty())
        assertFalse(root.walkTopDown().any { it.name == "demo" || it.name == "other" })

        val files = root.walkTopDown().filter { it.isFile }.toList()
        assertEquals(2, files.size)
        files.first().writeText("corrupt")
        assertEquals(1, store.list(demoScope).size)

        store.delete(demoScope, "task-1")
        store.delete(demoScope, "task-2")
        assertTrue(store.list(demoScope).isEmpty())
    }

    @Test
    fun inMemoryStoreBehavesLikeFileStore() = runTest {
        val store = InMemoryAiUploadTaskStore()
        store.save(demoScope, record())
        assertEquals(record(), store.load(demoScope, "task-1"))
        assertNull(store.load(otherScope, "task-1"))
        assertEquals(1, store.list(demoScope).size)
        store.delete(demoScope, "task-1")
        assertNull(store.load(demoScope, "task-1"))
    }

    @Test
    fun audioCacheKeyIncludesFingerprintTrackAndVersion() {
        val files = AiUploadFiles(File(tempFolder.root, "uploads"), Dispatchers.Unconfined)
        val keyA = files.audioCacheKey("fingerprint-a")
        val keyB = files.audioCacheKey("fingerprint-b")
        assertTrue(keyA != keyB)
        assertEquals(keyA, files.audioCacheKey("fingerprint-a"))
        val pathA = files.audioFile(demoScope, "task-1", "fingerprint-a")
        val pathB = files.audioFile(demoScope, "task-1", "fingerprint-b")
        assertTrue(pathA != pathB)
        assertTrue(pathA.name.startsWith(keyA))
    }
}
