package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiOperationRestartPersistenceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val server = AiTestFixtures.server
    private val demoScope = com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope.of(server, "demo")

    @Test
    fun dispatchedPendingAfterProcessDeathIsPromotedToUncertainAndSameKeyFailureKeepsRecord() = runTest {
        val root = tempFolder.newFolder("journal")
        val fileJournal = FileAiOperationJournal(root, Dispatchers.Unconfined)
        val api1 = ScriptedAiMobileApi()
        val gate = kotlinx.coroutines.CompletableDeferred<AiCallResult<AiJobStatus>>()
        api1.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", AiTestFixtures.BASE_TIME_MS + AiTestFixtures.DAY_MS))
        }
        api1.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api1.onCreate = { _, _, _, _ -> gate.await() }
        val repo1 = DefaultAiRepository(
            api = api1,
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = fileJournal,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { "key-1" },
        )
        assertTrue(repo1.login(server, "demo", "pw") is AiCallResult.Success)
        val pending = async { repo1.createJob("op-restart", examples.create) }
        withTimeout(2000) {
            while (api1.createCalls.isEmpty()) yield()
        }
        // 模拟进程在远端响应前终止：日志保留 Pending + dispatched。
        pending.cancelAndJoin()
        val beforeRestart = fileJournal.load(demoScope, "CreateJob:op-restart")
        assertTrue(beforeRestart is AiJournalLoadResult.Found)
        val persisted = (beforeRestart as AiJournalLoadResult.Found).record
        assertEquals("key-1", persisted.idempotencyKey)
        assertEquals(AiOperationState.Pending, persisted.state)
        assertTrue(persisted.dispatched)

        var newKeysGenerated = 0
        val api2 = ScriptedAiMobileApi()
        api2.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", AiTestFixtures.BASE_TIME_MS + AiTestFixtures.DAY_MS))
        }
        api2.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api2.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal"),
                ),
            )
        }
        val repo2 = DefaultAiRepository(
            api = api2,
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = fileJournal,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { newKeysGenerated++; "key-new-$newKeysGenerated" },
        )
        assertTrue(repo2.login(server, "demo", "pw") is AiCallResult.Success)
        val result = repo2.createJob("op-restart", examples.create)
        val failure = (result as AiCallResult.Failure).failure as AiFailure.Api
        assertEquals(AiErrorCodes.TerminalState, failure.error.code)
        assertEquals(listOf("key-1"), api2.createCalls.map { it.idempotencyKey })
        assertEquals(0, newKeysGenerated)

        val afterRestart = fileJournal.load(demoScope, "CreateJob:op-restart")
        assertTrue(afterRestart is AiJournalLoadResult.Found)
        val current = (afterRestart as AiJournalLoadResult.Found).record
        assertEquals("key-1", current.idempotencyKey)
        assertEquals(AiOperationState.Pending, current.state)
        assertTrue(current.uncertain)
        assertEquals(AiJsonCodec.encodeCreateJob(examples.create), current.requestSnapshot)
    }

    @Test
    fun networkFailureUncertainPersistsAcrossRestartAndSuccessReusesOriginalKey() = runTest {
        val root = tempFolder.newFolder("journal-network")
        val fileJournal = FileAiOperationJournal(root, Dispatchers.Unconfined)
        val api1 = ScriptedAiMobileApi()
        api1.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", AiTestFixtures.BASE_TIME_MS + AiTestFixtures.DAY_MS))
        }
        api1.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api1.onCreate = { _, _, _, _ -> AiCallResult.Failure(AiFailure.Network("超时")) }
        val repo1 = DefaultAiRepository(
            api = api1,
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = fileJournal,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { "key-1" },
        )
        assertTrue(repo1.login(server, "demo", "pw") is AiCallResult.Success)
        assertTrue(repo1.createJob("op-network", examples.create) is AiCallResult.Failure)
        val record = (fileJournal.load(demoScope, "CreateJob:op-network") as AiJournalLoadResult.Found).record
        assertEquals("key-1", record.idempotencyKey)
        assertTrue(record.uncertain)

        var newKeysGenerated = 0
        val api2 = ScriptedAiMobileApi()
        api2.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", AiTestFixtures.BASE_TIME_MS + AiTestFixtures.DAY_MS))
        }
        api2.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api2.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        val repo2 = DefaultAiRepository(
            api = api2,
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = fileJournal,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { newKeysGenerated++; "key-new-$newKeysGenerated" },
        )
        assertTrue(repo2.login(server, "demo", "pw") is AiCallResult.Success)
        assertTrue(repo2.createJob("op-network", examples.create) is AiCallResult.Success)
        assertEquals(listOf("key-1"), api2.createCalls.map { it.idempotencyKey })
        assertEquals(0, newKeysGenerated)
        val succeeded = (fileJournal.load(demoScope, "CreateJob:op-network") as AiJournalLoadResult.Found).record
        assertEquals("key-1", succeeded.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        assertEquals("job_demo", succeeded.jobId)
        assertTrue(!succeeded.uncertain)
    }

    @Test
    fun unknownDispatchedRecordCanBeInjectedIntoFileJournalDirectlyAndBlocksNewKey() = runTest {
        val root = tempFolder.newFolder("journal-manual")
        val fileJournal = FileAiOperationJournal(root, Dispatchers.Unconfined)
        val record = com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord(
            operationId = "op-manual",
            kind = com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind.CreateJob,
            idempotencyKey = "persisted-key",
            requestSnapshot = AiJsonCodec.encodeCreateJob(examples.create),
            state = AiOperationState.Pending,
            jobId = null,
            updatedAtMs = 1L,
            uncertain = false,
            dispatched = true,
        )
        assertTrue(fileJournal.compareAndSet(demoScope, "CreateJob:op-manual", null, record))
        var keys = 0
        val api = ScriptedAiMobileApi()
        api.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", AiTestFixtures.BASE_TIME_MS + AiTestFixtures.DAY_MS))
        }
        api.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.IdempotencyConflict, "请求内容已改变", false, "req_conflict"),
                ),
            )
        }
        val repo = DefaultAiRepository(
            api = api,
            credentials = InMemoryAiCredentialStore(),
            snapshots = InMemoryAiSnapshotStore(),
            journal = fileJournal,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { keys++; "new-$keys" },
        )
        assertTrue(repo.login(server, "demo", "pw") is AiCallResult.Success)
        assertTrue(repo.createJob("op-manual", examples.create) is AiCallResult.Failure)
        assertEquals(listOf("persisted-key"), api.createCalls.map { it.idempotencyKey })
        assertEquals(0, keys)
        val current = (fileJournal.load(demoScope, "CreateJob:op-manual") as AiJournalLoadResult.Found).record
        assertTrue(current.uncertain)
        assertEquals("persisted-key", current.idempotencyKey)
    }
}
