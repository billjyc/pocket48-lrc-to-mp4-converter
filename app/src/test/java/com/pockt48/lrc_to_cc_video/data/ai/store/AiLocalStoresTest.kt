package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialCipher
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import java.util.Base64
import kotlinx.coroutines.Dispatchers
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
    fun operationJournalPersistsLoadsRemovesAndIgnoresCorruptRecords() = runTest {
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
        assertNull(journal.load(demoScope, "CreateJob:op-1"))
        journal.save(demoScope, "CreateJob:op-1", record)
        assertEquals(record, journal.load(demoScope, "CreateJob:op-1"))
        assertNull(journal.load(otherScope, "CreateJob:op-1"))

        journal.save(demoScope, "CreateJob:op-2", record.copy(operationId = "op-2", idempotencyKey = "key-2"))
        assertEquals("key-1", journal.load(demoScope, "CreateJob:op-1")?.idempotencyKey)
        assertEquals("key-2", journal.load(demoScope, "CreateJob:op-2")?.idempotencyKey)

        journal.remove(demoScope, "CreateJob:op-1")
        assertNull(journal.load(demoScope, "CreateJob:op-1"))
        assertEquals("key-2", journal.load(demoScope, "CreateJob:op-2")?.idempotencyKey)

        val someFile = root.walkTopDown().first { it.isFile }
        someFile.writeText("corrupt")
        assertNull(journal.load(demoScope, "CreateJob:op-2"))
    }

    private class ReverseCipher : AiCredentialCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.reversedArray()

        override fun decrypt(blob: ByteArray): ByteArray = blob.reversedArray()
    }
}
