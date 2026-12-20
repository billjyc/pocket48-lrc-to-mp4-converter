package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test


class AiProjectBindingStoreTest {
    private val server = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    private val otherServer = requireNotNull(AiServiceAddress.parse("https://other.example.com"))
    private val alice = AiAccountScope.of(server, "alice")
    private val bob = AiAccountScope.of(server, "bob")
    private val aliceOtherServer = AiAccountScope.of(otherServer, "alice")
    private val now = 1_800_000_000_000L

    @Test
    fun fileStorePersistsBindingAcrossInstancesAndKeepsAccountsIsolated() = withStore { store, root ->
        runBlocking {
            store.save(alice, binding(operationId = "op-1"))
            val pending = store.listPending(alice).single()
            assertEquals("op-1", pending.operationId)
            assertEquals("project-a", pending.projectId)

            val withTask = binding(operationId = "op-1", taskId = "task-1")
            store.save(alice, withTask)
            assertTrue("获得 taskId 后应合并待确认记录", store.listPending(alice).isEmpty())
            assertEquals("task-1", store.loadByOperation(alice, "op-1")?.taskId)

            val reopened = FileAiProjectBindingStore(root, Dispatchers.IO)
            assertEquals("task-1", reopened.loadByTask(alice, "task-1")?.taskId)
            assertNull("其他账号不可见", reopened.loadByTask(bob, "task-1"))
            assertNull("其他服务地址不可见", reopened.loadByTask(aliceOtherServer, "task-1"))

            val updated = reopened.updateJob(alice, "task-1", "job-1", now + 1)
            assertEquals("job-1", updated?.jobId)
            assertEquals("project-a", reopened.loadByJob(alice, "job-1")?.projectId)
            assertNull(reopened.loadByJob(bob, "job-1"))

            val withResult = reopened.updateResult(alice, "job-1", resultVersion = 4L, reviewRef = "review-1", updatedAtMs = now + 2)
            assertEquals(4L, withResult?.resultVersion)
            assertEquals("review-1", withResult?.reviewRef)
            val persisted = FileAiProjectBindingStore(root, Dispatchers.IO).loadByTask(alice, "task-1")
            assertEquals(4L, persisted?.resultVersion)
            assertEquals("review-1", persisted?.reviewRef)
            assertFalse(
                "绑定记录不得写入令牌或签名地址",
                root.walkTopDown().filter { it.isFile }.any { file ->
                    val text = file.readText()
                    text.contains("access_token") || text.contains("signature") || text.contains("secret")
                },
            )
            reopened.deleteByTask(alice, "task-1")
            assertNull(reopened.loadByTask(alice, "task-1"))
        }
    }

    @Test
    fun inMemoryStoreExercisesSameScopeSemantics() = runBlocking {
        val store: AiProjectBindingStore = InMemoryAiProjectBindingStore()
        store.save(alice, binding(operationId = "op-2"))
        assertEquals("op-2", store.loadByOperation(alice, "op-2")?.operationId)
        assertNull(store.loadByOperation(bob, "op-2"))
        store.save(alice, binding(operationId = "op-2", taskId = "task-2"))
        assertTrue(store.listPending(alice).isEmpty())
        store.updateJob(alice, "task-2", "job-2", now)
        store.updateResult(alice, "job-2", 7L, "job-2", now)
        val loaded = store.loadByTask(alice, "task-2")
        assertEquals("project-a", loaded?.projectId)
        assertEquals("job-2", loaded?.jobId)
        assertEquals(7L, loaded?.resultVersion)
        assertNull(store.loadByTask(bob, "task-2"))
    }

    private fun binding(operationId: String, taskId: String? = null, jobId: String? = null) = AiProjectBinding(
        operationId = operationId,
        projectId = "project-a",
        assetId = "asset-1",
        fingerprint = "fp-1",
        taskId = taskId,
        jobId = jobId,
        updatedAtMs = now,
    )

    private fun withStore(block: (FileAiProjectBindingStore, File) -> Unit) {
        val root = Files.createTempDirectory("ai-bindings-test").toFile()
        try {
            block(FileAiProjectBindingStore(root, Dispatchers.IO), root)
        } finally {
            root.deleteRecursively()
        }
    }
}
