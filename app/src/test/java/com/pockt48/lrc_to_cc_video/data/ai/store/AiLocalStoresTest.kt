package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialCipher
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import java.io.File
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiLocalStoresTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val demoScope = AiAccountScope.of(AiTestFixtures.server, "demo")
    private val otherScope = AiAccountScope.of(AiTestFixtures.server, "other")

    @Test
    fun credentialFileStoreEncryptsPersistsAndClears() = runTest {
        val file = tempFolder.newFile("credentials.bin").apply { delete() }
        val store = AiCredentialFileStore(file, ReverseCipher(), Dispatchers.Unconfined)
        val credentials = StoredAiCredentials(demoScope, "secret-token", 123456L)
        assertNull(store.load())

        store.save(credentials)
        assertTrue(file.isFile)
        val raw = file.readText(Charsets.US_ASCII)
        assertFalse(raw.contains("secret-token"))
        assertFalse(raw.contains("demo"))
        assertEquals(credentials, store.load())

        store.clear()
        assertFalse(file.exists())
        assertNull(store.load())
    }

    @Test
    fun credentialFileStoreDiscardsCorruptOrUndecryptableData() = runTest {
        val file = tempFolder.newFile("credentials.bin")
        file.writeText("%%%not-base64%%%")
        val store = AiCredentialFileStore(file, ReverseCipher(), Dispatchers.Unconfined)
        assertNull(store.load())
        assertFalse(file.exists())

        val encrypted = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))
        file.writeText(encrypted)
        val failing = AiCredentialFileStore(file, object : AiCredentialCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
            override fun decrypt(blob: ByteArray): ByteArray = throw IllegalStateException("key invalidated")
        }, Dispatchers.Unconfined)
        assertNull(failing.load())
        assertFalse(file.exists())
    }

    @Test
    fun snapshotStoreIsolatesAccountsAndHandlesCorruptFiles() = runTest {
        val root = tempFolder.newFolder("snapshots")
        val store = FileAiSnapshotStore(root, Dispatchers.Unconfined)
        val snapshot = AiJobSnapshot(
            jobId = "job_demo",
            status = examples.status,
            source = AiSourceIdentity("local_demo", "demo-fingerprint", 901000L),
            result = examples.result,
            resultVersion = 1L,
            resultSyncPending = false,
            updatedAtMs = 100L,
        )
        assertNull(store.load(demoScope, "job_demo"))

        store.save(demoScope, snapshot)
        assertEquals(snapshot, store.load(demoScope, "job_demo"))
        assertNull(store.load(otherScope, "job_demo"))
        assertFalse(root.walkTopDown().any { it.name == "demo" || it.name == "other" })
        assertFalse(root.walkTopDown().any { it.isFile && it.name.endsWith(".tmp") })

        val jobFile = root.walkTopDown().first { it.isFile && it.name.endsWith(".json") }
        jobFile.writeText("corrupt")
        assertNull(store.load(demoScope, "job_demo"))
    }

    @Test
    fun snapshotAndBindingStoresNotifyAfterPersistAndRejectStaleSnapshotsConsistently() = runTest {
        val fileSnapshots = FileAiSnapshotStore(tempFolder.newFolder("snap-files"), Dispatchers.Unconfined)
        val memorySnapshots = InMemoryAiSnapshotStore()
        val stores = listOf(fileSnapshots, memorySnapshots)
        val baseStatus = examples.status.copy(revision = 2L, resultVersion = 1L)
        val base = AiJobSnapshot(
            jobId = "job_demo",
            status = baseStatus,
            source = AiSourceIdentity("local_demo", "demo-fingerprint", 901000L),
            result = examples.result,
            resultVersion = 1L,
            resultSyncPending = false,
            updatedAtMs = 100L,
        )
        val stale = base.copy(status = baseStatus.copy(revision = 1L), updatedAtMs = 50L)
        val newer = base.copy(status = baseStatus.copy(revision = 3L), updatedAtMs = 200L)
        stores.forEach { store ->
            val notifications = java.util.concurrent.atomic.AtomicInteger(0)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                store.changes.collect { notifications.incrementAndGet() }
            }
            store.save(demoScope, base)
            assertEquals(1, notifications.get())
            assertEquals(base, store.load(demoScope, "job_demo"))
            // 旧 revision 覆盖被拒绝且不触发变更通知。
            store.save(demoScope, stale)
            assertEquals(1, notifications.get())
            assertEquals(2L, store.load(demoScope, "job_demo")?.status?.revision)
            store.save(demoScope, newer)
            assertEquals(2, notifications.get())
            assertEquals(3L, store.load(demoScope, "job_demo")?.status?.revision)
            job.cancel()
        }

        val fileBindings = FileAiProjectBindingStore(tempFolder.newFolder("bindings-files"), Dispatchers.Unconfined)
        val memoryBindings = InMemoryAiProjectBindingStore()
        listOf(fileBindings, memoryBindings).forEach { store ->
            val notifications = java.util.concurrent.atomic.AtomicInteger(0)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                store.changes.collect { notifications.incrementAndGet() }
            }
            val binding = AiProjectBinding(
                operationId = "op-1",
                projectId = "project-1",
                assetId = "asset-1",
                fingerprint = "fp-1",
                taskId = "task-1",
                jobId = "job-1",
                updatedAtMs = 10L,
            )
            store.save(demoScope, binding)
            assertEquals(1, notifications.get())
            store.updateJob(demoScope, "task-1", "job-2", 20L)
            assertEquals(2, notifications.get())
            store.updateResult(demoScope, "job-2", 2L, "job-2", 30L)
            assertEquals(3, notifications.get())
            store.deleteByTask(demoScope, "task-1")
            assertEquals(4, notifications.get())
            job.cancel()
        }
    }

    @Test
    fun operationJournalPersistsCasAndDistinguishesMissingFromUnreadable() = runTest {
        val root = tempFolder.newFolder("operations")
        val journal = FileAiOperationJournal(root, Dispatchers.Unconfined)
        val record = AiOperationRecord(
            operationId = "op-1",
            kind = AiOperationKind.CreateJob,
            idempotencyKey = "key-1",
            requestSnapshot = "{\"a\":1}",
            state = AiOperationState.Pending,
            jobId = null,
            updatedAtMs = 10L,
        )
        assertEquals(AiJournalLoadResult.Missing, journal.load(demoScope, "CreateJob:op-1"))
        assertTrue(journal.compareAndSet(demoScope, "CreateJob:op-1", null, record))
        assertFalse(journal.compareAndSet(demoScope, "CreateJob:op-1", null, record))
        assertEquals(AiJournalLoadResult.Found(record), journal.load(demoScope, "CreateJob:op-1"))
        assertEquals(AiJournalLoadResult.Missing, journal.load(otherScope, "CreateJob:op-1"))

        val updated = record.copy(state = AiOperationState.Succeeded, jobId = "job_demo", updatedAtMs = 20L)
        assertFalse(journal.compareAndSet(demoScope, "CreateJob:op-1", record.copy(updatedAtMs = 99L), updated))
        assertTrue(journal.compareAndSet(demoScope, "CreateJob:op-1", record, updated))
        assertEquals(AiJournalLoadResult.Found(updated), journal.load(demoScope, "CreateJob:op-1"))

        val record2 = record.copy(operationId = "op-2", idempotencyKey = "key-2")
        assertTrue(journal.compareAndSet(demoScope, "CreateJob:op-2", null, record2))
        assertTrue(journal.compareAndSet(demoScope, "CreateJob:op-1", updated, null))
        assertEquals(AiJournalLoadResult.Missing, journal.load(demoScope, "CreateJob:op-1"))
        assertEquals("key-2", (journal.load(demoScope, "CreateJob:op-2") as AiJournalLoadResult.Found).record.idempotencyKey)

        val someFile = root.walkTopDown().first { it.isFile }
        someFile.writeText("corrupt")
        assertTrue(journal.load(demoScope, "CreateJob:op-2") is AiJournalLoadResult.Unreadable)
        assertFalse(journal.compareAndSet(demoScope, "CreateJob:op-2", record2, record2.copy(updatedAtMs = 30L)))

        // 路径被目录占用等读取失败同样不允许当作 Missing 覆盖。
        val unreadableKey = "CreateJob:op-dir"
        val scopeDir = File(root, sha256Hex(demoScope.key())).apply { mkdirs() }
        File(scopeDir, "${sha256Hex(unreadableKey)}.json").mkdirs()
        assertTrue(journal.load(demoScope, unreadableKey) is AiJournalLoadResult.Unreadable)
        assertFalse(journal.compareAndSet(demoScope, unreadableKey, null, record.copy(operationId = "op-dir")))
    }

    private class ReverseCipher : AiCredentialCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.reversedArray()

        override fun decrypt(blob: ByteArray): ByteArray = blob.reversedArray()
    }
}
