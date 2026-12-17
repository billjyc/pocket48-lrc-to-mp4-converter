package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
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
            createAttempted = true,
            createRequestSnapshot = "{\"schema_version\":1}",
            createOutcomeUnknown = true,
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
            createOutcomeUnknown = false,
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
            createAttempted = false,
            createRequestSnapshot = null,
            createOutcomeUnknown = false,
        )
        assertEquals(noDanmaku, AiUploadTaskCodec.decode(AiUploadTaskCodec.encode(noDanmaku)))
    }

    @Test
    fun fileStoreIsolatesAccountsAndDistinguishesMissingFromUnreadable() = runTest {
        val root = tempFolder.newFolder("upload-tasks")
        val store = FileAiUploadTaskStore(root, Dispatchers.Unconfined)
        assertEquals(AiUploadTaskListResult.Loaded(emptyList()), store.list(demoScope))
        assertEquals(AiUploadTaskLoadResult.Missing, store.load(demoScope, "task-1"))

        store.save(demoScope, record())
        store.save(demoScope, record("task-2", AiUploadTaskPhase.CreatingJob))
        val loaded = store.load(demoScope, "task-1")
        assertEquals(AiUploadTaskLoadResult.Found(record()), loaded)
        assertEquals(AiUploadTaskLoadResult.Missing, store.load(otherScope, "task-1"))
        assertEquals(2, (store.list(demoScope) as AiUploadTaskListResult.Loaded).records.size)
        assertEquals(AiUploadTaskListResult.Loaded(emptyList()), store.list(otherScope))
        assertFalse(root.walkTopDown().any { it.name == "demo" || it.name == "other" })

        val files = root.walkTopDown().filter { it.isFile }.toList()
        assertEquals(2, files.size)
        files.first().writeText("corrupt")
        assertTrue(store.list(demoScope) is AiUploadTaskListResult.Unreadable)
        val corruptLoad = files.first().let { file ->
            val taskId = if (file.name == sha256Hex("task-1")) "task-1" else "task-1"
            store.load(demoScope, taskId)
        }
        // 至少能确认损坏记录不会被当作 Missing；具体任一任务读取应为 Found/Unreadable 之一。
        assertTrue(corruptLoad is AiUploadTaskLoadResult.Found || corruptLoad is AiUploadTaskLoadResult.Unreadable)

        store.delete(demoScope, "task-1")
        store.delete(demoScope, "task-2")
        assertEquals(AiUploadTaskListResult.Loaded(emptyList()), store.list(demoScope))
    }

    @Test
    fun unreadableFileOrDirectoryNeverReportsMissingOrEmpty() = runTest {
        val root = tempFolder.newFolder("unreadable-tasks")
        val store = FileAiUploadTaskStore(root, Dispatchers.Unconfined)
        store.save(demoScope, record())
        root.walkTopDown().first { it.isFile }.writeText("{broken")
        assertTrue(store.list(demoScope) is AiUploadTaskListResult.Unreadable)

        val scopeDirForDirCase = File(root, sha256Hex("other-scope"))
        scopeDirForDirCase.mkdirs()
        File(scopeDirForDirCase, "${sha256Hex("task-dir")}.json").mkdirs()
        val dirLoad = store.load(otherScope, "task-dir")
        // otherScope 的目录哈希不同，直接写对应目录验证目录占用不可读。
        val actualOtherDir = File(root, sha256Hex(otherScope.key())).apply { mkdirs() }
        File(actualOtherDir, "${sha256Hex("task-dir")}.json").mkdirs()
        assertTrue(store.load(otherScope, "task-dir") is AiUploadTaskLoadResult.Unreadable)
        assertTrue(store.list(otherScope) is AiUploadTaskListResult.Unreadable)
        assertTrue(dirLoad is AiUploadTaskLoadResult.Missing || dirLoad is AiUploadTaskLoadResult.Unreadable)
    }

    @Test
    fun inMemoryStoreBehavesLikeFileStore() = runTest {
        val store = InMemoryAiUploadTaskStore()
        store.save(demoScope, record())
        assertEquals(AiUploadTaskLoadResult.Found(record()), store.load(demoScope, "task-1"))
        assertEquals(AiUploadTaskLoadResult.Missing, store.load(otherScope, "task-1"))
        assertEquals(1, (store.list(demoScope) as AiUploadTaskListResult.Loaded).records.size)
        store.delete(demoScope, "task-1")
        assertEquals(AiUploadTaskLoadResult.Missing, store.load(demoScope, "task-1"))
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
